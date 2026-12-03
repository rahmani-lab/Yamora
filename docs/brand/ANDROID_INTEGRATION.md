# Yamora — Android brand integration plan (preliminary)

> **Status: Preliminary — Pending Final Approval.** This is a plan, not a change. In this pull
> request **no live screen and no launcher, notification or splash icon is modified.** Applying
> any step below waits for approval of the wordmark and the Brand Symbol (`y.` concept). See the
> [brand README](README.md) for the identity, usage matrix and asset checks.

## 1. What is added now (not wired into any screen)

| Item | Path | Notes |
|---|---|---|
| Wordmark VectorDrawable | `app/src/main/res/drawable/yamora_wordmark.xml` | 440×112 viewport, 7 outlined glyph paths, identical `pathData` to `yamora-wordmark-light.svg`; black fill used as a mask and tinted from code |
| Tagline VectorDrawable | `app/src/main/res/drawable/yamora_tagline.xml` | 440×155 viewport, 19 glyph paths positioned for the lockup, same `pathData` as `yamora-lockup-light.svg` |
| Compose components | `app/src/main/java/com/rahmanilab/yamora/ui/components/YamoraBrand.kt` | `YamoraWordmark`, `YamoraBrandLockup`, `BrandTint`, previews |
| Brand tagline string | `res/values/strings.xml` → `brand_tagline` (`translatable="false"`) | English in every locale, like `app_name` |

No SVG-rendering library and no new Gradle dependency is used: the SVG path data is copied into
native VectorDrawables (the paths use only `M L H V C Z`, which `VectorDrawable` supports). The
lockup is two layers (wordmark + tagline) so each can take its own tint.

### Component behaviour

- **Tint.** `BrandTint.Theme` (default): wordmark = `colorScheme.primary`, tagline =
  `colorScheme.onSurfaceVariant`, so it follows all 4 brand palettes × 4 surface modes and light/dark.
  `BrandTint.Fixed`: the draft Indigo Slate brand colours (`#3B5BDB`/`#748FFC`, tagline
  `#475569`/`#A9AFBD`) regardless of the user's palette.
- **Left-to-right art.** The artwork is drawn inside `LocalLayoutDirection = Ltr`, and the
  VectorDrawables set `autoMirrored="false"`. The trailing dot therefore never moves to the left in
  Persian or Arabic. The caller's `modifier` is applied *outside* that scope, so padding/alignment
  still follow the locale.
- **Accessibility.** `contentDescription` defaults to "Yamora" (wordmark) and "Yamora — Languages
  and beyond." (lockup), exposed as one image (`Role.Image`). Pass `null` when decorative: the
  component then calls `clearAndSetSemantics { }`.
- **Previews.** Light, Dark, RTL (`locale = "fa"`), Fixed-colour dark and all four palettes.

## 2. Current Android resources (inspected)

| Resource | Today | Observation |
|---|---|---|
| `mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` | Adaptive icon: background + foreground + monochrome | `minSdk` is 26, so adaptive icons are always available; there are **no** legacy `mipmap-*dpi` PNGs and none are required |
| `drawable/ic_launcher_background.xml` | 108 dp vector, indigo diagonal gradient (`#3B5BDB` family) | Reusable under the new symbol if the brand stays indigo |
| `drawable/ic_launcher_foreground.xml` | 108 dp vector: two flashcards with a check mark and a green spark | Sits inside the 66 dp safe zone; pre-dates this identity |
| `drawable/ic_launcher_monochrome.xml` | 108 dp single-colour silhouette | Used for Android 13+ themed icons (system tint) |
| `drawable/ic_stat_notification.xml` | 24 dp white Material bell | Used by `ReminderWorker` (`setSmallIcon`) |
| `drawable/ic_splash_icon.xml` | 108 dp brand disc with the flashcards | Used by `Theme.Yamora.Splash` |
| `values/themes.xml`, `values-night/themes.xml` | `Theme.Yamora`, `.Lookup`, `.Splash`; `splash_background` `#F8F9FC` (night `#111318`) | Splash uses `core-splashscreen`; `installSplashScreen()` has no keep-on-screen condition |
| `HomeScreen` | `TopAppBar` title is `Text(app_name)`; a `WelcomeCard` ("Welcome to Yamora", `home_welcome_title`) appears only when the workspace has no cards | |
| `SettingsScreen` → About | Collapsible section showing the version and `settings_about_desc` | |

## 3. Integration plan (after approval)

Each step is a separate, reviewable change.

### 3.1 Adaptive launcher icon (Brand Symbol)
- **Foreground**: the approved symbol as a 108×108 dp vector with the artwork inside the central
  **66 dp safe zone** (launcher masks may crop everything outside it; keep ≥ 3 dp of padding inside it).
- **Background**: a flat or gradient brand colour layer (current `ic_launcher_background` can stay).
- **Monochrome layer**: a single-colour version of the symbol (alpha only) for Android 13+ themed
  icons, same safe zone, no fine detail that disappears when tinted.
- **Legacy icons**: not needed at `minSdk` 26. If `minSdk` is ever lowered, add PNG mipmaps.
- **Store**: export a 512×512 PNG for Google Play from the same symbol (App Store later).
- Do **not** use the wordmark as the launcher icon.

### 3.2 Notification icon
- Replace `ic_stat_notification.xml` with a **monochrome 24 dp** glyph of the symbol: white on
  transparent, simple filled shapes, ≈ 2 dp padding inside the 24 dp viewport. Android applies its
  own tint, so no colour is used.

### 3.3 System splash screen
- Keep the native splash with **no custom delay**: do not add `setKeepOnScreenCondition` or any
  artificial wait; the splash ends when the first frame is ready.
- Replace the splash icon with the Brand Symbol, fitted inside the splash's circular mask (the
  visible area is about two-thirds of the icon size).
- The wordmark/lockup does not go on the splash. The OS splash cannot know the user's in-app
  palette or surface mode, so `splash_background` stays the Clean Light / Material Dark pair; avoid a
  colour flash by keeping that pair aligned with the symbol's background.

### 3.1a Symbol concepts
Three preliminary `y.` concepts (A Baseline, B Spark, C Tucked) are in `docs/brand/assets/symbol/`,
with launcher-mask, themed-icon, notification, splash and store previews in `docs/brand/previews/`.
The adaptive-icon layers, monochrome layer and notification glyph above are produced from whichever
concept is approved. Concept B's accent period has no equivalent in the monochrome layer or the
notification glyph, where it becomes a one-colour period like A.

### 3.4 Home screen — Wordmark
- Show `YamoraWordmark` (≈ 96–112 dp wide, `BrandTint.Theme`) in the `TopAppBar` title slot instead
  of the plain `app_name` text. Description: "Yamora". Keep the workspace button unchanged.
- Check the top bar at larger font scales and in RTL (the wordmark stays left-to-right; the bar
  mirrors).
- **Padding finding:** the artwork canvas carries about 64 of 440 units (≈ 15 %) of empty space on
  each side, so a 104 dp wordmark sits about 15 dp inside the bar's start edge (visible in the
  Home mockup). Before using it in a top bar, add a tightly cropped variant of the drawable (viewport
  ≈ `63.6 14.5 312.8 66.8`) or offset the component; the canvas padding itself is fine for the lockup
  on cards.

### 3.5 Welcome and About — Brand Lockup
- **Welcome**: put `YamoraBrandLockup` (≈ 200–240 dp) at the top of `WelcomeCard`. Keep the existing
  title and message strings (the lockup adds the tagline; do not repeat it in text).
- **About**: put `YamoraBrandLockup` at the top of the expanded About section, above the version
  line. The collapsed summary stays text ("Yamora x.y.z").
- Empty states and other screens do not carry the brand mark.

### 3.6 Website and GitHub
- Website: wordmark + symbol (outside this repository's app code).
- GitHub social preview: upload `assets/yamora-social-preview-draft.png` in the repository settings
  once approved (not done here). The README header already uses the lockup.

## 4. Acceptance checks before applying

- Approval of the wordmark art and the Brand Symbol.
- Contrast of the wordmark and tagline against all 16 palette × surface combinations in
  `BrandTint.Theme`, plus light/dark Fixed. **Verified on paper: all 16 pass the 4.5:1 target for
  both lines** (table in `docs/brand/README.md` §6); `BrandContrastTest` guards it in CI once the unit
  tests are run on a machine with Gradle.
- Visual checks in light/dark, Persian/Arabic (dot stays on the right), and 130–200 % font scale.
- TalkBack reads "Yamora" / "Yamora — Languages and beyond." once, not twice (no duplicate
  adjacent text).
- Launcher: round, squircle and themed-icon masks; notification shade (light/dark); splash on
  Android 12+ and on older devices.
- Gradle build, lint and unit tests on a machine with the Android SDK.

## 5. Out of scope here
Changing any live screen, launcher/notification/splash artwork, palettes, surface modes, the
application ID, storage identifiers or backup formats; adding dependencies.
