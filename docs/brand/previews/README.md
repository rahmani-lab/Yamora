# Yamora brand — visual review package (preliminary)

**Preliminary — pending final approval.** These images exist to review the brand direction. None of
them replaces a live asset, and **none is a screenshot of the application**: the app could not be run
while preparing them. The screen images are conceptual mockups drawn from the app's design tokens
(colours, shapes, real English/Persian strings), and the launcher masks, themed-icon tones, store
corner radii and browser tab are approximations.

Every image is labelled with one of three banners:

| Banner | Meaning |
|---|---|
| **Supplied draft artwork** | The wordmark / lockup SVGs exactly as supplied |
| **Preliminary concept** | New proposals: brand symbol concepts, clear-space and minimum-size rules, social preview |
| **Conceptual mockup — not an app screenshot** | Illustrations of how artwork could appear (icons under masks, splash, store icons, Home / Welcome / About) |

## Files

| File | Contents |
|---|---|
| `yamora-brand-review-sheet.png` | The whole sheet in one image |
| `review-sheet.html` | The same sheet as a web page (open in a browser) |
| `01-wordmark-and-lockup.png` | Light and dark wordmarks and lockups |
| `02-symbol-concepts.png` | Symbol concepts A / B / C on light, dark and monochrome backgrounds, the app-icon tile, and small sizes |
| `03-adaptive-icon-masks-and-themed.png` | Adaptive icon under four launcher masks, safe-zone guides, monochrome themed icon |
| `04-notification-icon.png` | Notification small icon at 16–72 px on dark and light bars, and a notification-shade mock |
| `05-system-splash.png` | System splash (light and dark) |
| `06-store-icons-and-favicon.png` | Google Play, App Store and favicon renderings |
| `07-clear-space-and-minimum-size.png` | Proposed clear space and minimum sizes |
| `08-github-social-preview.png` | The proposed 1280×640 social preview |
| `09-home-header-mockup.png` | Proposed Home header: light, dark and right-to-left (Persian) |
| `10-welcome-and-about-mockup.png` | Proposed Welcome and About usage of the brand lockup |

## Regenerating

Everything is generated from the supplied wordmark outlines; no font is needed.

```bash
python3 docs/brand/previews/tools/build_previews.py   # writes assets/symbol/*.svg and review-sheet.html
node    docs/brand/previews/tools/render.js           # renders the PNGs (Playwright + Chromium)
```

See [`../README.md`](../README.md) for the identity, contrast table, symbol concepts and open items.
