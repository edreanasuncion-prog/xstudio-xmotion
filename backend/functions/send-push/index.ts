// Supabase Edge Function: send-push
//
// Called ONLY by database triggers (see backend/003_*.sql via pg_net). The database has already decided who gets
// what text; this function is just the transport to Firebase Cloud Messaging (HTTP v1). It sends DATA-ONLY messages,
// so the app builds the notification itself and it arrives whether the app is open, in the background or closed.
//
// Auth:   the trigger sends header `x-xs-secret`; it is checked against a secret stored in Supabase Vault through the
//         service-role-only RPC public.xs_push_verify(). Nothing to configure by hand.
// Secret: FCM_SERVICE_ACCOUNT = the full Firebase service-account JSON (Edge Function secret ONLY, never in the APK).
//         SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY are injected by Supabase automatically.
// Deploy: verify_jwt = false (the caller is Postgres, not a signed-in user; the secret above is the authentication).
import { createClient } from "jsr:@supabase/supabase-js@2";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

const TOPIC_ALL = "xs-all";

type ServiceAccount = { client_email: string; private_key: string; project_id: string };

function serviceAccount(): ServiceAccount | null {
  const raw = Deno.env.get("FCM_SERVICE_ACCOUNT");
  if (!raw) return null;
  try {
    const sa = JSON.parse(raw);
    if (!sa.client_email || !sa.private_key || !sa.project_id) return null;
    sa.private_key = String(sa.private_key).replace(/\\n/g, "\n"); // tolerate a double-escaped key
    return sa;
  } catch {
    return null;
  }
}

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

const b64url = (data: ArrayBuffer | string) => {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data);
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

let cached: { token: string; exp: number } | null = null;

async function accessToken(sa: ServiceAccount): Promise<string> {
  if (cached && cached.exp > Date.now() + 60_000) return cached.token;
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  }));
  const pem = sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey(
    "pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"],
  );
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${header}.${claims}`));
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${header}.${claims}.${b64url(sig)}`,
    }),
  });
  const j = await res.json();
  if (!j.access_token) throw new Error("FCM auth failed: " + JSON.stringify(j));
  cached = { token: j.access_token, exp: Date.now() + (j.expires_in ?? 3600) * 1000 };
  return cached.token;
}

type SendResult = "ok" | "gone" | "error";

async function send(
  sa: ServiceAccount,
  target: { token: string } | { topic: string },
  data: Record<string, string>,
  ttlSeconds: number,
): Promise<SendResult> {
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${await accessToken(sa)}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      message: { ...target, data, android: { priority: "HIGH", ttl: `${ttlSeconds}s` } },
    }),
  });
  if (res.ok) return "ok";
  const txt = await res.text();
  console.error("FCM send failed", res.status, txt);
  // Only drop a token when FCM says the TOKEN is dead. A generic INVALID_ARGUMENT (e.g. a payload problem)
  // must never wipe valid tokens.
  const dead = res.status === 404 || /UNREGISTERED/.test(txt) || /registration token is not a valid/i.test(txt);
  return dead ? "gone" : "error";
}

// FCM data values must all be strings.
function cleanData(d: Record<string, unknown>): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(d ?? {})) out[k] = v == null ? "" : String(v);
  return out;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);

  const { data: authorised, error: authErr } = await admin.rpc("xs_push_verify", {
    p_secret: req.headers.get("x-xs-secret") ?? "",
  });
  if (authErr || authorised !== true) return json({ error: "forbidden" }, 403);

  const sa = serviceAccount();
  if (!sa) {
    console.error("FCM_SERVICE_ACCOUNT secret is missing or invalid; push is switched off until it is set.");
    return json({ error: "FCM_SERVICE_ACCOUNT is not configured" }, 503);
  }

  let payload: { kind?: string; user_id?: string; data?: Record<string, unknown> };
  try {
    payload = await req.json();
  } catch {
    return json({ error: "bad json" }, 400);
  }
  const data = cleanData(payload.data ?? {});

  try {
    if (payload.kind === "broadcast") {
      // Announcements and app updates: everyone subscribed to the topic (the app subscribes after sign-in).
      const r = await send(sa, { topic: TOPIC_ALL }, data, 259_200);
      return json({ ok: r === "ok" });
    }

    if (payload.kind === "notification" && payload.user_id) {
      const { data: rows, error } = await admin.from("push_tokens").select("token").eq("user_id", payload.user_id);
      if (error) throw error;
      const results = await Promise.all((rows ?? []).map(async (t) => {
        const r = await send(sa, { token: t.token }, data, 86_400);
        if (r === "gone") await admin.from("push_tokens").delete().eq("token", t.token);
        return r;
      }));
      return json({ devices: results.length, sent: results.filter((r) => r === "ok").length });
    }
  } catch (e) {
    console.error("send-push failed", e);
    return json({ error: String(e) }, 500);
  }
  return json({ skipped: true });
});
