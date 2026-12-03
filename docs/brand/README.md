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
| 3 | **Brand Symbol** | Compact mark for the app icon, splash and favicon. Preliminary concept: `y.` | **Concept only — no artwork yet; pending final approval** |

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

## 5. Typography notes

- The wordmark is lowercase Latin, outlined from **Inter Display Bold**; the tagline from **Inter
  Display Medium**. Because the glyphs are outlines, Inter does not need to be installed or shipped.
  *Open item:* confirm Inter's licence obligations (it is published under the SIL Open Font
  License) before final approval.
- The wordmark and tagline are **Latin-only art used unchanged in every locale**. In Persian and
  Arabic UIs the product name is still the Latin "Yamora". No Arabic-script variant is defined.
- Do not retype the wordmark in a UI font; use the supplied art. Running text always spells the name
  **Yamora** (capital Y, no dot).
- The app's own type scale (system font, see the Design System) is separate and unchanged.

## 6. Colour

Drawn from the existing *Indigo Slate* theme.

| Element | Light background | Dark background |
|---|---|---|
| Wordmark | `#3B5BDB` | `#748FFC` |
| Tagline | `#475569` | `#A9AFBD` |

Contrast ratios (WCAG relative luminance, computed for this document):

| Pair | Ratio |
|---|---|
| `#3B5BDB` on `#FFFFFF` / `#F8F9FC` (Clean Light) / `#F7F4EC` (Warm Paper) | 5.67 / 5.38 / 5.16 |
| `#475569` on `#FFFFFF` / `#F8F9FC` / `#F7F4EC` | 7.58 / 7.20 / 6.89 |
| `#748FFC` on `#111318` (Material Dark) / `#1B1E26` / `#000000` (AMOLED) | 6.26 / 5.62 / 7.08 |
| `#A9AFBD` on `#111318` / `#1B1E26` / `#000000` | 8.45 / 7.58 / 9.55 |

All exceed 4.5:1 on the app's four surface modes. The in-app component can also follow the user's
chosen palette (Indigo Slate, Indigo, Teal, Terracotta); those combinations still need to be
checked against the 4.5:1 target before approval (see §9).

## 7. Clear space and minimum sizes (proposed)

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

## 8. Accessibility and localisation

- Provide a text alternative wherever the mark carries meaning: `Yamora` for the wordmark and
  `Yamora — Languages and beyond.` for the lockup. Mark the art decorative when a visible text label
  already says "Yamora".
- Never rely on colour alone, and keep the 4.5:1 contrast target for the mark against its background.
- The artwork is left-to-right in **every** layout direction: in right-to-left locales the trailing
  dot stays on the right. Surrounding layout (padding, alignment of the mark within a screen) still
  follows the locale.
- The tagline is English everywhere; the product name stays "Yamora" in all 10 locales.
- No personal-brand or founder-oriented messaging is used in brand material.

## 9. Open items awaiting approval

- Final wordmark letterforms, weight and the Inter licence check.
- The Brand Symbol (`y.` concept): artwork, adaptive-icon safe-zone fit, monochrome and notification
  glyphs, splash mark, favicon, store icons.
- Final colours (including whether the brand stays tied to Indigo Slate) and contrast checks for the
  other palettes.
- Clear-space and minimum-size values above, and print/website rules.
- Whether the social preview uses the light or dark lockup, and applying it in the GitHub settings.
- An Arabic-script treatment, if one is ever wanted (none is planned).

## 10. README header

The repository `README.md` uses a `<picture>` element with the light and dark lockups (paths are
relative to the repository root):

```html
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/assets/yamora-lockup-dark.svg">
  <img alt="Yamora — Languages and beyond." src="docs/brand/assets/yamora-lockup-light.svg" width="320">
</picture>
```
