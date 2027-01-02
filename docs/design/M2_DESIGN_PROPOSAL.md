# M2 (B2.7): integrated design proposal — advanced deck operations, completing the hierarchy

**Status: approved by the owner on 2027-01-02 (OD-4)**, with decisions D-1 to D-7 (FU-4: option A) and the refinements
R-1 to R-8 in §0. They take precedence over the sections below where they differ.
* **Implementation:** one integrated PR and one consolidated device-acceptance cycle.
* **When:** after PR #78 is resolved and `main` is verified.
* **Merge:** kept unmerged until the owner's final device acceptance and explicit approval.
* **Not approved:** a schema migration, an unrelated dependency upgrade, a relaxed performance threshold, or M3b.

* **Base:** `main` after M3a (Kotlin 2.4.21, Room 2.7.2).
* **Roadmap:** `PHASE1_RELEASE_ROADMAP.md` §5, M2.
* **Sequence:** M3b stays pending until after M2.

**Scope** (one integrated milestone):

| Item | Source | Section |
|---|---|---|
| **Merge and Group Decks** (mandatory) | register row 13 | §2 |
| **Study this deck only** | register row 10 | §3 |
| **Deck actions from search results** | register row 11 | §4 |
| **Inline tree expansion without a fixed depth limit** (replaces the B2.4 inline-limit rule) | register row 16 (owner, 2027-01-01) | §5 |
| **FU-4:** direct versus subtree counts | `PHASE1_FOLLOW_UPS.md` | §6 |
| **The hierarchy's integration, migration and performance validation** (the approved B2.7 scope) | roadmap M2 | §7 |

**Not in M2:**
* subtree-aware Browse filtering (row 12, M4);
* a general Undo for deck operations (not required for 1.0, OD-11);
* any schema change (none is needed, §8);
* M3b.

**Decisions requested:** D-1 to D-7, in §11.

---

## 0. The owner's approval and refinements (2027-01-02)

**Approved:** D-1 to D-7 as recommended in §11, with **FU-4 option A**. The refinements:

| # | Refinement | How the design applies it |
|---|---|---|
| **R-1** | The user chooses **Merge or Group before deck selection** | The flow becomes: 1. choose the operation; 2. select decks, with controls matching that operation (the per-deck scope control in Merge mode only; in Group mode each selected deck is shown as moving with its sub-decks); 3. the form (name, place, source decks, daily review, backup); 4. the preview. Changing the operation goes back to step 1 and clears the selection. |
| **R-2** | **Mixed decks in Merge mode:** the direct-cards versus subtree scope is explicit and clear | A deck with both its own cards and sub-decks has **no preselected scope**. Its selection is incomplete, and **Next** is disabled, until one is chosen: "**Only its own 12 cards**" or "**All 170 cards, including its 3 sub-decks**". A deck with only its own cards, or only sub-decks, has one possible scope, stated on the row. |
| **R-3** | The new deck is **in the daily review by default, changeable before confirmation**; **Group preserves existing exclusions** | The form has a "**Include in the daily review**" switch (on by default) for the new deck, in both operations; the preview repeats it. In Group mode every moved deck keeps its own daily-review setting unchanged; only the new parent's is set by the switch. |
| **R-4** | **Never delete implicitly outside the selected scope**; **Merge with zero cards creates no deck** | "Delete the source decks left empty" considers **only** decks inside the explicitly selected scopes: a deck selected with its own cards, or a deck and its sub-decks selected with its subtree. It never considers their parents, siblings or other former parents. Group deletes nothing. The planner **refuses** a Merge whose selected cards total zero, so no empty deck is ever created. |
| **R-5** | **The recovery backup:** the operation is aborted if the backup fails; the backup is the actual pre-operation state; recovery-based Undo also reverts later unrelated changes | The backup and the operation run in the data-operation slot (`DataOperations`), as restore and import do, so no other bulk write runs between them. **If the backup fails, the operation is aborted and nothing changes.** After the backup, the write transaction checks that the dataset generation is still the backup's and the plan still equals the preview; otherwise it reports `Stale` and changes nothing. The backup is therefore exactly the state the operation started from. The result's **Undo** and the preview state that restoring it returns **all** learning data to that moment: "changes made after it, including unrelated ones, are replaced too", as for the existing restore-based Undo. |
| **R-6** | **Stale-preview equality covers every material, user-visible aspect** | The preview compared inside the transaction includes: every affected deck's id, **name and path** (ancestors); the selection with its scopes and the covered decks; the cards moved (ids); the moving decks and their old and new parents (Group); the new deck's name, place and **daily-review setting**; the affected decks' **exclusion settings**; the **deletion scope** (the decks to delete, in order, and each re-checked empty); and the dataset generation. Any difference returns `Stale(fresh)`. |
| **R-7** | **Verify the preservation** of card identities, contents, schedules, review history, tags, links and workspace integrity | Instrumented tests take a checksum of every card row (all columns except `deckId`, which Merge changes by design), schedules, review logs, tags and card-tag rows, and card links, before and after, with every count. They also check that no deck or card leaves the workspace, there are no missing parents, no loops and no foreign-key violations, and that other workspaces are untouched. This is done for Merge, Group, the stale and failure paths, and a recovery-backup Undo. |
| **R-8** | **Unlimited inline expansion in both the Decks list and the Focused View**, with capped indentation, clear depth markers, accessible controls and explicit navigation | §5 applies to both screens, which share `DeckTreeModel.rows()`. **In the Focused View the depth marker counts from the focused deck's level**, and the breadcrumb states the full path. Every row keeps its 48 dp chevron (state described to TalkBack), a name tap opening its focused view, and Study and More. TalkBack reads the level (the absolute level, in both views). Screenshot and UI tests cover both screens at 100/130/200 % in LTR and RTL. |

## 1. Principles carried over

Every new operation follows the pattern B2.5 proved on the device (`B2.5_HIERARCHY_MANAGEMENT.md`; `DeckOperations`):

1. **A pure planner** computes a precise preview on one snapshot of stored rows. It is JVM-testable, with no Room and
   no Android.
2. **The preview is exact**: which cards, which decks, which new deck and where, what is deleted. It is stamped with
   the dataset generation it was computed in.
3. **Confirmation runs one write transaction.** The transaction:
   * runs the dataset check;
   * recomputes the same plan from fresh rows;
   * proceeds only if that plan **equals** the preview, and otherwise returns `Stale(fresh plan)` with nothing written;
   * writes;
   * checks its invariants before committing: no deck points at a missing parent, the card count is unchanged, nothing
     leaves the workspace.

   A failure part-way rolls everything back.
4. **Nothing is deleted implicitly.** A deletion is an explicit choice that the preview names deck by deck.
5. **Card identities, schedules, review history, tags and links are preserved.** A card changes deck by its `deckId`
   only, as B2.2c's "move the cards" deletion already does.
6. **Stale-screen protection:** every screen state is tagged with its dataset epoch. A tap on a state kept from before
   a restore or its Undo is ignored (B2.4d, and M3a's search fix).
7. **Everything carries over from B2.4/B2.5:** 48 dp targets, TalkBack labels with level and scope, RTL, 100/130/200 %
   font, 360 × 640, light and dark, and all ten locales with plurals.

---

## 2. Merge and Group Decks (row 13)

### 2.1 What the two operations do

| | **Merge** | **Group** |
|---|---|---|
| What the user gets | **One new deck** holding the selected cards | **One new parent deck** holding the selected decks as sub-decks |
| Per selected deck | its **own cards**, or its **whole subtree's cards** (an explicit choice per deck) | the deck moves **with its whole hierarchy** |
| Cards | moved into the new deck: ids, schedules, history, tags and links kept | unchanged: they stay in their decks |
| The source decks | an **explicit choice** (§2.5): keep them all, or delete those left empty | moved under the new parent; nothing is deleted |
| Where the new deck goes | the top level, or under a chosen deck (§2.4) | the same |

### 2.2 Entry points

* **Decks → More** → "**Merge or group decks…**". It opens the selection screen with nothing selected.
* **A deck row's More** → "**Merge or group…**". It opens the same screen with that deck selected. The same entry
  appears in the focused view's header menu.

### 2.3 The selection screen

A full screen inside the Decks tab, with its own route tagged with the workspace and dataset epoch (as the focused
view). It shows the **active workspace** only; decks may be selected from any of its branches.
* **The top bar:** "Merge or group decks", Close, and a **search field** that uses the B2.4d search index. A selected
  deck stays selected while it is filtered out, and the summary still counts it.
* **The hierarchy:**
  * the same presentation model and rows as the Decks list, with **inline expansion at any depth** (§5);
  * each row has a **checkbox** (48 dp). The row's name toggles it, the chevron expands it, and there are no other
    row actions.
* **Per selected deck, in Merge mode:** a compact segmented control under the row:
  * **Its own cards** (shown only when it has some);
  * **With its sub-decks** (shown only when it has sub-decks);
  * the default is "With its sub-decks" when the deck has sub-decks. Both labels show their card counts, e.g. "12 here"
    and "170 with sub-decks".
* **The summary bar** (bottom, a polite live region), e.g. "3 decks selected · 182 cards". Its button, **Next**, is
  enabled when something is selected.
* **Selections that overlap:**
  * If an ancestor is selected "with its sub-decks", its descendants are covered. Their checkboxes show as checked and
    disabled, with "Included with *Unit 1*", and no card is counted twice.
  * A descendant selected before its ancestor is then also shown as covered, and its own choice is kept for when the
    ancestor is cleared.

### 2.4 The form: operation, name, place, source decks

A second step (a sheet or a page) with:
1. **Operation:** *Merge into one deck* or *Group under a new deck*. There is no default; the user chooses.
2. **The new deck's name** (required), with the existing duplicate-name warning ("A deck with this name is already
   here. Both will be kept.").
3. **Place:** *Top level*, or *Inside…*, which opens the B2.5 deck picker (`DeckDestinations`).
   * **Not offered:** a deck that this operation deletes (Merge with "delete emptied decks"), and in Group mode any
     selected deck or deck below one, since moving it under the new deck would form a loop.
   * The planner refuses both even if requested.
4. **Source decks** (Merge only, §2.5): an explicit choice, with no default.
5. **Back up current data first** (checked by default, D-3).

**Continue** computes the preview.

### 2.5 Merge: what happens to the source decks (explicit, no default)

* **Keep every source deck.** Their selected cards move out, and the decks stay, some of them empty.
* **Delete the source decks left empty.** A deck is deleted only if, after the move, it has **no cards left and no
  sub-decks left**. The check is bottom-up, so a subtree emptied completely is deleted whole.
  * The preview lists every deck to be deleted by name and path, and every selected deck that is kept because it still
    has content ("*Unit 2* is kept: 4 cards stay in it").
  * No card is ever deleted.

### 2.6 The preview (the confirmation)

The exact plan, before anything changes.

**Merge:**
* "**182 cards** move into the new deck **Vocabulary (all)**, at the top level." Their progress, schedules and
  history are kept.
* Per source deck: "12 from *Unit 1* (its own cards)", "170 from *Go for it! B1* (with its 3 sub-decks)".
* **Overlaps:** "*Unit 1* is included with *Go for it! B1*: its cards are moved once."
* **Deleted** (if chosen): "These decks will be deleted, empty: *Unit 1*, *Unit 2*, *Go for it! B1*." **Kept:**
  "*Unit 3* is kept: it still has 1 sub-deck."
* **Daily review** (D-2): "The new deck is in the daily review. 20 of these cards came from decks not in the daily
  review."

**Group:**
* "The new deck **Languages** is created at the top level, and **3 decks** move into it with everything below them
  (56 decks, 1,204 cards)."
* Each moving deck with its current place: "*Spanish* (from the top level)", "*French* (from *Old stuff*)".
* **Overlaps:** "*Verbs* is included with *Spanish*."
* **Former parents:** "*Old stuff* keeps its other content: 2 decks, 10 cards."

**Buttons:** **Merge** / **Group**, and **Cancel**. A stale preview is refused with "The decks changed since this
preview. Here is the updated one." The fresh preview is then shown again (B2.5's `Stale` pattern).

### 2.7 Execution (one write transaction, `DeckOperations.reorganize(preview)`)

1. **A recovery backup** of the current data, if chosen (D-3), made before the transaction, as for imports (M1). Its
   kind is `before-reorganize`, and the Recovery backups list shows it as "Before merging or grouping decks".
2. **The dataset check; the plan recomputed from fresh rows; equality with the preview**; otherwise `Stale`.
3. **Insert the new deck** in the chosen place.
4. **Merge:** move the planned cards into it (one `UPDATE … WHERE id IN (…)` per chunk, counts checked). **Group:**
   set each top selected deck's parent to the new deck.
5. **Merge with "delete emptied":** delete the planned decks, children before parents, each row once. Each is
   re-checked empty inside the transaction.
6. **Invariants before the commit:**
   * the number of decks pointing at a missing parent has not grown;
   * the workspace's card count is unchanged;
   * every moved card exists, in the new deck (Merge);
   * no loop (Group, `DeckForest.checkMove` on the result).

   A violation rolls back.
7. **The result:** "Merged 182 cards into *Vocabulary (all)*" or "Grouped 3 decks under *Languages*". The list shows
   the new deck expanded.
   * **Undo:** the result message offers it when a recovery backup was made, restoring that backup with the existing
     recovery-restore path and its confirmation.
   * The backup is also listed under Recovery backups.

**Cancellation:** honoured until the first change, as in `DeckOperations.writeTransaction`.

**Concurrency:** serialised by the write lock. It waits behind a bulk import or restore and then revalidates.

### 2.8 The planner (pure, JVM)

`DeckReorganizationPlanner.plan(decks, cardsByDeck, request, generation)` → `Ready(preview)` / `Refused(reason)`.

**The request:**
* `Merge(selections: Map<deckId, Scope>, name, parentId?, sources: Keep | DeleteEmptied)`;
* `Group(selected: Set<deckId>, name, parentId?)`.

**Its rules:**
* **Covered selections:** a selected deck inside another selected deck's SUBTREE scope (Merge) or subtree (Group) is
  covered, and is neither counted nor processed twice.
* **The cards:** the set union, in id order. The preview lists counts per source and the union's size.
* **Refusals:**
  * an empty selection;
  * a deck of another workspace;
  * a missing or foreign parent;
  * Group into its own subtree (a loop);
  * a parent that Merge would delete;
  * a blank name;
  * a selected deck inside a malformed part of the hierarchy (the B2.2c rule for destructive scopes on malformed
    data).
* **The preview's equality** covers the card ids (sorted), the decks to delete (ordered), the moving decks, the new
  deck's name and parent, and the generation.

### 2.9 Performance (the B2.4 targets apply; D-4)

* **The selection screen uses the list's model and index**, built once per snapshot.
* **Targets:**
  * screen ready ≤ 300 ms on API 26 for 5,000 decks, the B2.4 list target;
  * a preview for 5,000 selected decks and 10,000 cards ≤ 300 ms;
  * a reorganization of 10,000 cards ≤ 1 s, with no UI blocking (it runs off the main thread, with a progress state
    after 300 ms).
* **Reported** through `YamoraTestMetrics` on both APIs. Whether they gate is D-4.

---

## 3. Study this deck only (row 10)

* **Where:**
  * a deck row's More → "**Study this deck only**", shown when the deck has both its own cards and sub-decks (a mixed
    deck). For a leaf deck it would be the same as Study;
  * the same entry in the focused view's header menu.
* **How it works:**
  * The route gains a scope, `review?deckId=…&scope=direct`, and `ReviewViewModel` passes it to
    `ReviewRepository.buildQueue(…, scope = DeckScope.DIRECT)`. The repository supports this since B2.2b.
  * The queue is exactly the deck's own due cards, then new cards within the daily limit, and is unchanged otherwise.
* **Labels:**
  * the menu item: "Study this deck only (12 cards here)";
  * TalkBack: "Study *Unit 1* only, without its 3 sub-decks";
  * the session header names the deck, with "this deck only".
* **Disabled, with its reason,** when the deck's own queue is empty ("nothing to study here now"), as Study is.

---

## 4. Deck actions from search results (row 11)

* **Each search result gets a More button** (48 dp) with the list's actions:
  * Edit;
  * Add sub-deck;
  * Move to…;
  * Delete…;
  * Study this deck only (when it applies, §3);
  * Merge or group….
* **Safeguards:**
  * the same dialogs and previews as on the list, with the same planners and the same `Stale` handling;
  * every action is guarded by `canOpenSearchResult(latest, deckId)`, the check a tap on a result already passes, so a
    result kept from before a restore never acts on the deck that reuses its id.
* **Afterwards:**
  * search stays open with the same query;
  * the results refresh from the new snapshot, since the index is rebuilt per snapshot;
  * a deleted deck disappears from the results, and a moved deck shows its new path.
* **Accessibility:** the result's TalkBack label gains "More actions for *Vocabulary*".

---

## 5. Inline expansion without a fixed depth limit (row 16): the new rule

**The B2.4 rule it replaces** (`B2.4_RECURSIVE_DECKS_PROPOSAL.md` §3.3): "Indentation is at most 3 inline levels (1
at ≥ 130 %), and deeper decks drill in."

**The new rule: cap the indentation, not the navigation depth.**
1. **Every deck with sub-decks expands inline, at any depth.** The drill-in chevron below the limit (`RowLead.DRILL`)
   is removed from the list and from focused views.
2. **The indentation** grows by one 16 dp step per level up to a cap, then stays there:
   * 3 steps at normal font sizes;
   * 1 step at ≥ 130 %, as today.
3. **Rows beyond the cap show a depth marker** before the name: a small tonal chip with the level number ("5"), so
   siblings and children stay distinguishable where indentation no longer grows. The parent's guide line also stops at
   the cap, and the chip takes over.
4. **TalkBack already reads each row's level** ("level 5", B2.4b); this is unchanged and now applies at every depth.
   The chip itself is not read twice.
5. **Focused views stay available by explicit deck selection:** tapping a deck's name opens its focused view
   (B2.4c), with breadcrumbs, as today.
6. **Expand all** expands every level. Collapse all, the remembered expansion (per workspace and epoch) and pruning are
   unchanged.
7. **RTL:** the indentation and the chip are mirrored (start padding), as the current rows.
8. **Deck operations** work on every row at any depth. They already do in focused views; the list now shows the same
   rows.

**Performance:** `DeckTreeModel.rows()` stays O(visible rows), with no recursion (an explicit stack, as today).
* **Unchanged:** the gated B2.4 benchmark dataset (250 books × 19 units) is only two levels deep, so its figures do
  not change.
* **For row 16's acceptance ("the B2.4 list targets and gates are met with the deep chains expanded"), a deep-chain
  variant is added** to the same benchmark journeys: 5,000 decks including chains 50 levels deep, every deck expanded.
  It is measured against the **same** target (≤ 300 ms screen ready on API 26) and the **same** gate (600 ms). The
  gate values are unchanged; whether the new variant gates is D-5.

---

## 6. FU-4: direct versus subtree counts

**Today:**
* the meta line shows the **subtree** counts ("170 cards · 21 due · 36 new");
* the M1 markers show the **deck's own** cards and its sub-deck count as icons with numbers (a cards icon and 12, a
  folder and 3);
* TalkBack spells both out, but sighted users must know what the icons mean.

**Options (D-6):**

| | What changes | Cost |
|---|---|---|
| **A (recommended)** | On rows with sub-decks, the meta line reads "**170 cards in all** · 21 due · 36 new". On mixed rows, the markers gain words: "**12 here** · **3 sub-decks**". Leaf rows are unchanged ("48 cards · 7 due"). The focused view's header already says "12 cards in this deck · 3 sub-decks". | new strings in 10 locales; slightly longer rows at 200 % font (checked) |
| B | The icons are kept, and a one-time tip explains them (in the B2.4 tip style). | no row change; less clear |

---

## 7. Hierarchy validation (the approved B2.7 scope)

**Large datasets:**
* The existing performance targets and gates are met on the 5,000-deck dataset and on the deep-chain variant (§5).
* Merge and Group are run on 5,000 decks and 10,000 cards, and checked with the checksums below.

**Integrity:**
* after every merge or group in the tests: the card count, and a checksum of every (card id, schedule, review logs)
  before and after;
* no missing parents and no loops;
* foreign keys intact.

**Concurrency and datasets:**
* a restore, Undo or recovery restore while the selection screen, the form or the preview is open: stale, refused;
* a confirmation queued behind a restore: refused;
* cancellation before the first change: nothing happens.

**Migration:**
* from v10: unchanged, since there is no schema change;
* every historical migration test stays green.

**Device acceptance:**
* the B2.5 synthetic data, plus a **merge-and-group dataset**: overlapping selections, deep chains, excluded decks,
  decks left empty, and decks that keep content;
* an in-place update only, with the owner's data backed up and restored at the end (as M1 and M3a).

---

## 8. Data model and schema

* **No schema change.** Database v10 and `10.json` are unchanged.
* **The writes:**
  * Merge: insert one deck, update cards' `deckId`, delete decks;
  * Group: insert one deck, update decks' `parentId`.

  All are existing column writes under the existing parent key (`NO ACTION`).
* **Recovery backups** gain one operation kind, `before-reorganize` (D-3). Older backup files are read as before, and
  the new kind appears only in new files.
* **Exclusions and expansion state:** the preferences of deleted decks are ignored and pruned as today. The new deck
  starts in the daily review (D-2).

---

## 9. Acceptance criteria (the roadmap's M2 list, mapped to tests)

**Merge and Group Decks:**
* an ancestor selected with its descendants processes each card exactly once (planner JVM tests; instrumented
  checksums);
* card ids, schedules and review logs are unchanged (counts and checksums);
* the source decks' disposition is explicit, and nothing is deleted implicitly (UI test: Continue is disabled until
  chosen; planner: only emptied decks);
* the preview equals the result, and a stale preview is refused (equality tests; restore-during-preview tests);
* execution is atomic, and an interruption leaves the data unchanged (failure injection at each step; cancellation
  before the first change);
* the top-level or nested target and the new deck's name are respected.

**Study this deck only:** the session holds exactly the deck's own cards (`DeckScope.DIRECT`), and its counts match (an
instrumented queue test and a ViewModel test).

**Actions from search results:**
* the same previews, guards and stale protection as on the list;
* the results refresh afterwards;
* a stale result's action is ignored.

**Inline expansion (row 16):**
* a chain deeper than the former limit expands inline, at every level;
* the indentation stops at its cap, at 100 %, 130 % and 200 % font and in RTL (screenshot tests);
* the focused view still opens by name;
* the B2.4 list targets and gates are met with the deep chains expanded;
* TalkBack reads each row's level;
* every deck operation works on rows below the former limit.

**FU-4:** as approved (D-6), in all ten locales, checked at 200 % font.

**Hierarchy validation:** as §7.

**The rules kept:**
* all B2.4/B2.5 screenshot sets regenerated and compared; only the intended differences (§5, §6);
* every existing test passes;
* every performance target, gate and exception (X-1 to X-5, D-9) unchanged.

---

## 10. Implementation plan (one integrated PR, one device-acceptance cycle)

1. The reorganization planner (pure Kotlin) and its JVM tests: selections, coverage, refusals, equality.
2. `DeckOperations.previewReorganization` and `reorganize` (the transaction, invariants, `Stale`), with instrumented
   tests (atomicity, failure injection, checksums, restore races, cancellation).
3. The recovery-backup kind and the result and Last operation wording (if D-3 is approved).
4. The selection screen, the form and the preview (ViewModel, routes with epochs, UI), with UI and screenshot tests.
5. Study this deck only: the route scope, the menu entries and the queue tests.
6. Search-result actions.
7. The inline rule (§5): `DeckTreeModel` and the rows, the depth chip, and screenshots at 100/130/200 % in LTR and RTL.
8. FU-4 as approved.
9. Strings in the ten locales, with plurals.
10. Benchmarks: the deep-chain variant, and the reorganization and preview timings. The Baseline Profile is
    regenerated for the new screens.
11. The implementation report and one consolidated device-acceptance package.

**Estimated size:** larger than B2.5 and close to M1.

## 11. Decisions requested from the owner

| # | Decision | Recommendation |
|---|---|---|
| **D-1** | In **Group** mode, each selected deck moves **with its whole hierarchy**, as row 13 says. The per-deck "own cards / with its sub-decks" choice applies to **Merge** only. Row 13 asks for that choice "per selected deck"; this reading limits it to Merge, where it changes which cards move. | Approve |
| **D-2** | **The new deck starts in the daily review**, whatever the sources' exclusions. The preview states how many cards came from excluded decks. The alternative: it inherits "not in daily review" when every source was excluded. | Approve (predictable; shown before confirming) |
| **D-3** | **A recovery backup before Merge and Group** ("Back up current data first", checked by default), like imports in M1. It is listed as "Before merging or grouping decks", and the result message offers it as Undo. It adds one recovery-backup kind. | Approve (there is no general Undo, OD-11; this is the recovery safeguard OD-11 keeps) |
| **D-4** | **The selection screen and the reorganization timings** (§2.9) are **measured and reported**, not gated, in M2. Gating them later would be a new gate, which needs approval. | Approve |
| **D-5** | **The deep-chain variant** (§5) joins the **gated** primary benchmark journeys, with the **existing** target and gate values. This is how the roadmap's "the B2.4 list targets and gates are met with the deep chains expanded" is checked on every run. | Approve |
| **D-6** | **FU-4:** option A (words: "in all", "here", "sub-decks") or B (a tip). | A |
| **D-7** | **Entry points:** Decks → More, a deck's More and the focused view's header (§2.2). No floating button, as B2.4 decided. | Approve |

## 12. Risks

| Risk | Mitigation |
|---|---|
| **A large reorganization** (10,000 cards) holds the write lock for a noticeable time | Chunked updates in one transaction; a progress state; measured (§2.9); cancellation before the first change |
| **Users misread Merge and Group** | The operation is chosen explicitly (no default); the preview names every deck and the new deck's place; a recovery backup by default (D-3) |
| **Deep trees at 200 % font** | The indentation cap of 1 plus the depth chip; screenshot tests at 200 % in LTR and RTL; device check |
| **The inline change alters familiar screens** | Only rows below the former limit change. The gated dataset is unaffected (two levels), and the deep-chain variant is added (D-5) |
| **Localization length** (FU-4 A, new dialogs) | Plurals in all ten locales; checked at 200 % and 360 × 640 |
