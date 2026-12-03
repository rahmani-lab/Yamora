# Yamora — brand identity

> **Status: approved visual identity; runtime behaviour not yet verified.** The wordmark `yamora.`, the
> tagline *Languages and beyond.*, the Brand Symbol **Concept A — Baseline** and the colour/typography
> choices below are **approved artwork**. What has *not* been verified is how the Android integration
> behaves at runtime: no Gradle build, lint, unit-test run, emulator or device check has been
> performed yet (see §11), so **Stage 02 of the UI/UX roadmap is not marked fully validated**.

Yamora is an independent, free and open-source learning project, maintained by Rahmani Lab. See the
[Design Vision](../design/DESIGN_VISION.md) for the *Modern Premium* direction, the
[Design System](../design/DESIGN_SYSTEM.md) for the wider token and component rules, and
[ANDROID_INTEGRATION.md](ANDROID_INTEGRATION.md) for how the identity is applied in the app.

## 1. Identity

| | |
|---|---|
| Official product name | **Yamora** — written "Yamora" in Latin script in all 10 locales |
| Visual wordmark | `yamora.` — the lowercase letters and the trailing dot are visual styling only, never part of the name |
| Tagline | `Languages and beyond.` (English in every locale; a brand asset, not translated) |
| Brand Symbol | **Concept A — Baseline**: the wordmark's own `y` and `.` |
| Typography | Inter Display Bold (wordmark) / Medium (tagline), outlined — see §5 |
| Brand colours | Primary `#3B5BDB` (light) · dark-mode `#748FFC` — see §6 |
| Maintainer | Rahmani Lab |
| Identity | Independent, free and open-source learning project |
| Visual direction | Modern Premium |

## 2. Brand architecture

| # | Part | What it is | Status |
|---|---|---|---|
| 1 | **Wordmark** | `yamora.` — the primary typographic mark (a tightly cropped variant exists for compact top bars) | **Approved** |
| 2 | **Brand Lockup** | The wordmark stacked over the tagline `Languages and beyond.` | **Approved** |
| 3 | **Brand Symbol** | `y.` — compact mark for the app icon, splash, notification, store icons and favicon | **Approved: Concept A — Baseline.** Concepts B and C are kept only as [historical alternatives](assets/historical/README.md) |

The symbol is **derived from the exact existing vector artwork**: its `y` and `.` are the wordmark's
own outlined `<path>` data, moved and scaled only. It was not typed in a system font or redrawn.

## 3. Usage matrix

| Surface | Mark | Implemented in this repository |
|---|---|---|
| GitHub README | Wordmark + tagline (lockup) | Yes (`README.md` header) |
| GitHub social preview | Brand Lockup, 1280×640 PNG | Asset prepared (`assets/yamora-social-preview.png`); **not applied** to the repository settings |
| Android launcher | Brand Symbol — adaptive icon + monochrome themed layer | Yes (drawables replaced); runtime rendering unverified |
| Android splash screen | Brand Symbol disc, no custom delay | Yes (drawable replaced); runtime rendering unverified |
| Home screen | Wordmark (cropped) in the top bar | Yes; runtime rendering unverified |
| Welcome content & About section | Brand Lockup | Yes (existing Welcome card and About section); runtime rendering unverified |
| Notifications | Monochrome symbol | Yes (`ic_stat_notification`, wired in `ReminderWorker`); runtime rendering unverified |
| Google Play | App icon 512×512 | Master prepared (`assets/store/`); not uploaded |
| App Store | App icon 1024×1024 | Master prepared (`assets/store/`); no iOS app yet |
| Website | Wordmark + Brand Symbol (favicon set) | Favicon assets prepared (`assets/favicon/`); no website in this repository |

## 4. Files

All artwork is vector first: the SVG files are the masters and the PNGs are exports.

| Path (under `docs/brand/assets/`) | Use |
|---|---|
| `yamora-wordmark-{light,dark}.svg` (+ `.png`, 880×224) | Wordmark masters (as supplied, unmodified) |
| `yamora-lockup-{light,dark}.svg` (+ `.png`, 880×310) | Brand lockup masters (as supplied, unmodified) |
| `yamora-wordmark-cropped-{light,dark}.svg` | Wordmark cropped to its ink bounds (`viewBox 63.6 14.5 312.8 66.8`) for compact top bars. A derived variant: the masters above are untouched |
| `symbol/yamora-symbol-tile.svg` | Brand Symbol on the launcher gradient — **full-bleed square** master |
| `symbol/yamora-symbol-glyph-{light,dark}.svg`, `symbol/yamora-symbol-mono.svg` | Brand Symbol, transparent: light / dark / one colour |
| `android/yamora-launcher-{foreground,background,monochrome}.svg`, `android/yamora-splash-icon.svg`, `android/yamora-notification-icon.svg` | Vector masters of the Android layers (the shipped VectorDrawables are generated from the same geometry) |
| `store/yamora-google-play-512.png` | Google Play icon, 512×512, **opaque RGB (no alpha channel), full-bleed, no rounded corners** |
| `store/yamora-app-store-1024.png` | App Store icon master, 1024×1024, **opaque RGB (no alpha channel), full-bleed, no rounded corners** |
| `favicon/favicon.svg`, `favicon-{16,32,48}.png`, `favicon.ico` | Website favicon (rounded tile, larger glyph for small sizes) |
| `favicon/apple-touch-icon.png` (180), `icon-192.png`, `icon-512.png` | Touch / web-app icons: opaque, full-bleed |
| `yamora-social-preview.png` | GitHub social preview, 1280×640 (prepared, not applied) |
| `historical/` | Concepts B and C — **historical design alternatives, not selected, not for use** |

Stores apply their own masks, so the Play and App Store masters are square, opaque and unrounded.
`previews/` holds the visual review sheet (§9); `previews/tools/` the scripts that generate the
symbol masters, Android drawables and PNG exports from the wordmark outlines.

## 5. Typography, font source and licence

### Font source and licence (verified)

| | |
|---|---|
| Typeface | **Inter** (Inter Display optical size): **Inter Display Bold** for the wordmark, **Inter Display Medium** for the tagline |
| Version | **Inter 4.0** — font version string `Version 4.000;git-a52131595`, 2048 units per em |
| Official source | https://github.com/rsms/inter |
| Licence | **SIL Open Font License 1.1** (the font files embed it; licence text and FAQ at https://scripts.sil.org/OFL). Copyright line in the font: "Copyright 2016 The Inter Project Authors". No Reserved Font Name is declared in the files inspected |

**How the version was verified.** Every glyph outline in the supplied SVGs (7 wordmark + 19 tagline
paths) was compared with the glyph outlines in the Inter 4.0 binaries `InterDisplay-Bold.otf` and
`InterDisplay-Medium.otf` (Debian package `fonts-inter 4.0+ds-1`, built from the upstream project) using
fontTools: the wordmark is set at 90 px and the tagline at 22 px, and all 26 outlines match segment for
segment, with identical coordinates apart from each glyph's horizontal placement (`o` and `.` match
coordinate for coordinate). Inter Display first shipped in Inter 4.0, so the artwork cannot come from
an earlier release. File SHA-256 of the compared binaries — Bold `4253eed7…b1970`, Medium
`cf438d4c…6b86c`. *Limit of this check:* it proves the outlines equal Inter 4.0's, not which copy of
the font the original artwork was exported from; the maintainers should record the release tag they
downloaded from the official source.

**No font is distributed.** The repository contains no font binaries (no OTF/TTF/WOFF). The
artwork consists only of outlined vector paths — SVG `<path>`s and the Android VectorDrawables
converted from them — so nothing is installed, embedded or loaded at runtime, and the app's own text
keeps using the system font. The OFL permits use of the typeface in logos and brand artwork. If a
font file is ever added (for example for in-app text), it must ship with the OFL text and
copyright notice and must not be sold on its own. (This is a summary, not legal advice.)

### Typography rules

- The wordmark is lowercase Latin art; do not retype it in a UI font. Running text always spells the
  name **Yamora** (capital Y, no dot).
- The wordmark and tagline are **Latin-only art used unchanged in every locale**. In Persian and
  Arabic UIs the product name is still the Latin "Yamora". No Arabic-script variant is defined.
- The app's own type scale (system font, see the Design System) is separate and unchanged.

## 6. Colour and contrast

Drawn from the existing *Indigo Slate* theme.

| Element | Light background | Dark background |
|---|---|---|
| Wordmark (fixed brand colours) | `#3B5BDB` | `#748FFC` |
| Tagline (fixed brand colours) | `#475569` | `#A9AFBD` |

### Contrast across all 20 palette × surface combinations (16 original + 4 Indigo Mist)

`YamoraBrandLockup` in its default mode (`BrandTint.Theme`) draws the wordmark in the active
`colorScheme.primary` and the tagline in `onSurfaceVariant`. Ratios are WCAG relative-luminance
contrast, computed from the real values in `ui/theme/Color.kt` (`buildColorScheme`), against the
screen **background** and against **surface** (cards, top bar). *Surface mode* lists the four resolved
modes: the SYSTEM setting resolves to Clean Light or Material Dark. Target: the project's internal
**4.5:1** for both lines.

| Palette | Surface mode | Wordmark fg (`primary`) | Background | Wordmark ratio (bg / surface) | Tagline fg (`onSurfaceVariant`) | Tagline ratio (bg / surface) | ≥ 4.5:1 |
|---|---|---|---|---|---|---|---|
| Indigo Slate | Clean Light | `#3B5BDB` | `#F8F9FC` (surface `#FFFFFF`) | 5.38 / 5.67 | `#5A6272` | 5.82 / 6.13 | **Pass** |
| Indigo Slate | Warm Paper | `#3B5BDB` | `#F7F4EC` (surface `#FFFDF8`) | 5.16 / 5.58 | `#5A6272` | 5.58 / 6.03 | **Pass** |
| Indigo Slate | Material Dark | `#748FFC` | `#111318` (surface `#1B1E26`) | 6.26 / 5.62 | `#A9AFBD` | 8.45 / 7.58 | **Pass** |
| Indigo Slate | AMOLED | `#748FFC` | `#000000` (surface `#0E1015`) | 7.08 / 6.41 | `#A9AFBD` | 9.55 / 8.66 | **Pass** |
| Indigo | Clean Light | `#3B5BDB` | `#F8F9FC` (surface `#FFFFFF`) | 5.38 / 5.67 | `#5A6272` | 5.82 / 6.13 | **Pass** |
| Indigo | Warm Paper | `#3B5BDB` | `#F7F4EC` (surface `#FFFDF8`) | 5.16 / 5.58 | `#5A6272` | 5.58 / 6.03 | **Pass** |
| Indigo | Material Dark | `#748FFC` | `#111318` (surface `#1B1E26`) | 6.26 / 5.62 | `#A9AFBD` | 8.45 / 7.58 | **Pass** |
| Indigo | AMOLED | `#748FFC` | `#000000` (surface `#0E1015`) | 7.08 / 6.41 | `#A9AFBD` | 9.55 / 8.66 | **Pass** |
| Teal | Clean Light | `#0F766E` | `#F8F9FC` (surface `#FFFFFF`) | 5.20 / 5.47 | `#5A6272` | 5.82 / 6.13 | **Pass** |
| Teal | Warm Paper | `#0F766E` | `#F7F4EC` (surface `#FFFDF8`) | 4.98 / 5.38 | `#5A6272` | 5.58 / 6.03 | **Pass** |
| Teal | Material Dark | `#2DD4BF` | `#111318` (surface `#1B1E26`) | 9.98 / 8.95 | `#A9AFBD` | 8.45 / 7.58 | **Pass** |
| Teal | AMOLED | `#2DD4BF` | `#000000` (surface `#0E1015`) | 11.28 / 10.22 | `#A9AFBD` | 9.55 / 8.66 | **Pass** |
| Terracotta | Clean Light | `#C2410C` | `#F8F9FC` (surface `#FFFFFF`) | 4.92 / 5.18 | `#5A6272` | 5.82 / 6.13 | **Pass** |
| Terracotta | Warm Paper | `#C2410C` | `#F7F4EC` (surface `#FFFDF8`) | 4.71 / 5.09 | `#5A6272` | 5.58 / 6.03 | **Pass** |
| Terracotta | Material Dark | `#FB923C` | `#111318` (surface `#1B1E26`) | 8.21 / 7.36 | `#A9AFBD` | 8.45 / 7.58 | **Pass** |
| Terracotta | AMOLED | `#FB923C` | `#000000` (surface `#0E1015`) | 9.28 / 8.41 | `#A9AFBD` | 9.55 / 8.66 | **Pass** |
| Indigo Mist | Clean Light | `#3B5BDB` | `#F8F9FC` (surface `#FFFFFF`) | 5.38 / 5.67 | `#475569` | 7.20 / 7.58 | **Pass** |
| Indigo Mist | Warm Paper | `#3B5BDB` | `#F7F4EC` (surface `#FFFDF8`) | 5.16 / 5.58 | `#475569` | 6.89 / 7.45 | **Pass** |
| Indigo Mist | Material Dark | `#748FFC` | `#111318` (surface `#1B1E26`) | 6.26 / 5.62 | `#A8B4CC` | 8.91 / 7.99 | **Pass** |
| Indigo Mist | AMOLED | `#748FFC` | `#000000` (surface `#0E1015`) | 7.08 / 6.41 | `#A8B4CC` | 10.07 / 9.12 | **Pass** |

**Result: all 20 combinations (the original 16 plus the four Indigo Mist rows) pass 4.5:1 for both the wordmark and the tagline**, on background and on
surface. The thinnest margins are Terracotta on Warm Paper (wordmark 4.71 on the background), Teal on
Warm Paper (4.98) and Terracotta on Clean Light (4.92), so a slightly lighter surface or a tweaked
palette could push them under. For reference, the fixed brand colours give 5.16–7.08 (wordmark) and
6.89–9.55 (tagline) on the four surfaces. The same check runs as a unit test
(`app/src/test/.../ui/theme/BrandContrastTest.kt`, not yet run in this environment) so future palette
changes cannot silently break it.

**Proposed localized adjustments (not needed today, not implemented).** Palettes and surface modes are
not changed for brand reasons. If a future palette/surface pair drops below 4.5:1, adjust only inside
the brand component: (1) blend the wordmark toward `onSurface` in small steps until it reaches 4.5:1,
or (2) fall back to `BrandTint.Fixed` for that combination. Large display use (≥ 24 sp equivalent)
could be allowed the 3:1 large-text threshold, but the 4.5:1 target is kept for the tagline's small
text.

## 7. Brand Symbol — Concept A (Baseline)

The symbol is the wordmark's own `y` and period (outlined Inter Display Bold) set together on the
baseline with an 8-unit gap, in one colour. It is minimal, legible at small sizes, works unchanged on
Android and iOS, and refers to no learning subject.

| Property | Value |
|---|---|
| Construction | The wordmark's `y` and `.` `<path>`s, translated only (scale 1:1 in wordmark units); no text, no font |
| Ink box | 71.7 × 65.1 wordmark units; the `y` keeps its descender |
| Optical centring | Centred halfway between the bounding-box centre and the ink centroid (the `y`'s mass sits high-left, the period low-right, so pure box-centring looks low-left) |
| Launcher scale | Scaled so every ink point is within **31.5 dp** of the centre of the 108 dp canvas: inside the 66 dp safe zone (33 dp radius) with 1.5 dp to spare. Ink box ≈ 50.7 × 45.8 dp |
| Splash scale | Disc 152 dp on a 288 dp canvas (inside the 160 dp safe circle); symbol ink within 47 dp of centre |
| Notification | 24 dp canvas, 20 dp ink width, 2 dp padding, alpha-only |
| Colours | Launcher/store tile: white symbol on the existing launcher gradient (`#3B5BDB` → `#5C7CFA`). Light UI: `#3B5BDB`. Dark UI: `#748FFC`. One-colour: any single colour |
| Smallest sizes | 16 px absolute minimum (favicon); 24 px preferred |

Historical alternatives (not selected): **B — Spark** (larger accent-coloured period) and **C —
Tucked** (period under the `y`'s arm). They remain in `assets/historical/` and in the review sheet for
the design record only.

## 8. Clear space and minimum sizes

- **Clear space:** keep an empty margin equal to the wordmark's x-height (the height of the `a`, ≈ 48
  units of the 440-unit artwork, ≈ 15 % of the wordmark width) on all sides, measured from the ink.
  The SVG canvases include about 64 units of side padding but only about 15 above and 31 below the
  wordmark, so do not treat the canvas edge as the clear space. The *cropped* wordmark has no
  padding: its clear space comes from its slot (for example the top bar's start inset).
- **Minimum size (digital):** wordmark artwork width **72 dp/px**; cropped wordmark **64 dp/px**;
  lockup **192 dp/px** (below that the tagline's capital height drops under ≈ 7 dp, so use the
  wordmark alone); Brand Symbol **16 px** absolute minimum, **24 px** preferred.
- Symbol clear space: half the width of the period (≈ 7.5 wordmark units) is the minimum; app icons
  rely on the launcher's safe zone instead.
- Print minimums are not defined yet.
- **Do not:** stretch or skew, recolour outside the palette above, add effects or outlines, mirror or
  reposition the dot, set the wordmark in another font, put it on low-contrast or busy images, or
  translate the tagline.

## 9. Visual review package

`previews/` holds a consolidated, labelled review sheet — `previews/yamora-brand-review-sheet.png`
(open `previews/review-sheet.html` for the live version) — plus one PNG per topic: wordmarks, lockups and
cropped wordmark; the approved symbol; the historical alternatives; Android launcher masks and themed
icon; notification icon; splash; store icons and favicon; clear space and minimum sizes; the social
preview; and the Home header, Welcome and About usage. Each image carries a banner: **approved
artwork**, **conceptual mockup — not an app screenshot**, or **historical alternative — not
selected**. No real application screenshots are included: no emulator or device was available. See
[`previews/README.md`](previews/README.md).

## 10. Accessibility and localisation

- Provide a text alternative wherever the mark carries meaning: `Yamora` for the wordmark and
  `Yamora — Languages and beyond.` for the lockup. Mark the art decorative when a visible text label
  already says "Yamora".
- Never rely on colour alone, and keep the 4.5:1 contrast target for the mark against its background.
- The artwork is left-to-right in **every** layout direction: in right-to-left locales the trailing
  dot stays on the right. Surrounding layout (padding, the slot the mark sits in) still follows the
  locale, so the Home top bar mirrors while the wordmark itself does not.
- The tagline is English everywhere; the product name stays "Yamora" in all 10 locales.
- No personal-brand or founder-oriented messaging is used in brand material.

## 11. Verification status and remaining items

**Approved and verified statically**
- Vector artwork: all SVGs parse, no `<text>` elements, glyph outlines identical to Inter 4.0 (§5),
  trailing dot on the right.
- Android drawables: generated from the same geometry as the SVG masters; the XML was re-measured and
  every launcher ink point is within 31.5 dp (≤ 33 dp safe-zone radius), the splash ink within 47 dp
  of centre on a 152 dp disc (≤ 160 dp safe circle), and the notification glyph keeps ≥ 2 dp padding.
- Store masters are RGB PNGs without an alpha channel, with full-bleed corners.
- Contrast: all 20 palette × surface combinations pass 4.5:1 (§6; Indigo Mist added in the design-foundations phase). `BrandContrastTest` was **executed**
  (2 tests, passing) against the project's real `buildColorScheme` code, but in a standalone JVM
  harness — Compose Multiplatform 1.7.0 desktop jars plus a tiny local stand-in for one internal
  `androidx.collection` cache class, because Google's Maven repository is unreachable here — not via
  Gradle. It is a genuine run of the test logic, not a substitute for the Gradle run.

**Not verified (to be run on a machine with the Android SDK)**
- `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. The Android SDK and Google's
  Maven/SDK hosts (`dl.google.com`) are not reachable in the authoring environment, so the Gradle build,
  lint and the full unit-test suite have **not** been run.
- On an emulator/device: launcher masks and themed (monochrome) icon, system splash on Android 12+ and
  older, notification legibility (light/dark shade), Home / Welcome / About rendering in light, dark
  and RTL (Persian/Arabic), 130–200 % font scale, TalkBack announcements.
- Applying the GitHub social preview in the repository settings (intentionally not done).
- Which Inter 4.0 release the maintainers obtained the font from should be recorded (§5).

## 12. README header

The repository `README.md` uses a `<picture>` element with the light and dark lockups (paths are
relative to the repository root):

```html
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/assets/yamora-lockup-dark.svg">
  <img alt="Yamora — Languages and beyond." src="docs/brand/assets/yamora-lockup-light.svg" width="320">
</picture>
```
