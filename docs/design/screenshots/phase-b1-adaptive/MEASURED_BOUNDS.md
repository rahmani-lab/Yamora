# Phase B1 Home (layout B, adaptive vertical spacing): measured element bounds

Measured on the real app (real `MainActivity`, navigation shell, `HomeViewModel`, database) on an API 36 x86_64 emulator, by an instrumented test reading the real `WindowInsets` and the accessibility bounds of every labelled or clickable node. dp. Sizes are emulated with `wm size` / `wm density` (the display cutout stays in pixels, so narrow sizes have taller status bars than most real phones). "Existing" = layout B with the fixed compact spacing (PR #31 head `feddefa`); "Adaptive" = this change (`8fd7b89`). Raw dumps: `measured/<size>/`. The existing dumps are in `../phase-b1/measured/after/`.

## 1. Add a card against the bottom navigation, default font, light, due and new

"Gap" = top of the bottom navigation minus the bottom of Add a card (the empty band the maintainer wanted reduced). Visible without scrolling = gap ≥ 0 and the screen not scrolled.

| Screen (dp) | Navigation | Existing: Add a card bottom / gap | **Adaptive: Add a card top–bottom** | Adaptive: bottom nav top | **Adaptive: gap** | Visible without scrolling |
|---|---|---|---|---|---|---|
| 411 × 914 | gesture | 501.7 / 309 dp | **684.2–732.2** | 810.3 | **78 dp** | ✔ |
| 411 × 914 | 3-button | 501.7 / 285 dp | **684.2–732.2** | 786.3 | **54 dp** | ✔ |
| 393 × 851 | gesture | 497.5 / 249 dp | **673.5–721.5** | 746.9 | **25 dp** | ✔ |
| 393 × 851 | 3-button | 497.5 / 225 dp | **649.5–697.5** | 722.9 | **25 dp** | ✔ |
| 360 × 800 | gesture | 493.7 / 202 dp | **622.0–670.0** | 696.0 | **26 dp** | ✔ |
| 360 × 800 | 3-button | 493.7 / 178 dp | **601.0–649.0** | 672.0 | **23 dp** | ✔ |
| 360 × 640 | gesture | 485.0 / 51 dp | **473.0–521.0** | 536.0 | **15 dp** | ✔ |
| 360 × 640 | 3-button | 485.0 / 27 dp | **449.7–497.7** | 512.0 | **14 dp** | ✔ |

On the two tallest sizes the gap falls from about 285 dp (3-button) to 54 dp (411 × 914) and from 225 dp to 25 dp (393 × 851); on 360 × 800 from 178 dp to 23 dp. On 360 × 640 the layout was already compact (27 dp spare): the adaptive layout uses the 13 dp that were free and keeps Add a card visible with 14 dp (3-button) / 15 dp (gesture).

## 2. What grew on 411 × 914 dp, 3-button (due and new)

| Element | Existing | Adaptive |
|---|---|---|
| Workspace switcher | 48 dp | 56 dp |
| Due / New block | 66 dp (32 sp numerals) | 68 dp (36 sp numerals, the existing `displaySmall` role) |
| Start review | 48 dp | 52 dp |
| Reading / Smart Practice rows | 64 dp each | 80 dp each |
| Add a card | 48 dp | 48 dp |
| Wordmark row | 40 dp (art 22 dp) | 56 dp (art 22 dp, starts 25 dp below the status bar) |

Every interactive element stays at least 48 dp; no font size was reduced (the Due / New numerals step up to the next larger existing role only when there is room).

## 3. 130 % and 200 % font, 3-button: Add a card gap (existing → adaptive)

"scroll" = the screen is scrollable and Add a card is below or at the bottom edge.

| State | 411 × 914 | 393 × 851 | 360 × 800 | 360 × 640 |
|---|---|---|---|---|
| 130 %, due and new | 236 → 30 | 177 → 27 | 71 → 17 | scroll → scroll |
| 130 %, caught up | 236 → 30 | 177 → 27 | 71 → 17 | scroll → scroll |
| 130 %, long name | 319 → 123 | 260 → 64 | 153 → 36 | 2 → 2 |
| 200 %, due and new | 67 → 31 | 9 → 9 | scroll → scroll | scroll → scroll |
| 200 %, caught up | 67 → 31 | 9 → 9 | scroll → scroll | scroll → scroll |
| 200 %, long name | 126 → 46 | 66 → 33 | 20 → 20 | scroll → scroll |

Where the content does not fit (small screens, 200 % font) the spacing stays compact and the screen scrolls exactly as before; where a large font still leaves room (for example 130 % on 360 × 800, 200 % on 411 × 914) the spare height is spread the same way and Add a card moves down instead of leaving a band.

## 4. Other checks

- **No duplicate nodes:** the compact measuring pass is not placed, so it is not in the accessibility tree: 0 of 28 default dumps contain a second "Add a card".
- **No overlap with the system bars or the cutout:** the same check as in `../phase-b1/MEASURED_BOUNDS.md` §4 over the 104 adaptive dumps (4 sizes, both navigation modes, all states, 1822 on-screen Home nodes): 0 nodes start above the status-bar / cutout inset, 0 end below the top of the bottom navigation, and bottom-navigation top + 80 dp + system navigation inset = the screen height in every dump.

## 5. Not improved by this change

- The **empty workspace** (welcome card, no Add a card below it) gets more air between sections but keeps its content in the upper part of tall screens: there is no bottom action to anchor, and no filler was added. On 411 × 914 about 400 dp stay empty below the Reading / Smart Practice surface. Say if you want the welcome state treated differently.
- Very tall viewports keep a bounded empty band below Add a card (about 54 dp on 411 × 914 with 3-button navigation).