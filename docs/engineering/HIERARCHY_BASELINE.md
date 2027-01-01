# Hierarchical decks — B2.0 baseline: schema, integrity tests and known-defect register

Phase **B2.0** of the hierarchical deck system (decision record: `docs/design/HIERARCHICAL_DECKS_CONSULTATION.md`
§11). It changes **no application behaviour and no production schema**. It adds:

1. the committed Room **v9 schema** (`app/schemas/com.rahmanilab.yamora.data.local.YamoraDatabase/9.json`), generated
   by the build and checked by required CI;
2. permanent **integrity tooling** for tests (`HierarchyIntegrityProbe`, `V9Fixture`, `HierarchyTestEnv`);
3. **reproductions** of every known hierarchy defect, and **invariants** that must survive B2.1–B2.7;
4. an **instrumented-test workflow** on API 26 (minSdk) and API 36.

**Register status (2026-12-12):**
* B2.2 is complete and device-accepted (`a044aa1`). B2.3 is complete and device-accepted: PR #58, merged `57c346a`.
* HD-02 to HD-07, HD-10, HD-12, HD-13, HD-16 and HD-17 are fixed. HD-14 is fixed for the tree helpers (B2.2a) and,
  with HD-15, for the import planner in B2.6 (PR #76, device-accepted 2027-01-01, awaiting merge approval).
* HD-01 (two-level screen) and HD-11 (deep imported hierarchies not shown) are **fixed in B2.4**: inline levels in
  B2.4b (PR #66), focused deck views in B2.4c (PR #69, device-accepted 2026-12-20; `B2.4C_FOCUSED_DECK_VIEW.md`). Their
  reproductions are retired; the regression tests are `DeepReachabilityTest`.
* HD-08 and HD-09 (no parent foreign key; malformed links stored by restore) are fixed by B2.3 (PR #58, merged;
  `V10_MIGRATION.md`).
* HD-18 (full-backup merge flattens the hierarchy) is fixed in B2.6 (PR #76, device-accepted 2027-01-01, awaiting
  merge approval; `B2.6_HIERARCHICAL_BACKUP.md`).
* NAV-01, a navigation defect outside this register, is fixed and device-accepted (PR #60; `UI_UX_ROADMAP.md`
  §8.6).

## 1. What runs where

| Suite | Location | Runs in | Purpose |
|---|---|---|---|
| `HierarchyPureLogicBaselineTest` | `app/src/test/…/hierarchy/` | **required CI** (`Android CI`, JVM) | Pure helpers: HD-13, HD-14, HD-15 reproductions; ordering/cycle invariants |
| `SchemaBaselineTest` | `app/src/androidTest/…/hierarchy/` | `Android instrumented tests` (API 26, 36) | `MigrationTestHelper` builds v9 from the JSON; the current code must open it (identity hash) and read the v9 fixture |
| ~~`KnownHierarchyDefectsTest`~~ | same | same | HD-01 … HD-12 reproductions with the real DAOs, repositories and `DecksViewModel`. **Retired in B2.4c**: every reproduction became a regression test (the table in §3 names each) |
| `DeepReachabilityTest` | same | same | HD-01 and HD-11 regression (B2.4c): every deck of a 50-level chain, a branching hierarchy and a five-level imported bundle is reached by taps at normal and large font, with its full path and parent |
| `HierarchyBaselineInvariantsTest` | same | same | Behaviour that is correct today and must stay so |
| Schema drift gate | `.github/workflows/android-ci.yml` | **required CI** | Fails when a build regenerates `app/schemas` differently from what is committed (Room rewrites the file only when the schema *content* differs, so a hand-edited identity hash alone is caught by `SchemaBaselineTest`, not by the gate) |

**Review rule (maintainer, 2026-12-07):** the instrumented workflow is not a branch-protection check, but a green
run on **both API 26 and API 36** on the final head is a **mandatory review criterion** for every hierarchy and
migration PR. Branch protection is not changed in this phase.

Isolation: every instrumented test uses an in-memory database, except `SchemaBaselineTest`, which uses its own test
file (`b2-schema-baseline-test.db`, deleted after each test). The app's database is never opened. The app's settings
are only **read** (active workspace, daily limits, excluded decks); two tests that depend on the global queue are
skipped (JUnit *assume*) on a device whose settings exclude decks.

## 2. How the reproductions work

A reproduction asserts today's **defective** behaviour, so it passes now and documents the defect exactly. When a
phase fixes the defect the reproduction fails on purpose; the fixing PR replaces it with a regression test for the
**target** behaviour below and updates this register. A defect therefore cannot be fixed silently, or return
silently. Main's required CI stays green throughout.

## 3. Known-defect register

| ID | Defect (verified) | Reproduction | Fix phase | Target behaviour |
|---|---|---|---|---|
| HD-01 | ~~Decks screen shows only roots and their direct children; depth ≥ 3 is invisible~~ **Fixed in B2.4**: every level inline up to the indentation limit (B2.4b, PR #66), and every deck's focused view, reached by its name or drill-in mark, with breadcrumb and one-level-up Back (B2.4c) | regression: `DeepReachabilityTest.hd01_…` | **B2.4b + B2.4c** | Every deck is reachable on the Decks screen |
| HD-02 | ~~Ancestor totals/due/new include only direct children~~ **Fixed in B2.2b** (every Decks row counts its whole subtree; showing every depth is HD-01) | regression: `SubtreeStudyScopeTest.hd02_…` | **B2.2b** | Subtree aggregates (L0 of the 5-chain: 25 / 10 / 10) |
| HD-03 | ~~Studying a deck queues itself + direct children only~~ **Fixed in B2.2b** | regression: `SubtreeStudyScopeTest.hd03_…` | **B2.2b** | Whole subtree by default; "this deck only" as an option (repository level) |
| HD-04 | ~~"Delete with sub-decks" deletes direct children only; grandchildren orphaned, invisible~~ **Fixed in B2.2c** (atomic whole-subtree deletion with a precise preview; the screen blocks it while descendants are hidden) | regression: `DeckOperationsTest.hd04_…`, `DecksDeletionSafeguardTest` | **B2.2c** | Whole subtree deleted atomically, counts shown first |
| HD-05 | ~~Deleting a deck with children orphans them; their cards stay in the global queue~~ **Fixed in B2.2c** for every delete path (the FK itself is B2.3) | regression: `DeckOperationsTest.hd05_…` | **B2.2c** / B2.3 (FK) | No delete path can orphan; FK rejects it |
| HD-06 | ~~"Delete, keep sub-decks" promotes children to root, not to the deleted deck's parent~~ **Fixed in B2.2c** (repository; the screen offers it only without own cards) | regression: `DeckOperationsTest.hd06_…` | **B2.2c** | Re-parent to the deleted deck's parent; direct cards moved or explicitly deleted |
| HD-07 | ~~`createDeck` accepts a missing parent and a parent in another workspace~~ **Fixed in B2.2c** | regression: `DeckOperationsTest.hd07_…` | **B2.2c** | Rejected in the repository |
| HD-08 | ~~`decks.parentId` has no foreign key~~ **Fixed in B2.3** (schema v10: `NO ACTION` self-referencing key; the v9 → v10 migration repairs first) | regression: `ParentForeignKeyTest.hd08_…`; `migration.Migration9To10Test` | **B2.3** | Self-referencing FK, **no** deck-level cascade |
| HD-09 | ~~The restore insert step stores self-parents and cycles; such decks are invisible everywhere~~ **Fixed in B2.3** (the restore repairs as the migration does and inserts parents first) | regression: `backup.RestoreHierarchyRepairTest.hd09_…` | **B2.3** | Restore validates/repairs before inserting |
| HD-10 | ~~`restoreBackupJson` wipes all tables **before** its insert transaction: a failing backup leaves an empty database~~ **Fixed in B2.0.1** | regression: `backup.RestoreSafetyTest` | **B2.0.1** | Atomic restore; on failure existing data untouched — see `RESTORE_SAFETY.md` |
| HD-11 | ~~A valid selective bundle creates depth > 2 that the Decks screen cannot show~~ **Fixed in B2.4** (import unchanged; the screen reaches every level, B2.4c) | regression: `DeepReachabilityTest.hd11_…` | **B2.4b + B2.4c** | Imported decks reachable |
| HD-12 | ~~Card queries bind one SQL variable per deck id; large lists fail~~ **Fixed in B2.2b** (subtree queries use the recursive CTE; global exclusions are one text parameter) | regression: `SubtreeStudyScopeTest.hd12_…`, `thousandsOfExcludedDecks…` | **B2.2b** | Recursive-CTE subtree queries |
| HD-13 | ~~`buildDeckForest` drops decks on (and below) a parent cycle~~ **Fixed in B2.2a** (helper built on the B2.1 engine) | regression: `HierarchyPureLogicBaselineTest.hd13_everyDeckAppearsOnce…`, `DeckTreeTest`, `SubtreeQueryConsistencyTest` | **B2.2a** | Every deck appears once; cycle cut |
| HD-14 | Recursive helpers overflow the stack on very deep chains — **tree helpers fixed in B2.2a; the import planner fixed in B2.6** (the recursive bundle planner removed; every import uses the iterative hierarchical planner, and card-file paths are read iteratively) | regression: `hd14_treeHelpersHandleAnyDepth`, `hd14_importPlanHandlesAnyDepth`, `HostileCardFileTest` | B2.2a (tree helpers), B2.6 (import plan) | Iterative, any depth |
| HD-15 | The import plan kept a self-reference for a self-parented deck (resolved to root by the importer) — **fixed in B2.6**: the planner repairs the link first, as a restore does | regression: `hd15_importPlanEmitsNoSelfReference` | B2.6 | Plan emits no self-reference |
| HD-16 | ~~A full **restore** of a backup naming one deck id twice passes the pre-check; the REPLACE insert keeps the last record silently~~ **Fixed before B2.2c** (both full-backup readers and the restore pre-check refuse repeated deck ids; selective import since B2.2a) | regression: `hd16_repeatedDeckIdsAreRefused`, `StreamingBackupReaderTest`, `backup.RepeatedDeckIdBackupTest` | **HD-16 fix PR** (#48) | Preview, restore, merge and recovery restore refuse the file before touching the database |
| HD-17 | ~~A full backup repeating any other identity (workspace, card, schedule per card, tag id or name, tag link, card link, review log, book, chapter) is restored with silent replacement, dropping or an unexplained failure~~ **Fixed in the identity follow-up** (found in the HD-16 review; audit in `BACKUP_IDENTITY_VALIDATION.md`) | regression: `BackupIdentityTest`, `backup.BackupIdentityRefusalTest` | **identity follow-up PR** (#51) | Every repeated identity refused by both readers, before any write, with the table named |
| HD-18 | A full-backup **merge** flattens the imported hierarchy. Decks are matched by name in the active workspace, missing ones are created at the top level, and sub-decks become independent top-level decks. Empty decks are not created. | observed on a device (combined acceptance C5, 2026-12-12); **fixed in B2.6**: regression `HierarchicalMergeTest.hd18_aMergeRecreatesEveryDeckAtItsPathInItsWorkspace`, `HistoricalBackupFormatsTest` | B2.6 | Hierarchy preserved at any depth with safe identity remapping and explicit conflict rules (`HIERARCHICAL_DECKS_CONSULTATION.md` §11.7) |

Also noted (not separately reproduced): `deleteDeckAndChildren` and `deleteDeckPromotingChildren` are several DAO calls
without a transaction (fix with B2.2's atomic operations); the Browse deck filter is exact-deck only and the
Edit-card / Browse deck pickers are flat name lists (B2.5); CSV/JSON card exchange is flat by design and stays
importable (B2.6).

## 4. Invariants (must not change)

`HierarchyBaselineInvariantsTest`: global queue covers every depth without duplicates; a deck queue has no
duplicates; a leaf studies its own cards; Home counts are workspace-wide at every depth; selective export → import
preserves the whole hierarchy and re-import is idempotent; the bundle importer breaks cycles; deleting a deck row
cascades only to its own cards and their schedule, review history, tag and card links; moving a card keeps its id,
schedule and history; reading-book/chapter deck references are soft; the Decks screen shows only the active
workspace. `HierarchyPureLogicBaselineTest`: subtree selection at depth and on cycles; missing parent → root; import
plan orders parents first and breaks cycles.

## 5. Schema baseline and what B2.3 builds on

* `9.json` is produced by KSP (`room.schemaLocation`) and is now source-controlled; it is packaged as an androidTest
  asset (`app/build.gradle.kts`, test-only) for `MigrationTestHelper`.
* `SchemaBaselineTest` proves the file matches the code (Room's identity-hash check) and that `V9Fixture` — clean
  chain, mixed card/sub-deck deck, wide root, dangling parent, self-parent, cycle with a deck below it,
  cross-workspace parent, duplicate sibling name, cards with schedules, review logs, tags, links and soft reading
  references — is read correctly by today's code. B2.3 migrates the same fixture to v10 and compares
  `HierarchyIntegrityProbe` reports and every dependent table before and after.
* **B2.3:** `10.json` is the current schema (checked by `SchemaBaselineTest`); `9.json` stays the build export the
  migration tests start from. `V9Fixture.writeMigrated` writes the fixture as the migration leaves it (the backup tests
  use it); `V9Fixture.write` still writes the legacy links, on a v10 database with enforcement suspended, for the
  safeguard tests.
* **Historical schemas 1–8:** build-exported from their original commits in the B2.3 review
  (`app/src/test/resources/legacy/historical-schemas/PROVENANCE.md`; v5 and v6 are disclosed patched builds); every
  version's chain to v10 is tested (`V10_MIGRATION.md` §7).

## 6. Verification of the safeguards themselves

| Check | How | Result |
|---|---|---|
| Drift gate catches a schema change | throwaway branch: `parentId` affinity changed in `9.json`, `Android CI` dispatched | **failed as intended** (`app/schemas differs …`) |
| `SchemaBaselineTest` catches a wrong identity hash | throwaway branch: hash zeroed, instrumented workflow dispatched | **failed as intended** on API 26 and 36 (`Room cannot verify the data integrity`); the other 24 tests passed |
| Reproductions pass on today's code | PR CI, API 26 and API 36 | 26 / 26 tests pass |

## 7. Tooling changes (test-only)

* `app/build.gradle.kts`: `androidTest` assets include `app/schemas` (no effect on the app APK).
* `android-ci.yml`: one step, the schema drift gate.
* `android-instrumented.yml` (new, not a required check): builds the APKs, boots an emulator from the runner's
  Android SDK (API 26 and 36), runs `connectedDebugAndroidTest` (retrying only a failed download of the test runner's
  artifacts, e.g. a registry rate limit — never a test failure), prints a summary. No new dependencies or actions.
