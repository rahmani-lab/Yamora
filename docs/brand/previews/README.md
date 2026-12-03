# Yamora brand — visual review package

The identity is approved (wordmark, lockup, Brand Symbol **Concept A — Baseline**). These images show
it in context for review. **None of them is a screenshot of the application**: no emulator or device was
available. Screens and icon-under-mask images are conceptual mockups drawn from the same geometry as
the shipped drawables and from the app's design tokens (colours, shapes, real strings); launcher masks,
themed-icon tones, store corner radii and browser tabs are approximations.

Every image is labelled with one of three banners:

| Banner | Meaning |
|---|---|
| **Approved artwork** | Final artwork: wordmark, lockup, cropped wordmark, Brand Symbol, clear space / minimum sizes, social preview |
| **Conceptual mockup — not an app screenshot** | Illustrations of how the artwork appears (icons under masks, notification, splash, store icons, Home / Welcome / About) |
| **Historical alternative — not selected** | Concepts B and C, kept only for the design record |

## Files

| File | Contents |
|---|---|
| `yamora-brand-review-sheet.png` | The whole sheet in one image |
| `review-sheet.html` | The same sheet as a web page (open in a browser) |
| `01-wordmark-lockup-cropped.png` | Light and dark wordmarks, lockups and the cropped wordmark |
| `02-brand-symbol-concept-a.png` | Approved symbol on light, dark and monochrome backgrounds, tile and small sizes |
| `03-historical-alternatives.png` | Concepts B and C (not selected) |
| `04-android-launcher-and-themed.png` | Adaptive icon under four launcher masks, 66 dp safe-zone guide, themed icon |
| `05-notification-icon.png` | Notification icon at 16–72 px and in a shade mock |
| `06-system-splash.png` | System splash (light and dark) and its safe-circle guides |
| `07-store-icons-and-favicon.png` | Google Play, App Store and favicon renderings |
| `08-clear-space-and-minimum-size.png` | Clear space and minimum sizes |
| `09-github-social-preview.png` | The 1280×640 social preview (prepared, not applied) |
| `10-home-header-mockup.png` | Home header with the cropped wordmark: light, dark and right-to-left (Persian) |
| `11-welcome-and-about-mockup.png` | Welcome and About usage of the brand lockup |

## Regenerating

Everything is generated from the wordmark outlines; no font or text is used.

```bash
python3 docs/brand/previews/tools/build_previews.py   # SVG masters, Android drawables, export manifest, review-sheet.html
node    docs/brand/previews/tools/render.js           # PNG exports + review PNGs (Playwright + Chromium)
python3 docs/brand/previews/tools/finalize_pngs.py    # opaque store masters (no alpha), favicon.ico
```

`build_previews.py` also rewrites the Android drawables in `app/src/main/res/drawable/`. See
[`../README.md`](../README.md) for the identity, contrast table and open items.
