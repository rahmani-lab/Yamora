# B2.0.2b — Recovery Backup UI and Integration

Builds on the recovery-backup engine (B2.0.2a, `RECOVERY_BACKUP_ENGINE.md`), the dataset fence
(`CONCURRENT_WRITE_SAFETY.md`), the atomic merge and compact recovery files (B2.0.2). The decisions it implements are
`PRE_RESTORE_SAFETY_BACKUP.md` §11 and the B2.0.2a review. **Status: approved and complete (PR #42).** The owner
validated it on a physical Samsung Galaxy A73 5G on 2026-12-08 (§7); the translations remain drafts.

## 1. What the user sees

**Settings › Data › Restore a backup** (the existing entry point; the Backup & Restore section is not redesigned):

1. The system file picker. The file is then **read and recognised first, with nothing changed** ("Checking the file…").
   Anything that is not a Yamora full backup is rejected here with its reason (card export, selective export, newer
   format, damaged file, unrelated JSON).
2. A confirmation that states what the file contains (cards, decks, reviews) and offers **Merge** (the default,
   non-destructive) or **Replace**. An empty backup keeps its own explicit "Delete everything and restore" wording.
3. **Back up current data first** — on by default for restore and merge. Switching it off shows a warning: without a
   recovery backup the current data cannot be brought back if this turns out to be the wrong file.
4. Progress shows the **real stage** reached, never a percentage: *Checking the file… → Saving a recovery backup of your
   current data… → Replacing your data… / Adding the backup's data… → Finishing…*
5. On success with a recovery backup: a snackbar with **Undo**.

**Settings › Data › Recovery backups** (new screen), top to bottom:

* a storage summary: how many recovery backups, the space they use and the free space left, with a warning when they
  use a lot (over 200 MB, or more than half of the free space);
* "kept only on this device, inside Yamora; uninstalling or clearing storage deletes them; use Save a copy…";
* **What a recovery backup contains**, as one line ("your learning data only — not settings, AI keys or downloaded
  files") with **Show details** for the full list (settings, AI keys, dictionary cache, card images, voices and
  translation models are not included);
* one card per backup: an icon and what it was made before (restore / merge / restoring a recovery backup), date and
  time, size and contents; **Restore** (outlined button) and **Save a copy…** (system file picker, byte-for-byte copy);
  **Delete** is in the card's ⋮ menu ("More options for the recovery backup from <date>"), always confirmed, and is
  the only way a recovery backup is ever removed;
* with no backups: an empty state explaining that one is made automatically before a restore or merge.

**Undo** (from the snackbar) and **Restore** (from the list) use the same validated, atomic restore pipeline as any
restore. They ask first, and state — as a warning, every time — that **all learning data changed since then will be
replaced**: cards and decks added, edited or deleted, learning progress, review history and the reading library. The
number of reviews recorded since is shown below that only as additional information. Both offer — on by default — a
recovery backup of the data they replace ("Before restoring a recovery backup"), so Undo can itself be undone.

## 2. Operation rules

| Rule | How |
|---|---|
| One data operation at a time | Restore, merge, recovery restore, imports, Delete and Save a copy… all run under `DataOperations`; a second request is **refused** with "Another data operation is still running", never queued. The launch clean-up of incomplete files skips its turn instead. |
| No duplicate submissions | The dialog's runner ignores a second Merge / Replace / Restore while one runs; the progress dialog cannot be dismissed. |
| Cancellation boundary | **Cancel** is offered only while checking the file or writing the recovery backup — before any data changes. Cancelling then rolls back; the recovery backup, if it was already published, stays (it is a valid copy of data that is still current). From *Replacing / Adding* on, the dialog says "This step can't be cancelled. If anything fails, your data stays as it was." |
| A cancellation that lost the race with the commit | Reported as "The restore had already finished when it was cancelled" (the dataset generation changed), never as "cancelled". |
| Responsive | Files are read on the IO dispatcher by streaming; a cancelled read stops between reads. The database work runs on Room's transaction thread. |
| Damaged recovery backup | Before a recovery backup is restored, its SHA-256 is compared with the one recorded when it was published; a mismatch (a changed byte that still parses as JSON, or a truncated file) is refused with nothing changed. |

## 3. Reading the user's file by streaming

Until now a restore read the whole file into a `String` and then built a JSON tree from it; for a large collection
that is several times the file size in memory (the emulator test reading a 35 MB file that way ran out of memory on
API 36). Restore and merge now use `readFullBackup(BackupSource, …)`: a strict streaming decoder whose required keys
reject `{}`, unrelated JSON, card exports, selective exports, a quoted or unsupported `version` and wrong types —
**the same verdict as `checkFullBackup`**, proven by `StreamingBackupReaderTest` on every document of the B2.0.1 tests
and on more than a hundred systematic mutations of real backups (each top-level key removed or replaced by every wrong
type, unknown keys, trailing garbage, truncation, a damaged field in every entity), in both the exported (pretty) and
the recovery (compact) format. For a rejected file of up to 2 MB the reason is word for word the same; for a larger
one it is the generic "not a Yamora full backup, or it is damaged".

## 4. Process termination

`ProcessKillTest` runs a real restore — with its recovery backup — in a **separate process** (a debug-only service,
`KillableRestoreService` in `:killable`, not exported) on an isolated file database, preference file and recovery
folder, and kills that process with **SIGKILL** at a chosen stage. Then, as the app would at its next launch, the
test reopens everything and checks:

| Killed at | Database after the restart | Recovery backup after the restart |
|---|---|---|
| backup temporary file written and fsynced | exactly the data before | not listed; the `.partial` file is removed by the clean-up |
| backup verified | exactly the data before | not listed; cleaned up |
| metadata published, backup not yet | exactly the data before | not listed; the orphan `.meta` and the `.partial` are cleaned up |
| backup published | exactly the data before | listed; metadata agrees with the file (size, SHA-256, counts); restores the data before |
| tables cleared (inside the transaction) | exactly the data before | listed, consistent, restorable |
| cards being inserted | exactly the data before | listed, consistent, restorable |
| last insert, just before the commit | exactly the data before | listed, consistent, restorable |
| after the commit, before the preference step | exactly the restored backup | listed, consistent; **Undo after the restart** brings back the data before |

Every case also checks `PRAGMA integrity_check` = ok, no foreign-key violation, and the launch recovery: the restore
marker is cleared, the active workspace exists (the restored one after a commit), and launch recovery changes no
learning data. As documented in `RESTORE_SAFETY.md`, an interrupted restore cannot tell at the next launch whether it
committed, so the deck-exclusion settings are reset in the safe direction (every deck takes part in review again; no
learning data is affected) — the tests confirm that behaviour; making it exact would need a commit marker stored in the
database itself, which is a schema decision for later.

A SIGKILL ends the process; data written to files survives it. A power cut is a different event, which the `fsync`
of file and directory addresses and which an emulator cannot reproduce.

The service's process runs `YamoraApplication.onCreate` too, so the app's start-up work (seeding, reminder scheduling,
Quick Lookup sync) now runs **only in the main process**. The app itself has always had one process; nothing changes
for it.

## 5. Other tests

* `RecoveryBackupFlowTest` (instrumented): the stages each operation reports; Undo after a restore and after a merge
  (the data is exactly as before; every backup is kept; the undone state is itself backed up); reviews recorded since;
  Save a copy… is byte-for-byte and restores the same data; Delete removes only the chosen backup and its metadata;
  management is refused while a restore runs; damaged and truncated recovery backups are refused; no space for the
  safety backup changes nothing; a large file is restored by streaming, with the heap growth of both ways logged.
* `DataOperationRunnerTest` (JVM): stages in order; duplicate submissions ignored; Cancel only before data changes;
  honest messages after a cancellation; Undo offered only when a recovery backup exists.
* `RecoveryBackupScreenshots` (instrumented): device screenshots of the screen and every dialog in light, dark and
  Persian RTL, uploaded by the instrumented workflow as `ui-screenshots-api26` / `ui-screenshots-api36`.
* All B2.0.1, B2.0.2a and B2.0.2 restore-safety tests still run unchanged.

## 6. Results on the CI emulators (API 26 and API 36)

* All 89 instrumented tests pass on both APIs (on the final head, current with `main`), including:
  * the eight process-kill stages;
  * the B2.0.2 concurrent-write regressions;
  * every restore-safety test from B2.0.1 onward.
* **Reading the user's file:** for an 11.6 MB full backup, the Java heap grew by about **11 MB** when streamed,
  against about **87–89 MB** the old way (the whole text, then a JSON tree). This is the difference that made the
  old way run out of memory with a 35 MB file on API 36.
* **Compact recovery files**, measured again on this branch: 18 MB instead of 35 MB. Creating the backup took
  2.1 s instead of 3.0 s on API 26, and 2.9 s instead of 8.9 s on API 36. Emulator timings vary a lot between runs
  (PR #41 measured 12.4 s against 13.2 s on API 36), so only the device test can settle the time.

## 7. Physical-device review (Galaxy A73 5G) — checklist

**Result (2026-12-08): passed and approved.** The owner ran this checklist on a Samsung Galaxy A73 5G with the isolated
*Yamora Debug* build of PR #42 (head `c3f16f5`); all manual acceptance tests passed. Approved:
- design: the Modern Premium visual design with full-width recovery backup cards, in light, dark and Persian RTL;
- before an operation: the backup preview, the default-enabled safety backup and the opt-out warning;
- operations: full restore, atomic merge with duplicate detection, and recovery backup creation and restoration;
- managing backups: Undo, Save a copy… and the delete confirmation;
- afterwards: recovery backups persist after an application restart, and card creation and review work normally
  after a restore.

No further visual or functional refinements are required for B2.0.2. The translations of the new strings remain
drafts awaiting native-speaker review (`../design/LOCALIZATION_REVIEW_OUTSTANDING.md` §6).

**Isolation — your own Yamora is never touched.** The debug build of this PR installs **side by side** with the
installed app: package `com.rahmanilab.yamora.debug`, shown as **Yamora Debug**, with its own database, settings and
recovery backups. Nothing needs to be deleted or uninstalled. Build it from the PR head (Android Studio: check out
`feat/b2.0.2b-recovery-ui`, *Build › Build APK(s)*, or `./gradlew :app:assembleDebug`) and install
`app/build/outputs/apk/debug/app-debug.apk`. All destructive steps below are done **in Yamora Debug only**.

**Sample data.** (a) A copy of your real collection: in your installed Yamora, *Settings › Full backup* (this only
reads your data and writes a file); in Yamora Debug, *Restore from backup* with that file. (b) Optional extra: any older full-backup file, a card export (JSON/CSV)
and an unrelated JSON file, for the validation checks.

| # | Area | Steps in Yamora Debug | Expected |
|---|---|---|---|
| 1 | Backup preview and validation | *Restore from backup* → pick the full backup; then pick a card export, a selective export and an unrelated JSON file | Full backup: "Checking the file…", then its card, deck and review counts. Others: refused with their reason, "Your current data was not changed" |
| 2 | Default safety backup | Open the confirmation | "Back up current data first" is ticked |
| 3 | Opt-out warning | Untick it | A warning that the current data cannot be brought back; tick it again |
| 4 | Full restore | Replace, safety on | Stages: checking → saving a recovery backup → replacing → finishing; result message; snackbar with Undo |
| 5 | Atomic merge | Merge a backup, safety on | Stages: checking → saving → adding; cards added, duplicates skipped |
| 6 | Recovery backup listing | Settings › Recovery backups | One card per operation with date, size and contents; storage summary; "kept only on this device"; Show details expands |
| 7 | Undo | After 4 (or 5) make one review and one card edit, then Undo | Warning that **all** changes since are replaced; reviews-since count shown as extra information; safety option ticked; afterwards the data is as before the restore; a "Before restoring a recovery backup" entry appears |
| 8 | Save a copy | On a backup card: Save a copy… → Downloads (and a cloud folder if available) | File saved; restoring that copy works |
| 9 | Delete confirmation | ⋮ → Delete → Cancel, then ⋮ → Delete → Delete | Cancel keeps it; Delete removes only that backup; storage figures update |
| 10 | Light and dark | Repeat 6 and the dialogs in both themes | Readable, consistent with the rest of the app |
| 11 | Persian RTL | App language Persian; repeat 1, 6, 7, 9 | Mirrored layout, Persian text, dates and numbers |
| 12 | Large font | System font size largest (and display size large) | Nothing cut off; buttons reachable; dialogs scroll |
| 13 | Large-backup performance | Step 4 with your real collection; note the time of each stage | No "app not responding"; the screen stays responsive; the times are noted for the acceptance decision |
| 14 | Cancellation and progress | Start a restore and press Cancel during *Checking* and during *Saving a recovery backup*; also try back and a second tap during *Replacing* | Cancel → "Cancelled. Your data was not changed"; no Cancel during *Replacing*; back and second taps do nothing |
| 15 | Interruptions | During 4 rotate the phone, switch apps and come back; during Save a copy… rotate in the picker | The operation finishes once; the copy is saved |

When done, uninstalling **Yamora Debug** (optional) removes all of its test data; the installed Yamora is unaffected.

## 8. Not in this phase

The Android Auto Backup WAL issue (deferred to the Backup & Restore phase); a redesign of the Backup & Restore
section; automatic deletion of recovery backups (never — only the user deletes them); plural-aware wording (the new
strings use "Label: number", which reads correctly in every locale).

## 9. Future requirement: restore-completion summary (owner, 2026-12-10)

Recorded from B2.2 device testing, for the future **Backup & Restore redesign** (roadmap wave D). It is not part of
B2.2.

**Today, at main `a044aa1`:**
* **Restore:** a temporary message at the bottom of Settings, "Restored N card(s) from backup.".
  * *N* is the number of cards restored. The restore is atomic, so it equals what was committed.
  * When a recovery backup was made, the message offers **Undo** and stays for about 10 seconds. Otherwise it is a
    short plain message.
  * If the post-commit preference write failed, it adds " Choose the restored workspace in Settings.".
* **Merge:** "Merged N card(s); skipped M duplicate(s).", plus " Added K reading chapter(s)." when there were any.
* **These texts are English in every language.** They come from the repository as finished strings, not from string
  resources.
* **Nothing is kept afterwards.** Settings → Data → Recovery backups lists the *pre-operation* recovery backup ("Before
  restore", "Before merge") with the time and size, and with the counts of the data **before** the operation. It also
  offers Undo by restoring it.

**Requirement:** after a restore, merge or recovery restore, a summary of the **committed** result, not of the file the
user picked. It shows:
* restored or added cards;
* decks;
* workspaces;
* review records;
* recovery backup status: made (when), not requested, or not available;
* whether Undo is available, and what Undo would discard (reviews done since; this is already counted for the Undo
  confirmation).

**Localization (owner, 2026-12-10; required).** The restore and merge success messages, and every other operation
result, must not remain hardcoded in English in the final multilingual product. Today `ImportExportRepository` returns
finished English sentences ("Restored N card(s) from backup.", "Merged N card(s); skipped M duplicate(s).", and the
failure texts). The redesign moves them to string resources in every supported locale, with plural-aware wording.
They are built in the UI layer from the structured result, so the repository returns data, not sentences.

**Implementation notes:**
* Count inside the operation's transaction, after the inserts and before the commit. Return the counts as a
  structured result (not a sentence), so they are exactly the committed state and every count is localized,
  plural-aware text.
* For a merge, report what was added and skipped: cards, created decks and chapters. Say that review history is not
  merged.
* A cancellation reported after the commit must also show the summary (`RESTORE_SAFETY.md` §7).
* Keep the latest summary viewable until the next operation, for example from Settings → Data. The exact place is for
  the redesign.

