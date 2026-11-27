# UI redesign — orange/black photo-app look

Reference: the uploaded screenshot (black canvas, charcoal chips, one orange accent, big rounded cards, pill bottom bar with a separate orange + button).

## Build status — read this first
**Not compiled.** The sandbox this was done in has no Kotlin compiler, Android SDK or network, so nothing here has been through Gradle.
I checked brace/paren balance on every edited file and re-read each change, but you still need to run
`./gradlew :app:assembleDebug` (or your Codemagic workflow) once. The project was already marked "not build-verified" in README.md.

The one new dependency is **Haze 1.3.1** (`dev.chrisbanes.haze:haze`, in `gradle/libs.versions.toml`). It supplies the real backdrop blur.
All Haze calls live in `navigation/XGlassDock.kt` (`hazeEffect` + `HazeStyle`) and `navigation/XStudioNavHost.kt` (`HazeState`, `hazeSource`).
If a Haze version mismatch shows up, those are the only two places to touch. Blur needs Android 12+; older phones get a more opaque tint.

## What changed
- **Theme / design kit** (`core/designsystem/Theme.kt`, `XKit.kt`): pure black canvas, orange accent (`XOrange` F08A3C → `XOrangeDeep` E8702A), charcoal chips/cards (`XChipFill` 2A2A2A). Violet/blue accents removed everywhere; ambient white glow removed. Buttons, chips, toggles, sliders, progress bars, inputs, drop zones, feature tiles re-skinned. The old `liquidGlass` / `qaGlass` / `squircleTile` helpers keep their names but are now flat, so glass only exists on the bottom bar.
- **Bottom navigation** (`navigation/XGlassDock.kt`): Home · Search · X Social · Profile in a blurred liquid-glass pill (backdrop blur, frosted tint, rim light, sliding dark selection capsule, orange active icon + label), and a separate orange **+** button.
- **+ button**: opens the X Social composer. It sets `DeepLinkBus.route = "new_post"`; `XStudioRoot` navigates to X Social if needed and `XSocialScreen` opens `XRoute.New`.
- **Home** (`navigation/XHome.kt`): no app logo. Title + round search button, then the feature strip on top — **Photo Enhance** (big orange), **Video Enhance**, then Photo Lab, Downloads, Quick Tools, AM Finder, ZIP to Video, TikTok, Batch, Ask X, X Motion and the upcoming tools. Below: tabs (Following / For You / Photos / Videos) with an orange underline and a two-column staggered feed of rounded post cards. Tapping a card opens that post in X Social.
- **X Motion**: tapping it (Home, Search, any entry point) shows "This feature is currently in development and coming soon." and does not open the editor. Set `XMOTION_COMING_SOON = false` in `XStudioNavHost.kt` to turn the editor back on. X Motion was removed from the bottom bar.
- **Search**: restyled; Ask X and X Motion are listed too; "soon" items show the same notice instead of being dead.
- **X Social top tabs**: now a flat strip with an orange indicator (no glass at the top); the redundant "New post" tab was removed because + does that.
- Smaller: orange primary buttons in Auth and X Social, orange loading dots, orange story/progress/notification accents, orange push-notification colour.

## Assumptions to check
- Feed tabs read the existing Supabase RPCs. "For You", "Photos" and "Videos" use `social_explore_media` (Photos/Videos filter on the client). **"Following" calls `social_feed` with `p_mode = "following"`** — the SQL for that RPC is not in this archive, so if your backend uses another mode name, change it in `loadHomePage` (`XHome.kt`). A failure there just shows the error/empty state.
- Icons `Animation` (X Motion) and `Groups` (X Social) are from material-icons-extended; swap if you prefer others.
