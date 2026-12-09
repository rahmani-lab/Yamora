# B2.2 — Subtree-aware repository operations

Phase **B2.2** of the hierarchical deck system wires the B2.1 engine (`TREE_DOMAIN_ENGINE.md`) into the data layer.
It follows the integration plan in that document's §7. The production database stays at v9: there is no migration,
no foreign key and no persistent repair. Decks and Home are not redesigned, and no new arbitrary-depth action is
exposed in the UI.

## 1. Division into pull requests

| PR | Contents | Defects |
|---|---|---|
| **B2.2a** (this document's §2–§4) | Domain-to-data mapping; snapshots built off the main thread; **one hierarchy semantics in SQL and in the engine** (the recursive subtree query); replacing the recursive helpers; export scope; refusing files that repeat a deck id | HD-13, HD-14 (tree part); new HD-16 recorded |
| **B2.2b** (§4) | Study scope: the whole subtree by default, "this deck only" as an option. Queue queries move from deck-id lists to the recursive query. Subtree and direct counts from one grouped query, aggregated with `rollUp`. Progress from counts. Large exclusion lists | HD-02 (data part), HD-03, HD-12 |
| **B2.2c** (§5) | Create and move validation. Atomic subtree deletion, and deletion that keeps the sub-decks: both with a preview and with stale confirmations rejected. A rule for refusing destructive scopes on malformed data. Concurrency and rollback tests. A compatibility review of today's deletion dialogs before any change to their meaning | HD-04, HD-05, HD-06, HD-07 |

The suggested boundaries are kept, with two adjustments:

1. **Creation validation (HD-07) moves to B2.2c,** so that every mutation and its transactional revalidation are
   reviewed together.
2. **B2.2a refuses files that repeat a deck id.** The B2.1 review ruled that the engine's first-wins rule must never
   become a silent deduplication policy for imported data. The import preview is now built on the engine, so this
   refusal must arrive with it.

**Why this order.**
- B2.2b and B2.2c both rely on one definition of "the decks below this deck". That definition is proved identical in
  SQL and in Kotlin, and tested on clean and malformed v9 data. B2.2a lands it on its own, with no change to study or
  deletion behaviour.
- B2.2b (read-only: queues and counts) then comes before B2.2c, the destructive operations, which need the most
  careful review.

## 2. One hierarchy semantics in SQL and in the engine

The engine does not trust malformed v9 links (`TREE_DOMAIN_ENGINE.md` §3). Each case is reported and shown as follows:
* a self-parent, a missing parent, or a parent in another workspace: the deck is **top-level**;
* a loop of parent links: the loop is **cut at its lowest id**.

Raw SQL over the stored `parentId` column would disagree on exactly those decks. Every subtree query therefore uses
`SUBTREE_CTE` (`data/local/dao/HierarchySql.kt`):

* **Followable links only.** A link is followed only to an existing deck, in the same workspace, that is not the
  deck itself. Both walks check this at every step.
* **`UNION` over the deck id alone.** No depth or path is carried, so a loop cannot produce "new" rows. Each walk
  has at most one row per deck and therefore ends on any data.
* **The loop cut.** `up` collects the root's stored ancestors. The root is among them exactly when it lies on a loop,
  and then `up` *is* that loop. `cut` is that loop's lowest id, and the downward walk never steps into it.

**Why this equals `DeckForest.subtreeOf`.** A deck *D* is in the engine's subtree of *R* when *R* lies on *D*'s
effective path to the top. That path is D's followable path, cut at the lowest deck L of the loop the path runs
into, if any.

* **R is not on a loop.** Any loop on D's path lies above R: every deck has one parent, so once a path enters a loop
  it stays there, and R would otherwise be on it. The cut is therefore never between D and R. The plain downward
  walk over followable links finds exactly these decks.
* **R is on a loop.** D's path enters that loop and runs round it until L. D is in R's subtree when the path meets R
  no later than L. The walk down from R reaches D without stepping into L in exactly the same cases.
* **A loop can only be below a root that lies on it,** so one cut per query is enough.

Duplicate ids cannot occur in the table: the id is its primary key.

**Tests.** `SubtreeQueryConsistencyTest`, instrumented, on API 26 (SQLite 3.18) and API 36. For every deck, it
compares the SQL subtree with the engine's subtree of the same rows, on:
* the v9 fixture, with the expected sets spelled out:
  * 25 is excluded from 1's subtree;
  * 23 does not wrap round to 22;
  * the self-parent and the missing parent are subtrees of their own;
* 150 generated malformed hierarchies, with a guard that every kind of malformation occurs;
* a 20,000-level chain, a 20,000-child wide tree and a 20,000-deck loop. These must terminate, and their timings
  are logged as `YamoraTestMetrics`.

During development, the same SQL was also checked with a desktop SQLite against an independent naive model, on
1,500 random malformed datasets.

## 3. What B2.2a changes

**Data layer.**
* `DeckEntity.toDeckRecord()` / `DeckStats.toDeckRecord()` (workspace = language pair): the engine stays free of
  Room types.
* `forestOf(rows)` builds a forest on `Dispatchers.Default`.
* `DeckRepository.hierarchy()` is one read and one snapshot.
* `DeckRepository.subtreeDeckIds(rootId)` runs the recursive query. No caller relies on it yet; B2.2b and B2.2c
  will.

**Helpers replaced** (HD-13; HD-14 tree part):
* `buildDeckForest` (Study-decks settings, selective export picker, import preview) is now built on `DeckForest`.
  * Every deck appears exactly once, including decks on a loop and self-parents, which used to vanish.
  * Siblings by name, with deterministic ties.
  * `DeckNode.total` and `DeckNode.active` are computed once, without recursion; `subtree` is walked iteratively.
  * Picker trees are built off the main thread (`flowOn(Dispatchers.Default)`).
* `descendantsOf` (export scope) now takes the forest:
  * an export holds exactly the subtree the hierarchy shows — **no deck of another workspace** that names an
    exported deck as its parent;
  * a loop is cut where the view cuts it.

  The bundle records the **parent the hierarchy shows**, so a file never holds a loop or a self-link. The bundle
  format is unchanged; only those values differ, and only for malformed data.

**Files that repeat a deck id are refused.** This covers a selective bundle, and a full backup opened through the
selective import. Such a file is now `BundleParse.Invalid`, with the existing "not a valid file" message. Before,
the importer kept one record and silently dropped the others.

**HD-16 (found here; fixed in its own PR before B2.2c).** A full **restore** of a backup that repeated a deck id
passed the restore's pre-check, and its REPLACE insert kept the last record without a word. Both full-backup readers
and the pre-check now refuse such a file before anything is written, for the preview, restore, merge and recovery
restore alike (`RESTORE_SAFETY.md` step 2).

**Unchanged:** study queues, counts, deletion, creation, the Decks screen, Home, schema, backup formats and
scheduling.

## 4. What B2.2b changes (study scope and counts)

**Study scope** (`ReviewRepository.buildQueue(deckId, …, scope)`):
* `DeckScope.SUBTREE` is the default. Studying a deck queues the deck and every deck below it, at any depth, as
  the hierarchy shows it. This uses `getDueCardsInSubtree` / `getNewCardsInSubtree` (`… IN (SELECT id FROM sub)`
  over `SUBTREE_CTE`), with no deck-id list (HD-03, HD-12).
* `DeckScope.DIRECT` ("this deck only") queues the deck's own cards. It is available to callers; the UI does not
  offer it yet.
* A card belongs to one deck and the subtree holds each deck once, so no card is queued twice.
* Due and new cards are read in **one transaction**, so the session is one consistent snapshot.
* Unchanged:
  * the global session;
  * the daily new-card cap, which also caps a subtree session;
  * "a specific deck is always studied even when excluded from global review", which now extends to the whole
    subtree of the studied deck;
  * ordering (due by due time, new by creation time);
  * linked-card clustering;
  * the schedulers and how an answer is recorded.

**Global exclusions** are passed as one text parameter (`deckIdList`, tested with `instr`), not one bound variable
per deck. Thousands of excluded decks now work on API 26, where SQLite allows 999 variables. Before this, a session
with more than 999 excluded decks failed.

**Counts.** A `DeckStats` row still holds a deck's **own** cards (`directCounts()`). `subtreeCounts(rows)`:
* builds a forest from the **same rows** of the Decks screen's grouped query, so both come from one snapshot;
* adds the counts up with `rollUp`, so each deck's counts are its whole subtree's (HD-02, data part).

Each Decks row (book, lesson or single deck) shows its subtree counts: exactly what its Study button queues, before
the daily cap. The rows themselves are unchanged: top-level decks and their direct sub-decks, with deeper levels in
B2.4. Progress is the subtree's learned cards over its cards (`learnedFraction`): every card weighs the same, with
no average of percentages. The definition of "learned" (state `REVIEW`) is unchanged.

**Tests** (`SubtreeStudyScopeTest`, instrumented, API 26 and 36):
* HD-02, HD-03 and HD-12 regression tests: a 40,000-deck subtree in one query; 2,500 excluded decks.
* For every deck, on the v9 fixture (both workspaces) and on 60 generated malformed hierarchies:
  * subtree counts equal the subtree session's due and new counts, with no card twice;
  * the session holds exactly the subtree's due and new cards;
  * direct counts equal the "this deck only" session's counts.

  The generated cards include every schedule state, and cards without a schedule row.
* The daily cap applies to a subtree session.
* Exclusions apply to the global session only. A deck session includes excluded sub-decks, as a book always included
  its excluded lessons.
* Eligibility is unchanged:
  * due = any state but NEW, and due now;
  * new = NEW;
  * cards without a schedule row, and cards not yet due, are never queued, but count in the total.

The Decks screen's counts never applied the daily cap or the exclusions, and still don't. A row's due and new counts
equal what its Study button queues before the daily cap.

JVM tests (`DeckCountsTest`): depth, malformed links, weighted progress, and a 100,000-level chain.

## 5. What B2.2c changes (management operations)

### 5.1 Architecture

* **`DeckDeletionPlanner`** (pure Kotlin, JVM-tested) plans a deletion on **one snapshot of stored rows**. Its output is
  either a `DeckDeletionPreview` or an explicit `Refused(reason, decks)`.
* **`DeckOperations`** (Room) does three things:
  * reads that snapshot inside a transaction (`previewSubtreeDeletion`, `previewDeletionKeepingDescendants`);
  * carries out a confirmed preview (`delete`);
  * moves decks (`moveDeck`).
* **Deck creation** stays in `DeckRepository`, which now validates the parent.
* `DeckRepository` no longer has the three deletions that could orphan sub-decks or drop a deck's own cards
  unannounced: `deleteDeck`, `deleteDeckAndChildren` and `deleteDeckPromotingChildren`. Every deletion now goes
  through a preview.
* A rename (`updateDeck`) keeps the stored parent and workspace. A deck moves only through the validated `moveDeck`,
  and a rename prepared from an earlier read can't undo a concurrent move.

### 5.2 Operation semantics

| Operation | What it does |
|---|---|
| Delete subtree | The deck and every deck below it, at any depth, as the hierarchy shows it (the same set as the SQL subtree query), with all their cards. Each card's schedule, review history, tag links and card links go with it (cascade). |
| Delete, keeping the descendants | Only the deck. Its children are re-attached to **its parent as the hierarchy shows it**: the stored parent when that is valid, otherwise the top level. Deeper levels are untouched. Its **own** cards follow an explicit `DirectCards` choice: `MoveTo(deck)` (surviving, same workspace; ids, schedules, review history, tags, links and every other field kept; only `deckId` changes) or `Delete` (only after explicit confirmation). With no own cards, `NoneExpected` suffices: no destination is asked for. With own cards, `NoneExpected` is refused. |
| Move | `DeckForest.checkMove` against the **stored** links read inside the write transaction: never onto itself, into its own subtree, into another workspace or under a missing deck. Not offered in the UI (B2.5). |
| Create | The parent must exist and be in the same workspace (HD-07), checked inside the write transaction. `InvalidDeckParentException` otherwise; nothing is written. |

### 5.3 Safety guarantees

* **Precise preview.** It lists:
  * the affected decks, with their stored parent links, in order;
  * the deleted card ids and the moved card ids;
  * the destination;
  * the re-attached children (old and new parent);
  * the direct and descendant counts;
  * the dataset generation.
* **Revalidation inside the write transaction.** First the dataset check (`DatasetGeneration.checkCaller`). Then the
  same request is recomputed from fresh rows, and it must give an **equal** preview: identities, relationships,
  destination and generation, not only counts. Otherwise `DeletionOutcome.Stale` is returned and nothing is written.
  This covers three cases:
  * a card replaced by another at the same count;
  * a deck moved within the subtree at the same counts;
  * a restore in between, even without a screen session.
* **Atomic.** Moving cards, re-attaching children and deleting rows happen in one transaction. A failure at any step
  rolls all of it back.
* **No new dangling parents.** Before the commit, the number of decks whose stored parent is missing must not have
  grown; otherwise the transaction rolls back.
* **Malformed v9 data (decision 3).** A deletion is refused (`SURVIVING_REFERENCE`) when any surviving deck, in any
  workspace, names a deleted deck as its **stored** parent. Consequences:
  * a deck of another workspace pointing in blocks the deletion;
  * another workspace's data is never deleted or changed to make room;
  * deleting **part** of a loop is refused, and so is keeping the descendants of a loop member (`PART_OF_A_LOOP`);
  * deleting a **whole** loop is allowed, and so is deleting a deck with a missing parent or a self-link;
  * nothing is repaired silently;
  * unrelated malformed data elsewhere never blocks a safe deletion.
* **Coordination.**
  * The dataset fence is preserved: every operation starts with the dataset check inside its transaction.
  * Deck operations are not bulk operations, so they don't take the `DataOperations` slot. They are serialised by the
    database's write lock, and a deletion that waited behind an import or a merge revalidates against what that
    committed.
  * Two moves racing to form a loop are serialised, so the second sees the first and is rejected.

### 5.4 The Decks screen today (decision 2; minimal UI change)

Today's screen shows top-level decks and their direct sub-decks only. Its existing buttons never silently remove more
than it shows:

| Button | Now |
|---|---|
| **Delete** on a deck shown without sub-decks (a top-level deck without lessons, or a lesson) | A leaf deck is deleted as before; the card count comes from the preview. A deck holding sub-decks the screen can't show is **blocked** ("can't be deleted here for now"); a card count alone would not disclose them. |
| Book → **Delete everything** | Offered only when every affected deck is on the screen: the book and its lessons, no deeper level. Otherwise not offered, with the reason. |
| Book → **Keep lessons** | Offered only when the book has **no cards of its own**. Their destination can't be chosen on this screen yet, so the option is not offered and the dialog explains why. The lessons are re-attached as before, to the top level. |
| Any option on data with stored links into it | Blocked with the "older data needs repair" explanation (B2.3). |

Confirming carries out exactly the preview shown. If anything changed meanwhile, nothing is deleted and the user is
told to check again. The book dialog gained an explicit **Cancel**. The full management interaction, including a
destination picker for own cards and whole-subtree deletion with the affected hierarchy shown, belongs to B2.5. Five
new strings, drafts in every locale except `en`, are listed in `docs/design/LOCALIZATION_REVIEW_OUTSTANDING.md` §7.

### 5.5 Internal preview versus what the dialog shows

The **preview** (`DeckDeletionPreview`) is an internal, complete description of the operation. It holds:
* every affected deck id with its stored parent link;
* every deleted and moved card id;
* the destination and the re-attachments;
* the counts;
* the dataset generation.

It is what the operation is checked against and carried out from. It is **not** shown to the user as such.

The **confirmation dialog** shows only a summary derived from the preview: the deck's name and the number of cards
deleted (leaf deck), or the book's name and its number of lessons (book). It offers only the options whose whole
effect is visible on today's screen. What the user confirms is therefore smaller than what the preview holds.

The guarantee is that confirming carries out **exactly** the preview the dialog was built from, or nothing. A
deletion whose affected decks could not all be shown, such as hidden sub-decks, is not offered at all. B2.5's
management UI will present the affected hierarchy itself.

### 5.6 Coordination with imports, merges and restores (verified)

Deck operations wait for the database's write lock and revalidate, rather than refusing as "busy" (decision 3).

| Guarantee | How it holds | Verified by |
|---|---|---|
| Waiting never blocks the main thread | `withTransaction` suspends the caller; the wait happens on Room's transaction thread | `DeckOperationsCoordinationTest.waitingForTheDatabaseNeverBlocksTheMainThread` |
| The preview is one consistent snapshot | Previews read the decks and cards in one transaction | by construction (`previewSubtreeDeletion`, `previewDeletionKeepingDescendants`) |
| Validation and mutation in the same write transaction; no time-of-check/time-of-use gap | `delete` and `moveDeck` recompute from fresh rows and mutate inside one `withTransaction` | `DeckOperationsTest` stale cases |
| Dataset protection intact, and a queued operation never mutates a restored dataset | The dataset check (`checkCaller`) runs first in the transaction. The preview is stamped with the generation as seen **inside transactions** (`DatasetGeneration.inTransaction`, the fence) and compared the same way. A restore advances that number inside its own transaction, so a restore that committed in between is noticed even before it is published, and also without a screen session. Before this check, a sessionless deletion queued behind a restore of **identical** data could have run | `aDeletionQueuedBehindARestoreNeverTouchesTheRestoredData` (both with and without a session), `DatasetFenceTest` |
| A merge that changes the affected identities invalidates a confirmation, also at an unchanged count | The preview compares card and deck identities. A merge only ever **adds** (it never replaces or removes), so "replaced at the same count" arises only together with another change, and both cases are caught | `aMergeThatChangesTheAffectedIdentitiesInvalidatesTheConfirmation` |
| An unrelated merge does not invalidate a safe operation | A preview contains only the affected subtree; a merge does not change the dataset generation | `anUnrelatedMergeDoesNotInvalidateASafeDeletion` |
| Destinations are revalidated before cards are moved, and a move's new parent is re-checked | Recomputed in the write transaction; a vanished destination is stale or rejected | `aDestinationThatDisappearsWhileTheOperationWaitsIsNeverUsed` |
| Concurrent create, move, rename and delete keep the hierarchy intact | Each runs in one write transaction that validates against fresh rows. A rename keeps the stored parent. A child created under a book that is being deleted is either refused (missing parent) or makes the deletion stale | `concurrentRenameAndMoveKeepBothChanges`, `concurrentCreateAndDeleteNeverLeaveAnOrphan`, `concurrentMovesNeverCreateALoop` |
| Cancellation before the first change: nothing happens | As in restore and merge: the caller's cancellation is checked on entry, after the wait, and immediately before the first change. The transaction itself runs `NonCancellable` | `aQueuedOperationCancelledBeforeItsTransactionBeginsNeverRuns` |
| Cancellation after the point of no return is reported accurately | The transaction runs to its end and commits. The operation returns the true outcome (`Done`), not a cancellation | `anOperationCancelledAfterItsLastCheckpointCommitsAndReportsDone` |
| A failing import, merge or restore leaves a waiting operation valid | The failed operation rolls back. The waiting one then sees the unchanged data and runs | `aMergeOrRestoreFailingWhileADeletionWaitsLeavesTheDeletionValid` |
| No lock-order inversion or deadlock | A deck operation takes one lock only: the database's. It never takes the bulk-operation slot, and it holds nothing while waiting. Bulk operations take their slot, then the database | by construction; all coordination tests finish within their timeouts |
| Safety backups and destructive imports keep their guarantees | Their code paths are unchanged (the recovery backup is still created inside the restore or merge transaction) | `RestoreSafetyTest`, `AtomicMergeTest`, `RecoveryBackupStoreTest`, `ProcessKillTest` (unchanged, passing) |

**One conservative window.** A restore can fail at its very last step (or its commit can fail) after it has advanced
the generation. That generation is rolled back just *after* the transaction ends. An operation that starts exactly in
between sees the advanced number, and is reported stale or refused. That is spurious, but safe: nothing is ever
written to the wrong dataset.

### 5.7 Tests

* **`DeckDeletionPlannerTest`** (JVM, 12 tests). It covers:
  * a leaf deck, and whole subtrees at depth 10,000;
  * a cross-workspace incoming link; a whole loop versus part of a loop; a missing parent and a self-link;
  * unrelated malformed data;
  * re-attachment of children to the root, a non-root parent, the top level (missing or self parent);
  * own cards moved, deleted or refused, and invalid destinations;
  * keeping the descendants of a loop member;
  * staleness: the same data gives an equal preview, while a replaced card, a moved deck, another generation or
    another destination each give a different one.
* **`DeckOperationsTest`** (instrumented, 16 tests). It covers:
  * HD-04, HD-05, HD-06 and HD-07 regressions;
  * descendants kept at depth 12;
  * moved cards keeping their identity, schedule, review history, tags and links;
  * explicit deletion of own cards;
  * refusals that change nothing;
  * a failure injected part-way (a trigger) rolling back moves and re-attachment;
  * stale confirmations for a replaced card at the same count, a changed relationship at the same counts, and a late
    child;
  * the safety rule on the stored v9 data, with workspace 2 left untouched;
  * move validation, 25 rounds of concurrent opposite moves, and renames.
* **`DecksDeletionSafeguardTest`** (instrumented, 7 tests): the real `DecksViewModel`'s dialogs for each row of the
  table in §5.4, and a stale confirmation.
* **`DeckOperationsCoordinationTest`** (instrumented, 10 tests): the coordination guarantees of §5.6.
* **Updated tests:**
  * `DatasetFenceTest`: previewed deletions and a move prepared before a restore are refused, and a preview confirmed
    after a restore without a session deletes nothing;
  * `HierarchyBaselineInvariantsTest`: cascade and soft reading links, through the new deletion;
  * `KnownHierarchyDefectsTest`: the HD-04 to HD-07 reproductions retired, with pointers.

## 6. Limitations carried forward

* `DeckNode` is a nested data class. Its generated `equals`/`hashCode`/`toString`, and the picker UIs that render it,
  still recurse once per level. The tree *helpers* are iterative; deep-tree UI is B2.4/B2.5.
* The import preview is built on the main thread, when the user changes the selection. Resource safeguards for large
  files are B2.6, as is the import planner's recursion (HD-14, plan part) and HD-15.
* An export reads its decks and its cards in two queries, not in one read transaction. This is unchanged from before
  B2.2. B2.2b establishes single-snapshot reads for counts.
