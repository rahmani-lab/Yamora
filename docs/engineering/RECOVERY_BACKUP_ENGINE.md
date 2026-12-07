# B2.0.2a — Recovery Backup Engine

Implements the engine half of the Pre-Restore Safety Backup (decisions: `PRE_RESTORE_SAFETY_BACKUP.md` §11).
**No user-visible change in this PR:** the Settings screen still passes `SafetyBackup.SKIP`; the option, progress,
the *Recovery backups* screen, Save a copy…, Delete and Undo arrive together in B2.0.2b, so no recovery file is ever
created before users can find and manage it. No schema change, no backup-format change.

## 1. Pieces

| Piece | Role |
|---|---|
| `RecoveryBackupStore` | File side: streamed write → `fsync` → verify → publish by rename; list, delete, clean-up. Blocking; called inside the repository's transaction. |
| `AndroidFileSync.syncDirectory` | `fsync` of the backup folder after a rename (durable publication). |
| `ImportExportRepository.SafetyBackup { CREATE, SKIP }` | Required argument of `restoreBackupJson` and `mergeBackupJson` — **no default**, so an enabled safety backup can never be skipped by omission. |
| `AppContainer.recoveryBackupStore` | `noBackupFilesDir/recovery-backups`: app-private, persistent, never cleared by the system, outside Android Auto Backup (no change to the backup rules). |
| `FullBackupJson` | One JSON configuration for export, restore, merge and recovery files. |

## 2. Order of operations and boundaries

**Restore with `CREATE`:**

```
1  parse + recognise the incoming file, check relationships, empty-backup rule      (B2.0.1; nothing touched)
2  mark study-deck exclusions invalid (preference)                                   (B2.0.1)
3  BEGIN database transaction — write lock: no other writer until 6
4    snapshot every table (one consistent state)
4a   remove leftover *.partial / orphan .meta files (safe: creations are serialised by this lock)
4b   stream JSON → <name>.partial (SHA-256 while writing) → flush → fsync
4c   re-read: same SHA-256, decodes to the same row counts, no broken relationship
4d   <name>.meta written + fsynced + renamed; <name>.partial → <name>.json (name must not exist); fsync folder
     ── the recovery backup is now durable and published ──
5    cancellation checkpoint; delete all tables; insert the incoming backup          (B2.0.1)
6  COMMIT
7  preference step (exclusions, active workspace)                                    (B2.0.1)
```

* **File system vs. database.** Steps 4a–4d are file operations: a database rollback does **not** undo them. That is
  deliberate: if anything fails or is cancelled after 4d, the transaction rolls back, the data is unchanged, and the
  published recovery backup stays — a valid copy of data that is still current. It is reported in the result
  (`ImportResult.recoveryBackup`) and is never deleted automatically.
* If 4a–4d fail (no space, write error, verification mismatch, rename failure), nothing is published, the partial files
  are deleted, the transaction rolls back before anything is deleted, and the restore reports "The restore did not run:
  … Your current data was not changed."
* **Merge with `CREATE`:** the incoming file is validated first (merge now rejects `{}`, unrelated JSON, card and
  selective exports — before this it "merged 0 cards"); then steps 3–4d run as their own transaction; then the merge
  runs as before. Merge never deletes or overwrites, so nothing it can destroy escapes the snapshot. (Merge itself is
  still not one transaction — unchanged; making it atomic is a separate improvement.)

## 3. Guarantees, as verified

| Guarantee | How | Evidence |
|---|---|---|
| Consistent snapshot | read inside the restore's write transaction | undo restores the database **row for row** (`restoreWithSafetyBackupKeepsAnExactCopyOfTheReplacedData`) |
| No concurrent change can alter it | Room's write transaction; Room also serialises writes on its transaction executor | on a real WAL file database: a concurrent writer waits until the commit, is absent from the snapshot and lands in the restored data (`theSnapshotCannotBeChangedByAConcurrentWriter`) |
| UI stays responsive | WAL: readers use other connections; the restore runs off the main thread | in the same test a reader returns immediately while the lock is held |
| No full serialized copy in memory | `encodeToStream` / `decodeFromStream`, 64 KB buffers | (entities of the snapshot are in memory, as for a manual backup) |
| Durable before anything destructive | file `fsync`, then rename, then folder `fsync`, all before step 5 | code order; folder-sync failure aborts (`aFailureAfterPublicationKeepsTheBackup`) |
| Never overwrites | random 8-hex suffix + existence check before each rename; `createNewFile` for temporaries | `aNameCollisionNeverOverwrites` |
| Never silently skipped | required `SafetyBackup` argument; `CREATE` without a store fails the operation | `skipMeansNoFileAndCreateWithoutAStoreNeverSilentlySkips` |
| Restore aborts if the backup fails | exception inside the transaction → rollback | `aSafetyBackupFailureAbortsTheRestoreBeforeAnyChange` (no space) |
| A completed backup survives a later failure | file effects are outside the rollback | `aRestoreFailureAfterTheSafetyBackupKeepsTheBackupAndTheData`, `cancellationAfterTheSafetyBackupRollsBackAndKeepsTheBackup` |
| Process death | temporaries never listed; cleaned before the next creation | `aDeathDuringTheSafetyBackupWriteLeavesNothingPublished`, `leftoversOfAKilledProcessAreIgnoredAndCleanedUp` |
| Write failure / silent corruption | partial deleted; hash mismatch caught | `aWriteFailureMidwayLeavesNothingBehind`, `verificationCatchesContentThatDiffersFromWhatWasWritten` |
| Format compatibility | the file is an ordinary full backup, exactly its keys | `createPublishesAVerifiedBackupInTheCurrentFormat`, `theFileHoldsOnlyTheBackupFormatNoOtherKeys` |
| No secrets | the format has no settings / keys; the key set is asserted | same |

Process death is **simulated** (an exception at each step, and the files a killed process would leave); an actual
`kill -9` during the write was not performed.

## 4. Size and lock duration

`largeCollection` (20 036 cards, 40 000 extra review logs) measures the restore with its safety backup and prints the
result in the instrumented workflow log (`YamoraTestMetrics`). Measurements: see §6.

## 5. What a recovery backup contains

Exactly what a manual full backup contains: workspaces, decks, cards, schedules (SM-2 / FSRS state), review history,
tags, card links, reading library. **Not included:** app settings and preferences, AI provider keys, the dictionary
cache, card image files, offline translation models and TTS voices. B2.0.2b states this in the UI.

## 6. Measurements

(Filled in from the instrumented run of this PR.)
