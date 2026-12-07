# B2.0.1 — Atomic restore safety hotfix

Fixes **HD-10**: `ImportExportRepository.restoreBackupJson` emptied every table with `RoomDatabase.clearAllTables()` —
which commits on its own — and only then inserted the backup in a separate transaction. Any insert failure left the
user with an **empty database**. This hotfix is independent of the hierarchy work: no schema change (still v9), no new
hierarchy semantics, no backup-format change.

## 1. New behaviour

1. **Parse first.** Malformed input returns a failure result; the database is not touched.
2. **Validate before anything destructive** (`BackupData.restoreProblems()`, pure, JVM-tested). It checks exactly the
   relationships the database enforces with foreign keys (card → deck; schedule, review log, tag link, card link →
   card; tag link → tag; chapter → book). It rejects only backups that could never have been inserted, so every backup
   that restored before still restores. Soft references the database does not enforce (deck parent, deck workspace,
   reading book/chapter → deck) are deliberately not checked.
3. **One transaction.** Emptying every table (table list read from the schema, so future tables are included) and
   inserting the backup run inside a single `withTransaction`. Any exception, database error or cancellation inside
   it rolls the whole replacement back.
4. **Clear results.** Failures return `ImportResult(success = false)` with a message that says the current data was
   not changed (counts and exception type only — no user content). Cancellation is rethrown, not reported as a
   failure.
5. **After the commit**, the active workspace is switched (a preference). That write is not cancellable; if it fails,
   the restore is still reported as successful and asks the user to choose the workspace.

Unchanged: the success message, the order and conflict strategies of the inserts (same DAO calls), the default
workspace for backups without one, backup formats v1–v3, and `exportBackupJson`.

## 2. State outside the database (review)

| State | Touched by restore? | Covered by the transaction? | Note |
|---|---|---|---|
| All Room tables, incl. `dictionary_cache` (not in backups) | replaced / emptied | **yes** | Cache emptied as before |
| `active_pair_id` (DataStore) | set after commit | no — cannot be | Ordered after the commit; non-cancellable; failure reported softly |
| `excluded_deck_ids` (DataStore) | **not** touched | — | **Pre-existing:** ids of the old database can now match different restored decks, silently excluding them from global review. Not fixed here (behaviour change); decision needed — see §4 |
| `last_deck_id`, `last_vocab_deck_id` (DataStore) | not touched | — | Stale ids already fall back to a default deck; harmless |
| Daily new-card counter, theme, TTS, AI, reminders | not touched | — | Not data-dependent |
| AI keys (`SecureKeyStore`) | not touched | — | |
| Card image files (`imageUri`) | not touched | — | Not part of backups (pre-existing); restored cards may reference images absent on this device |
| SQLite file maintenance | `clearAllTables` used to `VACUUM` afterwards | — | No longer run (it cannot run inside a transaction); space is reused, no correctness effect |

## 3. Tests

`RestoreSafetyTest` (instrumented, API 26 and 36) replaces the HD-10 reproduction. The original database is the v9
fixture (legacy-dirty decks, cards, schedules, review history, tags, card links, reading books/chapters with deck
links). After every failure the **entire database is compared row by row and column by column** with its state before
(`DatabaseSnapshot`):

| Case | Test |
|---|---|
| Successful restore (every table, compared entity by entity through the real export) | `successfulRestoreReplacesTheWholeDatabase` |
| Old backup format (v1) | `olderBackupFormatStillRestores` |
| Malformed backups (6 variants) — transaction never started | `malformedBackupsChangeNothing` |
| Inconsistent backup rejected before any change | `inconsistentBackupIsRejectedBeforeAnyChange` |
| Injected failure at **every** stage: before any modification, right after deletion, during each insert, at the last insert | `anInjectedFailureAtEveryStageRollsEverythingBack` |
| Deletion observed inside the transaction, then rolled back | `failureImmediatelyAfterDeletionRestoresTheOriginal` |
| Real database error during insertion (duplicate review-log ids) | `databaseErrorDuringInsertionRollsBack` |
| Cancellation mid-restore: rolled back, propagated, no result | `cancellationDuringTheRestoreRollsBackAndPropagates` |
| A failed restore does not block the next one | `aFailedRestoreDoesNotPreventTheNextOne` |

`BackupValidationTest` (JVM, required CI) covers the validation rules. The failure-injection seam is
`ImportExportRepository.restoreObserver` (`@VisibleForTesting internal`, always null in the app).

## 4. Decision needed

**Stale study-deck exclusions after a restore** (`excluded_deck_ids`): clear them on restore, keep them (today), or
remap them? Clearing is the safe default (all restored decks take part in review). Not changed in this hotfix.
