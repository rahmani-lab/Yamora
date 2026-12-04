# Yamora — Phase B1: Home Screen design proposal

**Status:** proposal for review. **Nothing is implemented.** No application code, string resource, token or
dependency is changed by this document. Implementation happens in a dedicated pull request after approval.

**Scope:** the Home screen only. Decks, Browse, Review, Statistics, Settings and the other screens are not part of B1.
Navigation (Home, Decks, Browse, Stats, Settings), learning algorithms, storage contracts and user data are preserved.

**Previews:** [`previews/home/`](previews/home/) are **conceptual mockups drawn from `tokens/tokens.json`**: not Compose
renders and not app screenshots. Every number in them is an **illustrative layout value**; the app shows its real
counts. Persian text reuses the app's existing strings where they exist; new strings are drafts for native review.

## 1. What was reviewed

- Design direction: `DESIGN_VISION.md`, `DESIGN_SYSTEM.md` (including §11, Phase A), `UI_UX_ROADMAP.md` §5.1 (the approved Home direction) and §5.2 (sign-off).
- Foundations from Phase A: `tokens/tokens.json`, `ui/theme/YamoraColors.kt`, `ui/theme/tokens/*`, the Indigo Mist palette, and the components in `ui/components/` (`YamoraCard`, `YamoraPrimaryButton` / `YamoraSecondaryButton`, `YamoraSectionHeader`, `YamoraStatusChip`, `YamoraFeedbackBanner`, `YamoraProgressIndicator`, `YamoraBrand`).
- The current Home: `ui/home/HomeScreen.kt`, `ui/home/HomeViewModel.kt`, `StatsRepository`, `SettingsRepository`, `LocalWorkspaceMode`, the navigation in `YamoraApp.kt` / `YamoraDestinations.kt`, and the `home_*` strings in all ten locales.

## 2. The current Home, and where it differs from the approved direction

Structure today (top to bottom): top bar with the wordmark and a globe icon (opens the workspace screen); a text label
with the workspace name and mode; a welcome card when the workspace has no cards; a progress card (reviews today, day
streak, a linear bar); the review card (brand **gradient**, Due and New counts, Start review); Reading and Smart
Practice shortcut cards (title only); a tonal "Add a card" button; the bottom navigation.

| Finding | Evidence | Effect on the proposal |
|---|---|---|
| Primary card uses a brand gradient and Material `Button` / `Card` / `ElevatedCard` | `ReviewCard` uses `brandGradientColors()` | Replace with flat Yamora components (`YamoraCard`, `YamoraPrimaryButton`); the roadmap says to avoid gradients and heavy decoration |
| Progress is a linear bar plus two metrics | `ProgressCard` | Approved direction is a compact **circular** indicator |
| Heading string is "Daily progress" | `home_daily_progress` | Approved wording is **"Today's progress"** (never "Daily goal") |
| The permanent "Everything works offline" banner | Not present on today's Home (checked in `HomeScreen.kt` and the strings) | Nothing to remove; the proposal keeps Home free of a permanent banner |
| Numbers show `0` while data is loading | `HomeUiState()` defaults are zeros, with `loading = true` | Show neutral placeholders until loaded, so a false `0` is never displayed |
| Reading and Smart Practice have no supporting text | `ActionCard` is icon plus title | Add one short, accurate line each (new strings, section 7) |
| Mixed scope in the progress calculation | Due and New follow the **active workspace**; reviews done today is **global** (`observeReviewsToday()`) | Kept as is (approved calculation). Flagged as decision D3 |
| Streak may be stale | `refreshStreak()` is called only in the ViewModel's `init`; the code comment says it refreshes on resume, but no call does | Decision D4 (read-only fix) |

## 3. Real data available for Home

| Shown on Home | Source today | Scope |
|---|---|---|
| Active workspace name and mode | `HomeUiState.workspaceTitle`, `LocalWorkspaceMode` | active workspace |
| **Due** cards | `StatsRepository.observeDueCountForPair(pairId)` | active workspace |
| **New** cards available today | `min(observeNewCountForPair(pairId), dailyNewLimit - newCardsStudiedToday)` (the existing daily new-card limit setting) | active workspace |
| Reviews done today | `StatsRepository.observeReviewsToday()` | **all workspaces** |
| Day streak | `computeStatistics().currentStreak` (consecutive days with at least one review; still alive today if yesterday had one) | all workspaces |
| "Has cards" (welcome state) | `observeTotalCardsForPair(pairId)` | active workspace |

**Not shown, because no data or contract exists:** a daily goal or target, percentages of "learned" content, retention,
study time, words learned today, last-read book or chapter progress, recommended practice items, forecasts. No metric is
invented and no placeholder progress value is used. A configurable daily goal would be a separately approved learning
feature. The only number derived on Home is the approved ratio:
`reviews done today / (reviews done today + cards still due)`, with no division by zero.

## 4. Proposed design

Hierarchy, top to bottom (the order approved in `UI_UX_ROADMAP.md` §5.1):

| # | Element | Design | Components |
|---|---|---|---|
| 1 | Wordmark | Approved Yamora wordmark in the top bar, 104 dp wide, art stays left-to-right; the slot mirrors in RTL | `YamoraWordmark` (existing) |
| 2 | Workspace | A compact tappable chip under the bar: globe icon, workspace name, mode, swap icon; opens the workspace screen exactly as the globe button does today. It replaces the separate globe button and the text label (D1) | new small screen-local composable on the neutral chip tokens |
| 3 | Context heading | One calm 24 sp heading chosen from existing state only: no cards: "Welcome to Yamora"; due or new cards: "You have cards to review"; nothing to do: "You're all caught up!". Marked as a heading for TalkBack | existing strings |
| 4 | **Primary learning card** | The single elevated card on the page: the **Due** and **New** counts as large numerals in two soft tiles, and a full-width **Start review** button (48 dp+, play icon). Disabled, with the heading explaining why, when nothing is due or new | `YamoraCard(Elevated)`, `YamoraPrimaryButton` |
| 5 | Reading and Smart Practice | Two soft cards side by side: distinct icon, title, one-line description. Smart Practice only in language workspaces (as today); in a general workspace Reading fills the row. At large font scale they stack | `YamoraCard(Soft, onClick)` |
| 6 | **Today's progress** | Soft card: a circular ring (completed share of today's total), with **reviews done**, **still due** and **day streak**, all real values | `YamoraCard(Soft)`, new `YamoraCircularProgress` |
| 7 | Add a card | Full-width secondary button, always available as today | `YamoraSecondaryButton` |
| 8 | Bottom navigation | Unchanged: Home, Decks, Browse, Stats, Settings | existing `NavigationBar` |

**Layout and spacing (tokens):** screen inset 16 dp (24 dp on wide layouts); 16 dp between sections, 12 dp inside rows;
card radius 16 dp (the primary card 20 dp, the `panel` token); card padding 16 dp (primary 20 dp); touch targets at least
48 dp; ring 96 dp with a 10 dp stroke; count numerals `displaySmall` (36/46); heading `headlineSmall` (24/36);
hairline borders, no shadows, no gradients.

**Brand integration:** the wordmark top-left (top-right in RTL); the empty-workspace welcome card keeps the approved
lockup; the Indigo accent is used only for the primary action, the ring, selected navigation and small icons; surfaces
are neutral and tonal.

**Daily progress:** "Today's progress" (never "Daily goal"). The ring fraction is the approved ratio. The centre shows
the completed count and "of N" where N = done + still due.

| Situation | Ring | Text |
|---|---|---|
| Nothing done, cards due | empty ring | "0 of N", still due N |
| Some done, some left | partial | "k of N" |
| Done and none left | full, with a check mark | "You're all caught up!" |
| Nothing done, nothing due | empty ring, no arc | "Nothing is due today" (neutral, no pressure) |
| Loading | placeholder | none |

**Empty and completed states** (previews 2A to 2E):

| State | Behaviour |
|---|---|
| New workspace, no cards | The welcome card (lockup, one sentence, **Add a card**) is the primary card; no disabled review card. Reading (and Smart Practice) remain. Progress shows the neutral empty ring (D6) |
| Cards, nothing due or new | Heading "You're all caught up!"; counts `0` muted; **Start review** disabled; Reading, Smart Practice and Add a card remain the next options. No recommendation is invented |
| Today's reviews done | Full ring with a check; calm, no confetti, no streak pressure; the streak is shown as a fact, never as a warning |
| General-study workspace | No Smart Practice; Reading fills the row; copy uses the general-study wording as today |

**Contextual banner policy:** Home has no permanent banner. A `YamoraFeedbackBanner` appears only when an observed
condition makes it useful. No such condition is proposed for B1, so none is added.

## 5. Accessibility and font scaling

- **Semantics:** the context heading is a heading; each count tile is one merged node ("Due, 18"); the ring has a text alternative ("Today's progress: 12 reviews done, 18 still due"); the check mark is never the only cue (the heading and text say the same); reading order follows the visual order.
- **Targets:** every interactive element is at least 48 dp (workspace chip, both action cards, Start review, Add a card).
- **Font scale 100 to 200 %:** headings wrap, nothing is clipped, the screen scrolls; from a font scale of about 1.4 (or on very narrow screens) the two-column cards stack and the ring sits above its values; the ring diameter scales with the font size (capped) so its centre text never overflows (preview 4).
- **Contrast:** colours come from the Phase A roles that `ThemeContrastTest` and `SemanticContrastTest` already cover. The approved `accentText` corrections (Teal `#0F746C` and Terracotta `#BA3E0C` on Warm Paper soft cards) are implemented with this work, with the tests extended. **Not verified yet:** contrast of the new composition in all 20 palette × surface combinations (the tests will assert it).
- **Not colour alone:** state is carried by icon, text or position as well as colour; the disabled button keeps its label and the heading explains why.
- **Motion:** the ring may animate its value over the 220 ms standard duration and does not animate when the system animator scale is 0 (reduced motion). No other motion is added.

## 6. Surfaces, palettes and RTL

- **Surfaces:** canvas, elevated surface, soft card, border and text roles come from `MaterialTheme.yamora` and cover Clean Light, Warm Paper, Material Dark and AMOLED (preview 1). The default palette stays Indigo Slate; Indigo Mist and the other palettes work unchanged (preview 5).
- **RTL (Persian, Arabic):** the layout mirrors, the wordmark art stays left-to-right, user-authored text keeps `TextDirection.Content`, directional icons use mirrored variants where they exist (preview 3). Numerals stay Latin digits as the app shows them today (D9). Strings with placeholders (for example "%1$d of %2$d") are localized resources, not concatenation.
- **Not verified:** on-device RTL and TalkBack behaviour. They are part of the implementation PR's acceptance checks.

## 7. Components to reuse, extend or add

| Component | Use on Home | Change |
|---|---|---|
| `YamoraCard` | Primary (Elevated), actions and progress (Soft) | none |
| `YamoraPrimaryButton`, `YamoraSecondaryButton` | Start review, welcome Add a card, Add a card | none |
| `YamoraSectionHeader` | optional, for the progress heading | none |
| `YamoraWordmark`, `YamoraBrandLockup` | top bar, welcome card | none |
| `YamoraFeedbackBanner`, `YamoraStatusChip` | not used initially | none |
| `YamoraProgressIndicator` (linear) | not used on Home | none |
| **`YamoraCircularProgress`** | the ring | **new shared component**: fraction, text alternative, token colours, reduced-motion aware |
| Workspace chip, stat tile, action card | screen-local composables | new, private to Home; promoted to shared components only if another screen needs them |
| `brandGradientColors()` | no longer used on Home | stays for other screens |

**New strings** (all ten locales: en, de, es, fr, tr, ja, ko, zh, ar, fa; drafts need native review): `home_today_progress`
("Today's progress", replaces the Home use of "Daily progress"), `home_reviews_done`, `home_still_due`,
`home_progress_of` (with placeholders), `home_nothing_due_today`, `home_reading_desc` ("Read texts and save new words"),
`home_practice_desc` ("Adaptive drills from your own words", consistent with the Smart Practice intro), and the ring's
accessibility description. Existing strings (Due, New, Start review, Add a card, Day streak, the three headings, the
welcome texts) are reused.

## 8. What stays unchanged

`HomeViewModel` data flows and counts, `HomeUiState` fields, the navigation callbacks (`onStartReview`, `onAddCard`,
`onOpenWorkspace`, `onOpenPractice`, `onOpenReading`), the daily new-card limit, scheduling and rating logic, Room schema,
storage contracts, backup, and offline-first behaviour. Optional, read-only ViewModel touches only if approved: use the
existing `loading` flag for placeholders (D8) and call the existing `refreshStreak()` when the screen resumes (D4).

## 9. Test plan for the implementation PR

- Unit tests: the ring fraction and state function (including 0/0, done-only, due-only, full); string resources present in all ten locales.
- Token tests: `accentText` roles and the extended contrast assertions (`ThemeContrastTest`, `SemanticContrastTest`, `TokensParityTest`).
- Compose previews for the states, four surfaces, Persian/RTL and large font scale.
- Existing CI (build, unit tests, lint); instrumented smoke test.
- Manual, by the maintainer: Indigo Mist and Indigo Slate on all four surfaces, Persian and Arabic, 200 % font scale, TalkBack, small and large phones.

## 10. Decisions requested

| ID | Question | Recommendation |
|---|---|---|
| D1 | Replace the top-bar globe button and the text label with the workspace chip (same action)? | Yes |
| D2 | Ring centre shows completed count with "of N" (N = done + still due)? | Yes |
| D3 | Keep "reviews done" global while Due and New are per workspace (current behaviour)? | Keep for B1; revisit in the Statistics phase |
| D4 | Refresh the streak when Home resumes (existing function, read-only)? | Yes |
| D5 | Approve the two description lines (Reading, Smart Practice)? | Yes, wording adjustable |
| D6 | In a new workspace the welcome card replaces the review card as the primary card? | Yes |
| D7 | "Add a card" as a secondary (outlined) button? | Yes |
| D8 | Placeholders instead of `0` while loading? | Yes |
| D9 | Keep Latin digits in all locales as today? | Yes (localized numerals are a separate decision) |
| D10 | The ring value animates (220 ms), none under reduced motion? | Yes |

## 11. Next step

On approval, one dedicated implementation PR for the Home screen only (no changes to other screens), with the tests above
and Compose previews. Until then nothing in the app changes.
