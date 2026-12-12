# B2.0.1 — Atomic restore safety hotfix

Fixes **HD-10**: `ImportExportRepository.restoreBackupJson` emptied every table with `RoomDatabase.clearAllTables()` —
which commits on its own — and only then inserted the backup in a separate transaction. Any insert failure left the
user with an **empty database**. The final safety review (maintainer, 2026-12-07) added: commit-boundary
cancellation, post-commit preference failures, launch recovery, full-backup format recognition, empty-backup
confirmation and the study-deck exclusion reset. Independent of the hierarchy work: no schema change (still v9), no new
hierarchy semantics, no backup-format change.

## 1. Behaviour

1. **Recognise the file** (`checkFullBackup`, pure, JVM-tested). `BackupData` has defaults for every field, so `{}` or
   any unrelated JSON object used to decode as an *empty backup* and wipe the database. A file is now accepted only if
   it is a JSON object with an integer `version` in 1…3 and all of `decks`, `cards`, `schedules`, `tags`, `cardTags`,
   `reviewLogs` as arrays — keys present in **every** full backup ever written (Lexico v1 onward; all used
   `encodeDefaults = true`, verified per version in history). Card exports and selective exports are named in the
   message; a newer format asks for an app update; malformed content is "damaged".
2. **Validate** the foreign-key relationships (`restoreProblems`) — only what the database itself would reject, so
   every valid historical backup still restores. **Repeated identities** are refused too: deck ids (HD-16) and, since
   the follow-up, every table's primary or unique key (`BACKUP_IDENTITY_VALIDATION.md`). The inserts would otherwise let
   one record silently replace or drop another. Both full-backup readers refuse such a file in step 1 already
   (`identityConflictsReason`), with the same actionable reason, so the confirmation preview, a restore, a merge and a
   recovery restore all stop before anything is written. Only a damaged or hand-edited file can hold repeated
   identities; a file is never deduplicated.
3. **Empty backups need informed confirmation.** A valid backup without decks, cards, review history or reading books
   returns `needsEmptyBackupConfirmation`; the Settings screen then shows *Empty backup* — "Restoring it will
   permanently delete all your current decks, cards and learning history and leave the app empty" — with **Cancel** as
   the default and **Delete everything and restore** as the explicit choice. Nothing is changed until then.
4. **Mark the exclusions invalid** (`SettingsRepository.beginFullRestore`). If this preference write fails, the restore
   stops; nothing is changed.
5. **One transaction, deterministic outcome.** Emptying all tables and inserting the backup run inside one
   `withTransaction`, executed non-cancellably. Cancellation is honoured only at checkpoints **before** the commit
   (after each stage); any failure or cancellation there rolls everything back and the exclusions become valid again.
   *Why:* Room resumes a `withTransaction` caller through a cancellable continuation, so a cancellation arriving while
   the commit runs could report "cancelled" for a restore that **did** commit, skipping the preference step. Now the
   transaction always finishes before the caller is resumed, and its result is known exactly. Since PR #52 that result
   also **reaches** a caller cancelled meanwhile (`runToCompletion`, §7).
6. **After the commit** — always a success. One atomic preference write drops the old exclusions, switches to the
   restored workspace and clears the marker. If that write fails, the result is still a success ("Choose the restored
   workspace in Settings"); the marker keeps the old exclusions ignored, and the next launch finishes the step.
7. **Caller** (`SettingsViewModel.restoreBackup`): cancellation is rethrown, never shown as "Restore failed".

## 2. Study-deck exclusions (maintainer decision)

| Situation | Exclusions | How |
|---|---|---|
| Successful full restore | **cleared** | atomic write together with the active workspace, after the commit |
| Failed restore (validation, database error, injected failure) | **kept** | marker removed after the rollback |
| Cancellation before the commit | **kept** | same |
| Post-commit preference write fails | **ignored at once, cleared at next launch** | the marker makes every read return none; `DatabaseSeeder` runs `recoverInterruptedFullRestore` |
| Selective import, merge | **kept** | not touched |
| Database migration | **kept** | migrations do not touch preferences |
| Double failure (rollback, then the marker can't be removed) | cleared at next launch | safe direction: all decks review again; no learning data affected |

Editing exclusions while a marker is present starts from an empty set and removes the marker.

## 3. Launch recovery

`DatabaseSeeder.seedIfNeeded` (every launch) now also: finishes an interrupted restore (above), and
`LanguagePairRepository.ensureActivePairValid()` — if the active workspace id names no workspace (possible after a
failed post-commit write), the first workspace becomes active. Before this, the app kept a missing workspace active
and showed empty Decks / Home.

## 4. Table clearing and the v9 schema (B2.3 consideration)

All tables are emptied with `DELETE FROM` in `sqlite_master` order, inside the transaction, with foreign keys enforced
(verified: `PRAGMA foreign_keys = 1` during the restore, `PRAGMA foreign_key_check` empty afterwards). This is safe for
v9 **because every v9 foreign key is `ON DELETE CASCADE`**: deleting a parent first only cascades into rows that are
being deleted anyway, and no order can violate a constraint. **For B2.3:** a `NO ACTION`/`RESTRICT` key changes this —
`DELETE FROM decks` with a self-referencing `NO ACTION` key is fine (one statement removes every row; the check runs at
statement end), but a `RESTRICT` key, or a `NO ACTION` key from another table to `decks`, needs child-first ordering
or `PRAGMA defer_foreign_keys = ON` inside the transaction. The v10 migration PR must re-verify this restore path.

**Re-verified in B2.3 (v10).** The parent key is `NO ACTION` and no other table's key to `decks` is `NO ACTION`/`RESTRICT`
(cards cascade), so the clear step is unchanged: `DELETE FROM decks` removes every row in one statement and satisfies
the key. The insert step now inserts the backup's decks **parents first**, with malformed links repaired as the
v9 → v10 migration repairs them, because the key is checked after every insert (`V10_MIGRATION.md` §5;
`RestoreHierarchyRepairTest`, and every restore test of this file now runs on v10).

## 5. State outside the database

| State | Touched by restore? | In the transaction? | Note |
|---|---|---|---|
| All Room tables, incl. `dictionary_cache` (not in backups) | replaced / emptied | **yes** | cache emptied, as before |
| `full_restore_pending` (new marker) | set before, cleared after | no — cannot be | see §2 |
| `active_pair_id` | set after commit | no | same atomic write as the exclusions; launch repairs a missing id |
| `excluded_deck_ids` | cleared after commit | no | see §2 |
| `last_deck_id`, `last_vocab_deck_id` | **cleared after commit** (since B2.0.2) | no | Originally "not touched; harmless" — **corrected**: a restored deck reusing the id would be preselected. Now ignored while pending and cleared with the exclusions (`CONCURRENT_WRITE_SAFETY.md`) |
| Daily counter, theme, TTS, AI settings, reminders | not touched | — | not data-dependent |
| AI keys (`SecureKeyStore`) | not touched | — | |
| Card image files (`imageUri`) | not touched | — | not part of backups (pre-existing) |
| SQLite maintenance | `clearAllTables` used to `VACUUM` | — | no longer (cannot run in a transaction); no correctness effect |

## 6. Tests

`RestoreSafetyTest` (instrumented; API 26 and 36). Original database = v9 fixture; preferences = an isolated store
whose writes can be made to fail (`testsupport.IsolatedSettings`), so tests never touch the app's settings. After every
failure the **entire database is compared row by row and column by column**, plus exclusions, active workspace and
marker.

| Requirement | Test |
|---|---|
| Successful restore (every entity) and exclusions cleared | `successfulRestoreReplacesTheWholeDatabaseAndDropsTheOldExclusions` |
| ID collision: old excluded id = unrelated restored deck | `anOldExcludedIdCollidingWithARestoredDeckDoesNotExcludeIt` |
| Historical v1 backup | `olderBackupFormatStillRestores` |
| `{}`, unrelated JSON, settings JSON, card export, selective export, newer / zero / text version, wrong types, malformed | `documentsThatAreNotFullBackupsChangeNothing` |
| Legitimate empty backup: confirmation required, then restorable | `legitimateEmptyBackupNeedsExplicitConfirmation` |
| Inconsistent backup | `inconsistentBackupIsRejectedBeforeAnyChange` |
| Failure before any modification (preference preparation) | `preparationFailureAbortsBeforeAnyChange` |
| Injected failure at every stage before the commit (before deletion, after deletion, each insert, last insert) | `anInjectedFailureAtEveryStageBeforeTheCommitRollsEverythingBack` |
| Deletion inside the transaction with FKs on, then rollback | `failureImmediatelyAfterDeletionRestoresTheOriginal` |
| v9 FK consistency of the clearing strategy | `tableClearingIsConsistentWithTheV9ForeignKeys` |
| Real SQLite error during insertion | `databaseErrorDuringInsertionRollsBack` |
| Cancellation during the inserts / immediately before the commit | `cancellationDuringTheInsertsRollsBack`, `cancellationImmediatelyBeforeTheCommitRollsBack` |
| Cancellation after the commit: completes, and returns its success to the cancelled caller | `cancellationAfterTheCommitStillCompletesTheRestore` |
| Preference write fails after the commit; next launch recovers a valid workspace | `preferenceFailureAfterTheCommitIsReportedAsSuccessAndRecoveredAtTheNextLaunch` |
| Launch repairs a missing active workspace | `launchMovesAnInvalidActiveWorkspaceToAnExistingOne` |
| Merge and selective import keep exclusions | `mergeAndSelectiveImportKeepTheExclusions` |
| A failed restore does not block the next | `aFailedRestoreDoesNotPreventTheNextOne` |

`BackupValidationTest` (JVM, required CI): relationship checks and format recognition (real, v1, empty, 11 non-backup
documents, other export formats named, unsupported versions, damaged content).

Not directly testable: a failure inside SQLite's own commit (atomic by design; it surfaces as a failure and rolls back).

## 7. Strings

Three new strings in all ten locales (`settings_restore_empty_title / _message / _confirm`); translations other than
English are drafts recorded in `docs/design/LOCALIZATION_REVIEW_OUTSTANDING.md`. The repository's result messages
remain English, as before.

## 7. Cancellation of restore, merge and recovery restore (B2.2 investigation, PR #52)

**Defect, confirmed and fixed.** A restore, merge or recovery restore that had **committed** could reach its caller as
*cancelled*. The screens then showed "Cancelled. Your data was not changed." for a merge that had been applied, and
lost the Undo offer of a committed restore.

The cause:
* Each operation ran as `withContext(NonCancellable) { … db.withTransaction { … } … }`.
* Room runs the transaction in a coroutine that is a **child** of that scope (`runBlocking` inherits the caller's Job).
* When the operation's last step returned while that child was still finishing, kotlinx.coroutines completed the scope
  through a *cancellable* resumption.
* A caller cancelled by then received a `CancellationException` instead of the result.

The data, the published generation and the preferences were always correct; only the reported outcome was wrong.

Exposure:
* A **merge** has nothing to do after its commit, so it was exposed every time its caller was cancelled after the last
  checkpoint.
* A **restore** was usually shielded by its post-commit preference write, but not guaranteed.
* In the app, only a cancellation of the screen's scope reaches that point: its ViewModel cleared while an operation
  runs. The Cancel button is offered only before any data changes.

**Evidence.** The current code ran against `BulkOperationCancellationTest` (commit `c61d59f`, CI on API 26 and API 36):
* Natural timing (the caller cancelled after the last checkpoint): **17 of 30** committed merges on API 26 and **9 of
  30** on API 36 were reported as cancelled. Restores lost 0 of 10.
* Deterministic timing (a child of the scope still finishing): every committed merge, restore and recovery restore was
  reported as cancelled.
* The screens' runner showed "Cancelled. Your data was not changed." for a committed merge, and no Undo for a committed
  restore.

**Fix** (minimal, the pattern PR #50 uses for deck operations). `runToCompletion` runs the operation non-cancellably and
keeps its outcome. If the scope's return is turned into a cancellation, it returns that outcome anyway. A cancellation
the operation itself ends with, at a checkpoint after rolling back, still reaches the caller. Nothing else changes: the
checkpoints, the transaction, the recovery backup, the fence and the post-commit steps.

| Cancelled… | Outcome for the caller | Data, preferences, recovery backup | Test |
|---|---|---|---|
| while the file is checked (before the transaction) | cancelled | unchanged; no recovery backup | `cancelledWhileTheFileIsCheckedNothingRuns` |
| during the transaction | cancelled | rolled back; the recovery backup taken first stays listed, with its checksum matching and the data from before | `a…CancelledDuringItsTransaction…` (restore, merge, recovery restore) |
| after the commit, before the result reaches the caller | **the result: a success, with Undo** | committed; preferences finished; generation published and equal to the fence | `aCommitted…IsNeverReportedAsCancelled`, `aCommitted…IsReturnedToItsCancelledCaller` (30 merges, 10 restores) |
| during the post-commit preference write | the result: a success | the restored workspace is active, old exclusions dropped, no restore pending | `aRestoreCancelledWhileItsPreferencesAreWrittenStillFinishesThem` |

Also covered:
* Work prepared before a restore that committed under cancellation can't change the restored data: a stale rename is
  refused, and a stale deletion preview is stale (`workPreparedBefore…`).
* The screens' runner reports a committed merge or restore as done and offers Undo (`theScreensReport…`). A
  cancellation before the commit still reads "Cancelled. Your data was not changed."

The runner's earlier fallback ("The restore had already finished when it was cancelled.", based on the dataset
generation) is kept as defence in depth.

