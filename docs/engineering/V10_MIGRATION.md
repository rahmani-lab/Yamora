# Schema v10: the deck hierarchy's foreign key (B2.3)

**Status: completed.**
* Merged with PR #58 (merge commit `57c346a`, 2026-12-12) after the owner's approval.
* Physical-device migration acceptance: §11.1.
* Combined acceptance with NAV-01: §11.2.
* Authorised by the owner on 2026-12-11, after B2.2's physical-device acceptance. Approved design: `docs/design/HIERARCHICAL_DECKS_CONSULTATION.md` §11 (decision 1.4,
§11.2), `HIERARCHY_REPOSITORY_OPERATIONS.md` §7.3, `HISTORICAL_DATABASE_VERSIONS.md` §5.

B2.3 does two things and nothing else:
* a non-destructive Room migration **v9 → v10** that repairs the stored deck hierarchy and then adds the foreign key
  `decks.parentId → decks.id`, `ON DELETE NO ACTION ON UPDATE NO ACTION`;
* the minimum **restore validation** that the new key needs.

No UI changes. No depth, type or ordering columns. No arbitrary-depth creation. No change to learning algorithms,
dependencies or toolchain.

## 1. Schema v9 → v10

Only `decks` changes. Every other table, column, index and key is identical (`app/schemas/…/9.json` and `10.json`).

| | v9 (`9.json`, build export) | v10 (`10.json`) |
|---|---|---|
| `decks` columns | `id` INTEGER PK AUTOINCREMENT, `name`, `description`, `createdAt`, `languagePairId`, `parentId` INTEGER NULL | **unchanged** (same names, types, nullability, order) |
| `decks` indices | `index_decks_languagePairId`, `index_decks_parentId` | **unchanged** |
| `decks` foreign keys | **none** | `FOREIGN KEY(parentId) REFERENCES decks(id) ON UPDATE NO ACTION ON DELETE NO ACTION` |
| `cards.deckId → decks` | `CASCADE` | unchanged |
| schedules, review logs, tag links, card links `→ cards` | `CASCADE` | unchanged |
| `reading_chapters.bookId → reading_books` | `CASCADE` | unchanged |
| soft references (`reading_books.deckId`, `.workspaceId`, `reading_chapters.deckId`, `decks.languagePairId`) | no key, by design | unchanged |

Why `NO ACTION`, never `CASCADE` or `SET NULL` (R3, `HIERARCHY_REPOSITORY_OPERATIONS.md` §7.3):
* `CASCADE` would silently delete a whole subtree, and SQLite's trigger recursion fails beyond 1,000 levels.
* `SET NULL` would silently promote sub-decks to the top level.
* With `NO ACTION`, a deletion that forgot a child **fails atomically**.

What the key cannot see: loops and workspaces. SQLite accepts a loop made of existing decks, and a parent in another
workspace. B2.2's repository validation therefore stays and is still the only guard against those
(`ParentForeignKeyTest.loopsAndOtherWorkspaceParentsPassTheKey…`).

## 2. Architecture

| Component | Role |
|---|---|
| `domain/hierarchy/HierarchyRepair` (pure Kotlin) | Plans the repair of a set of decks: which stored links are removed, and why. It is `DeckForest`'s effective view written back. **Shared** by the migration and the restore, so both repair identically. |
| `data/local/Migration9To10` | The rebuild: guard, copy, repair, verify, drop, rename, indices, sequence, final verification, summary log. |
| `YamoraDatabase` | Version 10; `builder()` holds the app's configuration (all migrations, **no destructive fallback**) for the app and for tests. |
| `DeckEntity` | Declares the key, so Room creates it on fresh installs and validates it after the migration. |
| `ImportExportRepository` (restore) | Repairs a backup's links with `HierarchyRepair`, inserts parents first, reports the count. |
| `DeckOperations.delete` | One defensive line: a loop cut at the deleted deck itself has its stored link cleared first (malformed data only). |

## 3. The rebuild and why it is safe

SQLite cannot add a foreign key to an existing table, so `decks` is rebuilt: create a new table, copy, drop the old one,
rename.

**The hazard.** With foreign-key enforcement on, `DROP TABLE decks` runs an implicit `DELETE FROM decks`. That cascades
into every card, and from the cards into schedules, review history, tag links and card links.

**What was established on the device's own SQLite** (`MigrationSafetyExperimentsTest`, API 26 and API 36):
1. Room runs the migration **inside its transaction**, with enforcement **off**. Room switches it on only in `onOpen`,
   after the migration.
2. `PRAGMA foreign_keys = OFF` inside a transaction **does nothing**. A migration cannot switch enforcement off.
3. The hazard is real: a naive rebuild with enforcement on **deletes every card** (shown, then rolled back).
4. The guard works: with enforcement on before the migration, it refuses, and the database stays v9, row for row.

The same results were also reproduced locally on desktop SQLite 3.18 (the version of API 26) and 3.46.

**The guard.** The migration reads `PRAGMA foreign_keys` and inTransaction first. If enforcement is on, it throws
before changing anything, so the transaction rolls back and the database stays v9. The app then fails to open instead
of losing data; there is no destructive fallback. Independently, every other table's row count is checked right after
the drop and again at the end.

**Steps** (`Migration9To10.Stage`), all inside Room's migration transaction:

| # | Step | Checked |
|---|---|---|
| 0 | Preconditions: in a transaction, enforcement off, no leftover `decks_v10`. Row counts, `foreign_key_check`, the sequence and the stored decks are read; the repair is planned. | throws before any change |
| 1 | `CREATE TABLE decks_v10` with Room's exact v10 definition; `INSERT … SELECT` every row with its id. | `COPIED` |
| 2 | `UPDATE … SET parentId = NULL WHERE id = ? AND parentId = ?` for each planned change. | exactly one row each |
| 3 | The copy equals the old table: same count; same id, name, description, creation time and workspace for every deck, compared in SQL; each parent equals the planned one. | `COPY_VERIFIED` |
| 4 | `DROP TABLE decks`. | every other table's row count unchanged |
| 5 | `ALTER TABLE decks_v10 RENAME TO decks`; recreate both indices. | |
| 6 | `sqlite_sequence`: the highest id ever handed out is kept as one row, so a deleted deck's id is never reused (stale exclusions and reading links could otherwise name a new deck). | never lower than before |
| 7 | `foreign_key_check`: nothing for `decks`, nothing that was not already there before. Same id set. `DeckForest` reports no issue, and every stored parent equals the effective parent and the planned one. Every table's row count unchanged. | `VERIFIED` |
| 8 | A summary is logged (counts and deck ids only, never names or content). Room then validates the whole schema against v10 and records the version. | |

Any failure at any step rolls everything back. `Migration9To10Test.aFailureAtAnyStage…` injects one at each of the nine
stages: the file is still v9, with the same rows, schema and sequences, and **the next open migrates successfully**.
(The framework's open helper may retry a failed open once. Each attempt runs in its own transaction and rolls back, and
nothing is deleted: Room's data-loss-on-recovery option is off.)

SQLite details found on the way:
* SQLite 3.18 (API 26) writes a `NULL` sequence row after an `INSERT … SELECT` that copies no rows; 3.46 writes 0.
  Both are handled.
* The new table's key names `decks`, its final name, so `RENAME` needs no rewriting on any version.

## 4. Repair policy, with examples

Decision 1.4, implemented once in `HierarchyRepair`.

| Stored link | Repair | Example (v9 fixture) |
|---|---|---|
| parent missing | removed: top-level in its own workspace | deck 20 → 999 becomes top-level |
| parent in another workspace | removed: the deck stays in its workspace, at the top level | deck 25 (workspace 2) → 1 (workspace 1) becomes top-level in workspace 2 |
| self-parent | removed | deck 21 → 21 becomes top-level |
| loop | broken at its **lowest id**; the other members keep their links | 22 ↔ 23 with 24 below 23: 22 becomes top-level, 23 stays below 22, 24 below 23 |
| several loops | each one broken at its own lowest id | `everyMalformationIsRepairedAloneAndTogether`: loops of 2, 3 and 5 decks, one in workspace 2, with a tail |
| valid link, at any depth | **kept** | the six-level chain 1›…›6, deck 26 under 1 |
| duplicate sibling names | **kept**, never renamed or merged | decks 2 and 26 ("D2") under deck 1 |

Nothing is deleted, merged or renumbered. The repaired links are exactly the view the app already showed (B2.1/B2.2:
`DeckForest`), so nothing moves on screen; decks that the two-level Decks screen could not show (HD-09) become
top-level and visible.

The non-sensitive summary is written to the log (tag `YamoraMigration`), e.g.:
`v9 → v10: 4 of 18 deck links repaired (MISSING_PARENT=1, CROSS_WORKSPACE_PARENT=1, SELF_PARENT=1, CYCLE=1); repaired
deck ids [20, 21, 22, 25]; rows unchanged in 11 tables; 0 older foreign-key violation(s) outside decks; 19 ms`.

## 5. Restore and import validation (the minimum B2.3 needs)

Restores of full backups (any format, Lexico v1a included) and recovery backups may carry links that v10's key forbids.
In particular, v9 restores stored them verbatim (HD-09), so a recovery backup made before the upgrade can hold them.

| What the file holds | What happens |
|---|---|
| **repairable** malformed links (missing, self, other-workspace parent, loops) | repaired exactly as in §4. The result says "Repaired N deck link(s) from older data: those decks are now top-level decks." |
| **invalid or ambiguous identities** (a deck id repeated) | refused before anything is written, as since PR #48 / #51. Unchanged. |
| deck id `0` ("not set", `BACKUP_IDENTITY_VALIDATION.md` §2) | inserted with a new id, as before; a parent link **to** 0 is a missing parent, repaired |
| any other reference to `0` (a card's deck, a schedule's / log's / link's card, a tag link's tag, a chapter's book) | refused before anything is written, by restore and merge alike: 0 identifies no record, so it can never attach learning data to the wrong record (`ZeroIdReferenceTest`) |
| a **valid hierarchy** of any depth or width | restored exactly, whatever order the file lists the decks in: they are inserted parents first, because the key is checked after every insert |

Everything else (atomic restore, recovery backup before the restore, cancellation reporting, dataset-generation fence,
identity validation, the clear step) is unchanged. `DELETE FROM decks` in the clear step removes every row in one
statement, so the self-referencing `NO ACTION` key is satisfied (re-verified; `RESTORE_SAFETY.md` §4).

Other write paths, audited against the key:
* **Merge** creates each deck by name, at the top level, through `createDeck`. It never writes a parent link.
* **Selective bundle import** creates decks through `createDeck`, which checks the parent inside the transaction; its
  planner already breaks loops.
* **CSV / JSON card import, the seeder, Reading and the card editor** create decks through `createDeck`.
* **`updateDeck`** keeps the stored parent.
* **Deletions** (`DeckOperations`) delete children before parents (subtree) or re-attach them first (keep descendants).
  The planner refuses deletions with stored links from outside the deleted set.
* **`moveDeck`** validates with `DeckForest.checkMove`.

Broader import/export work (previews, hierarchy-aware formats) stays in B2.6.

## 6. Evidence of data preservation

Comparisons are of **every row and every column** (`DatabaseSnapshot`), not counts:

| Test | Shows |
|---|---|
| `Migration9To10Test.theV9FixtureMigratesWithExactlyTheFourDocumentedRepairs` | the fixture's 11 tables are identical except four `parentId` values. Also: the sequences, the identity hash, Room's DAOs read it, and the repaired links equal the earlier view. |
| `…roomsMigrationValidatorAcceptsTheResultAgainstTheCommitted10Json` | Room's `MigrationTestHelper` validates tables, columns, indices and keys against `10.json` |
| `…aCleanRealisticDatabaseIsLeftExactlyAsItWas` | three workspaces, every card field, SM-2 and FSRS schedules, history, tags, links, reading data, dictionary cache: **identical**; the next new deck gets a never-used id |
| `…everyMalformationIsRepairedAloneAndTogether` | exact parents for each malformation alone, several loops, duplicate names, mixed cards and sub-decks |
| `…deepAndWideDataMigratesCompletely` | 8,200 decks (a 2,000-level chain, 5,000 siblings, 900 malformations), 20,000 cards, schedules and logs: identical except the 900 links |
| `…anEmptyDatabaseMigrates` | empty in, empty out, no sequence invented |
| `…aFailureAtAnyStage…` | rollback at each of the 9 stages; the next open succeeds |
| `…aBackupMadeAfterTheMigrationRestoresExactly` | export after the migration, restore into a fresh database: identical |
| `…repositoryOperationsWorkOnTheMigratedDatabase` | deletion, keep-descendants, move, create on the migrated data; no key violation |
| `RestoreHierarchyRepairTest` | HD-09: repair on restore, legacy fixture → migrated fixture, deep valid hierarchy exact, repeated ids refused, id 0, rollback |
| `ParentForeignKeyTest` | HD-08: the key's definition; a missing parent refused; **a violating deletion rolls back completely**; deletions at depth 120; loops and workspaces still refused by the repository |
| `HierarchyRepairTest` (JVM) | the policy by example; 3,000 generated dirty hierarchies |

### 6.1 Final safety checks (B2.3 review, 2026-12-12)

| Requirement | How it holds | Evidence |
|---|---|---|
| Enforcement is checked on the actual migration connection | The guard reads `PRAGMA foreign_keys` through the migration's own `SupportSQLiteDatabase`, inside Room's migration transaction. Inside a transaction every statement runs on that transaction's connection, the one that writes. | `MigrationSafetyExperimentsTest.roomMigrates…` (a probe on the same connection reads `false` on API 26 and 36) |
| Unexpected enforcement causes a safe rollback | The guard throws before any change; Room rolls back; the file stays v9, row for row and schema for schema | `…theMigrationRefusesWhenForeignKeysAreEnforcedAndChangesNothing` |
| Enforcement is active for later production writes | Room switches it on in `onOpen`, on the connection that writes. Room's own DAOs are refused a missing parent, the deletion of a deck with sub-decks, and an invalid re-parenting, on the migrated WAL file database. | `Migration9To10Test.theAppsWritesAfterTheMigrationAreCheckedByTheKey`; the behavioural check in every migrated-database test |
| No new foreign-key violations | `foreign_key_check` before and after, inside the migration; the transaction aborts on any new violation | the migration's step 7; every test's `foreign_key_check` = 0 |
| Valid relationships and unrelated tables preserved | Column-by-column copy check, row counts after the drop and at the end, every row and column compared in the tests | §6 |
| AUTOINCREMENT safe | The highest id ever handed out is kept as one row: with decks left, with no deck left, and above deleted ids. A NULL row (SQLite 3.18) counts as none. | `…aCleanRealisticDatabase…` (deleted id 60 → next id 61), `…theSequenceSurvivesWhenEveryDeckWasDeleted` (5 deleted → next 6), `…anEmptyDatabaseMigrates` (no row invented) |
| Atomic, never destructive recreation | One Room migration transaction; `builder()` adds **no** `fallbackToDestructiveMigration`; Room's data-loss-on-recovery option is off | `…aFailureAtAnyStage…` (9 stages) |
| Reopening does not repeat the repair | Room runs a migration only when the stored version is below 10 | `…reopeningAMigratedDatabaseDoesNotRepeatTheMigration` (neither stage nor report fires; every row and sequence unchanged) |
| Parent-first restore stays compatible with older formats | Format 1 (Lexico, no workspaces or hierarchy) and format 2 (LingoDo, a sub-deck before its parent, a missing parent) restore | `RestoreHierarchyRepairTest.olderBackupFormatsRestoreParentsFirst`; `LexicoV1aDeviceTest` (genuine 1a files) |
| Zero ids cannot attach learning data to the wrong record | A reference to 0 is refused by restore and merge (§5); records with id 0 stay accepted | `BackupValidationTest.aReferenceToIdZeroNeverResolves`, `ZeroIdReferenceTest` |
| Duplicate-identity policies unchanged | `identityConflicts` and `repeatedDeckIds` untouched | `BackupIdentityTest`, `BackupIdentityRefusalTest`, `RepeatedDeckIdBackupTest` |

## 7. Historical compatibility

| Path | Status | Test |
|---|---|---|
| Yamora **v9 → v10** (mandatory) | from the build-exported `9.json` | `Migration9To10Test`, `MigrationSafetyExperimentsTest` |
| fresh **v10** install | Room creates the key | `SchemaBaselineTest`, every in-memory test |
| Lexico **v1b → v2 → … → v10** (supported chain) | from the **build-exported** v1b schema (`43fc869`), with realistic data | `HistoricalMigrationChainTest.aLexicoV1b…` |
| **each** of v1b, v2 … v8 → v10 | each from its **build-exported** schema (tables, indices and Room's own identity hash), one row in every table; every row and column survives | `HistoricalMigrationChainTest.everyBuildExportedHistoricalVersion…` |
| Lexico **v1a** | not a database migration path (a different application id). It is a backup source only. | `LexicoV1aDeviceTest`, `LexicoV1aCompatibilityTest` (unchanged; the genuine fixtures and their provenance check are untouched) |
| full-backup formats 1–3, selective bundle v1, CSV / JSON exports | unchanged readers; restore adds only the repair of §5 | existing suites plus `RestoreHierarchyRepairTest` |

**Provenance (build-based, B2.3 review).** The isolated workflow `.github/workflows/historical-schemas.yml` (draft PR
#59, not merged) builds each historical version's first and last commit with that commit's own toolchain: Gradle 8.9,
AGP 8.6.1, Kotlin 2.0.21, KSP 2.0.21-1.0.28, Room 2.6.1, JDK 17. Room's exports, with one provenance record per build,
are committed in `app/src/test/resources/legacy/historical-schemas/` (`PROVENANCE.md`) and verified by
`HistoricalSchemaProvenanceTest`. Findings:
* every version's first and last commit export byte-identical schemas;
* the v9 control (`85ba23a`) reproduces the committed `9.json` byte for byte;
* B2.3's first-round source reconstruction of v1b is statement for statement identical to the build export.

**One honest exception: v5 and v6 come from patched builds.** No commit at v5 or v6 builds as committed: their
`strings.xml` has an unescaped apostrophe, which `73a3159` later fixed with one character. Those builds apply exactly
that fix to the job's working copy. The fix is recorded, and the entity sources are untouched. The two exports are
labelled *patched build*. Where a version also has an unmodified commit (v4, v7), the patched export is byte-identical
to it.

## 8. Results

Required CI on code commit `2844a9f` (PR #58):

| Job | Result |
|---|---|
| Unit tests, lint and debug build | **300 / 300** passed (289 before B2.3, plus `HierarchyRepairTest`'s 11); the Room-schema check passed |
| Instrumented tests, API 26 (SQLite 3.18.2) | **185 / 185** passed (162 before, plus 23 new) |
| Instrumented tests, API 36 (SQLite 3.44.3) | **185 / 185** passed |

Every one of the 162 earlier instrumented tests runs on schema v10 and passes. The backup tests start from the migrated
fixture. The safeguard tests use the legacy links, written past the key.

The first CI round found two problems in the new tests, both fixed:
* `10.json`'s placeholder identity hash. Room does not rewrite a schema file whose schema is unchanged, so the hash came
  from Room's own error message.
* A test-helper bug. On API 36 (WAL), Android runs `PRAGMA foreign_keys` outside a transaction on a read connection,
  which reports 0 even though writes are enforced. The helper now reads inside a transaction, and the tests also check
  the key behaviourally.

## 9. Performance

From the `YamoraTestMetrics` lines of the instrumented runs (CI emulators, so indicative only):

| Run | Data | Migration | Whole open, incl. Room's validation |
|---|---|---|---|
| API 26 (SQLite 3.18.2) | 8,200 decks (2,000-level chain, 5,000 siblings, 900 malformed links), 20,000 cards + schedules + review logs | 92 / 126 ms (two runs) | 124 / 175 ms |
| API 36 (SQLite 3.44.3) | the same | 80 ms | 95 ms |
| API 26 / API 36 | the v9 fixture (18 decks, 4 repairs) | 7 ms / 2 ms | |

Locally, on desktop SQLite, migrating 16,000 decks with 500 loops and 50,000 cards took about 110 ms. The cost is
linear: a few full reads of `decks`, two `foreign_key_check` passes and the per-table row counts.

## 10. Limitations and risks

* **Enforcement on during migration** (not observed on API 26 or API 36). The migration refuses, and the app does not
  open until a fixed build is installed; no data is lost. A device whose SQLite enforces foreign keys by default would
  show it. The failure is explicit: an `IllegalStateException` naming the reason.
* **The repair summary is only logged** (logcat), not stored. The restore result states the count. A persistent
  summary, and the restore-completion summary of `RECOVERY_BACKUP_UI.md` §9, are future UI work.
* **The restore message is English-only**, like every operation message today (roadmap §8.4).
* **Older foreign-key violations outside `decks`** (impossible through the app) are left exactly as they are and
  counted in the log. The migration never changes other tables.
* **Historical schemas**: all build-exported (§7). v5 and v6 come from patched builds, a one-character resource fix,
  disclosed and cross-checked. v1a is kept for reference only. The export workflow lives in PR #59, which is not
  merged; the committed files and their provenance records do not depend on it.
* **Loops and other-workspace links** can still be written by raw SQL. The repository refuses them, and repair and
  deletion stay safe on them (tests write such data with enforcement suspended, `testsupport.withForeignKeysSuspended`).
* **Downgrade** is not supported, as before. A v9 build cannot open a v10 database.
* **Arbitrary-depth creation** is still not exposed: B2.4 and B2.5.

## 11. Physical-device migration acceptance

The package (`B2.3_DEVICE_ACCEPTANCE.md` and a synthetic malformed backup) upgrades **Yamora Debug** from `a044aa1`
(v9) to this PR's build (v10) with real data on the phone, and checks that:
* nothing is lost;
* the malformed decks are repaired and become visible;
* recovery backups and settings survive;
* the logcat summary is as expected.

### 11.1 Result: accepted on 2026-12-12

The owner carried out the package's checklist on a physical phone and accepted the migration.

| Item | Recorded value |
|---|---|
| Device | Samsung Galaxy A73 5G, model SM-A736B, Android 16 (API 36) |
| Application | `com.rahmanilab.yamora.debug` (Yamora Debug) |
| Baseline build (v9) | `a044aa1b76c05f489dc747772d893206672a1a40` |
| Target build (v10) | `f09cfbf89f5e6857a1fbfca98ec77649d5c39a6f` (PR #58's head at the time) |
| Upgrade method | in place, over the installed baseline: no uninstall, no "clear data" |
| `firstInstallTime` | 2026-12-07 23:47:53, unchanged by the upgrade, so the data was not reset |
| `lastUpdateTime` | 2026-12-12 10:25:22 |
| Data | synthetic only: the package's malformed v9 backup (9 decks, 45 cards) |

The migration's logcat line, verbatim:

```
12-12 10:25:52.066 26908 26938 I YamoraMigration: v9 → v10: 4 of 9 deck links repaired (MISSING_PARENT=1, CROSS_WORKSPACE_PARENT=1, SELF_PARENT=1, CYCLE=1); repaired deck ids [20, 21, 30, 41]; rows unchanged in 11 tables; 0 older foreign-key violation(s) outside decks; 23 ms
```

This matches the expected summary for the synthetic backup:
* one repair of each kind, on decks 20, 21, 30 and 41;
* row counts unchanged in all 11 tables;
* no older violation outside `decks`.

The owner reports that every checklist step passed and that the repairs were confirmed on screen.

**Not performed:** an independent field-by-field comparison of the JSON backups exported before and after the
upgrade. The evidence for preservation on the device is:
* the migration's own row counts (above);
* the checklist's on-screen checks.

The field-level preservation evidence is the instrumented tests of §6, not the device run.

Observations made during the device session that are not migration defects:
* **NAV-01** (bottom navigation) exists unchanged on the baseline build. It is tracked and fixed separately (PR #60),
  not in this PR.
* A deck's **counts after it was left out of the global session** changed. Code analysis and a test (PR #60) show
  that the exclusion writes no learning data and changes no count. See PR #60 for the investigation.

### 11.2 Combined acceptance with NAV-01: accepted on 2026-12-12

The owner tested the v10 database together with the NAV-01 correction (PR #60) as an in-place update of the installed
v10 Yamora Debug. The test used only synthetic data and followed the acceptance package's checklist.

| Item | Recorded value |
|---|---|
| Device | Samsung Galaxy A73 5G (SM-A736B), Android 16 (API 36), `com.rahmanilab.yamora.debug` |
| Updated from | `f09cfbf89f5e6857a1fbfca98ec77649d5c39a6f` (v10, the accepted migration build) |
| Acceptance build | `455024713da454ac64942be15dfbb74cf1cd93ac`: branch `acceptance/b2.3-nav01`, which is PR #58 at `eebbb77` merged with PR #60 at `5b440b5`. Before merging, it was checked to contain exactly those two heads, with no other code change. |
| Combined CI | 309 / 309 JVM tests; 202 / 202 instrumented tests on API 26 and 202 / 202 on API 36; lint and debug build passed; `10.json` regenerated from nothing was byte-identical (Android CI run 48964875952, instrumented run 48965375246) |
| Functional checklist | **26 / 26 passed**:<br>• A, basic navigation: 7 / 7<br>• B, nested navigation: 7 / 7<br>• C, restore, merge and Undo: 6 / 6<br>• D, workspaces and lifecycle: 6 / 6 |
| Logcat | `adb logcat -d -s AndroidRuntime:E YamoraMigration:I` returned **no output**. No matching error or migration entry was in the logcat buffer available at that time. This does not prove that the app was error-free over its whole lifetime. |

**Limitations of this evidence.** These are distinct from the passed functional tests:
* No independent field-by-field comparison of the JSON backups exported before and after the v9 → v10 upgrade (§11.1)
  was performed.
* The separate signing-certificate comparison output was not supplied with the report. The in-place update succeeded.
* For check D4 (process ended in the background), which screen reopened was not recorded. The functional check
  passed.
* The backup `before-nav01.json` was not found afterwards; the original synthetic B2.3 backup was used instead. The
  exact pre-NAV-01 dataset was therefore not shown to be restored.

**Observed in check C5:** a full-backup **merge** turns the imported sub-decks into independent top-level decks.
This is the documented behaviour of today's merge, not a regression. It is unacceptable for the finished hierarchy
and is now a mandatory B2.6 requirement: `docs/design/HIERARCHICAL_DECKS_CONSULTATION.md` §11.7, defect HD-18.

**Preserving the accepted build.** The owner approved an annotated tag, `acceptance/b2.3-nav01-4550247`, on
`455024713da454ac64942be15dfbb74cf1cd93ac`.
* It was created locally on 2026-12-12, but pushing it from the analysis environment was refused (HTTP 403). It is
  not on GitHub yet, so the owner needs to push it.
* Until it is pushed, the branch `acceptance/b2.3-nav01` is kept, and it keeps the commit reachable.

**Final integrated main and CI:** `docs/design/UI_UX_ROADMAP.md` §8.7.

