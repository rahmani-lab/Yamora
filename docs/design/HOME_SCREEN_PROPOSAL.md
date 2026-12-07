# Yamora — Phase B1: Home Screen design proposal (revised)

**Status:** **complete** (Phase B1, Home Screen Redesign). Approved by the maintainer (decisions D1–D8 accepted), implemented in PR #31 (`feat/phase-b1-home-redesign`) and **visually approved on a physical Samsung Galaxy A73 5G** (§12.4). Sections 12.1 to 12.4 record what was built and the points the implementation settled; the sections above are the approved proposal and are kept unchanged.

**Scope:** the Home screen only. Decks, Browse, Review, Statistics, Settings and the other screens are not part of B1.
Navigation (Home, Decks, Browse, Stats, Settings), learning algorithms, storage contracts and user data are preserved.

**Previews:** [`previews/home/`](previews/home/) are **conceptual mockups drawn from `tokens/tokens.json`**: not Compose
renders and not app screenshots. The Due and New counts in them are **illustrative layout values**; the app shows its real
counts. Persian text reuses the app's existing strings where they exist; the one new string shown is a draft for native review.

## 0. Maintainer decision that shaped this revision

**Home focuses on learning actions; Stats focuses on learning activity, progress and performance.** Removed from the Home
design: the "Today's progress" section, the circular progress ring, progress percentages, "reviews completed today" and the
day streak. Consequences, all recorded here:

- `YamoraCircularProgress` is **not** built in B1.
- No new statistics queries, progress calculations or analytics changes. Existing Statistics functionality and the
  underlying learning data are untouched.
- Progress semantics, workspace-specific statistics, global activity and streaks are revisited in the Statistics and
  Learning Analytics phases.
- Refreshing the streak when Home resumes is **no longer required** for B1 (it was decision D4 of the first proposal).
- The space freed is **not** filled with decorative or extra information.
- The earlier progress requirements in `UI_UX_ROADMAP.md` §5.1 and the progress item in `DESIGN_SYSTEM.md` §11.7 are
  superseded for Home by this decision (both documents carry a note).

## 1. What was reviewed

- Design direction: `DESIGN_VISION.md`, `DESIGN_SYSTEM.md` (including §11, Phase A), `UI_UX_ROADMAP.md` §5.1 and §5.2.
- Phase A foundations: `tokens/tokens.json`, `ui/theme/YamoraColors.kt`, `ui/theme/tokens/*`, the Indigo Mist palette, and `ui/components/` (`YamoraCard`, `YamoraPrimaryButton` / `YamoraSecondaryButton`, `YamoraSectionHeader`, `YamoraStatusChip`, `YamoraFeedbackBanner`, `YamoraBrand`).
- The current Home: `ui/home/HomeScreen.kt`, `HomeViewModel.kt`, `StatsRepository`, `SettingsRepository`, `LocalWorkspaceMode`, the navigation in `YamoraApp.kt` / `YamoraDestinations.kt`, and the `home_*` strings in all ten locales.

## 2. The current Home and what changes

Today (top to bottom): a top bar with the wordmark and a globe icon (opens the workspace screen); a text label with the
workspace name and mode; a welcome card when the workspace has no cards; a progress card (reviews today, day streak, a
linear bar); the review card (brand **gradient**, Due and New counts, Start review); Reading and Smart Practice shortcut
cards (icon and title); a tonal "Add a card" button; the bottom navigation.

| Finding | Evidence | Effect on the revised proposal |
|---|---|---|
| Primary card uses a brand gradient and Material `Button` / `Card` / `ElevatedCard` | `ReviewCard` uses `brandGradientColors()` | Replace with flat Yamora components (`YamoraCard`, `YamoraPrimaryButton`); no gradient, no shadow |
| A progress card sits between the workspace label and the review card | `ProgressCard` (reviews today, streak, linear bar) | **Removed from Home** (section 0); its data stays in Stats |
| A disabled "Start review" button is shown when nothing is due | `Button(enabled = total > 0)` | Replaced by a calm, positive caught-up state (section 4) |
| The welcome card and the "Add a card" button both offer the same action in an empty workspace | `WelcomeCard` and the bottom `FilledTonalButton` | One "Add a card" only in an empty workspace |
| Numbers show `0` while data loads | `HomeUiState()` defaults are zeros, `loading = true` | Neutral placeholders until loaded |
| Reading and Smart Practice have no supporting text | `ActionCard` is icon plus title | One short, accurate line each |
| The permanent "Everything works offline" banner | Not present on today's Home (checked in `HomeScreen.kt` and the strings) | Nothing to remove; none is added |

## 3. Real data used on Home

| Shown on Home | Source today | Scope |
|---|---|---|
| Active workspace name and mode | `HomeUiState.workspaceTitle`, `LocalWorkspaceMode` | active workspace |
| **Due** cards | `StatsRepository.observeDueCountForPair(pairId)` | active workspace |
| **New** cards available today | `min(observeNewCountForPair(pairId), dailyNewLimit - newCardsStudiedToday)` (the existing daily new-card limit setting) | active workspace |
| "Has cards" (welcome state) | `observeTotalCardsForPair(pairId)` | active workspace |
| Loading flag | `HomeUiState.loading` | n/a |

Nothing else is shown: no progress, percentage, reviews-today count, streak, goal, retention, study time or
recommendation. No new query or calculation is introduced.

## 4. Revised Home design

Hierarchy, top to bottom:

| # | Element | Design | Components |
|---|---|---|---|
| 1 | Wordmark | Approved Yamora wordmark in the top bar, 104 dp wide; the art stays left-to-right, the slot mirrors in RTL | `YamoraWordmark` (existing) |
| 2 | Workspace switcher | A compact tappable chip under the bar (globe icon, workspace name, mode, swap icon). It opens the workspace screen exactly as the globe button does today and replaces both the globe button and the text label | new small screen-local composable on the neutral chip tokens |
| 3 | Contextual heading | One calm 24 sp heading from existing state only: no cards: "Welcome to Yamora"; cards due or new: "You have cards to review"; nothing to review: "You're all caught up!". A heading for TalkBack | existing strings |
| 4 | **Primary learning card** | The one elevated card: **Due** and **New** counts as large numerals in two soft tiles and a full-width **Start review** button (48 dp+, play icon). States below | `YamoraCard(Elevated)`, `YamoraPrimaryButton` |
| 5 | Reading | A full-width soft row: icon, title, one-line description, chevron (mirrors in RTL) | `YamoraCard(Soft, onClick)` |
| 6 | Smart Practice | Same row design, language workspaces only (as today) | `YamoraCard(Soft, onClick)` |
| 7 | Add a card | Full-width secondary button, always available **except in an empty workspace**, where the welcome card already carries it (no duplicate) | `YamoraSecondaryButton` |
| 8 | Bottom navigation | Unchanged: Home, Decks, Browse, Stats, Settings | existing `NavigationBar` |

Reading and Smart Practice are full-width rows rather than two side-by-side tiles: more room for the description, one
layout at every width and font size (nothing to stack), and a calmer rhythm now that the progress card is gone.

**Layout and spacing (tokens):** screen inset 16 dp (24 dp on wide layouts); 16 dp between sections, 12 dp inside rows;
card radius 16 dp, the primary card 20 dp (`panel`); card padding 16 dp, primary 20 dp; touch targets at least 48 dp
(rows at least 72 dp); count numerals `displaySmall` (36/46), heading `headlineSmall` (24/36); hairline borders, no shadows,
no gradients. The bottom of the screen is simply the end of the list: nothing is added to fill space.

**Brand integration:** the wordmark top-left (top-right in RTL); the empty-workspace welcome card keeps the approved
lockup; the Indigo accent is used for the primary action, small icons and selected navigation; surfaces are neutral and tonal.

**Primary card states** (previews 2A to 2F):

| State | Behaviour |
|---|---|
| Due and/or new cards | Counts and an enabled **Start review** (due = 0 with new cards still starts a review of the new cards, as today) |
| Caught up (cards exist, none due or new) | **No disabled button and no zero counts.** A calm status panel in the `success` tone with a check icon and the text "Nothing to review right now" (new string); the heading says "You're all caught up!". The next steps are the Reading and Smart Practice rows and Add a card; nothing is recommended |
| New workspace, no cards | The welcome card (lockup, one sentence, **Add a card**) is the primary card; the separate Add a card button is not shown |
| General-study workspace | No Smart Practice; Reading and Add a card remain; general-study welcome wording as today |
| Loading | Neutral placeholders in the heading, tiles and button; **no `0` is shown until data arrives** |

**Contextual banner policy:** Home has no permanent banner. A `YamoraFeedbackBanner` appears only when an observed
condition makes it useful. None is proposed for B1.

## 5. Accessibility and font scaling

- **Semantics:** the heading is a heading; each count tile is one merged node ("Due, 18"); the caught-up panel is read as text (the check icon is decorative); rows read as buttons with title and description; the loading placeholders are one "Loading" state, not empty nodes; reading order follows the visual order.
- **Targets:** every interactive element is at least 48 dp (workspace chip, Start review, both rows, Add a card).
- **Font scale 100 to 200 %** (preview 4): headings and the workspace chip wrap to several lines, nothing is clipped, the screen scrolls; the full-width rows need no stacking because they already are one column.
- **Contrast:** colours come from the Phase A roles that `ThemeContrastTest` and `SemanticContrastTest` already cover, including the `success` tone used by the caught-up panel (icon plus text, never colour alone). The approved `accentText` corrections (Teal `#0F746C`, Terracotta `#BA3E0C` on Warm Paper soft cards) are implemented with this work, with the tests extended. **Not verified yet:** contrast of this exact composition in all 20 palette × surface combinations (the tests will assert it).
- **Motion:** none is added. The existing ripple and navigation transitions stay.

## 6. Surfaces, palettes and RTL

- **Surfaces:** canvas, elevated surface, soft card, border, text and status roles come from `MaterialTheme.yamora` and cover Clean Light, Warm Paper, Material Dark and AMOLED (preview 1). The default palette stays Indigo Slate; Indigo Mist and the other palettes work unchanged (preview 5).
- **RTL (Persian, Arabic):** the layout mirrors, the wordmark art stays left-to-right, workspace names keep `TextDirection.Content`, chevrons mirror (preview 3). Numerals stay Latin digits as the app shows them today.
- **Not verified:** on-device RTL and TalkBack behaviour; they are acceptance checks of the implementation PR.

## 7. Components to reuse, extend or add

| Component | Use on Home | Change |
|---|---|---|
| `YamoraCard` | Primary (Elevated), Reading and Smart Practice rows (Soft) | none |
| `YamoraPrimaryButton`, `YamoraSecondaryButton` | Start review, welcome Add a card, Add a card | none |
| `YamoraWordmark`, `YamoraBrandLockup` | top bar, welcome card | none |
| `YamoraStatusChip`, `YamoraFeedbackBanner`, `YamoraSectionHeader`, `YamoraProgressIndicator` | not used on Home | none |
| ~~`YamoraCircularProgress`~~ | **not built in B1** | none |
| Workspace chip, count tile, action row, caught-up panel, loading placeholder | screen-local composables | new, private to Home; promoted to shared components only if another screen needs them |
| `brandGradientColors()` | no longer used on Home | stays for other screens |

**New strings** (all ten locales: en, de, es, fr, tr, ja, ko, zh, ar, fa; translations need native review):
`home_reading_desc` ("Read texts and save new words"), `home_practice_desc` ("Adaptive drills from your own words",
consistent with the Smart Practice intro), `home_nothing_to_review` ("Nothing to review right now"), and the loading
state description. Existing strings are reused: Due, New, Start review, Add a card, the three headings and the welcome
texts. The progress strings (`home_daily_progress`, `home_reviews_today`, `home_day_streak`) are no longer used by Home;
the implementation PR checks whether Stats uses them and removes only strings that no screen uses.

## 8. What stays unchanged

The Due, New and has-cards data flows, the navigation callbacks (`onStartReview`, `onAddCard`, `onOpenWorkspace`,
`onOpenPractice`, `onOpenReading`), the daily new-card limit, scheduling and rating logic, the Room schema, storage
contracts, backup, offline-first behaviour, the Statistics screen and its data. In `HomeViewModel` the implementation
**removes** the now-unused reviews-today and streak flows (and `computeStatistics()` call) from Home; it adds no query.

## 9. Implementation plan (after final approval, one dedicated PR, Home only)

1. Home composables rebuilt on the Yamora components: wordmark, workspace chip, heading, primary card, Reading and Smart Practice rows, Add a card; remove the progress card and gradient.
2. State handling: due/new, caught up, empty workspace (single Add a card), general-study workspace, loading placeholders.
3. `HomeViewModel`: stop collecting reviews-today and streak; keep every other flow.
4. Strings in all ten locales; implement the `accentText` role and extend `TokensParityTest`, `ThemeContrastTest`, `SemanticContrastTest`.
5. Tests: unit tests for the state-selection function (due/new, caught up, empty, loading); Compose previews for the states, four surfaces, Persian/RTL and 200 % font scale; the existing CI and the instrumented smoke test.
6. Manual checks by the maintainer: Indigo Mist and Indigo Slate on all four surfaces, Persian and Arabic, 200 % font scale, TalkBack, small and large phones, navigation to every action.

Out of scope: other screens, dependencies, toolchain, statistics, analytics, any learning behaviour.

## 10. Decisions (revised)

Removed by the maintainer decision: the ring (old D2), the global-vs-workspace progress scope (D3), streak refresh (D4),
and ring animation (D10).

| ID | Question | Recommendation |
|---|---|---|
| D1 | Replace the top-bar globe button and the text label with the workspace chip (same action)? | Yes |
| D2 | Reading and Smart Practice as full-width rows (instead of two tiles)? | Yes |
| D3 | Caught-up state: success-tone panel with check icon and text, no disabled button, no zero counts? | Yes |
| D4 | In an empty workspace, the welcome card carries the only Add a card? | Yes |
| D5 | Placeholders instead of `0` while loading? | Yes |
| D6 | Approve the two description lines and "Nothing to review right now"? | Yes, wording adjustable |
| D7 | "Add a card" as a secondary (outlined) button? | Yes |
| D8 | Keep Latin digits in all locales as today? | Yes (localized numerals are a separate decision) |

## 11. Next step

On final approval, the implementation PR above. Until then nothing in the app changes.

## 12. Implementation notes (Phase B1 pull request)

Built exactly as approved (hierarchy, states, components, strings); the following points were settled during the work.

- **State model.** `HomeUiState(workspaceTitle, content)` with `HomeContent` = `Loading`, `EmptyWorkspace`, `Review(due, new)`, `CaughtUp`. The pure function `selectHomeContent` chooses the state and is unit-tested (`HomeStateSelectionTest`).
- **No stale counts.** Counts are tagged with the workspace (language pair) they were observed for; if they do not belong to the active workspace the state is `Loading`. The `stateIn` also uses `replayExpirationMillis = 0`, so after Home has been off screen long enough for collection to stop, the previous value is dropped and a returning Home never flashes an earlier workspace's title or numbers (a brief placeholder shows instead).
- **Data boundary.** `HomeViewModel` no longer collects reviews-today or the streak and no longer calls `computeStatistics()`. The Due, New and total flows, the daily new-card limit (`min(available, limit − studied today)`) and every repository are unchanged; no query, migration or calculation was added. Statistics is untouched (`observeReviewsToday` and `computeStatistics` are still used by their other callers).
- **Add a card** is shown for `Review` and `CaughtUp` only: not in an empty workspace (the welcome card carries it) and not while loading (it would otherwise appear and vanish).
- **Count tiles** sit side by side and stack vertically from system font scale 1.6 so numbers never clip at 200 %.
- **Reading** is shown in every workspace; its description ("Read texts and save new words") fits both modes because Reading's word lookup works in both. Smart Practice stays language-only.
- **Strings.** New in all ten locales: `home_reading_desc`, `home_practice_desc`, `home_nothing_to_review`, `home_loading`. The Persian texts are the maintainer-approved ones; the other eight are drafts that need native review. The now-unused `home_daily_progress`, `home_reviews_today` and `home_day_streak` were removed from all locales (no other screen used them).
- **`accentText`** is implemented (`YamoraColors.accentText`, `YamoraAccentText`, `primitive.color.accentText.*` and `semantic.*.accentText` in `tokens.json`) and asserted by `TokensParityTest` and `HomeContrastTest`; it is used for the workspace chip's mode label and icon, the small accent text on a soft card.
- **Removed from Home code:** the brand gradient (`brandGradientColors()` remains for other screens), the progress card, `LinearProgressIndicator`, Material `Card` / `ElevatedCard` / `Button` / `FilledTonalButton`.
- **Previews:** `ui/home/HomePreviews.kt` (Compose previews for all states, four surfaces, Teal and Terracotta on Warm Paper, Persian and Arabic RTL, 200 % font scale).

### 12.1 Visual refinement (after the maintainer's emulator test)

The first implementation needed scrolling to reach Add a card. The refinement makes Home compact without changing any
state, data, token, ViewModel or navigation behaviour:

| Element | First version | Refined (default font scale) |
|---|---|---|
| Header | top app bar (64 dp) + 8 dp + chip row below the wordmark | no top app bar; the wordmark and the workspace chip share one row; the chip stacks under the wordmark from font scale 1.3 so long names have room |
| Workspace chip | ~56 dp, one name line + mode line | min 48 dp (4 dp vertical padding); name up to two lines then ellipsis (nothing is cut at 130 % and above) |
| Heading | `headlineSmall` | unchanged |
| Primary card padding | 20 dp | 16 dp (the card token default) |
| Due / New tiles | ~100 dp, `displaySmall` numerals | ~78 dp, `headlineLarge` numerals; stack vertically from font scale 1.6 |
| Start review | 48 dp | 48 dp (min) |
| Reading / Smart Practice rows | ~80 dp | 72 dp min (12 dp vertical padding) |
| Add a card | 48 dp | 48 dp |
| Spacing between sections | 16 dp | 12 dp |
| Page padding | 16 dp | 16 dp (24 dp on wide layouts) |
| Welcome card lockup | 200 dp wide | 160 dp wide |
| Descriptions | "Read texts and save new words" / "Adaptive drills from your own words" | "Read and save new words" / "Drills from your own words", shortened in all ten locales |

Heights are design targets from the code; rows, chip and tiles grow with font scale and long text. No global token changed.
The two Persian descriptions were shortened too, so they differ from the maintainer-approved texts and **need approval**:
"خواندن متن و ذخیرهٔ واژه‌ها" (was "متن بخوانید و واژه‌های جدید را ذخیره کنید") and "تمرین با واژه‌های شما" (was
"تمرین‌های متناسب با واژه‌های شما"). "فعلاً کارتی برای مرور ندارید" and "در حال بارگذاری…" are unchanged.

### 12.2 Layout B (approved after the second emulator review)

The refined layout of §12.1 was not accepted. The maintainer chose **Alternative B, flat hero, grouped list**
(`HOME_LAYOUT_ALTERNATIVES.md`) and approved a Home-local correction of the duplicated system-bar insets.

| Element | Layout B as built |
|---|---|
| Wordmark | its own row, 40 dp tall (the wordmark art is ~22 dp), start-aligned (end-aligned in RTL, art stays LTR) |
| Workspace switcher | full-width soft row, min 48 dp; globe icon, name or language pair, swap icon; no mode subtitle (screen readers still hear the mode); one line for a normal pair, two lines then ellipsis for long names at default scale, never cut from font scale 1.3 |
| Contextual heading | removed (the `home_review_ready`, `home_caught_up` and `home_welcome_title` strings were removed from all ten locales, no other screen used them) |
| Hero | Due and New side by side directly on the page (no card, no tile backgrounds), a 1 dp divider, then Start review (48 dp, the one accent block); the empty workspace keeps the welcome card, the caught-up state keeps the success panel |
| Reading / Smart Practice | one shared soft card, two 64 dp rows separated by a hairline inset to the text start; Smart Practice only in language workspaces |
| Add a card | outlined button (48 dp), hidden in an empty workspace and while loading |
| Spacing | 16 dp between hero, grouped card and Add a card; 4 dp between the wordmark row and the switcher; 16 dp page gutter (24 dp on wide layouts); content capped at 640 dp |
| Insets | `Scaffold(contentWindowInsets = WindowInsets(0))` so Home does not re-apply the status-bar and navigation insets the app shell already applies; a horizontal display-cutout inset keeps content clear of a cutout beside it in landscape. `YamoraApp`, the NavHost and the other screens are unchanged; the wider issue is documented in `KNOWN_ISSUE_SYSTEM_INSETS.md` |
| Unchanged | `HomeViewModel`, `selectHomeContent`, all repositories, navigation destinations, tokens, dependencies, learning logic |

Verification evidence (real emulator screenshots, measured bounds, before and after): `screenshots/phase-b1/`.

### 12.3 Adaptive vertical spacing

On a physical Galaxy A73 5G layout B left a large empty band between Add a card and the bottom navigation. The vertical rhythm is
now adaptive, still layout B, still Home only (`ui/home/HomeSpacing.kt`, `HomeScreen.kt`):

- **Measured, not assumed.** Home measures its real viewport (what is left after the system bars and the bottom navigation, with the duplicated insets already removed) and the height of the content at the compact spacing; the difference is the spare height. Zero spare height gives exactly the compact layout; content taller than the viewport (small screens, large fonts) scrolls as before.
- **Bounded and spread across sections.** Spare height is handed out in proportion to a weight, each part limited by its own cap: top space +8, wordmark row 40 → up to 56, wordmark to switcher +8, switcher 48 → up to 56, switcher to hero +20, hero padding +10 each side, counts to Start review +8, Start review 48 → up to 52, hero to grouped surface +20, Reading / Smart Practice rows 64 → up to 80, grouped surface to Add a card +20, space under Add a card +12. At 80 dp of spare height the Due / New numerals step up from `headlineLarge` to the existing `displaySmall` role (+2 dp of line height).
- **Add a card moves toward the bottom navigation.** What is still left after all caps goes into the gap above Add a card, up to 64 dp. Anything beyond that (very tall screens) stays below Add a card; nothing is stretched without a bound and no filler is added.
- **Unchanged:** font sizes (no text shrinks), touch targets (all at least 48 dp), tokens, RTL, accessibility, navigation, `HomeViewModel`, learning logic, other screens. `HomeSpacingTest` covers the pure allocation (zero spare height = compact, never more than the spare height, caps, monotonic growth, one-row general-study workspaces, no Add button).
- **Not improved:** the empty workspace keeps its content in the upper part of tall screens (nothing to anchor, nothing added to fill space).

Evidence: `screenshots/phase-b1-adaptive/`.

### 12.4 Physical-device visual approval and completion

The maintainer tested the adaptive layout on a **physical Samsung Galaxy A73 5G** and **approved the visual result**. Recorded decisions:

- Layout B (flat hero, grouped list) stays, with the Home-local inset correction.
- The adaptive spacing algorithm and its caps (`ui/home/HomeSpacing.kt`) stay as they are.
- Typography, component sizes and the visual hierarchy stay as they are; no further visual refinement is required.
- No filler content is added and the empty-workspace layout is not changed (it keeps its content in the upper part of tall screens; nothing to anchor).
- The wider double-inset issue is documented separately in `KNOWN_ISSUE_SYSTEM_INSETS.md` and is **not** fixed in the app shell by Phase B1.

**Phase B1 is complete.** No other screen is redesigned until the maintainer and the team agree the next design direction. Remaining follow-ups that are not part of B1: native-speaker review of eight locales' new strings, approval of the two shortened Persian descriptions, and the global inset issue.
