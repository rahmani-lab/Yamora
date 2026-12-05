# Phase A design review package

**Conceptual mockups, not app screenshots.** The images are drawn in HTML/CSS from
[`../tokens/tokens.json`](../tokens/tokens.json); they are neither Compose renders nor screenshots of the
running app.

> **Superseded:** the Phase A review approved the foundations (images 01–04) but **not** the conceptual Home
> and About screens. `05-conceptual-home-superseded.png` and `06-conceptual-about-superseded.png` are kept only
> for the record and are **not implementation references**. The direction for those screens in Phase B is
> recorded in [`../UI_UX_ROADMAP.md`](../UI_UX_ROADMAP.md) §5.1. The live screens are unchanged.

| File | Contents |
|---|---|
| `yamora-phase-a-review-sheet.png` | The whole sheet |
| `review-sheet.html` | The same sheet as a web page |
| `01-five-palettes.png` | All five palettes side by side (Clean Light) |
| `02-indigo-mist-four-surfaces.png` | Indigo Mist on Clean Light, Warm Paper, Material Dark and AMOLED |
| `03-typography-and-spacing.png` | Type hierarchy (incl. Persian and CJK samples) and the spacing scale |
| `04-foundation-components.png` | Cards, buttons, chips, progress and banners in their states |
| `05-conceptual-home-superseded.png` | **Superseded** conceptual Home (light, dark, warm paper) |
| `06-conceptual-about-superseded.png` | **Superseded** conceptual About (light, AMOLED) |

Compose `@Preview`s of the real components are in `app/src/main/java/.../ui/components/YamoraFoundationPreviews.kt`
(open in Android Studio).

Regenerate:

```bash
python3 docs/design/previews/tools/build_previews.py
node    docs/design/previews/tools/render.js     # Playwright + Chromium
```

## Phase B1: Home screen concept sheet

[`home/`](home/) holds the conceptual mockups for the Home screen proposal ([`../HOME_SCREEN_PROPOSAL.md`](../HOME_SCREEN_PROPOSAL.md)).
They are drawn from `tokens.json` (not Compose renders, not app screenshots); the Due and New counts are **illustrative**. Home has no progress section (revised proposal).

| File | Contents |
|---|---|
| `home/home-01-surfaces.png` | Indigo Mist on Clean Light, Warm Paper, Material Dark and AMOLED |
| `home/home-02-states.png` | Due and new, only new, caught up, new workspace, general-study workspace, loading |
| `home/home-03-rtl-persian.png` | Persian (RTL) on three surfaces |
| `home/home-04-font-scale.png` | Font scale 100, 150 and 200 % |
| `home/home-05-other-palettes.png` | Indigo Slate (default), Teal and Terracotta |
| `home/home-b1-concept.html` | The whole sheet as a web page |

```bash
python3 docs/design/previews/tools/build_home_previews.py
node    docs/design/previews/tools/render_home.js
```

