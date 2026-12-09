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
| **B2.2c** | Create and move validation. Atomic subtree deletion, and deletion that keeps the sub-decks: both with a preview and with stale confirmations rejected. A rule for refusing destructive scopes on malformed data. Concurrency and rollback tests. A compatibility review of today's deletion dialogs before any change to their meaning | HD-04, HD-05, HD-06, HD-07 |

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

## 5. Limitations carried forward

* `DeckNode` is a nested data class. Its generated `equals`/`hashCode`/`toString`, and the picker UIs that render it,
  still recurse once per level. The tree *helpers* are iterative; deep-tree UI is B2.4/B2.5.
* The import preview is built on the main thread, when the user changes the selection. Resource safeguards for large
  files are B2.6, as is the import planner's recursion (HD-14, plan part) and HD-15.
* An export reads its decks and its cards in two queries, not in one read transaction. This is unchanged from before
  B2.2. B2.2b establishes single-snapshot reads for counts.
