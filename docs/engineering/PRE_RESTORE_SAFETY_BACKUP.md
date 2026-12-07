# Pre-Restore Safety Backup — engineering consultation

> **Status:** recommendation for the maintainer's decision. Nothing is implemented. Builds on the atomic restore of
> B2.0.1 (`RESTORE_SAFETY.md`); no schema change, no backup-format change.

Atomic restore protects against a *failed* restore. It does not protect against a *successful* restore of the wrong
file. The proposed feature keeps a recovery copy of the current data before every replacing restore.

## Recommendation in one paragraph

Implement it as **B2.0.2**, a small independent PR after B2.0.1 merges, as you prefer. The important design choice is
to take the safety backup **inside the restore's own write transaction**: read the current data, write and verify the
recovery file, and only then delete and insert, all under one write lock. That gives an exactly consistent snapshot
with no window for concurrent changes, and a failed safety backup becomes an ordinary rollback with nothing modified.
Store the files in **app-private internal storage** (no permissions, works offline, survives updates), list them in
Settings with **Restore / Save a copy… / Delete**, never overwrite, and show what a backup does and does not contain.

## 1. Can the existing exporter be reused?

Partly. `exportBackupJson()` produces the right format (`BackupData` v3, the same file a manual full backup writes,
already restorable on every version), and it contains **no settings, API keys or secrets**. Two changes are needed:

| Issue today | Consequence | Change |
|---|---|---|
| Eleven separate DAO reads, no transaction | Another write between reads can produce a backup whose cards and schedules disagree | Read everything inside the restore transaction (§2) |
| Builds the whole JSON `String` in memory (and the restore holds the selected file in memory too) | Two full copies of a large collection in memory at once — out-of-memory risk on low-end devices | Stream the encoding to a file (`Json.encodeToStream`, available in kotlinx-serialization 1.7.3) |

The output stays byte-compatible with today's full backups, so a safety backup can be restored, merged or shared like
any other.

## 2. Consistent snapshot

Room's `withTransaction` begins an exclusive write transaction (in WAL mode, other connections can still read the last
committed state, but nobody can write). Taking the snapshot **as the first step inside that transaction** means the
safety backup holds exactly the data the restore is about to replace:

```
validate the selected file (B2.0.1 checks; nothing touched)          ─ outside the transaction
confirmation dialog (shows current vs. backup counts; safety option)  ─ outside
withTransaction {                                                      ─ one write lock from here
    read all tables → stream to  <name>.partial
    flush + fsync, close; re-read and verify (parses as a full backup, row counts equal the database's)
    rename <name>.partial → <name>.json   (atomic; must not exist yet)
    checkpoint: still not cancelled
    delete + insert (B2.0.1)
}                                                                      ─ commit
post-commit preference step (B2.0.1)
```

If any step before the deletion fails (insufficient space, I/O error, verification mismatch, cancellation), the
transaction rolls back having changed nothing, and the partial file is deleted. Cost: file I/O while holding the write
lock — seconds for a large collection, acceptable for an explicit user action behind a progress dialog.

## 3. Preventing concurrent modification

* **Inside the process:** the write lock above serialises every other write (Room has one write connection), so
  nothing can change between snapshot and replacement. The app runs in one process; the reminder worker only reads.
* **Writers that may wait:** Quick Lookup's "save word" and any open editor. They block until the restore commits and
  then write into the *restored* database (a card for a deck that no longer exists fails with a clear error, as any
  write against a missing deck does today). The restore screen shows a blocking progress dialog so the user cannot
  edit in the meantime.
* **Across devices / Android Auto Backup:** not affected (see §5).

## 4. Where recovery backups live

| Option | Permissions | Survives update | Survives uninstall / "Clear storage" | Visible to other apps | Verdict |
|---|---|---|---|---|---|
| **App-private internal storage** (`filesDir/recovery-backups/`) | none | yes | **no** | no | **Recommended** |
| App-specific external (`getExternalFilesDir`) | none | yes | no | API 26–29: yes (file managers/USB); 30+: no | No benefit, inconsistent privacy |
| Shared storage (Downloads via MediaStore) | API 26–28: `WRITE_EXTERNAL_STORAGE`; 29+: none for own files | yes | **yes** | yes | Personal data in a public folder without being asked; permission on old versions |
| User-picked location (SAF) every time | none | yes | yes | user's choice | An extra picker on every restore defeats "on by default" |

Internal storage is private, permission-free, offline and fast. The one weakness — the copy is lost if the app is
uninstalled or its storage cleared — is covered by **Save a copy…** (SAF `ACTION_CREATE_DOCUMENT`, no permission), and
the confirmation text says so.

## 5. Android storage, scoped storage and Android Auto Backup

* No new permission is needed (internal storage + SAF only). Nothing changes under scoped storage.
* The app's Android backup rules include only `lingodo.db` and `datastore/`, so `recovery-backups/` is **not** uploaded
  to the user's Google cloud backup or device transfer. Recommended: keep it that way (size, privacy; the database is
  already included). Worth recording separately for the Backup & Restore phase: those rules include `lingodo.db` but
  not its `-wal` file, so a cloud backup may miss the most recent transactions not yet checkpointed (it is still a
  consistent older snapshot) — pre-existing, not part of this feature.

## 6. Recovery and export for the user

Settings › Backup › **Recovery backups**: a list (newest first) with date and time, deck / card counts and size; per
item **Restore** (the normal validated, atomic restore — itself protected by a new safety backup by default),
**Save a copy…** (SAF) and **Delete** (with confirmation). After a restore the snackbar names the recovery backup and
offers **Undo** (= restore that file). Files are named `yamora-before-restore-YYYYMMDD-HHMMSS.json`, created with
exclusive creation (never overwriting; a counter suffix on a same-second collision).

Retention needs a decision: keep all until the user deletes them (simplest, never loses a copy; the list shows the total
size), or keep the last *N* with a warning before the oldest is removed. Recommended: keep all, warn above a size
threshold.

## 7. Failures, space and cancellation

| Situation | Behaviour |
|---|---|
| Selected file invalid | Rejected before anything else (B2.0.1); no safety backup is made |
| Not enough space | Estimate from row counts × average row size, require estimate × 2 + margin free (`File.usableSpace`) before starting; message names the space needed. Still handle `ENOSPC` during writing → rollback |
| Safety backup write / verify fails | Restore aborted, nothing modified, partial file deleted, message says the restore did not run |
| Cancellation before the deletion | Rollback, partial file deleted |
| Cancellation after the deletion | B2.0.1 semantics (rollback before commit; after the commit the restore completes) |
| User disabled the option | Explicit data-loss warning in the dialog; restore as in B2.0.1 |
| Process killed mid-way | SQLite rolls back; a leftover `.partial` is deleted at next launch; a complete `.json` without a committed restore is still a valid, listed backup |

## 8. What a safety backup contains (to state in the dialog)

Included: workspaces, decks, cards, schedules (SM-2/FSRS state), full review history, tags, card links, reading
library. **Not included:** app settings and preferences, AI provider keys, the dictionary cache, card image files,
offline translation models and TTS voices — the same as a manual full backup.

## 9. B2.0.2 or the Backup & Restore phase?

**B2.0.2**, small and independent, after B2.0.1 is merged — it closes the remaining "wrong file" data-loss path now,
reuses B2.0.1's validation and transaction, and needs no schema or format change. Proposed scope:

1. Engine: snapshot-in-transaction, streamed export, verify-then-rename, space check, cleanup of `.partial` files —
   with instrumented tests (consistency under concurrent writes, every failure point, cancellation, no overwrite,
   no secrets in the file, round trip).
2. UI: the option in the restore confirmation (on by default, warning when off), progress dialog, a minimal
   *Recovery backups* list with Restore / Save a copy… / Delete, and Undo in the snackbar.

Deferred to the Backup & Restore phase: retention policies, scheduled/automatic backups, cloud destinations, settings
backup, the Auto Backup WAL question, and visual polish of the backup screens.

New strings (about 15, ten locales) and the dialog/list layout need your approval before implementation; I can provide
mockups with the implementation plan.

## 10. Decisions needed

1. B2.0.2 as proposed (engine + minimal UI in one PR), or engine first and UI in a second PR?
2. Storage: app-private internal storage (recommended), knowing copies are removed on uninstall unless saved elsewhere?
3. Retention: keep all with a size warning (recommended), or keep the last *N*?
4. Undo snackbar after a successful restore: yes (recommended) or no?
5. Should merge (non-destructive) also offer a safety backup? Recommended: no.
