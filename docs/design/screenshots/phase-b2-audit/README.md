# Phase B2 Decks audit: actual screenshots of the current app

**Actual screenshots of the current application (main at `0df6d91`)**: real Compose UI, real navigation shell and bottom bar, real database holding realistic sample decks (simple decks, books with 4 and 12 lessons, a 100-character deck name with a long description, an empty deck, and a deck with a third nesting level, which the screen does not show). API 36 x86_64 emulator, sizes emulated with `wm size` / `wm density`. They were captured by a throwaway instrumented test on experiment branches that are not part of the app or this PR. Not mockups.

| File | Content |
|---|---|
| `01-actual-411x914-states.png` | 411 × 914 dp, 3-button, default font: empty, populated (top and scrolled), book expanded (and scrolled), overflow menu |
| `02-actual-411x914-variants.png` | the same screen in dark, Persian RTL, font 130 % and 200 % |
| `03-actual-360x640-states.png`, `04-actual-360x640-variants.png` | the same on a 360 × 640 dp small phone |
| `05-actual-411x914-gesture-populated.png` | gesture navigation |
| `measured/` | measured bounds and window insets of every screenshot (accessibility tree, dp) |

The conceptual redesign and the before and after comparison sheets are in `../../previews/decks/`.
