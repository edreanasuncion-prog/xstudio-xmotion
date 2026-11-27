# Push, announcements, Taotik role, permissions, gallery, monitor, motion

## Needs your accounts (see backend/PUSH_SETUP.md)
Firebase project + `app/google-services.json`, run `backend/002_push_announcements_roles.sql`, deploy
`backend/functions/send-push`. Without google-services.json the app still builds; push is simply off.

## Push (Firebase Cloud Messaging, data messages)
Messages, message requests, likes, comments, replies, follows, follow requests, moderation: database trigger on
`social_notifications` -> Edge Function -> FCM. App updates and announcements: trigger on `app_announcements` ->
topic `xs-all`. Delivered with the app open, in the background or closed. Tap opens the chat / post / profile / activity.
Own open chat does not double-notify. Token is registered at sign-in and removed at sign-out.

## Announcements and app updates
Popup once per device; update notices are skipped if the user already has that version. Only owner / developer see
the Publish screen (Profile page) and the database function `xs_is_publisher()` enforces it server-side.

## Taotik (display-only role, badge description "Custom badge")
`app_display_roles` has a primary key on `role`, so only one person can ever hold it. Shown on profile, posts and
messages through the shared RankBadge. Grants no permissions.

## Permissions center + in-app gallery
Notifications, Photos, Videos, Audio, Usage access. All photo/video pickers in Photo Enhance, Video Enhance, Photo Lab,
Quick Tools and TikTok Exporter now open the X Studio gallery (albums, multi-select, numbered selection), with the system
picker as fallback if access is declined or limited.

## Device monitor
CPU is system-wide only where Android allows it (/proc/stat), otherwise estimated from CPU clock speed, otherwise this
app only. The label says which. Memory, battery, temperature, heat, storage are exact. Usage access adds screen time.

## Other
HD upload toggle on New Post (2560 px / quality 92 vs 1280 px / 82). Profile tab now shows the X Social profile card.
Transitions on Auth steps, Search, X Motion, X Social (sliding nav indicator, route transitions, heart pop, double-tap
like, skeleton loading). Eight Coming-soon tools added.

## Not verified
Nothing was compiled or run (no Kotlin compiler / Android SDK here). Static checks only.
