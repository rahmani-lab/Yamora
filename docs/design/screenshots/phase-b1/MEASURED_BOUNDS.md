# Phase B1 Home (layout B): measured element bounds

Measured on the real app (real `MainActivity`, navigation shell, `HomeViewModel` and database) on an API 36 x86_64 emulator, by an instrumented test that reads the real `WindowInsets` and the accessibility bounds of every labelled or clickable node. Dimensions in dp. Screen sizes are emulated with `wm size` / `wm density`, which keeps the display cutout in pixels, so the status bars of the narrower sizes are taller than on most real phones (conservative for fitting). Raw dumps: `measured/after/<size>/` (layout B) and `measured/before/<size>/` (the previous refined layout of this PR). The loading state is a real Home composable inside a replica of the app shell, because the real loading state lasts milliseconds.

## 1. Add a card against the bottom navigation, default font, light, due and new (18 / 6)

"Headroom" = top of the bottom navigation minus the bottom edge of Add a card. Before = the refined layout the maintainer rejected (system-bar insets applied twice, contextual heading, nested tiles).

| Screen (dp) | Navigation | Status bar | System nav inset | Before: wordmark top | Before: Add a card bottom / headroom | **After: wordmark top (gap to status bar)** | After: switcher top–bottom | **After: Add a card top–bottom** | After: bottom nav top | **After: headroom** |
|---|---|---|---|---|---|---|---|---|---|---|
| 411 × 914 | gesture | 48.8 | 24 | 115.0 | 611.8 / +198 dp | **57.9** (9.1) | 93.0–141.0 | **453.7–501.7** | 810.3 | **✔ +308.6 dp** |
| 411 × 914 | 3-button | 48.8 | 48 | 115.0 | 611.8 / +174 dp | **57.9** (9.1) | 93.0–141.0 | **453.7–501.7** | 786.3 | **✔ +284.6 dp** |
| 393 × 851 | gesture | 45.5 | 24 | 108.0 | 602.5 / +144 dp | **54.5** (9.0) | 89.5–137.5 | **449.5–497.5** | 746.9 | **✔ +249.4 dp** |
| 393 × 851 | 3-button | 45.5 | 48 | 108.0 | 602.5 / +120 dp | **54.5** (9.0) | 89.5–137.5 | **449.5–497.5** | 722.9 | **✔ +225.4 dp** |
| 360 × 800 | gesture | 42.7 | 24 | 102.3 | 595.3 / +101 dp | **51.7** (9.0) | 86.7–134.7 | **445.7–493.7** | 696.0 | **✔ +202.3 dp** |
| 360 × 800 | 3-button | 42.7 | 48 | 102.3 | 595.3 / +77 dp | **51.7** (9.0) | 86.7–134.7 | **445.7–493.7** | 672.0 | **✔ +178.3 dp** |
| 360 × 640 | gesture | 34.0 | 24 | 85.0 | below the fold (scrolls) | **43.0** (9.0) | 78.0–126.0 | **437.0–485.0** | 536.0 | **✔ +51.0 dp** |
| 360 × 640 | 3-button | 34.0 | 48 | 85.0 | below the fold (scrolls) | **43.0** (9.0) | 78.0–126.0 | **437.0–485.0** | 512.0 | **✔ +27.0 dp** |

Add a card is visible without scrolling on every measured size, in both navigation modes, including **360 × 640 dp (27 dp to spare with 3-button navigation, 51 dp with gesture)**. Before: it was below the fold on 360 × 640.

## 2. Element sizes on 360 × 640 dp, 3-button (due and new)

| Element | Measured |
|---|---|
| Wordmark art | 22.3 dp tall inside a 40 dp row, starts 9 dp below the status bar |
| Workspace switcher | 328 × 48 dp (full width) |
| Due and New columns | 66 dp tall each (44 dp numeral line + 22 dp label line), side by side with a divider |
| Start review | 328 × 48 dp |
| Reading row | 64 dp |
| Smart Practice row | 64 dp (1 dp divider between) |
| Add a card | 328 × 48 dp |
| Bottom navigation items | 80 dp (unchanged) |

Every interactive element is at least 48 dp tall. Font sizes were not reduced (the type tokens are unchanged).

## 3. Every captured state: Add a card vs the bottom navigation (3-button navigation)

Headroom in dp; "scroll" = the screen is scrollable in that state (large fonts); a negative or missing value means Add a card is below the fold.

| State | 411 × 914 | 393 × 851 | 360 × 800 | 360 × 640 |
|---|---|---|---|---|
| due and new | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| due only | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| new only | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| caught up | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| empty workspace (Add a card is in the welcome card) | ✔ in welcome card | ✔ in welcome card | ✔ in welcome card | ✔ in welcome card |
| general study | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| long workspace name | ✔ +350 | ✔ +291 | ✔ +243 | ✔ +92 |
| loading (no Add a card) | placeholders | placeholders | placeholders | placeholders |
| dark, due and new | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| dark, caught up | ✔ +285 | ✔ +225 | ✔ +178 | ✔ +27 |
| Persian RTL, due and new | ✔ +277 | ✔ +218 | ✔ +170 | ✔ +18 |
| Persian RTL, caught up | ✔ +277 | ✔ +218 | ✔ +170 | ✔ +18 |
| Arabic RTL, due and new | ✔ +277 | ✔ +218 | ✔ +170 | ✔ +18 |
| font 130 %, due and new | ✔ +236 | ✔ +177 | ✔ +71 | ✘ scroll |
| font 130 %, caught up | ✔ +236 | ✔ +177 | ✔ +71 | ✘ scroll |
| font 130 %, long name | ✔ +319 | ✔ +260 | ✔ +153 | ✔ +2 (scrollable) |
| font 200 %, due and new | ✔ +67 | ✔ +9 (scrollable) | ✘ scroll | ✘ scroll |
| font 200 %, caught up | ✔ +67 | ✔ +9 (scrollable) | ✘ scroll | ✘ scroll |
| font 200 %, long name | ✔ +126 | ✔ +66 | ✔ +20 (scrollable) | ✘ scroll |

## 4. Overlap with system bars and cutouts

Across the 104 after-dumps (4 sizes × both navigation modes × all states, 1822 on-screen Home nodes): **0 nodes start above the status-bar / display-cutout inset and 0 end below the top of the bottom navigation**. In every dump the status-bar inset equals the display-cutout top inset (34.0, 42.7, 45.5, 48.8 dp), the wordmark starts 9 dp below it, and bottom-navigation top + 80 dp + system navigation inset = the screen height, so the duplicated inset is gone and nothing is hidden behind the bars. A display cutout beside the content (landscape) is handled by Home's horizontal cutout inset; it was not exercised on this emulator (portrait only).

## 5. Observed, not Home's

At 200 % font the five bottom-navigation labels are cut with an ellipsis ("Ho…", "Dec…"); that is the existing app-shell navigation bar, unchanged and out of scope for Phase B1.
