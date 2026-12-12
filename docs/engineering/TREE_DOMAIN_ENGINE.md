# B2.1 — Tree domain engine (`DeckForest`)

Phase **B2.1** of the hierarchical deck system (`docs/design/HIERARCHICAL_DECKS_CONSULTATION.md` §11). It adds a
reusable, deterministic engine for deck hierarchies of any depth and shape, including the malformed hierarchies that
exist in stored v9 data. **Nothing in the app uses it yet**: no screen, repository, query, schema, backup format,
scheduling or study behaviour changes in this phase. B2.2 wires it in (§7).

## 1. Architecture and file structure

```
app/src/main/java/com/rahmanilab/yamora/domain/hierarchy/
  HierarchyModel.kt   DeckRecord (input), SiblingOrder, DeckScope, HierarchyIssue, MoveCheck
  DeckForest.kt       the engine: build once, then query (immutable, thread-safe)
  DepthAdvisory.kt    the soft 64-level warning (decision 1.10), separate from the engine
app/src/test/java/com/rahmanilab/yamora/domain/hierarchy/
  DeckForestTest.kt             14 hand-built scenarios (one per shape and malformation)
  ReferenceHierarchy.kt         an independent, deliberately naive model (no shared code with the engine)
  DeckForestReferenceTest.kt    generated forests compared query by query with the reference, plus invariants
  DeckForestScaleTest.kt        deep, wide, large and looping forests on a 256 KB stack, with timings
  DeckForestImmutabilityTest.kt nothing a caller does with a result, or with the input, changes a forest (§2)
  HierarchyArchitectureTest.kt  the engine imports only the Kotlin standard library and names no product
app/src/androidTest/java/com/rahmanilab/yamora/hierarchy/
  DeckForestOnDeviceTest.kt     the engine on API 26 / 36: the real v9 fixture rows read through Room, and ART timings
```

**Layering.** The engine is pure Kotlin. It has no Android, Compose, Room, ViewModel, coroutine or serialization
imports, and `HierarchyArchitectureTest` fails the build if one is added. It takes plain `DeckRecord` values
(`id`, `parentId`, `workspaceId`, `name`, `createdAt`), so callers map their own rows to it:

* the data layer maps `DeckEntity` and backup rows to `DeckRecord`, with `languagePairId` as the workspace;
* screens keep their own UI state (expanded nodes, selection) outside the engine;
* persistence stays in the repositories.

**Branding.** The engine names no product. `HierarchyArchitectureTest` checks that "yamora" appears only in the
package declaration. The package itself follows the app's namespace, as every source file in the module does. Because
the engine depends only on the Kotlin standard library, it could later move to its own Gradle module (for example,
`:hierarchy`) without changing its code. That move is not part of B2.1: adding a module changes the build structure,
which this phase was asked not to touch.

## 2. Public API and semantics

`DeckForest.build(decks, order = SiblingOrder.NEWEST_FIRST)` builds an immutable snapshot of any number of workspaces.

| Member | Meaning | Cost |
|---|---|---|
| `size`, `contains(id)`, `record(id)` | The decks (each id once) | O(1) |
| `issues`, `isWellFormed` | Every malformation, by deck id then kind (§3) | — |
| `workspaceIds`, `maxDepth` | Workspaces ascending; deepest depth (top level = 0, empty = −1) | O(1) |
| `roots(ws)` | Top-level decks of a workspace, in sibling order, including decks made top-level by an issue | O(answer) |
| `isRoot`, `parentOf`, `depthOf` | Position in the view | O(1) |
| `childrenOf(id)` | Direct children, in sibling order | O(answer) |
| `ancestorsOf(id)` / `pathOf(id)` / `pathNamesOf(id)` | Nearest ancestor first, or top-level first (ids; names for display only) | O(depth) |
| `subtreeOf(id)` / `descendantsOf(id)` | The deck and its subtree, or the subtree without the deck, in pre-order | O(answer) |
| `subtreeSizeOf(id)`, `isInSubtree(id, rootId)` | Subtree size; membership. Never true across workspaces | O(1) |
| `decksIn(id, scope)` | `DIRECT` → the deck alone ("this deck only"); `SUBTREE` → the deck and its whole subtree | O(answer) |
| `preOrder(ws?)` | Every deck of one workspace, or of all workspaces (workspaces by ascending id) | O(n) |
| `rollUp(own, combine)` / `subtreeTotals(own)` | Bottom-up aggregation for every deck in one pass. A deck holding both cards and sub-decks counts both | O(n) |
| `resolvePath(ws, names, ignoreCase)` | Every deck whose path of names matches, in pre-order. Names are not unique, so there may be 0, 1 or several | O(decks visited) |
| `checkMove(deckId, newParentId)` | `Allowed`, `Unchanged` or `Rejected(reason)` (§3) | O(depth) |
| `DepthAdvisory.check(forest, levelLimit = 64)` | The soft warning: deepest level and the decks beyond the limit, or `null` | O(n) |

**Identity.** A deck is identified only by its id. Names and creation times are used only for ordering and display.
Two siblings may share a name; both are kept, and `resolvePath` returns both.

**Determinism.** Both sibling orders are total, with the id as the final tie-break, so the same decks always give
the same forest, whatever order they arrive in. The one exception is which record wins when the input repeats an
id (§3).

* `NEWEST_FIRST` is the Decks screen's order today (`createdAt DESC`, then the higher id).
* `BY_NAME` is the study-tree order today (`name.lowercase()`, which is locale-independent), then the exact name,
  then the id. Today's helper leaves ties in input order; `BY_NAME` breaks them deterministically.

**Unknown ids.** An id the forest does not hold gives an empty list, `null`, `0` or `false`, never an exception. A
screen may still hold the id of a deck that was just deleted.

**Immutability and thread safety.** A forest never changes after `build`, and nothing a caller does can change it:

* `build` copies its input, so later changes to the caller's collection don't reach the forest. `DeckRecord` is
  itself immutable.
* The collections the forest **holds** are read-only at run time: `issues`, `workspaceIds`, and the `members` of a
  reported `Cycle`. They are built with the standard library's `buildList`, so any attempt to change them throws
  `UnsupportedOperationException`. This includes Java code, or a cast to `MutableList`. No new dependency is
  involved.
* Every **query** returns a new list or map, which belongs to the caller. Clearing or rewriting it changes nothing
  in the forest and nothing in another caller's answer. A few results are immutable library singletons, such as an
  empty list or a one-element list; the caller can't change those either.
* `rollUp` keeps none of the values it computes, and its callback contract is documented in its KDoc:
  * `own` is called once per deck, and must return a new object per deck if `combine` mutates values;
  * `combine(accumulator, childTotal)` is called once per parent–child link. It may mutate and return its
    **first** argument, but must never mutate its **second**, because each child's total is also in the result;
  * `combine` should be associative and commutative when the result must not depend on sibling order.
* All state is written before construction completes and never afterwards: `val` fields, and arrays filled before
  the constructor runs. Any number of threads may therefore share one forest.

`DeckForestImmutabilityTest` checks each point:
* it tries every way to modify the held collections;
* it scribbles on every query result and on the input, then compares every answer with the answers before;
* 16 parallel readers write to their own results and must all see identical answers;
* `rollUp` calls `own` and `combine` exactly as documented.

Restoring a mutable `issues` or `workspaceIds` makes the test fail; this was checked.

## 3. Validation and malformed-data behaviour

The engine never changes stored data and never drops a deck. For each malformation it records an explicit
`HierarchyIssue` and builds its view the way the approved B2.3 repair will (decision 1.4): the affected deck is shown
at the top level of **its own** workspace.

| Stored data | Issue | View |
|---|---|---|
| `parentId == id` | `SelfParent(deckId)` | The deck is top-level |
| Parent id not present | `MissingParent(deckId, parentId)` | The deck is top-level |
| Parent in another workspace | `CrossWorkspaceParent(deckId, parentId, workspaceId, parentWorkspaceId)` | The deck is top-level in its own workspace; no traversal crosses workspaces |
| Parent links form a loop of any length | `Cycle(members)`: starts at the lowest id and follows the parent links | The loop is broken at its lowest id. The others hang below it in loop order, and decks hanging off the loop stay below their parents |
| The same id appears more than once in the input | `DuplicateId(deckId, count)` | The first record is used; the others are reported, never merged. **Diagnostic only** (see below) |

The same issues are reported for the same input in every run. A deck may have more than one issue, for example a
repeated id together with a missing parent. After building, the engine checks that every deck was reached exactly
once (`check(filled == n)`); this cannot fail, because every chain of followable links ends at a top-level deck.

**Re-parent validation** (`checkMove`). The checks run in this order:

1. unknown deck → `UNKNOWN_DECK`;
2. a move to the top level → `Allowed`, or `Unchanged` if the deck is already top-level;
3. a move onto itself → `ONTO_ITSELF`;
4. unknown parent → `UNKNOWN_PARENT`;
5. parent in another workspace → `OTHER_WORKSPACE` (decks never change workspace);
6. same parent as now → `Unchanged`;
7. if the new parent is the deck itself or below it → `INTO_OWN_SUBTREE`;
8. otherwise → `Allowed`.

The subtree test follows the **stored** parent links, not the repaired view, with a seen-set. A move is therefore
rejected exactly when it would make the stored links loop, even where the data is already malformed elsewhere. Moving
a malformed deck to the top level is always allowed; this is how a user can repair it.

This walk reads only parent ids. On malformed data it may pass through a link into another workspace, but it never
returns another workspace's decks. If such a link would close a loop, the move is rejected. That makes the walk
conservative: it never makes the stored data worse.

**Kept separate, as instructed.** Repair (rewriting stored links) and constraints (the foreign key) belong to B2.3.
B2.3 implements the repair as `HierarchyRepair` (same package, pure Kotlin): it writes this view back, so the stored
links after the v9 → v10 migration, or after a restore, are exactly what the engine already showed
(`V10_MIGRATION.md`).
The soft depth warning is `DepthAdvisory`. The engine works at any depth and never refuses or truncates a deep
hierarchy.

## 4. Complexity

Let *n* be the number of decks.

* **Build: O(n log n) time** (only sibling sorting is super-linear) and **O(n) memory.** The build has five steps:
  1. id index: O(n);
  2. followable links: O(n);
  3. loop detection, O(n) in total. Every deck has at most one parent, so the walk up from each unvisited deck stops
     at a deck already visited. Each deck is walked once;
  4. children in compressed sparse-row (CSR) arrays, plus per-workspace roots: O(n), plus sorting;
  5. one depth-first pass for pre-order, positions and depths, then subtree sizes bottom-up: O(n).
* **Queries.** Each subtree occupies one contiguous slice of the pre-order array, so subtree membership and subtree
  size are O(1), and a subtree is read by copying that slice. No subtree is ever walked twice. `rollUp` aggregates
  every subtree in one reverse pre-order pass, so summing all subtrees costs O(n), not O(n × depth).
* **No recursion anywhere.** Traversals use explicit `IntArray` stacks. The JVM scale tests run on a 256 KB stack,
  and the device test also uses a 256 KB thread stack.

## 5. Tests and results

**JVM (required CI, `:app:testDebugUnitTest`)** — 30 tests in 6 classes, all passing locally (JDK 21) before push:

* **`DeckForestReferenceTest`** compares the engine with an independent naive model.
  * Generated input: 3,000 seeded dirty forests × both orders. They hold missing parents, self-parents, loops,
    cross-workspace links, repeated ids, duplicate names, several workspaces, and shuffled input.
  * Each forest is compared query by query with `ReferenceHierarchy`: roots, parent, children, depth, ancestors,
    path, subtree, membership, sizes, totals, path resolution, move checks and issues.
  * A coverage guard requires every issue kind at least 50 times and a loop of at least 5 decks, so the generator
    cannot silently stop producing dirty data.
  * Every move is checked: every pair of decks, the top level, and an unknown target.
  * Invariants are checked on every forest:
    * every deck appears exactly once;
    * no parent link leaves its workspace;
    * a parent precedes its children;
    * `maxDepth` is correct.
  * 300 larger clean trees give deep and wide shapes.
  * The output does not depend on input order (500 shuffles), and the input records are never changed.
* **`DeckForestTest`** — 14 named scenarios:
  * shapes: flat (in both orders), two-level, mixed direct cards and child decks, duplicate names;
  * each malformation, including separate loops and a loop with decks hanging off it;
  * workspace isolation; unknown ids and an empty forest;
  * move validation on clean and on malformed data;
  * the depth advisory.
* **`DeckForestScaleTest`** — deep chain, wide tree, random collection, one loop of *n* decks, and *n*/2 two-deck
  loops. The default is *n* = 100,000; set the `hierarchy.scale` system property to change it. 1,000,000 was also
  run locally (§6).
* **`HierarchyArchitectureTest`** — the dependency and branding rules of §1.
* **`DeckForestImmutabilityTest`** — 5 tests for the immutability contract of §2.

**Instrumented (`Android instrumented tests`, API 26 and API 36).** All existing suites are kept unchanged. One
class is new, **`DeckForestOnDeviceTest`**:

* **`theStoredV9DirtyDataIsReportedAndEveryDeckKept`** reads the real `V9Fixture` rows through Room and maps them to
  `DeckRecord`. It checks:
  * the reported issues are exactly `MissingParent(20, 999)`, `SelfParent(21)`, `Cycle([22, 23])` and
    `CrossWorkspaceParent(25, 1, 2, 1)`;
  * all 18 decks appear once;
  * the six-level chain and its depth;
  * both decks named "D2" resolve, told apart by id;
  * the loop's subtree;
  * workspace isolation;
  * two move rejections;
  * subtree card totals from the stored cards. These include the deck that holds both cards and sub-decks.
* **`largeDeepAndWideHierarchiesOnArt`** runs on a 256 KB thread stack and logs `YamoraTestMetrics` lines:
  * a deep chain of 100,000 decks;
  * a wide tree with 100,000 children;
  * a realistic 2,000-deck collection;
  * one loop of 100,000 decks.

CI results for the final head are in the PR description.

## 6. Performance measurements

**JVM** (JDK 21, 4-vCPU Xeon at 2.1 GHz, single run, after the reference suite has warmed the JIT). Figures under
about 50 ms vary by 2–4× between runs because of JIT warm-up. Read them as orders of magnitude.

| Scenario | n = 100,000 | n = 1,000,000 |
|---|---|---|
| Deep chain: build | 10 ms | 336 ms |
| Deep chain: subtree of the top deck | 1 ms | 57 ms |
| Deep chain: path of the deepest deck | 1.4 ms | 50 ms |
| Deep chain: subtree totals (every deck) | 42 ms | 212 ms |
| Deep chain: move the top deck under the deepest (rejected) | 12 ms | 158 ms |
| Deep chain: resolve the full path of names | 26 ms | 122 ms |
| Wide tree (one parent, *n* children): build | 42 ms | 1,118 ms |
| Wide tree: subtree totals | 22 ms | 283 ms |
| Wide tree: resolve a name shared by every child | 15 ms | 86 ms |
| Random collection: build | 75 ms | 766 ms |
| Random collection: subtree totals | 13 ms | 247 ms |
| One loop of *n* decks: build | 34 ms | 548 ms |
| *n*/2 loops of two decks: build | 74 ms | 333 ms |

The build of the wide tree is its largest cost, because sorting the children is the O(n log n) step. The other
costs grow linearly. Neither depth nor loops change the asymptotic cost. Real collections are in the thousands of
decks, where everything above takes well under a millisecond to a few milliseconds.

**ART** (CI x86_64 emulators, `DeckForestOnDeviceTest`, one run on the first head of PR #45, 256 KB thread stack;
emulator figures, indicative only):

| Scenario | API 26 | API 36 |
|---|---|---|
| Deep chain of 100,000: build | 76 ms | 66 ms |
| Deep chain of 100,000: subtree totals | 36 ms | 52 ms |
| Deep chain of 100,000: path of the deepest deck | 33 ms | 77 ms |
| Wide tree of 100,000 children: build | 99 ms | 132 ms |
| Wide tree of 100,000 children: subtree totals | 27 ms | 29 ms |
| Realistic collection of 2,000 decks: build | 2 ms | 2 ms |
| Realistic collection of 2,000 decks: subtree totals | 1 ms | 1 ms |
| One loop of 100,000 decks: build | 38 ms | 29 ms |

No stack overflow at any depth on either API level. A realistic collection is built and totalled in about 3 ms, so
a rebuild per database emission (§7) is affordable.

## 7. B2.2 integration plan

B2.2 (subtree-aware repository operations) adopts the engine as follows. Each step needs its own review.

1. **Mapping.** Add `DeckEntity.toDeckRecord()` (workspace = `languagePairId`) and the matching backup-row mapping in
   the data layer, so the engine stays free of persistence types.
2. **Snapshots.** Repositories build a forest off the main thread (`Dispatchers.Default`) from `deckDao.getAll()`
   for one-off operations, or from the existing deck `Flow`s for observing screens. A forest is immutable, so it can
   be shared and rebuilt on each emission. For realistic collections a rebuild costs a few milliseconds (2 ms for
   2,000 decks on the CI emulators, §6).
3. **Revalidate inside the write.** A forest is a snapshot. Every mutation must rebuild, or re-check, from rows
   read **inside** its write transaction under `DataOperations`. This includes move, delete-with-subtree,
   delete-keeping-sub-decks and create-under-parent. A stale snapshot then cannot authorise a move that became a
   loop, and the B2.0.2 dataset fence stays the guard against restores.
4. **Replace the recursive helpers** and turn their reproductions into regression tests:
   * `ui/settings/DeckTree.buildDeckForest` → `DeckForest` with `BY_NAME` (HD-13: decks on a loop stop
     disappearing);
   * `data/backup/BundleLogic.descendantsOf` → `subtreeOf` (HD-14, tree part).
   * The import planner is B2.6.
5. **Operations.**
   * Study scope uses `decksIn(id, SUBTREE)`, with `DIRECT` as "this deck only" (HD-03). Card queries use the
     recursive common table expressions (CTEs) of HD-12, which de-duplicate with `UNION` and so are also safe on
     loops. The engine gives the deck list and counts for previews.
   * Delete with sub-decks uses the whole `subtreeOf`, atomically (HD-04).
   * "Keep sub-decks" re-parents to `parentOf(deleted)` (HD-06).
   * `createDeck` and move validate with `contains`, workspace equality and `checkMove` (HD-07).
6. **Aggregates.** Subtree totals, due and new counts use `rollUp`/`subtreeTotals` (HD-02). The Decks screen shows
   them in B2.4.
7. **Issues** stay diagnostic: they are logged or counted, with no user-facing UI, until B2.3's repair migration
   makes them impossible in stored data.

B2.2 does not need to change the engine's API. If it needs a helper, such as validating a new deck's parent, the
helper is added with tests in that PR.

## 8. Limitations and architectural decisions

* **Effective view, not repair.** Malformed decks are shown top-level, as the approved B2.3 repair will make them,
  so the views before and after the migration match. The stored data is untouched until B2.3.
* **Loops are broken at the lowest id** (decision 1.4). This is deterministic and independent of input order and
  sibling order.
* **Repeated ids: the first record wins, for diagnostics only.** Room's primary key prevents repeated ids in the
  database, so they can only come from external data. They are reported, never merged. The first-wins choice
  exists only so that a diagnostic view can always be built. It is **not** a deduplication policy for user data.
  Import, restore and merge must reject repeated ids, or resolve them explicitly and visibly, before relying on a
  forest. This is stated on `DeckForest.build` and on `HierarchyIssue.DuplicateId`.
* **`checkMove` uses stored links** (§3), and is conservative across malformed cross-workspace links.
* **Whole-snapshot, not incremental.** Each change means a rebuild. This is cheap at realistic sizes and keeps the
  engine simple and immutable. Incremental maintenance can be added later behind the same API if measurements ever
  call for it.
* **Memory.** O(n) arrays plus one id → index `HashMap` (boxed keys), roughly 100 bytes per deck on the JVM.
  Answers are new lists, so callers cannot change the snapshot (§2).
* **Names.** `resolvePath` compares exactly, or case-insensitively with `ignoreCase`. It does no Unicode
  normalisation: NFC and NFD spellings of the same name do not match. It returns every match, because names are not
  unique. `BY_NAME` orders by code point after `lowercase()`, not by locale collation. This matches today's
  behaviour.
* **Depth.** No limit in the engine. `DepthAdvisory` gives the soft 64-level warning for B2.6 imports and is never
  used to refuse or truncate.
* **Not wired in yet.** The HD-13 and HD-14 reproductions in `HierarchyPureLogicBaselineTest` still pass, because
  the production helpers are unchanged. They flip to regression tests in B2.2, when the helpers are replaced (§7).
