# Phase A design review package

**Conceptual mockups, not app screenshots.** The images are drawn in HTML/CSS from
[`../tokens/tokens.json`](../tokens/tokens.json); they are neither Compose renders nor screenshots of the
running app. The Home and About mockups are **proposals pending approval** for Phase B; the live screens
are unchanged.

| File | Contents |
|---|---|
| `yamora-phase-a-review-sheet.png` | The whole sheet |
| `review-sheet.html` | The same sheet as a web page |
| `01-five-palettes.png` | All five palettes side by side (Clean Light) |
| `02-indigo-mist-four-surfaces.png` | Indigo Mist on Clean Light, Warm Paper, Material Dark and AMOLED |
| `03-typography-and-spacing.png` | Type hierarchy (incl. Persian and CJK samples) and the spacing scale |
| `04-foundation-components.png` | Cards, buttons, chips, progress and banners in their states |
| `05-conceptual-home.png` | Proposed Home screen (light, dark, warm paper) |
| `06-conceptual-about.png` | Proposed About screen (light, AMOLED) |

Compose `@Preview`s of the real components are in `app/src/main/java/.../ui/components/YamoraFoundationPreviews.kt`
(open in Android Studio).

Regenerate:

```bash
python3 docs/design/previews/tools/build_previews.py
node    docs/design/previews/tools/render.js     # Playwright + Chromium
```
