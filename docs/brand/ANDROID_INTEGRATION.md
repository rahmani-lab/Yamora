# Yamora — Android brand integration

> **Status: implemented in code; runtime behaviour not yet verified.** The approved identity
> (wordmark, lockup, Brand Symbol **Concept A — Baseline**) is wired into the app's resources and
> three screens. No Gradle build, lint, unit-test run, emulator or device check has been performed, so
> everything under "Verify on a device" below is untested and Stage 02 is **not** marked fully
> validated. See the [brand guidelines](README.md) for the artwork, clear space and contrast data.

## 1. What changed in the app

| Area | Change | File(s) |
|---|---|---|
| Adaptive launcher icon | Foreground replaced by the symbol (white); background unchanged (`#3B5BDB` → `#5C7CFA` gradient); round variant uses the same layers | `res/drawable/ic_launcher_foreground.xml`, `res/mipmap-anydpi-v26/ic_launcher*.xml` (unchanged) |
| Themed (monochrome) icon | Single-colour alpha silhouette of the same symbol | `res/drawable/ic_launcher_monochrome.xml` |
| Notification icon | 24 dp monochrome alpha silhouette of the symbol; accent colour `brand_primary` (`#3B5BDB`) added; the builder already used `ic_stat_notification` (not the launcher icon) and still does | `res/drawable/ic_stat_notification.xml`, `res/values/colors.xml`, `work/ReminderWorker.kt` |
| System splash | Brand disc + symbol on a **288 dp** canvas; the disc is 152 dp, inside the 160 dp safe circle. Theme, background colours (`#F8F9FC` / `#111318`) and startup behaviour are unchanged: no `setKeepOnScreenCondition`, no custom delay | `res/drawable/ic_splash_icon.xml` |
| Cropped wordmark | Tight-bounds VectorDrawable for compact top bars; the master wordmark is unchanged | `res/drawable/yamora_wordmark_cropped.xml` |
| Compose brand components | `YamoraWordmark(cropped = …)` and `YamoraBrandLockup`; tint follows the active palette/surface (or fixed brand colours); art locked to LTR; accessibility semantics | `ui/components/YamoraBrand.kt` |
| Home | `TopAppBar` title is now the cropped wordmark (104 dp wide) instead of plain text; the workspace button and everything else are unchanged | `ui/home/HomeScreen.kt` |
| Welcome | The existing `WelcomeCard` (shown only when a workspace has no cards) gets the brand lockup above its title; no onboarding flow was added | `ui/home/HomeScreen.kt` |
| About | The expanded About section gets the brand lockup above the version line | `ui/settings/SettingsScreen.kt` |
| Contrast guard | `BrandContrastTest` checks wordmark and tagline against all 20 palette × surface combinations (5 palettes incl. Indigo Mist × 4 surfaces) | `app/src/test/.../ui/theme/BrandContrastTest.kt` |

Preserved: application ID and namespace, storage and backup contracts, palettes and surface modes,
navigation, RTL behaviour, localisation, and the startup path. No new dependency was added.

The drawables and the SVG masters in `docs/brand/assets/` are generated from the same geometry by
`docs/brand/previews/tools/build_previews.py` (the symbol is the wordmark's own `y` and `.` outlines,
not text).

## 2. Design decisions

### 2.1 Adaptive icon
- 108 dp canvas, **66 dp safe zone** (33 dp radius). Every ink point of the symbol is within **31.5 dp**
  of the centre, measured on the generated XML, so launcher masks (circle, squircle, rounded square,
  teardrop) cannot crop it.
- **Optical centring:** the symbol is centred halfway between the bounding-box centre and the ink
  centroid, which keeps the heavy `y` and the lighter period visually balanced; the ink box ends up ≈ 50.7 × 45.8 dp.
- Legibility: two bold shapes (the Inter Display Bold `y` and its period), no thin details.
- `minSdk` is 26, so adaptive icons are always used; no legacy `mipmap-*dpi` PNGs exist or are needed.
  The Google Play (512) and App Store (1024) masters are in `docs/brand/assets/store/`.

### 2.2 Themed icon
`ic_launcher_monochrome.xml` is the same symbol, one colour (alpha only). Android 13+ tints it and
supplies the background. Nothing in it depends on the accent colour.

### 2.3 Notification icon
Android treats a small icon as an alpha mask. The symbol is 20 dp wide with 2 dp padding in the 24 dp
viewport (ink x 2.0–22.0, y 3.0–21.0). The tint colour comes from `setColor(brand_primary)`.

### 2.4 System splash
The splash keeps the platform behaviour (`Theme.SplashScreen` → `Theme.Yamora`, `installSplashScreen()`
with no keep-on-screen condition). The icon is a 288 dp vector whose content (a 152 dp disc) fits inside
the 160 dp safe circle, so it is also inside the 192 dp circle used when no icon background is set.
The splash cannot follow the user's in-app palette, so its background stays the Clean Light / Material
Dark pair.

### 2.5 Home, Welcome and About
- **Home:** `YamoraWordmark(width = 104.dp, cropped = true)` in the `TopAppBar` title slot, marked as a
  heading, tinted from the active palette (`primary`). The slot mirrors in RTL; the art does not.
- **Welcome:** `YamoraBrandLockup(width = 200.dp)` centred at the top of the existing card.
- **About:** `YamoraBrandLockup(width = 200.dp)` centred above the version line.
- Screen readers get "Yamora" (wordmark) and "Yamora — Languages and beyond." (lockup) once, as images.
  The Welcome card's title already says "Welcome to Yamora", so TalkBack reads the lockup first and then
  the title; this is a candidate to mark the lockup decorative if it proves noisy on a device.

### 2.6 Compose component behaviour
- `BrandTint.Theme` (default): wordmark = `colorScheme.primary`, tagline = `onSurfaceVariant`, so it follows
  all 5 palettes × 4 surface modes and light/dark. All 20 combinations pass the 4.5:1 target (guide §6).
  `BrandTint.Fixed`: the brand colours `#3B5BDB`/`#748FFC` and `#475569`/`#A9AFBD`.
- The artwork is drawn inside `LocalLayoutDirection = Ltr`; the VectorDrawables set `autoMirrored="false"`;
  the caller's modifier is applied outside that scope.
- Previews: Light, Dark, RTL (Persian), cropped wordmark in RTL, fixed dark and all four palettes.

## 3. Verify on a device (NOT yet done)

| Check | Notes |
|---|---|
| `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` | Not runnable where this was authored (no Android SDK; Google's SDK/Maven hosts blocked). `BrandContrastTest` was run separately in a standalone JVM harness and passed (2 tests); the Gradle run is still needed. Lint may flag `yamora_wordmark.xml` / `yamora_tagline.xml` only if unused; both are used by the components |
| Launcher | Circle, squircle, rounded-square and teardrop masks; themed icon with a few wallpapers; round icon |
| Splash | Android 12+ and an older device; light and dark; confirm no clipping and no added delay |
| Notification | Light and dark shade, status-bar size, with the accent colour |
| Home / Welcome / About | Light, dark, all four palettes, RTL (Persian/Arabic), 130–200 % font scale; wordmark alignment in the top bar; dot stays on the right in RTL |
| Accessibility | TalkBack announcements (see 2.5) |

The images in `docs/brand/previews/` are **conceptual mockups drawn from the same geometry and the app's
tokens**, not screenshots of the app.

## 4. Out of scope
Design tokens, the component library, and any redesign of other screens; an onboarding flow; changes to
palettes, surface modes, application ID, storage identifiers or backup formats; applying the GitHub
social preview.
