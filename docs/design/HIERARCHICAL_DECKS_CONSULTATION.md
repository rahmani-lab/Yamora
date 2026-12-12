# Yamora — Architectural Consultation: Hierarchical Deck System

> **Status: decided (2026-12-07).** The product owner accepted **Option C** and answered every open decision; the
> binding record is **§11 — Owner decision record**, which supersedes any recommendation earlier in this document
> where they differ. Implementation proceeds in separate, reviewed PRs **B2.0 → B2.7** (§11.3); each needs its own
> approval. This document itself is documentation only: no application code, schema, learning algorithm, storage
> contract or dependency was changed by it. Diagnostics ran on **isolated in-memory databases** in a throwaway CI
> branch (`experiment/diag-hierarchy`, never merged); no user data was read or written.

## 0. Summary for the product owner

1. **The product requirement is sound and the data model can carry it.** Decks are stored as an adjacency list
   (`decks.parentId`); that is the right model for unlimited depth and it needs no replacement.
2. **The application is *not* hierarchical today. It is two levels with a hierarchical data store underneath.**
   Almost every operation that touches a deck assumes "a deck, plus its direct children" and silently stops
   there: the Decks screen, "Add lesson", study of a deck, ancestor counts, `deleteDeckAndChildren`, the Browse
   filter, the deck pickers. A few operations (global review queue, selective export/import, the Study-deck
   exclusion tree) *are* recursive already — so the app is inconsistent, not simply shallow.
3. **A third level can already be created today without any UI for it**, through two ordinary, supported
   paths: importing a selective bundle, and restoring a full backup. I confirmed this by running the real
   repositories (§3). Such decks are **invisible** on the Decks screen, yet their cards **are reviewed** (global
   queue) and counted (Home). Deleting their parent **orphans** them permanently. So this is a latent integrity
   problem independent of the new feature.
4. **The database enforces nothing about the tree.** There is no foreign key on `parentId`, no cycle check, no
   same-workspace check and no depth check anywhere (`createDeck` accepts a lesson as a parent, a self-parent and
   a cross-workspace parent). Cycles and dangling parents are storable.
5. **Recommendation: Option C** — coordinated, small, independently testable PRs, ordered **integrity first,
   visible UI last**: (0) diagnostics + schema baseline, (1) pure tree domain, (2) subtree-aware repository
   operations, (3) repair + foreign-key migration, (4) recursive UI that *looks* like the approved two-level Calm
   List, (5) management actions, (6) navigation, (7) import/export hardening. I disagree mildly with the
   "UI first, recursion later" reading of the owner's preference: the visible two-level Calm List is cheap, but
   building it on the current flat `DeckGroup` model means rewriting it in step 4 anyway, and shipping any
   depth-3 creation affordance before steps 2–3 would convert a latent bug into a user-facing data-loss path.
6. **No artificial depth limit is needed**, but three engineering rules must hold from day one: all tree
   algorithms iterative (the existing recursive helpers overflow the stack at roughly 1.5 k–16 k levels depending on the thread — §3.7), subtree
   queries by recursive CTE rather than `IN (…)` id lists, and a *soft* guard (not a limit) against pathological
   depth.

---

## 1. Existing architecture assessment

Paths are relative to `app/src/main/java/com/rahmanilab/yamora/`. "Recursive?" means *verified by code reading and
by executing it on a 5-level chain* (§3), not inferred from `parentId` alone.

### 1.1 Storage

| Item | Where | Finding |
|---|---|---|
| Entity | `data/local/entity/DeckEntity.kt` | `id, name, description, createdAt, languagePairId, parentId`. KDoc (lines 12-13) states the design as a *"shallow two-level hierarchy"*. Indices on `languagePairId` and `parentId`. |
| Parent link | `data/local/YamoraDatabase.kt:100-106` (`MIGRATION_2_3`) | `parentId` added as a plain nullable column plus an index. **No `FOREIGN KEY`.** |
| Cards | `CardEntity.deckId` | `ON DELETE CASCADE` to `decks.id` — deleting a deck row deletes its cards; but nothing deletes child *decks*. |
| Schema version | `YamoraDatabase.kt:45` | v9. `exportSchema = true`, `room.schemaLocation → app/schemas`, **but no schema JSON is committed** (the `.gitignore` comment says "commit when first generated"). `room-testing` is already a test dependency. Migration tests are therefore not yet possible without generating and committing the v9 schema first. |
| Reading books | `data/repository/ReadingRepository.kt:79-95`, `ReadingBookEntity.deckId` (nullable, no FK) | A book creates a deck plus one sub-deck per chapter — two levels by construction. Deleting the book's deck does not cascade to the chapter decks. |

### 1.2 DAO and repository layer

| Operation | Code path | Behaviour | Recursive? |
|---|---|---|---|
| Direct children | `DeckDao.getChildren` (47-48) | direct children only, `ORDER BY createdAt DESC` | no (by design) |
| Child ids | `DeckDao.childDeckIds` (51-52) | direct children only | **no** |
| Per-deck stats | `DeckDao.observeDeckStats` (61-82) | flat per-deck totals/due/new filtered by `languagePairId`; no aggregation | flat |
| Create | `DeckRepository.createDeck` (26-40) | **no** validation of parent: depth, existence, same workspace, cycle | n/a |
| Rename/edit | `DeckRepository.updateDeck` | name/description only | n/a |
| **Move / re-parent** | — | **does not exist** (not in DAO, repository, ViewModel or UI) | — |
| Delete one | `DeckRepository.deleteDeck` (~44) | deletes the row (cards cascade); children keep a dangling `parentId` | **no** |
| Delete with children | `DeckRepository.deleteDeckAndChildren` (47-51) | deletes the deck and its **direct** children only | **no** |
| Delete, keep children | `DeckRepository.deleteDeckPromotingChildren` (53-57) | sets direct children's parent to `null` (promotes to root, not to the grandparent) | **no** |

### 1.3 Domain / ViewModel / UI

| Area | Code path | Behaviour | Recursive? |
|---|---|---|---|
| Decks grouping | `ui/decks/DecksViewModel.kt` `DeckGroup` (31-41), `buildGroups` (72-77) | top level = `parentId == null`; children are looked up **only for top-level decks**. A deck whose parent is not top-level appears nowhere. Aggregates = parent + direct children. | **no** |
| Add lesson | `ui/decks/DecksScreen.kt` (153, 168, 450, 470-490) | offered only on the book (top-level) row; the lesson overflow menu has no add action | **no** |
| Delete (UI) | `DecksViewModel.deleteBookAndLessons` (103), `deleteBookKeepLessons` (110) | wrappers over the non-recursive repository calls | **no** |
| Deck pickers | `ui/editcard/EditCardScreen.kt:368-390`, `ui/browse/BrowseScreen.kt:207-226` | flat list by name; no path | flat |
| Browse filter | `ui/browse/BrowseViewModel.kt:72-73` | `card.card.deckId == deck` — exact deck, no subtree | **no** |
| Word-lookup label | `ui/reading/WordLookupViewModel.kt:174-176` | `Parent › Deck`, immediate parent only | **no** |
| Study-deck exclusions | `ui/settings/DeckTree.kt` (`DeckNode.subtree/subtreeIds` 16-18, `buildDeckForest`), `SettingsViewModel.kt:80-92`, `StudyDecksSection.kt`, `data/preferences/SettingsRepository.kt:174-195` | tree with subtree toggles, cycle-cutting | **yes** (recursive) |
| Selective export/import UI | `ui/backup/SelectionTree.kt`, `SelectiveExportViewModel.kt`, `BundleImportViewModel.kt` | reuse `buildDeckForest` | **yes** |

### 1.4 Study sessions, review queues, schedulers, statistics

| Area | Code path | Finding | Recursive? |
|---|---|---|---|
| Queue for one deck | `data/repository/ReviewRepository.kt:57-100` (`buildQueue`), line 69: `listOf(it) + deckDao.childDeckIds(it)` | the deck plus **direct** children | **no** |
| Global queue (deck = null) | same function, line 72 (`currentExcludedDeckIds`) | everything outside excluded decks, **all depths** | yes |
| Card queries | `data/local/dao/CardDao.kt` `getDueCards` (87), `getDueCardsIn` (119), `getNewCardsIn` (135), `getDueCardsExcluding` (162) | take **id lists** (`IN (:ids)`) — SQLite's variable limit becomes a risk for large subtrees | n/a |
| SM-2 / FSRS | `Sm2Scheduler`, `FsrsScheduler` | operate on a single card; **no deck coupling** | independent |
| Review log | `ReviewLogEntity` | `cardId` only; no deck column | independent |
| Statistics / Home counts | `data/repository/StatsRepository.kt:27-32` | pair-wide (all depths, ignores study-deck exclusions); not deck-dependent | independent |

### 1.5 Workspace isolation, import/export, backup/restore

| Area | Code path | Finding | Recursive? |
|---|---|---|---|
| Workspace scoping | `DeckEntity.languagePairId`; `DeckDao.observeDeckStats` filter | decks are scoped to a workspace, but `createDeck` does not check that `parentId` is in the **same** workspace; a cross-workspace parent is storable | not enforced |
| Selective bundle format | `data/backup/BundleModels.kt` (`lingodo-bundle` v1: `BundleDeck(id, parentId, name, description, cards)`) | arbitrary parent graph — **no depth limit in the format** | yes |
| Bundle export | `BundleRepository.export` (53-95), `BundleLogic.descendantsOf` (12-23) | exports the selected deck's whole closure, arbitrary depth, cycle-safe (visited set) | yes (recursive function) |
| Bundle import | `BundleRepository.import` (152-200), `BundleLogic.planDeckSteps` (74-95) | rebuilds the tree via `createDeck(name, desc, workspaceId, parentLocal)`, matched by `(parent, name)` so re-import de-duplicates; imports into the **active** workspace; cycle-safe | yes (recursive function) |
| CSV / JSON card share | `data/backup/ImportExportRepository.kt` 49-55, 158-176 | flat: one deck **name** per card; hierarchy is not represented and is lost | flat |
| Full backup restore | `ImportExportRepository.kt` 285-304 | `db.clearAllTables()` then `deckDao().insertAll(backup.decks)` — ids and `parentId` preserved **verbatim, unvalidated** | verbatim |

## 2. Hierarchy capability matrix (today)

`✔` works at any depth · `◐` works for one extra level only · `✘` does not work / not present · `⚠` works but unsafe.

| Capability | Depth 1→2 | Depth ≥ 3 | Note |
|---|:-:|:-:|---|
| Create root deck | ✔ | ✔ | |
| Create sub-deck | ✔ (book rows only) | ✘ in UI · ⚠ in repository (accepted, unvalidated) | |
| Rename / edit description | ✔ | ✔ (but deck is unreachable in UI) | |
| Move / re-parent | ✘ | ✘ | feature does not exist |
| Cycle prevention | ✘ | ✘ | self-parent and A↔B both storable |
| Same-workspace parent check | ✘ | ✘ | cross-workspace parent storable |
| Display in Decks screen | ✔ | **✘ invisible** | |
| Expand / collapse | ◐ | ✘ | one level only |
| Aggregated total / due / new on ancestors | ◐ (direct children) | **✘ excluded** | ancestors under-count |
| Study a deck (includes descendants) | ◐ (direct children) | **✘** | |
| Global review queue | ✔ | ⚠ (reviews invisible decks) | |
| Home counts | ✔ | ✔ | pair-wide, counts everything |
| SM-2 / FSRS, review log, stats | ✔ | ✔ | card-level, hierarchy-independent |
| Delete deck + subtree | ◐ | **✘ orphans** | |
| Delete deck, keep children | ◐ (promotes to root, not to parent) | ⚠ | |
| Browse filter by deck | ✔ exact only | ✔ exact only | no subtree option |
| Edit-card deck picker | ✔ flat names | ✔ flat names (ambiguous duplicates) | |
| Selective export | ✔ | ✔ | |
| Selective import | ✔ | ✔ (creates the invisible decks) | |
| CSV / JSON card exchange | ✘ hierarchy lost | ✘ | |
| Full backup / restore | ✔ | ✔ (verbatim) | |
| Study-deck exclusion tree | ✔ | ✔ | |

## 3. Data-integrity findings (executed, isolated data)

Method: an instrumented test (`HierarchyDiagnosticsTest`, branch `experiment/diag-hierarchy`, CI emulator API 36)
builds **in-memory Room databases** and drives the *real* `DeckRepository`, `CardRepository`, `ReviewRepository`
(with the real `Sm2Scheduler` / `FsrsScheduler`), `StatsRepository`, `BundleRepository`, the real
`DecksViewModel` and the pure helpers. It never opens the app's real database. Fixture: a chain
`L0 › L1 › L2 › L3 › L4`, each deck with 2 due, 2 new and 1 learned card (25 cards, 10 due, 10 new overall).
Raw output is reproduced in Appendix A.

### 3.1 How a deeper hierarchy enters the database

| Path | Result |
|---|---|
| `DeckRepository.createDeck(parent = <a lesson>)` | **accepted** (depth 5 created); no depth, existence, cycle or workspace check |
| Selective bundle import (valid, supported format) | **creates the full N-level tree** — a bundle made from a hierarchy exported elsewhere, or hand-edited |
| Full backup restore (valid, supported format) | restores `parentId` verbatim, any depth |
| Reading import | two levels only |
| CSV / JSON card import | flat — cannot create a hierarchy |
| UI | cannot create depth ≥ 3 today |

So **valid existing formats do create third-level decks**, and the app cannot display them.

### 3.2 Accessibility of deeper decks and cards

With the 5-level chain, the real `DecksViewModel` shows only `L0[L1]` with `total=10 due=4 new=4`. `L2`, `L3`, `L4`
(15 of the 25 cards) are reachable from **no** screen: not Decks, not the expand state. They remain reachable only
via Browse (all cards) and the global review.

### 3.3 Review participation and ancestor counts

| Scenario | Expected (recursive) | Actual |
|---|---|---|
| Study `L0` (due / new) | 10 / 10 | **4 / 4** |
| Study `L1` | 8 / 8 | **4 / 4** |
| Study leaf `L4` | 2 / 2 | 2 / 2 |
| Global queue | 10 / 10 | 10 / 10 (includes invisible decks) |
| Home counts (pair-wide) | 10 / 10 / 25 | 10 / 10 / 25 |
| Ancestor aggregate shown on `L0` (due / new) | 10 / 10 | **4 / 4** |

The user is therefore shown, and can study, **fewer cards than the global queue contains**; the same card appears
or doesn't depending on the entry point.

### 3.4 Parent deletion, cascade and orphaned data

| Action on the 5-chain | Remaining after | Orphans | Effect |
|---|---|---|---|
| `deleteDeckAndChildren(L0)` | `L2, L3, L4` (15 of 25 cards) | `L2` (parent `L1` gone) | nothing visible; cards still in the global queue |
| `deleteDeck(L1)` | `L0, L2, L3, L4` | `L2` | orphaned cards still reviewed (due 8, new 8) |
| `deleteDeckPromotingChildren(L0)` | `L1 → null, L2 → L1 …` | none | but only `L1`, `L2` become visible (still two levels) |

Hidden/unreachable data therefore **is created by ordinary deletes** once a third level exists, and the user has
no way to find or remove it.

### 3.5 Cycles and invalid parents

| Input | Result |
|---|---|
| `A.parent = B`, `B.parent = A` | accepted by the database; **neither is visible**; "study A" terminates (visited-set), returning only A/B cards (2/2) |
| `X.parent = X` | accepted; invisible |
| parent in another workspace | accepted |
| dangling parent (no row) | accepted (no FK) |
| Bundle import containing a cycle and a self-parent | the importer **breaks them** (3 decks created; stored `B→null, A→1, SelfParent→null`) |

Import is already defensive; the repository and the restore path are not.

### 3.6 Export / import of a deep subtree

* Selective export of the 5-level subtree: all 5 decks with parent links. Import into an empty DB recreates the
  full hierarchy (5 decks, 25 cards). Re-import is idempotent: 0 created, 5 reused, 25 skipped.
* Decks screen on the imported copy again shows only `L0[L1]` — the data round-trips; the UI does not.
* Malformed/deep bundles: a 500-level chain imported in 305 ms and a 3000-level chain in 1388 ms
  (`planDeckSteps` recursion survived on the IO thread).

### 3.7 Recursion safety (stack depth)

`BundleLogic.descendantsOf`, `DeckTree.buildDeckForest` and `DeckNode.subtree` are **recursive**. Measured maximum
chain depth before `StackOverflowError`, on threads with a stated stack size (diagnostic section 8):

| Thread stack | `descendantsOf` | `buildDeckForest` | `DeckNode.subtree` |
|---|---:|---:|---:|
| 256 KB | 10,142 | 8,112 | **1,561** |
| 1 MB (typical background/IO thread) | 16,286 | 13,028 | 13,027 |
| 8 MB (main thread) | 73,630 | 58,903 | 58,903 |

(An earlier run on the instrumentation thread overflowed already at depth 1000; that thread carries a deep test
harness stack, so it is not representative of the app — I report the table above as the honest figure.)

Conclusion: ordinary hierarchies (even 50 levels) are far from the limit, but a generated or hostile
bundle/backup of ≈ 10–15 k levels crashes the selective-export screen or the study-deck settings on an otherwise
valid database. The cost of making these helpers iterative is small, so new tree code **must** be iterative
(PR 1), which also removes the quadratic list building in `DeckNode.subtree` (2000-level chain: 19 ms, fine, but
growing quadratically).

### 3.8 Scale

320 decks / 16,000 cards: `observeDeckStats` 5 ms, global `buildQueue` 722 ms, Decks grouping 8 ms. The flat
per-deck statistics query is cheap enough that **aggregation should be done client-side from the flat result**,
not by a per-deck SQL subquery.

SQLite/engine capabilities (recursive CTE, `IN`-list limits, self-referencing foreign keys) are in §4.

## 4. Engine capability findings (for the design)

See Appendix A, sections 8 and 10 for raw output. Summary of what the recommended design relies on:

Measured on SQLite 3.44.3 (Android API 36 emulator), isolated Room database, `PRAGMA foreign_keys = 1`:

| Probe | Result | Consequence for the design |
|---|---|---|
| Recursive CTE, subtree of a 5000-level chain | 5000 rows in 3 ms, no stack use | Use `WITH RECURSIVE … UNION` for subtree ids/cards/due/new/delete. |
| Recursive CTE inside a parent cycle | terminates (2 rows) — `UNION` de-duplicates | Safe on dirty data even before repair. |
| Recursive CTE with a depth guard (`WHERE depth < 100`) | stops at 100 | A *soft* guard is cheap if ever wanted. |
| `IN (…)` with 900 / 5000 / 40000 bound variables | ok / ok / **fails** (`too many SQL variables`) | The current `getDueCardsIn(ids)` pattern breaks for big subtrees: replace with a CTE subquery. |
| Self-referencing FK `ON DELETE CASCADE`, delete the root of a 500 / 900-level chain | ok | |
| … of a **1100 / 5000-level** chain | **fails**: `too many levels of trigger recursion` | FK cascades run as triggers with a depth limit (1000). **Do not rely on `ON DELETE CASCADE` for decks.** |
| FK `NO ACTION` + one `DELETE … WHERE id IN (recursive CTE subtree)` on 5000 levels | ok, 0 rows left, 359 ms | Delete a subtree explicitly in a single statement; the FK is still checked at statement end and passes. |
| FK `NO ACTION`: delete a parent while children remain | rejected (`FOREIGN KEY constraint failed`) | The database then *prevents* orphans instead of silently creating them. |
| FK: insert a dangling parent | rejected | Prevents dangling parents (after repair). |
| FK: parent cycle / self-parent | **accepted** | A foreign key does not prevent cycles; keep the repository cycle check (and a CHECK `parentId <> id` is possible). |

Design consequence: add the foreign key on `parentId` **without `ON DELETE CASCADE`** (default `NO ACTION`), delete
subtrees with one CTE-based statement in a transaction, and enforce acyclicity in the repository.

## 5. Recommended hierarchy semantics

Principles: the tree is an **organisational structure for decks**; cards live in decks; scheduling and statistics
stay card-level and are untouched. No fixed maximum depth. Operations are defined on the **subtree**.

| # | Topic | Recommendation |
|---|---|---|
| 5.1 | Create root | Always available (header action). |
| 5.2 | Create sub-deck | **At any level**, from the row menu ("Add sub-deck") and from the focused deck's header. The parent must be in the same workspace (repository-enforced). |
| 5.3 | Rename / edit | Any deck; no structural effect. |
| 5.4 | Move / re-parent | Phase-2 capability: *Move to…* with a path-labelled destination picker that **excludes the deck and its own subtree** (cycle prevention at the UI) **and** a repository check (cycle prevention at the data layer). Move to root is allowed. Moves stay within the workspace. |
| 5.5 | Cycle prevention | Defence in depth: (a) picker excludes the subtree, (b) `DeckRepository.moveDeck` rejects a destination inside the moved deck's subtree, (c) the repair migration breaks existing cycles (the FK itself does not prevent them), (d) restore/import validators break cycles (import already does). |
| 5.6 | Delete deck | One dialog, always showing the **counts** (`N sub-decks, M cards`). Two modes: **Delete deck and everything inside** (whole subtree, cards included) and **Delete deck, keep its sub-decks** (children are re-parented to the deleted deck's **parent**, not to root; the deck's own cards are deleted — a prompt says so; "move cards to…" is an owner decision). Both run in a single transaction using one CTE-based `DELETE` (not FK cascade, §4). |
| 5.7 | Expand / collapse | Per-row, any depth; inline expansion bounded (§8); state preserved across rotation, process death and tab switches (`rememberSaveable`, later DataStore per workspace). |
| 5.8 | Study | **"Study" on any deck = the deck and its whole subtree** (matches what ancestor counts show). An advanced "this deck only" action on decks that hold both cards and sub-decks (owner decision, §10). |
| 5.9 | Counts and progress | Every row shows *its subtree's* total / due / new (and learned/progress bar where used), computed client-side from the flat per-deck stats by an iterative bottom-up pass. A deck with its own cards **and** sub-decks shows the sum; optionally "own: n" in the row detail. |
| 5.10 | Decks holding cards *and* sub-decks | **Allow.** It matches how people organise (a "Unit 1" with a few loose cards and Vocabulary/Grammar below). It requires the Study scope (5.8) and a visible "own cards" affordance, but forbidding it would break existing data and imports. |
| 5.11 | Subtree export | Selective bundle already exports any subtree. Keep format v1; add a bounded-depth reader. Optionally encode the path in CSV/JSON (`Languages/English/Go for it!`) — owner decision. |
| 5.12 | Import | Keep `(parent, name)` matching and cycle breaking. Add: iterative planner, depth *warning* (not rejection) above a soft threshold (e.g. 64), and a "deepest/largest" summary on the import preview. |
| 5.13 | Backup compatibility | The **full-backup JSON schema does not change**. Restore gains a validation/repair step (dangling → root, cycles broken, cross-workspace fixed) *before* insert, so v10's foreign key never rejects an old backup. Backups from the new version restore into the new version unchanged. |
| 5.14 | Search / navigation | Browse filter becomes subtree-aware ("Languages ›" includes its descendants, with a "this deck only" toggle). Pickers show the **path** (`Languages › English › Go for it! B1`) with an in-picker name search. Decks screen gets focused-subtree navigation and breadcrumbs (§8). A global deck-name search is an owner decision. |
| 5.15 | Sibling names | Not unique at the database level (existing data may duplicate). Pickers and breadcrumbs resolve ambiguity via the path. (Uniqueness per parent is an owner decision.) |
| 5.16 | Unusually deep / malformed data | No hard limit. Soft behaviour: all algorithms iterative and O(n); UI inline expansion is bounded and deeper levels are **entered** (focus mode); import warns above the soft threshold; repair migration breaks cycles deterministically. |
| 5.17 | Performance | Flat stats query + iterative client aggregation; subtree queries via recursive CTE (no `IN` id lists); `LazyColumn` with stable keys and a flattened visible-row list. Measured baseline (§3.8) leaves ample headroom. |

## 6. Options compared

* **Option A — UI first:** ship the two-level Calm List now, add recursion later.
* **Option B — architecture first:** do the whole hierarchy foundation, then build the UI once.
* **Option C — coordinated small PRs:** integrity and domain first in small slices, with a recursive UI that
  looks like the two-level Calm List appearing mid-sequence; each PR independently testable and mergeable.

| Criterion | A: UI first | B: architecture first | C: small coordinated PRs |
|---|---|---|---|
| Time to first visible value | **Shortest** | Longest (months of invisible work) | Medium — Calm List visible at PR 4 |
| Total effort | High (UI built twice) | Lowest in theory, highest in risk | **Lowest realistic** |
| Complexity per PR | Low, then very high at the retrofit | One very large, hard-to-review PR | **Low and uniform** |
| Data-integrity risk | **Unchanged** — latent third-level bug persists and UI deepens it | Lowest at the end; unknown while in flight | Eliminated early (PR 2–3), before any depth ≥ 3 affordance |
| Migration need | Deferred, but then runs against real user hierarchies | One migration, written blind to UI needs | One repair + FK migration, written when the semantics are agreed, tested by `MigrationTestHelper` |
| Backward compatibility | Easy now; harder once users have deep data | Good | Good (backup schema unchanged) |
| Regression risk | Medium → high at retrofit (two-level `DeckGroup` assumptions removed under a live UI) | High (big-bang) | **Low** (each PR small, behaviour-preserving until PR 5) |
| Testing | Retrofit needs every UI test redone | Domain well-tested; UI integration late | Pure-unit + migration + DAO + Compose tests added per PR |
| UI rework | **Full rework** at recursion time | None | None (the recursive row *is* the Calm List row) |
| Maintainability | Two tree implementations to remove | One | One |
| Performance | Adequate now; recursion later adds N+1 risk | Designed in | Designed in (flat stats + CTE) |

**My recommendation is Option C.** I partly disagree with the "UI first" instinct: the *visual* two-level Calm List
is the least expensive part. The cost is in `DeckGroup`/`buildGroups`, which hard-code "parent + direct
children". If the new Calm List is built on that, the recursion work throws it away. If PR 1 (pure iterative tree
+ aggregation) lands first, the two-level Calm List is **simply the recursive list limited to depth ≤ 2 in
practice** — no rework and no intermediate throwaway code. Equally, I disagree with Option B's long invisible
phase: the user sees nothing for weeks and the design is validated late.

## 7. Implementation sequence, PR boundaries, tests, migration

Each PR is behaviour-preserving for users until PR 4, mergeable on its own, and keeps CI green. Nothing here
changes SM-2/FSRS, the review-log schema, or the backup JSON schema.

| PR | Scope | Tests / acceptance |
|---|---|---|
| **0** Baseline | Commit Room `app/schemas/…/9.json`; make the integrity diagnostics a permanent instrumented test class (in-memory DB); document known third-level behaviour. | Schema JSON diff gate; diagnostics run in CI. |
| **1** Tree domain | Pure Kotlin `DeckTree` (iterative, cycle-safe): `forest`, `subtreeIds`, `ancestors/path`, `depth`, `aggregate(stats)`, `wouldCreateCycle(deck, newParent)`, `visibleRows(forest, expanded)`. Replace recursive `descendantsOf` / `buildDeckForest` / `DeckNode.subtree` call sites. | JVM unit tests incl. 100k-deck chain, cycles, forests; no Android deps. |
| **2** Subtree repository ops | `DeckDao` recursive-CTE queries (subtree ids, subtree cards/due/new); `ReviewRepository.buildQueue(deck)` → whole subtree; `deleteSubtree`, `deleteKeepChildren(→ grandparent)`, `moveDeck`; validation in `createDeck` (existence, same workspace, no cycle). | DAO/repo tests on in-memory DB for depth 1…50, orphan scenarios of §3.4 turn into "no orphans" assertions. |
| **3** Repair + FK migration (v10) | `MIGRATION_9_10`: repair (dangling → NULL, cycles broken at the lowest id, cross-workspace parent → NULL), rebuild `decks` with `parentId REFERENCES decks(id)` (**no** `ON DELETE CASCADE`: it fails beyond 1000 levels — §4), recreate indices; restore path validates before insert. | `MigrationTestHelper` from the committed v9 schema with seeded dirty data (dangling, cycle, self, cross-workspace); restore of an old backup; row/card counts preserved. |
| **4** Recursive Calm List | New Decks screen from the Calm List concept (D1–D10) rendered from `visibleRows`; expansion state; subtree aggregates; Study = subtree. Visually identical to the approved two-level design for one/two levels. | Compose screenshot tests (the B2 audit scenes), accessibility (labelled chevron/Study/More), RTL, 200 % font, 360×640. |
| **5** Management | Add sub-deck at any level, Move to…, delete dialogs with counts, optional "own cards" study. | UI tests for each; cycle-attempt tests. |
| **6** Navigation | Focused-subtree navigation + breadcrumbs, path-labelled pickers, subtree Browse filter, optional name search. | Compose tests; Browse query tests. |
| **7** Import/export robustness | Iterative `planDeckSteps`, depth warnings, import preview summary, optional CSV path encoding. | Malformed-bundle fixtures (depth 10 000, cycles); no StackOverflow. |

Rules: PR 4 does not expose "Add sub-deck" below the second level until PR 2 and PR 3 have shipped. If product
timing demands showing the tree earlier, PR 4 can ship read-only at any depth (it also *fixes* the invisible-deck
bug) before PR 5.

**Migration strategy.** (1) Commit the v9 schema JSON first so the migration is test-covered. (2) The v10 migration
is *repair-then-constrain*: it must never fail on a dirty production DB; unrepairable parent references become
`NULL` (the deck surfaces at root rather than disappearing). (3) The restore path validates before inserting, and
inserts parents before children or defers FK checks, so an old backup cannot violate the new constraint.
(4) Downgrade is not supported (as today).

## 8. Modern Premium tree UI (evolution of the Calm List)

Conceptual mockups only — they are **not** application screenshots: `previews/decks/sheet-T-tree.png`
(individual frames `T1…T6-*`). Built by the same generator as the B2 mockups, from `tokens.json`, at true dp scale.

![Recursive tree concept](previews/decks/sheet-T-tree.png)

Design rules:

1. **Same row as the Calm List.** One row = chevron (only when it has children) + name + one meta line
   (`total · due · new`) + *Study* + *More*. For one or two levels the result is the approved Calm List.
2. **Flat compact child rows, no nested cards.** Each root is one tonal card; descendants are rows inside it,
   separated by hairlines. Never a card inside a card.
3. **Bounded indentation.** 16 dp per level for at most 3 inline levels (48 dp); a thin vertical guide connects a
   child to its parent. Deeper levels are **entered**, not indented (a right-pointing chevron replaces the
   expand chevron on the third inline level).
4. **Focused subtree + breadcrumbs.** Entering a deck replaces the list with that deck as the header (back,
   name, meta, **Study** for the whole subtree, More) and a tappable breadcrumb
   (`Languages › English › Go for it! B1`) that scrolls horizontally and truncates in the middle. This keeps long
   paths usable without unbounded indentation.
5. **Progressive disclosure.** Roots collapsed by default; expansion state is remembered per workspace; "Expand
   all / Collapse all" lives in the overflow menu, not in the screen chrome.
6. **Contextual actions.** Row **More** menu: Add sub-deck, Rename, Move to…, Delete…, Study this deck only
   (when it has both cards and children). Row **Study** always studies the subtree and has a content description
   with the name ("Study Linear Algebra, 7 due").
7. **Accessibility.** All icon buttons ≥ 48 dp with labels; chevron announces *expanded/collapsed*; Study
   announces the scope; row order and focus follow reading order; RTL mirrors indentation, guides and breadcrumb
   separators (shown in the Persian frames).
8. **Large fonts and small phones.** At 130–200 % font scale the row wraps (the 200 % frame T6 shows it); **at
   ≥ 130 % indentation is collapsed** to one level and depth is conveyed by drilling in, because per-level
   indentation otherwise steals the width the text needs. On 360×640 the same rules apply (frame
   `T2-…-360x640`). On tablets (≥ 600 dp) a two-pane layout (tree left, focused deck right) is a later option.
9. **Long names** wrap to two lines then truncate; the full name is in the focus header and the breadcrumb.
10. **Performance.** The visible rows are a flattened list (`visibleRows`) with stable keys (`deckId`); expansion
    toggles only re-emit that list; stats come from the flat per-deck query. Nothing is recomputed per row.
11. **Simple for one or two levels.** A user with 12 flat decks sees no chevrons, no indent and no breadcrumb —
    exactly the Calm List.

## 9. Updated conceptual Decks direction

The Calm List (PR #32, D1–D10) is unchanged in spirit and **gains** only: a bounded tree row, focus navigation +
breadcrumb, a labelled *Add sub-deck / Move / Delete…* menu, and subtree-aware Study and counts. Specifically:

* D1–D10 still stand (density, one Study affordance per row, no FAB/duplicate CTA, labelled actions, etc.).
* Add: **D11** subtree Study and aggregated counts; **D12** bounded indentation + drill-in; **D13** breadcrumb
  focus navigation; **D14** delete dialog with counts and two modes; **D15** path-labelled pickers and subtree
  Browse filter.
* The two-level Calm List implementation is not started; when approved it is built as PR 4 above, not as a
  separate throwaway screen.

## 10. Decisions that genuinely needed the owner (answered — see §11)

1. **Study scope default.** Recommend: "Study" = whole subtree; "this deck only" as a secondary action. Confirm.
2. **Decks that hold cards and sub-decks.** Recommend allow. Confirm.
3. **Delete "keep sub-decks".** Recommend re-parent to the deleted deck's parent and delete the deck's own cards
   (with a warning). Alternative: ask where to move its cards. Choose.
4. **Repair policy in the v10 migration.** Dangling/foreign-workspace parent → become root; cycles broken at the
   lowest id. Acceptable?
5. **Move / re-parent** — in the first hierarchical release or later (PR 5)?
6. **Global deck-name search** (and Browse subtree filter default) — include?
7. **Sibling-name uniqueness** — enforce per parent, or allow duplicates and disambiguate by path?
8. **CSV/JSON path encoding** — add hierarchy to share formats, or leave them flat?
9. **Manual ordering** of decks (today: name / createdAt) — needed now?
10. **Soft depth warning threshold** on import (suggested 64) — any product opinion?
11. Still open from earlier: Persian descriptions (approved vs shortened), D1–D10 approval, PR #32 approval.

---

## 11. Owner decision record (2026-12-07)

The hierarchical deck system is a **mandatory core requirement**. Option C is accepted: data integrity and domain
correctness first, then the Modern Premium recursive Decks UI. No temporary two-level UI will be built.

### 11.1 Product decisions

| # | Topic | Decision |
|---|---|---|
| 1.1 | Study scope | Study on a deck = its **entire subtree** by default; **"Study this deck only"** as a secondary action where applicable. Subtree counts and progress use the **same semantics** in Decks, Browse, Review and relevant statistics. Scheduling, daily limits, exclusions, SM-2 and FSRS are preserved; **no card is ever duplicated** in a queue. |
| 1.2 | Cards and sub-decks | A deck may hold direct cards, child decks, or both. **No separate folder entity** unless a compelling architectural need is shown. |
| 1.3 | Deletion | Two explicit operations: (1) delete the deck and its entire subtree; (2) delete the deck, **preserving descendants** — direct children re-parented to the deleted deck's parent (or root); if it has direct cards the user **moves them to another valid deck or explicitly deletes them**, the non-destructive option preferred, never silent deletion; moved cards keep identity and learning history. Accurate recursive deck and card counts are shown before any destructive operation. All modifications are atomic. Dependent-entity impact reviewed before finalising (§11.2). |
| 1.4 | Migration v9 → v10 | Approved in principle: missing parents → root; cross-workspace parent references removed (decks never change workspace); self-parents repaired; cycles broken deterministically at the lowest id; **nothing deleted by repair**; valid ids and relationships preserved; a non-sensitive repair summary recorded. Self-referencing FK **without** deck-level CASCADE, subject to migration tests. Explicitly verify the table rebuild does not delete cards or other dependents. **No destructive fallback.** If the migration cannot complete safely it fails atomically, leaving the database unmodified. |
| 1.5 | Move / re-parent | In the first complete hierarchical release. Moves a deck with its subtree within the workspace, or to root. Rejects self-parenting, moves into descendants and cross-workspace moves — **validated in the repository**, not only in the UI. Cards, ids, scheduling state and history preserved. |
| 1.6 | Search | Deck-name search across all levels of the active workspace, results with full path, direct navigation to the deck. Existing card search preserved. Browse deck filter becomes subtree-aware with clear scope semantics. |
| 1.7 | Deck names | Unique sibling names **preferred for newly created or renamed decks** (same parent, same workspace); the same name may exist under different parents. Legacy duplicates preserved — never auto-renamed, merged or deleted. Stable ids are identity; names/paths are never the sole identifier. Import name conflicts handled explicitly; repeated-import de-duplication kept without silently combining distinct decks. **No database uniqueness constraint** until compatibility is fully understood. |
| 1.8 | Import / export | Hierarchy-preserving exports. Selective bundle and full backup stay compatible; existing flat CSV/JSON stay importable. Optional *Deck Path* column for hierarchical CSV, with unambiguous encoding (names containing the separator handled) and stable references where appropriate. Never silently flatten or merge distinct hierarchies. Format changes documented and backward-compatible where possible. |
| 1.9 | Manual ordering | Deferred to a future enhancement; existing deterministic ordering preserved. |
| 1.10 | Depth | **64 levels = soft import warning**, not a product limit. Iterative algorithms, cycle detection, resource-aware validation, bounded UI indentation. Malformed or excessively resource-intensive imports fail **safely and atomically** with a clear explanation. |

Design decisions (from `DECKS_SCREEN_PROPOSAL.md`): D1–D7 approved; **D8 revised — recursive hierarchy mandatory**;
D9 approved, limited to correct loading-state handling; D10 approved (Decks-local inset correction); D11–D15
approved in principle, subject to implementation and device validation. The Calm List visual language stays: one
soft surface per root group, flat descendant rows, bounded indentation, focused subtree navigation and breadcrumbs,
progressive disclosure, RTL and large-font support, accessible Study and management actions. Users with simple flat
collections must not see unnecessary complexity.

Persian Home descriptions: the shortened texts are kept (recorded in `LOCALIZATION_REVIEW_OUTSTANDING.md`).

### 11.2 Dependent-entity impact (reviewed for the deletion and migration semantics)

| Entity | Relationship to decks / cards (today) | Impact |
|---|---|---|
| `cards` | `deckId → decks.id` **ON DELETE CASCADE** | Deleting a deck row deletes its direct cards. *Moving* cards (update `deckId`) keeps the card id and everything below. |
| `card_schedules` | → `cards.id` CASCADE | Deleted with a card; preserved on move. |
| `review_logs` | → `cards.id` CASCADE | **Learning history is deleted with a card**; preserved on move. Destructive dialogs must say so. |
| `card_tags`, `card_links` | → `cards.id` CASCADE | Deleted with a card; preserved on move. |
| `reading_books.deckId`, `reading_chapters.deckId` | soft reference, **no FK, by design** (the reader falls back to its default deck when the deck is gone) | Deleting a book's or chapter's deck leaves a dangling soft reference that the reader already tolerates. Deleting a reading book does not delete its decks. No change needed; B2.0 tests pin this behaviour. |
| `decks.parentId` | no FK today | To become a `NO ACTION` self-FK in v10 (§4). |
| Excluded-deck ids (DataStore) | id set, no FK | Stale ids after deletion are harmless today; B2.2 should prune them. |

**Migration hazard to verify first in B2.3:** rebuilding `decks` with the standard *create new → copy → drop old →
rename* sequence executes `DROP TABLE decks`; if foreign-key enforcement is active at that moment, SQLite performs
an implicit `DELETE` that **cascades into `cards` and from there into schedules, review logs, tags and links**.

**Constraint (maintainer, 2026-12-07):** `PRAGMA foreign_keys` cannot be changed inside an active transaction, and Room
runs migrations inside one, so a `PRAGMA foreign_keys = OFF` inside a `Migration` must **not** be assumed to work.
Before any production implementation, B2.3 must establish experimentally (API 26 and 36): the real Room/SQLite
transaction lifecycle during migration; a verified non-destructive rebuild technique; that dropping/rebuilding `decks`
cannot cascade-delete dependents; `PRAGMA foreign_key_check` before accepting the migration; foreign keys enabled in
the resulting database; workspace and cycle invariants checked independently; **entity contents** compared before and
after (not row counts or identity hashes); rollback and failure recovery through the real app database-opening path.
No destructive fallback.

### 11.3 Implementation sequence (approved)

| Phase | Scope |
|---|---|
| **B2.0** | Baseline and tests: commit the actual Room v9 schema; permanent integrity diagnostics and regression tests; known defects become documented reproductions and future regression cases **without making main's required CI fail**. |
| **B2.1** | Tree domain engine: iterative, cycle-safe operations; deep and wide trees, malformed relationships, workspace isolation, aggregates, stable identity. |
| **B2.2** | Repository operations: subtree-aware queries, study scope, deletion, movement, relationship validation; recursive CTEs that stay cycle-safe on dirty data and never cross workspace boundaries; no oversized parameter lists. |
| **B2.3** | Migration and integrity: v9 → v10 with tests; the **minimum import/restore validation needed for the new invariants ships here**, not in B2.6. |
| **B2.4** | Recursive Modern Premium Decks UI: subtree aggregation, expansion state, accessibility; existing deeper decks become visible. |
| **B2.5** | Management and navigation: safe management actions, deep navigation, breadcrumbs, path-labelled pickers, search. Arbitrary-depth creation is exposed only when all integrity, visibility, navigation, deletion and import/restore safeguards are in. |
| **B2.6** | Import/export enhancements: hierarchy-aware interchange, import previews, resource safeguards, compatibility tests. |
| **B2.7** | Integration validation: technical, migration, performance and device validation. |

Each phase is its own PR, reviewed before merge; an implementation and verification report precedes the next phase.

### 11.4 Testing requirements (approved)

Beyond build, unit tests and lint: `MigrationTestHelper` with the actual exported schema files; migrations from
every supported database version and the complete chain; older supported Android versions, not only API 36;
ids, card contents, scheduling state, review history, reading associations and workspace ownership verified before
and after migration; rollback on failure; orphan, cycle, self-parent and cross-workspace repair; mixed direct-card
and child-deck structures; both delete modes; deep and wide collections; old backup restore and import/export round
trips; all existing learning behaviour unchanged. No unrelated dependency upgrades; any test-only tooling change is
narrowly scoped and explained.

### 11.5 Owner requirements from B2.2 device testing (2026-12-09; mandatory; approved with the assessment)

During physical-device testing of B2.2 (main `a044aa1`) the owner observed two things:
1. Decks and lessons can be created, but no sub-deck inside a lesson.
2. "Keep lessons" turns the lessons into top-level decks without asking where they should go.

Both are the intended limits of today's two-level screen (B2.4/B2.5). They clarify the following requirements, which
are **mandatory** for the final hierarchy.

**R1 — Arbitrary depth.**
* Every deck can have child decks, and every child can have its own. There is no fixed depth limit.
* A user can create several children at any level.
* Every deck may hold direct cards and child decks together (decision 1.2).
* The same model applies in Language Learning and General Learning workspaces.
* The soft 64-level advisory (decision 1.10) may stay, but it never prevents deeper nesting.

**R2 — Move and re-parent.** Every deck, nested ones included, can:
* move under another valid deck of its workspace;
* move to the top level;
* carry its whole subtree with it.

Rules:
* Moving any deck, nested ones included, preserves its **entire subtree** and its learning data: deck and card ids,
  descendants, schedules, review history, tags and associated data.
* Cycles, self-parenting and invalid destinations are refused. Destinations follow the R3 validation below.
* A clear destination picker and an operation preview are provided.
* A move uses the same preview and stale-confirmation protection as the transactional deletions: the preview is
  recomputed and compared inside the write transaction, and a changed situation moves nothing.
* Moving is available on its own, not only as part of a deletion (decision 1.5). **Moving to the top level is a normal,
  independent operation.**

**R3 — Deleting while preserving descendants: an explicit destination.**

* **Interim:** B2.2's automatic promotion is acceptable for now, for compatibility with the current two-level
  interface. "Keep lessons" sends the lessons to the deleted deck's parent, which for a top-level deck is the top
  level.
* **Final (B2.5 management UI):** preserving descendants **requires an explicit destination choice**. The choices are:
  * move the preserved child subtrees under another valid deck;
  * move them to the deleted deck's parent, when it has one;
  * promote them to independent top-level decks;
  * delete the entire subtree, after explicit confirmation.
* No destination is chosen silently, and no destructive action is preselected. The confirmation stays unavailable
  until every required choice has been made.
* If the deleted deck holds direct cards, their destination, or their explicit deletion, is a **separate** decision
  (decision 1.3).
* Nothing is silently deleted, relocated or discarded.

**Destination validation** applies to the children's destination, the direct cards' destination and a move's new
parent. A destination must:
* exist;
* belong to the same workspace;
* survive the operation;
* not create a cycle;
* not lie inside the subtree being deleted (the deleted deck and everything below it).

**Preview and transaction:**
* The operation preview includes the destination and every affected identity: the deleted, moved and re-parented
  decks and the affected cards.
* Every material detail is revalidated inside the write transaction. Every change is atomic and protected against
  stale confirmations.

**Names:** the approved sibling-name policy (decision 1.7) is unchanged.
* A move or a re-parenting never silently renames, merges or discards decks because of a name conflict.
* Legacy duplicate names stay accessible and are told apart by identity and path.

*This revises decision 1.3 and §5.6 ("children re-parented to the deleted deck's parent").* That destination stays as
one of the choices, no longer the default or the only one.

**R4 — Terminology.**
* User-facing texts use one concept, **Deck / Sub-deck**, instead of "book" and "lesson" as if they were different
  things.
* "Book" also names Reading books, which are a different concept.
* There is no separate database entity type for root and nested decks. There isn't one today: a top-level deck is a
  deck whose `parentId` is null.

The assessment of these requirements against the code and their effect on v10 are in
`docs/engineering/HIERARCHY_REPOSITORY_OPERATIONS.md` §7.

**Approved implementation sequence (owner, 2026-12-09).** It refines §11.3.

| Phase | Scope |
|---|---|
| **B2.3** | v9 → v10 migration; malformed-parent repair (decision 1.4); the `NO ACTION` parent foreign key; the required import and restore validation |
| **B2.4** | Recursive hierarchy presentation; unified Deck / Sub-deck terminology |
| **B2.5a** | Destination selection, previewed moves and the repository extensions (§7.2 there) |
| **B2.5b** | The complete management UI: arbitrary-depth creation, moving, promotion and safe deletion |
| **B2.6** | Hierarchical import and export enhancements |
| **B2.7** | Final validation |

Conditions:
* B2.5a may be developed alongside B2.4 **after B2.3 is approved**, as long as each PR stays independently
  reviewable.
* **No additional schema columns** are authorised solely for these requirements.
* The soft depth advisory stays, with no fixed depth limit.
* B2.3 starts only after B2.2's physical-device acceptance and explicit authorisation.

### 11.6 Deck overview and search (owner, 2026-12-10; mandatory; from B2.2 device testing)

**R5 — The redesigned Decks screen provides:**
* a compact **overview of the active workspace**: total decks, total cards and the relevant learning progress (due,
  new, learned);
* a **searchable deck hierarchy**. Search covers **every level**, including collapsed and deeply nested decks;
* **full hierarchy paths** in the results (for example *Unit 1 › Grammar › Verbs*);
* a **clear distinction between decks with identical names**. The path tells them apart, and where even the paths
  are identical (legacy duplicate siblings, decision 1.7) a secondary detail does, such as the card count or creation
  date. Decks are never renamed for this;
* **accurate aggregates**. Every card is counted once and every deck once: never a deck's count together with its
  ancestors' (decision 1.1, B2.2b);
* **multilingual text and RTL**: matching that ignores letter case, paths isolated as bidirectional text, and
  correct layout in Persian.

**Placement.**
* R5 belongs to **B2.4**, together with the recursive presentation. Deck search (decision 1.6) moves from B2.5 to B2.4.
* **B2.5 coordinates:**
  * actions on a search result (open, study, the management actions);
  * one shared search-and-path component for the destination pickers (Move to…, the card editor, Quick Lookup);
  * the subtree-aware Browse filter (decision 1.6).

**Already available, no schema change:**
* `DeckForest.preOrder` and `pathOf` give every deck and its path at any depth.
* The one-snapshot subtree counts (B2.2b) give the aggregates.
* The overview's totals are the sum of every deck's *own* counts, which equals the sum of the top-level decks'
  subtree counts.

**Implementation notes:**
* Search runs over the whole forest, not over the rows on screen, so collapsed and deep decks are found.
* Persian text matching should tolerate the Arabic and Persian forms of *yeh* and *kaf* (ي/ی, ك/ک) and the
  zero-width non-joiner. This is to be confirmed with the localization review.

### 11.7 Hierarchical full-backup merge (owner, 2026-12-12; mandatory B2.6 requirement and acceptance criterion)

**Observed** during the combined B2.3 + NAV-01 device acceptance (check C5). Merging a full backup turns the imported
sub-decks into independent top-level decks: the children of *Second Book* appeared at the root. Today's merge works
this way by design:
* it matches decks by name in the active workspace;
* it creates missing decks at the top level.

It is not a NAV-01 regression. It is **unacceptable for the completed hierarchy** and is registered as **HD-18**
(`docs/engineering/HIERARCHY_BASELINE.md` §3).

**Hierarchical merge must:**
* preserve complete parent–child relationships at **arbitrary depth**;
* preserve **empty decks**;
* preserve **mixed** decks that hold both direct cards and child decks;
* keep every card in its intended deck;
* **remap imported identities and references safely**, so that nothing attaches to an unrelated existing deck that
  happens to reuse an id;
* never merge similarly or identically named decks unintentionally, with **explicit conflict-resolution behaviour**;
* preserve the existing user data;
* stay **atomic** and fully recoverable through **Undo**, through the existing recovery backup;
* work in **Language Learning and General Learning** workspaces.

**Rules:**
* An imported hierarchy is never silently flattened.
* The **destination-workspace policy** and the **name-conflict behaviour** must be reviewed explicitly with the owner
  before B2.6 implementation starts. Today's merge puts everything into the active workspace and reuses decks with
  the same name.
* It is not implemented in B2.3 or the NAV-01 closure. Acceptance is on a physical device, like R1–R5.

## Appendix A — Diagnostic evidence

Source: `HierarchyDiagnosticsTest` on branch `experiment/diag-hierarchy` (never merged; no app code changed),
workflow run on an API 36 x86_64 emulator, in-memory databases only. Raw output of the final run follows.

```text
=== 1. How depth > 2 can enter the database (DAO / repository level)
createDeck(parentId = <a lesson>) accepted at depth 5: decks=[L0->null, L1->1, L2->2, L3->3, L4->4]
DeckRepository has no depth check, no cycle check and no workspace check; DeckDao has no foreign key on parentId.

=== 2. Decks screen (real DecksViewModel) with a 5-level chain
groups = L0[L1] total=10 due=4 new=4
visible deck names = [L0, L1]  (L2, L3, L4 present? [false, false, false])
real totals: all 5 decks = 25 cards; L0 group reports totalCards above

=== 3. Review queues (real ReviewRepository) with a 5-level chain; each deck has 2 due, 2 new, 1 learned
study L0 (expected whole subtree = 10 due + 10 new): due=4 new=4
study L1 (expected 8 due + 8 new): due=4 new=4
study L4 (leaf, expected 2 + 2): due=2 new=2
study everything (global): due=10 new=10
Home counts (StatsRepository, pair 1): due=10 new=10 total=25

=== 4. Deletion semantics (isolated copies of the 5-level chain)
deleteDeckAndChildren(L0): decks left=[L2, L3, L4], cards left=15 of 25, orphans=[L2], visible on Decks screen=[]
deleteDeck(L1, a lesson that has children): decks left=[L0, L2, L3, L4], cards left=20, orphans=[L2], visible=[L0]
   orphaned cards still in the global queue: due=8 new=8
deleteDeckPromotingChildren(L0): decks=[L1->null, L2->2, L3->3, L4->4], orphans=[], visible=[L1, L2]
decks.parentId has no foreign key; only cards.deckId has ON DELETE CASCADE, so deleting a deck removes its own cards but never its descendants.

=== 5. Cycles, self-parent and cross-workspace parents (what the database accepts)
A->B and then A.parentId=B accepted: [A->2, B->1] (a cycle)
Decks screen with the cycle: visible=[] (neither is top-level)
study A with the cycle terminates: due=2 new=2
self-parent accepted: [S->1]; visible=[]
child in workspace 2 with a parent in workspace 1 accepted: [PairOneParent(pair 1)->null, PairTwoChild(pair 2)->1]

=== 6. Selective export and import of a 5-level subtree (real BundleRepository, two isolated databases)
export(L0): decks in file=[L0, L1, L2, L3, L4], parents=[L0->null, L1->1, L2->2, L3->3, L4->4]
import into an empty database: ImportReport(decksCreated=5, decksReused=0, cardsImported=25, cardsSkipped=0, booksImported=0, chaptersImported=0)
imported hierarchy: [L0->null, L1->L0, L2->L1, L3->L2, L4->L3], cards=25
second import (re-import dedupes by parent + name): ImportReport(decksCreated=0, decksReused=5, cardsImported=0, cardsSkipped=25, booksImported=0, chaptersImported=0); decks now=5, cards=25
Decks screen on the imported copy shows: L0[L1] total=10 due=4 new=4

=== 7. Malformed and very deep imported hierarchies (isolated)
import of a chain 500 levels deep: 500 decks, 500 cards in 446 ms
   Decks screen groups=1; deepest visible level=2; decks stored=500
import of a chain 3000 levels deep: 3000 decks, 3000 cards in 2071 ms
   Decks screen groups=1; deepest visible level=2; decks stored=3000
import with a parent cycle and a self-parent: ImportReport(decksCreated=3, decksReused=0, cardsImported=3, cardsSkipped=0, booksImported=0, chaptersImported=0); stored=[B->null, A->1, SelfParent->null] (the importer breaks cycles)

=== 8. Recursion depth of the pure hierarchy helpers (stack safety), measured on threads with a stated stack size
stack 256 KB: max chain depth before StackOverflowError: descendantsOf=10142, buildDeckForest=8112, DeckNode.subtree=1561
stack 1024 KB: max chain depth before StackOverflowError: descendantsOf=16286, buildDeckForest=13028, DeckNode.subtree=13027
stack 8192 KB: max chain depth before StackOverflowError: descendantsOf=73630, buildDeckForest=58903, DeckNode.subtree=58903
subtree of a 2000-level chain (8 MB stack, quadratic list building): ok in 27 ms

=== 10. SQLite capabilities for subtree queries (isolated Room database)
sqlite_version = 3.44.3
PRAGMA foreign_keys = 1 (Room turns it on)
recursive CTE descendants of the root of a 5000-level chain = 5000 in 3 ms (no stack involved)
recursive CTE from a deck inside a parent cycle terminates (UNION de-duplicates) = 2 in 0 ms
recursive CTE with a depth guard of 100: [101, 100]
IN-list with 900 bound variables: 900
IN-list with 5000 bound variables: 5000
IN-list with 40000 bound variables: FAILS: too many SQL variables (code 1 SQLITE_ERROR): , while compiling: SELECT COUNT(*)
prototype ON DELETE CASCADE, delete the root of a 500-level chain: ok, rows left = 0
prototype ON DELETE CASCADE, delete the root of a 900-level chain: ok, rows left = 0
prototype ON DELETE CASCADE, delete the root of a 1100-level chain: FAILS: SQLiteException too many levels of trigger recursion (code 1 SQLITE_ERROR)
prototype ON DELETE CASCADE, delete the root of a 5000-level chain: FAILS: SQLiteException too many levels of trigger recursion (code 1 SQLITE_ERROR)
prototype NO ACTION FK + one DELETE over a recursive-CTE subtree of a 5000-level chain: ok, rows left = 0 in 359 ms
prototype NO ACTION FK: deleting only the root while children remain: FAILS: SQLiteConstraintException FOREIGN KEY constraint failed (code 787 SQLITE_CONSTRAINT_FOREIGNKEY)
prototype FK rejects a dangling parent: FAILS: SQLiteConstraintException FOREIGN KEY constraint failed (code 787 SQLITE_CONSTRAINT_FOREIGNKEY)
prototype FK and a parent cycle: cycle accepted (a foreign key alone does not prevent cycles)
prototype FK: self-parent: self-parent accepted

=== 9. Scale: query and queue time with many decks and cards (isolated)
seeded 320 decks, 16000 cards
observeDeckStats: 320 rows in 6 ms
global buildQueue: due=3200 new=3200 in 1184 ms
Decks screen grouping: 40 groups, visible decks=80 of 320, in 12 ms
```

The diagnostic source (`HierarchyDiagnosticsTest.kt`, `hier-diag.yml`) lives only on the experiment branch
`experiment/diag-hierarchy`; it is not part of the app and not part of this PR.
