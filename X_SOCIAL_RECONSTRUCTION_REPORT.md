# X Social + Authentication reconstruction

Source of truth: the deployed website source (AppDeploy app `xaynie-enhancer-j13gge`, `src/social/*`, `src/gate.tsx`) and the supplied screenshots.
No Supabase schema, table, policy or bucket was changed. All calls use the signed-in user's JWT, so RLS stays on.

## Root causes found
| Problem | Cause | Fix |
|---|---|---|
| No post/story/chat images | Android built PUBLIC URLs for the PRIVATE buckets `social-media` and `social-dm` | `SocialApi.signedUrl()` (batched, 50 min cache, one retry) used by `SignedImage` everywhere |
| No profile pictures | Avatar URLs were never built | `XAvatar` uses `social-public` public URL; falls back to the website's hue(h*31 % 360, 45%, 38%) initial |
| Home "trending" tiles blank | `publicStorageUrl("social-media", ...)` | now `PostThumb` (signed) |
| Auth button text near-invisible | Material `Button` with default disabled colours + `isLoading` defaulting to true | custom `LightButton`; label is always dark on light |
| Auth flow differed from website | Used a single sign-up form | START -> CREATE -> OTP and LOGIN, same as `gate.tsx` |

## Authentication
- Create Account and Log In screens rebuilt to match the screenshots; switch between them; back navigation per step.
- Registration: email -> username/password/confirm -> 6-digit code. Detects "already registered", handles auto-confirm projects.
- Log in: unverified accounts get a fresh code and land on the code screen (as on the website).
- Google / Apple: real Supabase OAuth, enabled only if `/auth/v1/settings` reports the provider on. Otherwise the website's "This Sign up method is unavailable" dialog. SSO: unavailable dialog (the website does the same).

## X Social (all in `xsocial/`)
Feed + stories tray, Explore (people search, topics, grid, view counts), Stories (viewer with auto-advance, tap, hold, swipe-down, view tracking, reply, delete, viewers list; composer for photo/video/text), New post (multi-select, previews, resize on device, progress), Post detail with comments/replies/likes, Activity (+follow requests), Messages (Chats/Requests), Chat (image attachments, seen, optimistic send/retry, delete, Realtime over WebSocket with polling fallback), Profile (stats, follow/unfollow, tabs, followers sheet, block/report), Saved, Settings/Edit profile (avatar upload, privacy, DM policy, blocked list).

## NOT verified here (no Kotlin compiler / Android SDK / network in the sandbox)
Nothing was compiled or run. Static checks only (bracket balance, symbol cross-reference, import audit). Run:
`./gradlew :app:testDebugUnitTest :app:assembleDebug` and fix any compile message first; then test on a device against the live project.
