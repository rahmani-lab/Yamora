# Yamora: Phase B2, Decks screen: audit and design proposal

**Status:** decisions recorded 2026-12-07 (see §8 and `HIERARCHICAL_DECKS_CONSULTATION.md` §11). The two-level implementation plan in §7 is **superseded**: the Decks screen is built as the recursive Calm List in phase B2.4. **Nothing is implemented by this document.** Design exploration and documentation only: no change to Home, the learning
algorithms, the ViewModels, the database schema, storage contracts, dependencies, the navigation shell or the Lexico repository, and no new
feature is introduced without approval (items that would be new are marked **needs approval**).

**What the images are.** `screenshots/phase-b2-audit/` holds **actual screenshots of the current app** (real Compose, real navigation shell and
bottom bar, real database holding realistic sample decks, API 36 emulator, measured bounds included). `previews/decks/` holds **conceptual
mockups** (HTML/CSS at true dp scale from `tokens.json`, not Compose renders). The mockups use the same sample data as the screenshots, so
every "before and after" pair shows the same decks. The comparison sheets say which row is which.

## 0. Outstanding items

| Item | Answer |
|---|---|
| Remaining Dependabot alert | **#55**, `org.jetbrains.kotlin:kotlin-gradle-plugin` (Maven, direct, `settings.gradle.kts`), severity **medium**, advisory **GHSA-r937-wjx7-w2jp** / **CVE-2026-53914** ("Unsafe Deserialization in Kotlin Build Cache Enables Code Execution"), vulnerable range `< 2.4.20-Beta1`, first patched `2.4.20-Beta1`, opened 2026-12-04. It is the one alert kept open on purpose (build-time only, Kotlin migration deferred; mitigations in `docs/maintenance/INFRASTRUCTURE_CLOSURE.md`). No other alert is open. |
| Persian descriptions for approval | Side by side in [`LOCALIZATION_REVIEW_OUTSTANDING.md`](LOCALIZATION_REVIEW_OUTSTANDING.md) §1: Reading `متن بخوانید و واژه‌های جدید را ذخیره کنید` (approved) vs `خواندن متن و ذخیرهٔ واژه‌ها` (shortened, currently in the app); Smart Practice `تمرین‌های متناسب با واژه‌های شما` (approved) vs `تمرین با واژه‌های شما` (shortened, currently in the app). |
| Remaining localization reviews | Documented as outstanding in the same file: eight locales (`de`, `es`, `fr`, `tr`, `ja`, `ko`, `zh`, `ar`) of the four Home strings are drafts awaiting native review. |
| Global double system-bar inset | Preserved as a separate, properly scoped issue: [`KNOWN_ISSUE_SYSTEM_INSETS.md`](KNOWN_ISSUE_SYSTEM_INSETS.md). The audit below confirms it on the Decks screen (§2). Not fixed here; the shell stays untouched. |
| Home | Not reopened. |

## 1. Sources reviewed

`ui/decks/DecksScreen.kt`, `DecksViewModel.kt` (`DeckGroup`), `data/local/projection/DeckStats.kt`, `DeckDao` (`observeDeckStats`), `DeckEntity` (documents a shallow two-level
hierarchy), `DeckRepository` (create, update, delete, promote), `ui/components/EmptyState.kt` and `Chips.kt` (`Pill`), `ui/settings/DeckTree.kt` (the Study-decks tree, which supports any depth),
the `deck_*` / `decks_*` strings, the Phase A tokens and shared components, and the approved Home design. Dynamic evidence: the emulator run described above (sizes 411 × 914 and 360 × 640 dp,
3-button and gesture navigation, light, dark, Persian RTL, font 130 % and 200 %).

## 2. The current Decks screen

**Structure.** A Material `TopAppBar` titled "Decks", a `LazyColumn` of cards, newest first (`createdAt DESC`, no other order), and a floating action button ("New deck"). A top-level deck without
lessons is a **deck card**; a top-level deck with lessons is a **book card**. The model is two levels: a book has lessons (`parentId`), a lesson cannot have lessons (the overflow menu offers "Add lesson" only on top-level decks).

| Element | What it contains today | What each control does (to be preserved) |
|---|---|---|
| Deck card | name (`titleMedium`), optional description, three count pills (total / due / new), a progress bar, "x of y learned", a full-width outlined **Study** button, an overflow menu | tap card = open the deck (Browse); Study = review this deck; overflow = Edit, Add lesson, Export, Delete |
| Book card | an unlabeled expand chevron, name, "n lessons", the combined pills, a progress bar, a full-width filled **Study all** button, an overflow menu; **no description** | tap the title area = open the book; chevron = expand or collapse; Study all = review the book and its lessons; overflow = Edit, Add lesson, Export, Delete (everything / keep lessons) |
| Lesson (when expanded) | a nested card: name, due and new pills, progress bar, outlined **Study** button, overflow (Edit, Export, Delete) | tap = open the lesson; Study = review it |
| Empty state | the shared `EmptyState` (tonal disc, "No decks yet", one sentence, a "New deck" button) **and** the FAB | New deck = create a deck |

## 3. Findings

Evidence: actual screenshots (`screenshots/phase-b2-audit/01…05`), measured bounds (`measured/`), the source. Severity: **H** harms use, **M** noticeable, **L** polish.

| # | Finding | Evidence | Sev |
|---|---|---|---|
| F1 | **Information density is very low.** A plain deck card is about 218 dp tall, a collapsed book about 195 dp; on a 411 × 914 dp phone only **about 2.4 decks fit** in the list's 577 dp. Seven sample decks need several screens; an expanded 4-lesson book alone is about 600 dp. | `01-actual-411x914-states.png`, `measured/` | H |
| F2 | **Repeated heavy actions.** Every deck, book and lesson carries a full-width 48 dp Study button, so the screen reads as a stack of identical buttons and the primary action has no emphasis. | `01-…` | H |
| F3 | **Containers inside containers.** An expanded book is a card (container 1) holding lesson cards (container 2) each with pills and a button; a connector line adds a third visual layer. | `…-book-expanded` | M |
| F4 | **Redundant and noisy counts.** Three pills plus a "x of y learned" line plus a progress bar say overlapping things; empty decks show "0 total / 0 due / 0 new / 0 of 0 learned". | `…populated-top` (Travel phrases) | M |
| F5 | **Inconsistent behaviour and content.** Tapping a deck card opens it, but on a book only the title area is tappable; books never show their description; lessons have no "learned" line while decks do. | source | M |
| F6 | **The floating action button covers content.** It sits over the last card's Study button; the list has no bottom padding to clear it. In the empty state it duplicates the "New deck" button. | `…populated-scroll1`, `…-empty` | H |
| F7 | **Double system-bar inset** (known issue): the "Decks" title sits 64.7 dp below the status bar (title top 113.5 dp, status bar 48.8 dp) and the list starts 161.5 dp from the top, so the app bar region consumes a large share of a small screen. | `measured/`, `KNOWN_ISSUE_SYSTEM_INSETS.md` | M |
| F8 | **Large fonts break the cards.** At 200 % on 360 × 640 dp the "6 new" pill wraps letter by letter ("ne / w"), the FAB covers "Study all", and only one card header is visible. | `04-actual-360x640-variants.png` | H |
| F9 | **Accessibility gaps.** The expand/collapse chevron has no label (`contentDescription = null`) and no state description; the Study buttons are not named (a screen reader hears "Study" repeated for every deck); pills carry no grouping semantics. | source, measured tree | H |
| F10 | **A third nesting level is invisible.** `DeckGroup` shows only a book and its direct lessons. Decks deeper than that (reachable through import or bundle data, supported by the Study-decks tree and by backup) do not appear on this screen at all. "Delete book and lessons" removes only direct children. | source (`DecksViewModel.buildGroups`, `DeckRepository`) | M (data visibility) |
| F11 | **An "empty" flash while loading.** `groups` starts as an empty list, so the empty state can show for a moment before the decks arrive (no loading state). | source (`stateIn(..., emptyList())`) | M |
| F12 | **Wording.** "1 lessons" (no plural handling); long deck names and descriptions wrap without a limit (a 100-character name takes three to four lines plus its description). | `…populated-top`, strings | L |
| F13 | **Not on the design system.** Material `Card` / `Button` / `Pill` with hard-coded 8, 10, 12, 16 dp values; none of the Phase A tokens or Yamora components. | source | M |
| F14 | **State is not kept.** The expanded books are `remember`ed, so they collapse when the user leaves the tab or rotates. | source | L |
| ✓ | Working well: 48 dp targets for every icon button, RTL handled (the connector line mirrors), existing strings localized in all ten locales, confirmations for destructive actions, the overflow menu content. | measured, source | |

## 4. Design direction

**Decks is a content-management screen: a calm, scannable list of things the user owns.** The Home screen is about one decision (study now); Decks is about finding, comparing and managing many decks.
So the layout is a **dense but breathable list**, not a hero plus actions: each deck is one soft card, rows rather than stacked blocks, one consistent control set, and the same Modern Premium tokens (soft cards with a hairline,
accent only for the actions and for the "due" signal, no nested cards, no shadows, no gradients).

### 4.1 Recommended concept A: "Calm list"

(Images: `previews/decks/sheet-A1…A4`, `before-after-411x914.png`, `before-after-360x640.png`.)

- **Header:** a compact row with the title "Decks" and an outlined **New deck** button (48 dp), replacing the top app bar and the FAB. In an empty workspace the header shows the title only and the empty state carries the one "New deck" action (no duplicate).
- **Deck card (one soft card per top-level deck):** title (`titleMedium`, two lines then ellipsis, full text at large font), optional description (`bodySmall`, two lines), one meta line **"120 total · 14 due · 8 new"** with the due count in the accent colour and zero due or new omitted, and a thin 4 dp progress bar ("x of y learned" is read by screen readers). At the end of the row: a 48 dp **Study** button (tonal accent circle, play icon, labelled "Study <deck name>") and the overflow menu. Tapping the card opens the deck, as today. About **84 to 110 dp** tall instead of 218 dp.
- **Book card:** the same card with an expand chevron at the start (labelled, with an expanded state), the book's description (new: today it is hidden), the lesson count plus combined counts in the meta line, **Study all** as the same tonal play button, and the whole header row opens the book (consistent with decks). Expanded, the lessons are **flat rows inside the same card**, separated by hairlines and indented to the title: name, meta line, play button, overflow. No nested cards, about 56 to 64 dp per lesson instead of about 150 dp.
- **Empty state:** a Yamora-style block (tonal icon tile, title, one sentence, one primary "New deck" button), local to Decks, not the shared `EmptyState` (other screens keep it).
- **Insets:** the custom header replaces the `TopAppBar`, and Decks applies the same Home-local correction (`contentWindowInsets = 0`) so the duplicated system-bar insets disappear on this screen only; the navigation shell and the other screens are not touched.
- **Density result** (same sample data, 411 × 914 dp): about **6 of the 7 decks are visible at once** (the real screen shows about 2.4); an expanded book with four lessons fits on one screen.

### 4.2 Alternative B: flat tree (needs approval)

(Image: `previews/decks/sheet-B-tree.png`.) One grouped surface listing every deck as a row with indentation guides, any depth, a third level visible. It solves F10 but **adds a capability** (showing and managing decks deeper than two levels, and making "Add lesson" available on lessons) that the current product does not offer, and it changes how books read (no card per book). **Recommendation: not now.** Keep the two-level model of the `DeckEntity` contract, ship concept A, and decide separately whether deeper nesting becomes a feature; if it does, B's row anatomy is the intended extension (concept A's lesson row is already the same row).

## 5. Responsive and adaptive behaviour

| Situation | Behaviour |
|---|---|
| Narrow phone (360 dp) | one column, 16 dp gutter; the play and overflow buttons keep 48 dp; titles use the remaining width (about 190 dp) and wrap to two lines |
| Tall phone (411 × 914 dp) | more decks per screen; no stretching or filler; the list simply scrolls less |
| Small phone (360 × 640 dp) | the header is 56 dp; about 4 decks per screen (`previews/decks/sheet-A2-360x640-small.png`) |
| Font 130 % and above | the header action moves under the title at full width; meta lines wrap; title lines are no longer limited; buttons stay 48 dp and are never scaled with text |
| Tablet or unfolded (≥ 600 dp) | content width capped (about 840 dp); two columns of cards (adaptive grid, minimum card width about 320 dp); an expanded book spans one card |
| Landscape | same rules by width; display-cutout inset handled locally as on Home |
| Long names and descriptions | two lines then ellipsis at default font; complete text at large fonts and in the screen reader |
| RTL (Persian, Arabic) | the row mirrors (chevron and connector at the start, play and overflow at the end); numerals stay Latin; deck names use content direction (`previews/decks/sheet-A3-dark-rtl.png`) |
| Light and dark | soft card on the canvas; accent used for play buttons and the due count; contrast asserted for the new pairs in all 20 palette and surface combinations |

## 6. Accessibility

- Every interactive element at least 48 dp (rows are 56 dp or more); the card is one merged node ("German A1, 4 lessons, 110 total, 10 due, 6 new") with a "learned 104 of 110" state description on the bar.
- Study buttons are named "Study <name>"; the chevron says "Expand" or "Collapse" with its state; the overflow keeps "More options" (name the deck in its description).
- No information by colour alone: "due" is a labelled count (bold text) as well as accent-coloured.
- Reading order follows the visual order; the header action precedes the list; the empty state exposes its single action.
- 200 % font: nothing is clipped or truncated at that size and nothing overlaps (the FAB, which covered content, is gone).
- Focus and keyboard: row, chevron, play and overflow are separate focus stops in that order.

## 7. Implementation plan (superseded — see `HIERARCHICAL_DECKS_CONSULTATION.md` §11.3, phases B2.0–B2.7)

1. Decks composables on the Phase A tokens and shared components (`YamoraCard` Soft, `YamoraSecondaryButton`, status roles): header, deck card, book group with flat lesson rows, meta line, thin progress, tonal play button, Decks-local empty state. No change to `DecksViewModel`, `DeckGroup`, `DeckStats`, the DAO or any repository; the dialogs, the export flow and the overflow menu content stay.
2. Local inset correction (`contentWindowInsets = 0`) and a content-width cap; the navigation shell is not touched.
3. Pure helper for the meta line (which parts show, zero handling) with unit tests; contrast tests for the new colour pairs; localization completeness test for the new strings.
4. Strings: **two new** (`deck_expand`, `deck_collapse`) in all ten locales; optionally plurals for "lesson(s)" (**needs approval**, see D7). Everything else reuses existing strings.
5. Compose previews for every state (empty, populated, expanded, long names, 12 lessons, dark, RTL, 130 % and 200 %), then real emulator screenshots with measured bounds on 360 × 640, 360 × 800, 393 × 851 and 411 × 914 dp, gesture and 3-button navigation, and before and after pairs.
6. Maintainer manual validation on the Galaxy A73 5G.

## 8. Decisions (recorded 2026-12-07)

| ID | Question | Recommendation | Decision |
|---|---|---|---|
| D1 | Replace the FAB with a header "New deck" button (empty state keeps its single CTA)? | Yes | Approved |
| D2 | Replace the full-width Study / Study all buttons with a labelled 48 dp tonal play button per row? | Yes | Approved |
| D3 | One meta line plus a thin progress bar instead of pills, the "learned" line and the bar's text (zero due and new omitted)? | Yes | Approved |
| D4 | One container per top-level deck; lessons as flat rows inside it? | Yes | Approved |
| D5 | Show a book's description (hidden today) and make the whole book header open the book? | Yes | Approved |
| D6 | Keep expanded books across navigation and rotation? | Yes | Approved |
| D7 | Add plural forms for "lesson(s)" (fixes "1 lessons"; new strings in ten locales)? | Yes, with the two chevron strings in the same string batch | Approved |
| D8 | Alternative B (flat tree, any depth) now? | No: keep the two-level model; revisit as a feature | **Revised: recursive hierarchy is mandatory** (any depth; see the consultation) |
| D9 | Add a loading state so the empty state does not flash (needs a one-line `DecksViewModel` initial state change)? | Yes, but only if you accept touching the ViewModel; otherwise skip | Approved, limited to correct loading-state handling |
| D10 | Apply the Home-local inset correction to Decks (shell untouched)? | Yes | Approved (Decks-local inset correction) |

D11–D15 (subtree Study and aggregated counts; bounded indentation with drill-in; breadcrumb focus navigation; delete dialog with counts and two modes; path-labelled pickers and subtree Browse filter) are defined in `HIERARCHICAL_DECKS_CONSULTATION.md` §9 and approved in principle, subject to implementation and device validation.

## 9. Unchanged by this proposal

Deck hierarchy and the two-level contract, every management operation (create, edit, add lesson, export, delete variants), study entry points, the Browse and Review navigation, learning algorithms, ViewModels,
database schema, storage and backup contracts, dependencies, the navigation shell, Home, and all other screens.

## 10. Not verified

The mockups are conceptual (not Compose); real-device behaviour of the redesign, TalkBack and tablets are not verified; the audit screenshots come from one emulator image with emulated screen sizes (narrow sizes have taller status
bars than most real phones). Sample data (names and counts) is illustrative.
