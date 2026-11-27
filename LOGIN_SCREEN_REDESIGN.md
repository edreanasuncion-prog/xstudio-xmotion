# Login / sign-up screen redesign

**Not compiled.** The sandbox has no Kotlin compiler or Android SDK, so this has not been through Gradle.
Brace/paren balance was checked and every API call was re-read, but run `./gradlew :app:assembleDebug` once.
No new dependencies were added (uses Compose foundation's `HorizontalPager`, already in the BOM).

## What changed
- `authentication/AuthScreen.kt` — new UI only. The `AuthViewModel` (Supabase email sign-up, OTP, login) is untouched.
  Layout copied from the reference: logo + wordmark, "Create anything", a swipeable card carousel, a big **Continue** button.
  Tapping Continue slides up a bottom sheet over a dimmed backdrop with the four options:
  **Google, Apple, SSO, Email** (Google/Apple light with brand icon, SSO/Email dark).
  - **Email** works: email -> create account / log in -> 6-digit code, all inside the same sheet with slide transitions.
  - **Google, Apple, SSO** always show the pop-up "This log-in feature is unavailable" (they no longer call Supabase).
    To switch one on later, replace `unavailable = "Google"` etc. with `viewModel.signInWithGoogle()` / `signInWithApple()`
    (both still exist in the ViewModel).
- `authentication/AuthShowcase.kt` (new) — the carousel: Photo Enhancer (before/after slider), Video Enhancer (player + progress),
  X Social (stories + post), X Motion (preview + animated timeline). Auto-advances every ~3.4 s, follows swipes,
  side cards scale and fade. On short screens the info panels are hidden (`compact`).
- `core/designsystem/XLogoMark.kt` (new) — draws the supplied X logo (`res/drawable-nodpi/xstudio_x_logo.png`,
  white on transparent, made from your 37229.png).
- `core/ui/XStudioLoadingScreen.kt` — loading screen now uses the new X logo (fades/scales in, then slowly breathes).
- `res/drawable-nodpi/photo_*.jpg` — five generated images used by the cards (mountain before/after, city night, beach sunset, misty forest).

## Transitions
Logo, tagline, carousel and button rise in one after another; carousel cards scale/fade as they pass; sheet slides up
with a fading backdrop; sheet pages slide left/right; the "unavailable" pop-up scales in; buttons spring on press.

## Notes
- The tagline "Create anything" is in `AuthScreen.kt` (search for it) if you want your own line.
- The new X logo is now used everywhere: loading + login screens, and every other screen (Profile, Ask X, tools, enhancer intro card) because `XStudioLogo` now draws it.
  The launcher icon (`ic_xstudio_logo.png`, black square) and the push-notification small icon (`ic_stat_xstudio.png`, white on transparent) were replaced too; the old XML vectors were deleted.
- `HeroXArtwork` (old 3D logo artwork in `XStudioLogo.kt`) is not used by any screen, so it was left alone.
- The "Terms of Service" / "Privacy Policy" words are underlined text only (no links existed in the project).

## Gallery picker bottom button (later fix)
`picker/XGalleryPicker.kt`: the "Select up to N / Done" button sat on the screen edge on some phones because the full-screen
Dialog did not receive navigation-bar insets. The dialog window is now forced to screen size, and the bottom padding uses
the larger of the dialog's inset and the Activity's inset, plus 24 dp of extra space. The photo grid's bottom padding grows by the same amount.
