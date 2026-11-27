# Push notifications: what is done and the two things only you can do

Already live in Supabase (project hmsdtkjtetsepdvmzuys): tables, RPCs, triggers, Vault secret, and the `send-push`
Edge Function (verify_jwt = false; it authenticates database calls with a Vault secret, nothing to configure).

## 1. Firebase (once)
1. console.firebase.google.com > create a project (free Spark plan is enough) > Add Android app, package `com.xstudio.app`.
2. Download `google-services.json`.
3. Codemagic > your app > Environment variables > group `xstudio_config` > add `GOOGLE_SERVICES_JSON` =
   the file's content, base64 encoded (Linux/Mac: `base64 -w0 google-services.json`; Windows: `certutil -encode`), mark Secret.
   Never commit this file (it is git-ignored).

## 2. Firebase service account -> Supabase secret (once). This is the ONLY place the private key lives.
1. Firebase console > Project settings > Service accounts > Generate new private key (downloads a JSON).
2. Supabase dashboard > Edge Functions > Secrets > add `FCM_SERVICE_ACCOUNT` = the whole JSON file content.
   (CLI alternative: `supabase secrets set FCM_SERVICE_ACCOUNT="$(cat service-account.json)" --project-ref hmsdtkjtetsepdvmzuys`)
3. Delete the downloaded JSON from your computer afterwards.
4. Firebase console > Cloud Messaging: make sure "Firebase Cloud Messaging API (V1)" is enabled.

Until step 2 is done, the function answers 503 "FCM_SERVICE_ACCOUNT is not configured" and no push is sent.

## Checking it works
- Supabase > Edge Functions > send-push > Logs. A missing secret or a rejected token shows up there.
- Sign in on a phone, then like that account's post from another account: you should get a notification
  with the app open, in the background and swiped away. (Android does not deliver pushes to an app you
  force-stopped from Settings until you open it once; that is an Android rule, not a bug.)

## Who can publish announcements / app updates
Owner and Developer only, enforced in the database (`publish_announcement` -> `social_require_super()`).
