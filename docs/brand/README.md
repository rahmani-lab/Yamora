# Yamora — brand identity (preliminary)

> **Status: Preliminary — Pending Final Approval.** Everything in this folder is a concept for
> review, not a final brand specification. The wordmark art, the lockup, the symbol concept, colours,
> clear-space and size rules below are proposals. Nothing here changes the live app: the launcher,
> notification and splash icons and all screens are untouched until the identity is approved.

Yamora is an independent, free and open-source learning project, maintained by Rahmani Lab. See the
[Design Vision](../design/DESIGN_VISION.md) for the approved *Modern Premium* direction and the
[Design System](../design/DESIGN_SYSTEM.md) for the wider token and component rules.

## 1. Identity

| | |
|---|---|
| Official product name | **Yamora** — written "Yamora" in Latin script in all 10 locales |
| Visual wordmark | `yamora.` — the lowercase letters and the trailing dot are visual styling only, never part of the name |
| Tagline | `Languages and beyond.` (English in every locale; a brand asset, not translated) |
| Maintainer | Rahmani Lab |
| Identity | Independent, free and open-source learning project |
| Visual direction | Modern Premium |

The original draft notes from the asset package still apply: the draft uses outlined Inter Display
Bold and Medium lettering with transparent backgrounds, so no font installation is required. Use
the SVG originals for documentation and vector conversion, and PNG previews when raster assets are
needed. Do not treat the wordmark as an adaptive launcher icon. A separate brand symbol,
notification glyph and store assets require design approval. Keep the existing UI palettes, data
contracts and functionality intact.

## 2. Brand architecture

| # | Part | What it is | Status |
|---|---|---|---|
| 1 | **Wordmark** | `yamora.` — the primary typographic mark | Draft artwork supplied (`yamora-wordmark-*.svg/png`) |
| 2 | **Brand Lockup** | The wordmark stacked over the tagline `Languages and beyond.` | Draft artwork supplied (`yamora-lockup-*.svg/png`) |
| 3 | **Brand Symbol** | Compact mark for the app icon, splash and favicon. Preliminary concept: `y.` | **Three preliminary concept variations (§7); pending final approval** |

The current launcher/splash artwork (a flashcard stack) predates this identity and stays in place
until the symbol is approved.

## 3. Approved usage matrix

| Surface | Mark to use |
|---|---|
| GitHub README | Wordmark + tagline (or the Brand Lockup) |
| GitHub social preview | Brand Lockup, 1280×640 PNG (proposal: `assets/yamora-social-preview-draft.png`) |
| Android launcher & splash screen | Brand Symbol (adaptive icon + monochrome layer, inside the safe zone) |
| Home screen | Wordmark |
| Welcome screen & About screen | Brand Lockup |
| Notifications | Monochrome symbol |
| Google Play / App Store | App icon |
| Website | Wordmark + Brand Symbol |

The Android plan for each row is in [ANDROID_INTEGRATION.md](ANDROID_INTEGRATION.md).

## 4. Files

| File | Use |
|---|---|
| `assets/yamora-wordmark-light.svg` / `-dark.svg` (+ `.png`, 880×224) | Wordmark on light / dark backgrounds |
| `assets/yamora-lockup-light.svg` / `-dark.svg` (+ `.png`, 880×310) | Wordmark + tagline on light / dark backgrounds |
| `assets/symbol/yamora-symbol-{a-baseline,b-spark,c-tucked}-{tile,glyph-light,glyph-dark,mono}.svg` | **Preliminary** brand-symbol concepts (§7): app-icon tile, transparent glyph for light / dark, and a one-colour version |
| `previews/` | Visual review package (§9): the consolidated sheet and one PNG per topic |
| `assets/yamora-social-preview-draft.png` | **Proposed** 1280×640 GitHub social preview (light, lockup). Not applied — repository settings are unchanged |

Android conversions live in the app, not here: `app/src/main/res/drawable/yamora_wordmark.xml` and
`yamora_tagline.xml` (VectorDrawables with identical path data) and the Compose component
`ui/components/YamoraBrand.kt`.

### SVG inspection (performed on the supplied files)

| Check | Result |
|---|---|
| Valid XML | Yes, all four SVGs parse |
| `viewBox` | Wordmark `0 0 440 112`; lockup `0 0 440 155`; no fixed `width`/`height` (scales cleanly) |
| `<text>` elements | **None.** All glyphs are outlined `<path>`s, so there is no font dependency on GitHub or in an `<img>` |
| Glyph count | Wordmark 7 paths (`y a m o r a .`); lockup 26 paths (those 7 + 19 for `Languages and beyond.`) |
| Fills | One fill per group: wordmark `#3B5BDB` / `#748FFC`, tagline `#475569` / `#A9AFBD` (light / dark). No gradients, filters, scripts or external references |
| Accessible name | Each SVG has a `<title>` and `role="img"` (`Yamora`; `Yamora — Languages and beyond.`) |
| Left-to-right punctuation | **Verified.** Glyph x-extents increase strictly in reading order and the trailing dot is the right-most element of both lines (wordmark dot at x 360.9–375.8, tagline dot at x 331.6–334.6). The files contain no `direction`, `unicode-bidi` or mirroring transform, and rendering a page in `dir="rtl"` produced the same ink extents as `dir="ltr"` |
| Centring | Wordmark ink spans x 64.2–375.8 and the tagline x 105.4–334.6, both centred on 220 in a 440-wide canvas |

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
| Wordmark (draft, fixed colours) | `#3B5BDB` | `#748FFC` |
| Tagline (draft, fixed colours) | `#475569` | `#A9AFBD` |

### Contrast across all 16 palette × surface combinations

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

**Result: all 16 combinations pass 4.5:1 for both the wordmark and the tagline**, on background and on
surface. The thinnest margins are Terracotta on Warm Paper (wordmark 4.71 on the background), Teal on
Warm Paper (4.98) and Terracotta on Clean Light (4.92), so a slightly lighter surface or a tweaked
palette could push them under. For reference, the fixed draft colours give 5.16–7.08 (wordmark) and
6.89–9.55 (tagline) on the four surfaces. The same check runs as a unit test
(`app/src/test/.../ui/theme/BrandContrastTest.kt`, not yet run in this environment) so future palette
changes cannot silently break it.

**Proposed localized adjustments (not needed today, not implemented).** Palettes and surface modes are
not changed for brand reasons. If a future palette/surface pair drops below 4.5:1, adjust only inside
the brand component: (1) blend the wordmark toward `onSurface` in small steps until it reaches 4.5:1,
or (2) fall back to `BrandTint.Fixed` for that combination. Large display use (≥ 24 sp equivalent)
could be allowed the 3:1 large-text threshold, but the 4.5:1 target is kept for the tagline's small
text.

## 7. Brand symbol concepts (preliminary)

Three refinements of the lowercase `y.` lettermark, all built from the wordmark's own Inter Display
Bold `y` and period outlines (no new letterforms, no font needed), minimal, and independent of any
learning subject. They exist as concepts only: **the live launcher, notification and splash icons are
unchanged.**

| | A — Baseline | B — Spark | C — Tucked |
|---|---|---|---|
| Idea | The wordmark's `y` and period, unchanged, set together on the baseline | Same `y`, larger period (×1.45) in the accent colour | Period (×1.15) tucked under the `y`'s right arm: compact, near-square |
| Colours | One colour (white on the indigo tile) | Two-tone: accent period `#0CA678` light / `#38D9A9` dark (Indigo-palette secondary) | One colour |
| Strengths | Most faithful to the wordmark; works in one colour everywhere; period reads as the brand's "full stop" | Most recognisable and the dot survives at small sizes | Fills the icon square best; distinctive silhouette |
| Risks | Wide, so slightly smaller inside a square mask | The accent disappears in monochrome/notification use (falls back to a one-colour dot); adds a second colour to maintain | The period nearly touches the `y` and merges with it at ≤ 16 px; departs from the wordmark's spacing |

Previews (all in the [review sheet](previews/yamora-brand-review-sheet.png), sections 2–6): light, dark
and monochrome backgrounds; Android adaptive icon under circle, squircle, rounded-square and
teardrop masks with the 66 dp safe zone drawn; the monochrome themed icon; the notification icon at
16–72 px on dark and light bars; the system splash; Google Play (512 px) and App Store (1024 px)
icons; and favicons at 16–180 px.

Construction notes: on the 108 dp adaptive canvas the glyph group is scaled so its diagonal is
58 dp, inside the 66 dp safe zone; the tile uses the existing launcher gradient (`#3B5BDB` → `#5C7CFA`).
Launcher masks, themed tones, Play/App Store corner radii and the browser tab are *approximations for
review*; final exports (adaptive-icon layers, 512×512 Play PNG, opaque 1024×1024 App Store PNG, ICO/PNG
favicons, a 24 dp notification glyph) are produced after a concept is approved.

**Recommendation (for review, not a decision):** A as the base — it is the most faithful, works in
one colour on every surface and is the safest at notification sizes — with B as the alternative if a
two-tone accent is wanted. C is the compact option but needs more work at small sizes.


## 8. Clear space and minimum sizes (proposed)

- **Clear space:** keep an empty margin equal to the wordmark's x-height (the height of the `a`, ≈ 48
  units of the 440-unit artwork, ≈ 15 % of the wordmark width) on all sides, measured from the ink.
  The SVG canvases already include about 64 units of side padding but only about 15 units above and
  31 below the wordmark, so do not treat the canvas edge as the clear space.
- **Minimum size (digital):** wordmark artwork width **72 dp/px** (x-height ≈ 8 dp); lockup artwork
  width **192 dp/px**, below which the tagline's capital height drops under ≈ 7 dp. Use the
  wordmark alone below that.
- Print and favicon minimums are to be set with the Brand Symbol.
- **Do not:** stretch or skew, recolour outside the palette above, add effects or outlines, mirror or
  reposition the dot, set the wordmark in another font, put it on low-contrast or busy images, or
  translate the tagline.

## 9. Visual review package

`previews/` holds a consolidated, labelled review sheet — `previews/yamora-brand-review-sheet.png`
(open `previews/review-sheet.html` for the live version) — plus one PNG per topic. It shows the light
and dark wordmarks and lockups, the symbol alternatives, clear-space and minimum-size demonstrations,
the GitHub social preview, and the proposed Home header, Welcome and About usage. Each image carries a
banner: **supplied draft artwork**, **preliminary concept**, or **conceptual mockup — not an app
screenshot**. No real application screenshots are included (the app could not be run in the
authoring environment); the screen mockups are drawn from the app's design tokens and real
strings. See [`previews/README.md`](previews/README.md) for the file list and how to regenerate.

## 10. Accessibility and localisation

- Provide a text alternative wherever the mark carries meaning: `Yamora` for the wordmark and
  `Yamora — Languages and beyond.` for the lockup. Mark the art decorative when a visible text label
  already says "Yamora".
- Never rely on colour alone, and keep the 4.5:1 contrast target for the mark against its background.
- The artwork is left-to-right in **every** layout direction: in right-to-left locales the trailing
  dot stays on the right. Surrounding layout (padding, alignment of the mark within a screen) still
  follows the locale.
- The tagline is English everywhere; the product name stays "Yamora" in all 10 locales.
- No personal-brand or founder-oriented messaging is used in brand material.

## 11. Open items awaiting approval

- Final wordmark letterforms and weight. (The Inter version and licence are verified in §5; the
  maintainers should still record which Inter 4.0 release they obtained the font from.)
- Choice among symbol concepts A / B / C (or a revision) and then the real assets: adaptive-icon
  layers, monochrome and notification glyphs, splash mark, favicon, Play and App Store icons.
- Final colours. Contrast is verified for all 16 palette × surface combinations (§6); the wordmark
  artwork also carries about 15 % side padding, so Home header placement needs a cropped or offset
  variant (see ANDROID_INTEGRATION.md).
- Clear-space and minimum-size values, and print/website rules.
- Whether the social preview uses the light or dark lockup, and applying it in the GitHub settings.
- An Arabic-script treatment, if one is ever wanted (none is planned).
- Not yet run: Gradle build, lint, unit tests (including `BrandContrastTest`), and on-device rendering.

## 12. README header

The repository `README.md` uses a `<picture>` element with the light and dark lockups (paths are
relative to the repository root):

```html
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/assets/yamora-lockup-dark.svg">
  <img alt="Yamora — Languages and beyond." src="docs/brand/assets/yamora-lockup-light.svg" width="320">
</picture>
```
