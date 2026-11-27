# Editing features UI redesign

Scope: Photo Enhance (incl. batch), Video Enhance, Photo Lab, Quick Tools, AM Finder, TikTok Exporter, ZIP to Video,
Download Center, Ask X, History/Favorites, Home, Search. X Motion and X Social screens were NOT changed.

## Root cause of unreadable button text
`XStudioTypography` bakes `color = XWhite` into every text style. Material's `Button` merges that style, so the label
stayed white even on a white button (`containerColor = XWhite, contentColor = XBlack`), and disabled buttons faded to
near-invisible. Fixed by `XCompatButton` / `XActionButton` (core/designsystem/XKit.kt) which force the label colour.
All ~24 Material `Button`s in the editing features were converted.

## New design kit: core/designsystem/XKit.kt
XScreen (glow background, back bar, sticky action bar above the dock), XCard, XActionButton/XCompatButton (Primary,
Secondary, Accent, Danger, Ghost), XChip, XToggleTile, XSliderRow, XProgressCard/XProgressBar, XNotice, XDropZone,
XTextInput, XFeatureTile, XStatPill, XIconButton, XTopBar.

## Screens
- Photo Enhance: hero intro, preview + before/after slider, batch thumbnail strip (tap now switches the preview; done
  photos get a check), resolution chips, strength slider, 2-column enhancement toggles, progress card, sticky
  Enhance / Download bar.
- Video Enhance: hero intro, player, source stat pills, resolution + frame-rate chips, strength slider, progress card,
  sticky Enhance / Cancel / Download bar. Export logic unchanged.
- Home: new clean hero logo (same LOGO_D shape, solid-depth render), two featured cards, 2-column tool grid.
- Search, Download Center, Tools (5 screens), History (with empty state), Ask X (bubbles, suggestions, composer).

## Other changes
- `putJsonNull(...)` replaced by `put(key, JsonNull)` (XStudioNavHost.kt); no other null-put patterns remain outside Social.
- media3 1.5.0 -> 1.8.0 (gradle/libs.versions.toml). All 19 Media3 APIs used were checked: unchanged in 1.8.0.
  If Gradle reports "requires compileSdk 36", set compileSdk = 36 (and android.suppressUnsupportedCompileSdk=36 on AGP 8.7.3).

## Not verified here
No compiler/Android SDK in the sandbox: nothing was built or run. Static checks only.

## Motion (added)
- Press feedback on every button, chip, toggle, tile and icon button: springs to 96 % + light haptic (`xClickable`).
- Chips and toggle tiles cross-fade their colours; the toggle check pops in.
- Cards, notices and drop zones fade and rise on first appearance (`xAppear`); cards also animate size changes.
- Home: featured cards and tool grid enter with a staggered delay.
- Progress bars fill smoothly.
- Screen transitions (NavHost): fade + slight rise in, fade out; pop-back fades, leaving slides down.
- Before/after slider wipes from the edge to the middle when a result arrives (stops if the user drags).
- Download button expands in after a result is ready.
