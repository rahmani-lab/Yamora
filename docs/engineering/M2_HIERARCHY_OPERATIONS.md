# M2 (B2.7): Merge and Group Decks, Study this deck only, search-result actions, inline expansion without a depth limit: implementation report

**Status:** **implemented, under review; not merged.**
* The PR stays unmerged until the owner's device acceptance and explicit approval (owner, 2027-01-02).
* The CI results are in §7 and the device-acceptance package in §9.

**Sources:**
* the approved design, `docs/design/M2_DESIGN_PROPOSAL.md` (owner, 2027-01-02: D-1 to D-7, FU-4 option A, refinements
  R-1 to R-8);
* the roadmap's M2 section and acceptance criteria (`docs/design/PHASE1_RELEASE_ROADMAP.md`);
* the register rows 10, 11, 13 and 16 (`docs/design/UI_UX_ROADMAP.md` §8.7).

**Not in M2, as approved:**
* no schema change and no migration (Room schema v10, identity hash `734d51ef5a82612fcfe6c1ba8fd5cb9a`, unchanged);
* no dependency or toolchain change;
* no performance target or gate relaxed (X-1 to X-5 and D-9 stand as recorded);
* no M3b work.

---

## 1. What M2 delivers

| Requirement | Delivered | Where |
|---|---|---|
| **Merge and Group Decks** (row 13; R-1 to R-7) | A four-step flow over the Decks screen: **the operation first** (R-1), then the decks, then the form, then the exact preview. Entry points: Decks › More, a row's More, a focused view's header, a search result's More. | `DeckReorganization.kt` (planner), `DeckOperations.reorganize`, `DeckReorganizer`, `ui/decks/reorganize/` |
| **Study this deck only** (row 10) | A mixed deck's More (list, focused view, search result): "Study this deck only (12 cards here)". It opens `review?deckId=…&scope=direct`: the deck's own cards alone (`DeckScope.DIRECT`). The entry is disabled, with its reason, when nothing is due or new there. The session header names the deck, "this deck only". | `Routes.reviewDeckOnly`, `ReviewViewModel`, `DecksScreen.DeckMoreMenu` |
| **Deck actions from search results** (row 11) | Each result has a 48 dp More button ("More options for …") with the list's actions. Each action is guarded by `canOpenSearchResult`, as a tap on the result is. Search stays open, and its results refresh from the new snapshot. | `DeckSearchScreen`, `DecksScreen` |
| **Inline expansion without a fixed depth limit** (row 16; R-8) | Every deck expands inline at any depth, in the list and in focused views. The indentation is capped (3 steps; 1 at ≥ 130 % font). Rows beyond the cap show their level in a chip. TalkBack reads the **absolute** level in both views. There is no drill-in row any more. | `DeckTreeModel.rows`, `DecksScreen.DepthMarker` |
| **FU-4** (option A) | Rows with sub-decks read "170 cards in all". The markers read "12 here" and "3 sub-decks". Leaf rows are unchanged. | `deckMeta`, `DeckMarkers` |
| **Benchmarks** (D-4, D-5) | D-5: the deep-chain variant is **gated** with the existing target and gate. D-4: the reorganization timings are **reported**, not gated. | §6 |

### 1.1 Merge and Group, step by step

1. **The operation** (R-1). Merge decks ("Move the cards of several decks into one new deck…") or Group decks ("Put several
   decks, with everything in them, under one new deck…").
   * Next is disabled until one is chosen.
   * Choosing the other operation later clears the selection. The deck the flow was opened from is then selected again.
2. **The decks.**
   * The workspace's tree, expanded inline at any depth, with the list's capped indentation and level chips. While a
     query is typed, the matching decks are shown with their paths (the B2.4d index).
   * A checkbox on every row: the name toggles it, and the chevron expands.
   * **R-2, Merge mode:** a deck with both its own cards and sub-decks has **no preselected scope**. Two choices appear
     under it, "Only its own 12 cards" and "All 170 cards, including its 3 sub-decks". The selection bar says "Choose
     which cards to take from “…”", and Next stays disabled until one is chosen. A deck with only its own cards, or only
     sub-decks, has the one scope that applies, stated on the row.
   * **Group mode:** each selected deck "moves with its 3 sub-decks".
   * **Overlaps:** a deck inside a selected ancestor's subtree shows as checked and not changeable ("Included with
     “Book”"). It is counted once. Its own choice is kept for when the ancestor is cleared.
   * **The selection bar** is a polite live region, for example "3 decks selected · 182 cards".
3. **The form.**
   * The name, with the duplicate-name warning.
   * The place: "Top level", or "Inside another deck…", which opens the B2.5 picker. The picker leaves out the decks
     the operation would delete (Merge) or group (Group).
   * **Merge:** the source decks, an **explicit choice with no default**: "Keep every source deck", or "Delete the
     source decks left empty", with the R-4 explanation.
   * **R-3:** "Include the new deck in the daily review", on by default. Group states that the moved decks keep their
     own setting.
   * "Back up current data first", checked by default (D-3).
   * A refused plan is explained in the form, for example "The selected decks have no cards, so there is nothing to
     merge. No deck is created."
4. **The preview** (the confirmation).
   * Merge: "182 cards move into the new deck “Vocabulary (all)”, at the top level." Then each source with its path and
     scope, the covered decks ("… is included with …: its cards move once"), every deck to be deleted with its path, the
     kept decks and what they still hold, and the daily-review lines (including cards from decks not in the daily
     review).
   * Group: "The new deck “Languages” is created at the top level, and 3 decks move into it…". Then each moving deck
     with its former place, the covered decks, the former parents and what they keep, and the exclusions that stay.
   * **R-5:** "A recovery backup of your current data is saved first", with the warning that Undo also replaces later
     changes, including unrelated ones. Without a backup: "this can't be undone".
   * **Merge** or **Group** confirms.
5. **The result.**
   * The flow closes, and the new deck's place is expanded on the list.
   * The message ("Merged 182 cards into “…”." or "Grouped 3 decks under “…”.") offers **Undo** when a recovery backup
     was made. Undo uses the existing recovery-restore confirmation and progress (`DataOperationDialogs`).

**Stale protection:**
* If the decks changed between the preview and the confirmation, nothing is done. The fresh preview is shown with "The
  decks changed since the last preview. Here is the updated one." (the B2.5 `Stale` pattern).
* A restore, its Undo or a workspace switch closes the flow with a notice.

## 2. Decisions made in this PR (routine engineering, within the approved design)

| # | Decision | Why |
|---|---|---|
| I-1 | **The flow is a full-screen dialog of the Decks screen, owned by its ViewModel, instead of a separate navigation route** (the design's §2.3 said "its own route tagged with the workspace and dataset epoch"). The flow's state carries the workspace and dataset epoch it was opened in. It closes when either changes, and it is opened only from a state that passes `canOpenDeck` or `canOpenSearchResult`. | The same stale-screen protection as a tagged route, without a second copy of the list's model, index and snapshot pipeline. The B2.5 picker, proved on the device, uses the same full-screen pattern. The trade-off: a flow in progress is not restored after the process is killed. It then simply starts again, because nothing has changed before the confirmation. |
| I-2 | **The recovery backup is made inside the operation's write transaction,** after the recompute-and-compare and before the first change (the design's §2.7 said "before the transaction, as for imports"). | R-5 asks that the backup be exactly the pre-operation state. Made under the write lock, no other write can come between the backup and the operation. If the backup fails, the transaction rolls back and nothing changes (`RecoveryBackupFailed`). The data-operation slot (`DataOperations.Kind.REORGANIZE`) still serialises it with restores and imports (`Busy`). |
| I-3 | **The exclusions are part of the comparison.** The preview is planned with the daily-review exclusions as they are, and the commit plans again with the exclusions read at that moment. A changed exclusion therefore makes the preview stale (R-6). | R-6 lists the exclusion settings among the material aspects. |
| I-4 | **The new deck's daily-review setting is applied right after the commit** (a DataStore write, outside the database transaction). If that write fails, the deck exists and **is** in the daily review, and the result message says so. | Exclusions live in DataStore, not in the database. Failing safe means nothing is hidden from the daily review. |
| I-5 | **Merge with "delete emptied":** a selected deck is deleted only if, after the move, it has no cards and no sub-decks left. This is checked bottom-up over the selected scopes, **never** their parents, siblings or former parents (R-4). A deck that something outside the deletion still points to is refused (`SURVIVING_REFERENCE`), rather than orphaning it. | R-4; no missing parents (the B2.5 invariant). |
| I-6 | **A covered selection is counted once,** by the **outermost** selected ancestor taken with its sub-decks. The same rule holds in the UI's bar, the planner and the preview. | "No duplicate processing" (row 13). |
| I-7 | The drill-in strings (`deck_state_deeper`, `deck_action_open_named`) are removed from all ten locales. | No screen uses them any more (row 16). |
| I-8 | "Study this deck only" is offered on **mixed** decks only. For a leaf deck it would be the same as Study. | The design's §3. |
| I-9 | **The flow's screenshots are taken by their own class, `DeckReorganizeScreenshots`.** It hosts each variant in a view whose resources carry the locale and the font scale. | A dialog and a popup have windows of their own, which take their strings and their font size from the view they are shown from, not from composition overrides. The list's screenshot harness showed the flow, and a row's menu, in English at 100 % even in its Persian and 200 % variants. In the app both follow the platform's language and font size (`AppCompatDelegate.setApplicationLocales`, the system font scale). B2.5's picker test (`DestinationPickerInsetsTest`) uses the same technique. |
| I-10 | The selection rows and the scope choice count **every deck below** a deck ("Moves with its 8 sub-decks"), not only its children. The list's marker still counts its children ("2 sub-decks", B2.4). | What moves with a deck, or is included with it, is its whole subtree. |

## 3. Data safety

* **One write transaction** (`DeckOperations.reorganize`), in this order:
  1. the dataset check (`DatasetGeneration.checkCaller`);
  2. the same request planned again from fresh rows and the current exclusions, which must give an **equal** preview,
     else `Stale(fresh)`;
  3. the recovery backup, if requested;
  4. `beforeChanges()`, the last cancellation point;
  5. insert the new deck;
  6. Merge: move the planned cards, in chunks, with their count checked; then delete the planned decks, children first,
     each checked empty just before. Group: set each moving deck's parent;
  7. **invariants before the commit:**
     * no card left the workspace;
     * every moved card is in the new deck (Merge);
     * no loop through the new deck (Group);
     * every moving deck is below it (Group);
     * no more decks point at a missing parent than before.

  Any violation rolls everything back.
* **Preserved** (R-7):
  * card ids, contents, schedules, review logs, tags, card-tag rows and links;
  * every other table, row for row.

  Only a moved card's `deckId` (Merge) or a moved deck's `parentId` (Group) changes. Other workspaces are untouched.
  This is verified by comparing **every row of every table** before and after (`DeckReorganizationTest`).
* **Failure injection:** a failure after the backup, after the new deck, after the move and after the deletions (Merge
  and Group) leaves every row as it was. Cancellation before the first change changes nothing.
* **Recovery backup:** restoring it gives every row back (Undo). A failed backup (no space) changes nothing.
* **Concurrency:** the operation runs in the data-operation slot, so a bulk import, restore or recovery action in
  progress makes it `Busy` with nothing changed. A restore between the preview and the confirmation makes it `Stale`.

## 4. Inline expansion without a fixed depth limit (row 16, R-8)

* `DeckTreeModel.rows()` no longer has an inline limit. It still uses an explicit stack, in O(visible rows).
* `FontClass.indentCap` is 3 at normal font sizes and 1 at ≥ 130 %. Rows beyond the cap (`DeckRowUi.showsDepthMarker`)
  show a small tonal chip with their level (`DepthMarker`), which TalkBack does not read twice.
* Every row carries its absolute depth (`DeckRowUi.depth`). In a focused view the chip and "level N" count on from the
  focused deck's level, so they are the same as on the list.
* The guide lines stop at the cap, and the chip takes over. RTL is mirrored, as before.
* The B2.4 inline-limit decision is replaced. The tests that encoded it are rewritten to the new rule:
  `DeckTreeModelTest`, `DeckFocusStateTest`, `DecksUiStateTest`, `DeepReachabilityTest` (every deck reachable inline
  at both font classes, and every focused view complete), `DecksAcceptanceDataTest`, `DecksScreenStateTest`,
  `DecksScreenUiTest` and `DeckFocusScreenUiTest`.

## 5. Strings

* 84 strings and 14 plurals in ten locales.
* English is final. The other nine are drafts, with native review outstanding as in M1
  (`LOCALIZATION_REVIEW_OUTSTANDING.md`).
* Every format argument was checked to match across locales.
* The registry is kept with the acceptance package (`strings_m2.py`).

## 6. Performance (D-4, D-5)

* **D-5 (gated):** `DecksScreenReadyBenchmark#fiveThousandDecksDeepChains`, 5,000 decks in 100 chains 50 levels deep,
  collapsed and with every deck expanded (5,000 rows, 4,600 beyond the indentation cap).
  * The **same** target (≤ 300 ms screen ready on API 26) and the **same** gate (twice the target).
  * It joins the benchmark build's gated primary journeys: 3 compile states × 3 runs, next to the list and the focused
    view.
  * The gated B2.4 dataset (two levels) is unchanged.
* **D-4 (reported, not gated):** `DeckReorganizationBenchmark` measures, in the debug build:
  * the selection screen ready (5,000 rows, every deck selected): its state, then its frame composed in the open
    dialog, as after Next. Opening the dialog's window is reported separately, for context;
  * the preview (5,000 selected decks, 10,000 cards);
  * a merge of 10,000 cards that deletes 5,000 emptied decks;
  * a group of 250 decks, without and with its recovery backup.

  Each run checks its result.

The figures are in §7.

## 7. CI results

*(Filled in from the final runs.)*

## 8. Limitations and follow-ups

* The nine non-English translations need native review (as for M1).
* A flow in progress is not restored after the process is killed (I-1). Nothing has changed before the confirmation.
* FU-1 to FU-3 stay open, as recorded. FU-4 is resolved here (option A).

## 9. Physical-device acceptance

*(The consolidated package: §9 of the PR description.)*
