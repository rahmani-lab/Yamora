# Yamora: Phase B1 Home layout reconsideration: three conceptual alternatives

**Status:** the maintainer approved **Alternative B (flat hero, grouped list)** and the Home-local double-inset correction; B is implemented in PR #31 (see `HOME_SCREEN_PROPOSAL.md` §12.2 and `screenshots/phase-b1/`). This document is kept as the decision record. No ViewModel, learning logic, navigation, dependency or other screen changes in any alternative.

**What these images are:** conceptual HTML/CSS mockups at true dp scale (1 CSS px = 1 dp), drawn from `tokens.json`
(`docs/design/previews/tools/build_home_layouts.py`). They are not Compose renders or app screenshots. Every frame is a
complete screen: status bar, Home viewport, the existing bottom navigation and the system navigation area. Counts are
illustrative. Images: [`previews/home-layouts/`](previews/home-layouts/) (`viewports-*.png`, `states-*.png`, `dark-*.png`).

## 1. What was measured (real window insets, real app)

An instrumented test on an API 36 emulator read the real `WindowInsets` and the accessibility bounds of the real Home
(the refined layout of PR #31, due-and-new state) on four screen sizes, with gesture and with 3-button navigation. Raw
dumps: [`previews/home-layouts/measured/`](previews/home-layouts/measured/).

| Measured | Value |
|---|---|
| Status bar (top inset) | 48.8 dp on the native Pixel 6 profile (411 × 914); 45.5 / 42.7 / 34.0 dp on the emulated 393 × 851 / 360 × 800 / 360 × 640 sizes (resizing keeps the cutout in pixels, so these are taller than on most real phones) |
| System navigation inset | 24 dp (gesture), 48 dp (3-button) |
| Material NavigationBar | 80 dp (items), above the system navigation inset |
| Refined Home components | workspace chip 48 dp, Due/New tile 78 dp, Start review 48 dp, Reading and Smart Practice rows 72 dp each, Add a card 48 dp |

### The finding that changes the numbers: system-bar insets are applied twice

On every measured size Home's content starts **one status-bar height lower than it should** and ends **one
navigation-inset above** the bottom navigation. Example, 360 × 800 dp, 3-button: status bar 42.7 dp, Home's chip starts at
89.3 dp (= 42.7 + 42.7 + 4), and on 360 × 640 dp the Home scroll area ends 24 dp above the navigation bar (the gesture
inset). Cause, from the code: `YamoraApp` pads the `NavHost` with the outer `Scaffold`'s `padding` without consuming the window
insets, and Home's own `Scaffold` then applies the system-bar insets again.

Effect: Home loses **a status-bar height plus a navigation inset (about 58 to 97 dp)** of its viewport. This is a
Home-local fix (`contentWindowInsets = WindowInsets(0)` on Home's `Scaffold`), invisible apart from the extra room, and it
changes no behaviour. The other screens probably have the same double inset; that is outside Phase B1 and is not touched.
The tables below show every alternative **with** this fix and, in brackets, **without** it. The alternatives are
drawn with the fix; the "Today" frames are drawn as the app behaves now.

The model was checked against the measurement: for the refined layout at 360 × 800 dp / 3-button it predicts the element tops
within 0.4 dp and Add a card visible with 27 dp to spare, against 28.7 dp measured.

**I could not reproduce "Add a card needs scrolling" on 411 × 914, 393 × 851 or 360 × 800 dp at default font and display
size** (the measured refined layout still has 27 to 177 dp to spare there). It does need scrolling on 360 × 640 dp, with a larger
font, or a larger "display size". Please tell me your emulator's device profile (and the Display size and Font size in its
settings) so the next numbers match your screen.

## 2. Direction applied to all three

1. The wordmark has its own compact row (36 to 40 dp). 2. The workspace switcher is a separate full-width row (48 dp).
3. It shows the name or language pair only; the "Language learning" subtitle is gone. 4. A normal pair ("Persian → German") is one
line at default scale; longer names wrap to two lines then ellipsize, and are never cut from 130 % font scale upward.
5. The contextual heading is gone ("You have cards to review", "You're all caught up!", "Welcome to Yamora").
6. Due and New sit side by side with a subtle vertical divider and **no nested backgrounds**; Start review is the primary action.
7. Reading and Smart Practice remain compact full-width actions. 8. Add a card remains a secondary action (hidden in an empty
workspace, where the welcome card carries it). 9. The bottom navigation is untouched. Touch targets stay at least 48 dp
and text sizes stay as they are.

Caught up: a calm success-tone panel with a check icon and "Nothing to review right now" (no heading, no disabled button).
Empty workspace: the welcome card (lockup, one sentence, Add a card). Loading: neutral placeholders.

## 3. The three alternatives

| | **A · Calm stack** | **B · Flat hero, grouped list** | **C · Single surface** |
|---|---|---|---|
| Idea | The direction, taken literally; closest to the current look | Counts and Start review sit directly on the page; Reading and Smart Practice share one grouped card | One card holds everything; the fewest containers |
| Containers | primary card + 2 row cards + Add button | grouped card (+ Add button) | 1 card |
| Due and New | stacked numeral over label (`headlineLarge`), divider, inside the elevated primary card | same, on the page (no card) | inline "18 Due │ 6 New" (`headlineMedium`) |
| Start review | in the primary card, 48 dp | on the page, 48 dp | in the card, 48 dp |
| Reading / Smart Practice | two separate soft rows, 64 dp, 8 dp apart | one grouped card, rows 64 dp, hairline between | list rows inside the card, 56 dp, hairlines between |
| Add a card | outlined button, 48 dp | outlined button, 48 dp | accent list row (+ icon) at the end of the card, 48 dp |
| Content height (due state) | about 470 dp | about 451 dp | about 411 dp |
| Character | familiar, clearly separated blocks | open and airy, strongest hero, fewer borders | calmest, most compact; the actions read as one list, Add a card is less button-like |
| Main risk | most containers of the three | the counts have less "card" presence | Reading, Smart Practice and Add a card become less distinct from the primary action |

My recommendation: **B**. It removes the most visual noise per dp lost (no card around the counts, one grouped card instead of
two), keeps Add a card a real button, and still fits the smallest case. A is the safe choice if you want to stay closest to
the current look; C if you want the most compact result and accept the less distinct actions.

## 4. Is Add a card visible without scrolling?

Add a card's bottom edge against the real Home viewport (between the status bar and the bottom navigation), due-and-new
state, default font. **✔ +N** = visible with N dp to spare; **✘ −N** = N dp below the fold (scroll). In brackets: without
the inset fix.

| Screen (dp), navigation, status bar | Today (PR #31) | A | B | C |
|---|---|---|---|---|
| 411 × 914, gesture, 48.8 | ✔ +177 | ✔ +290 (✔ +217) | ✔ +309 (✔ +236) | ✔ +349 (✔ +276) |
| 393 × 851, 3-button, 45.5 | ✔ +72 | ✔ +206 (✔ +112) | ✔ +225 (✔ +132) | ✔ +265 (✔ +172) |
| 360 × 800, gesture, 42.7 | ✔ +75 | ✔ +182 (✔ +115) | ✔ +201 (✔ +134) | ✔ +241 (✔ +174) |
| 360 × 800, 3-button, 42.7 | ✔ +27 | ✔ +158 (✔ +67) | ✔ +177 (✔ +86) | ✔ +217 (✔ +126) |
| 360 × 800, 3-button, 24 (assumed typical) | ✔ +64 | ✔ +176 (✔ +104) | ✔ +195 (✔ +123) | ✔ +235 (✔ +163) |
| **360 × 640, 3-button, 34 (small phone)** | **✘ −116** | **✔ +6 (✘ −76)** | **✔ +25 (✘ −57)** | **✔ +65 (✘ −17)** |

Reading the table: on the small 360 × 640 phone, Add a card is visible only with the inset fix; without it every layout
scrolls. The inset fix is therefore part of whichever alternative you approve (Home only).

States on 360 × 800 dp, 3-button (with the fix; the current layout is shown in `states-current.png`):

| State | A | B | C |
|---|---|---|---|
| Due and New | ✔ +158 | ✔ +177 | ✔ +217 |
| Caught up | ✔ +252 | ✔ +247 | ✔ +261 |
| Empty workspace (Add a card in the welcome card) | ✔ +340 | ✔ +336 | ✔ +344 |
| General study | ✔ +230 | ✔ +242 | ✔ +282 |
| Long workspace name (two lines) | ✔ +150 | ✔ +169 | ✔ +209 |
| Persian RTL | ✔ +158 | ✔ +177 | ✔ +217 |
| Persian, long name | ✔ +150 | ✔ +169 | ✔ +209 |
| Font 130 % | ✔ +43 | ✔ +62 | ✔ +114 |
| Font 200 % | ✘ −236 (scrolls) | ✘ −217 (scrolls) | ✘ −135 (scrolls) |

At 200 % every layout scrolls, as intended; nothing is clipped or hidden, and nothing is made smaller to avoid it.

## 5. What each approved alternative would change in code (Home only)

`HomeScreen.kt` composables, the `Scaffold`'s `contentWindowInsets`, and possibly the `home_*` strings (the removed heading strings
`home_review_ready`, `home_caught_up`, `home_welcome_title` would be unused by Home and removed only if no other screen uses
them). `HomeViewModel`, `selectHomeContent`, the repositories, navigation, tokens and dependencies stay as they are.

## 6. Not verified

These are layout models checked against one emulator measurement, not Compose renders. Real devices vary in status-bar height,
cutouts and font rendering; TalkBack and physical devices are not covered; the Persian strings are the ones already in the PR.
