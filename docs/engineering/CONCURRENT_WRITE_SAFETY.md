# Concurrent-write safety across a restore (B2.0.2)

> Question (maintainer, 2026-12-07): can a write that originates from the *old* database state run after a successful
> restore, when the same deck or card id now names a **different** restored entity? A write intended for the previous
> dataset must never silently modify an unrelated entity in the restored dataset, and SQLite's write serialisation alone
> must not be relied on for application-level correctness.

**Answer: yes, it could — and an application-level mechanism is necessary.** SQLite serialises the writes, but a write
that waited behind the restore runs *after* it, against rows that now mean something else. This PR adds a dataset
generation fence, one-data-operation-at-a-time coordination, a UI reset after a restore and the reset of remembered
deck ids. It is a prerequisite for exposing recovery backups (B2.0.2b), and it also fixes the existing restore.

## 1. Investigation

| Area | Writes carrying ids from loaded state | Can it overlap a restore? | Finding |
|---|---|---|---|
| Review / scheduling (`ReviewViewModel`, Smart Practice, Writing practice → `ReviewRepository.answer`) | card id, previous schedule | Review and practice are full-screen: Settings (where restore runs) is not reachable without leaving them, and leaving clears their ViewModel. | Not reachable in today's navigation, but **demonstrated** (test below): an answer prepared for old card 100 that runs after a restore changes the schedule and history of the *unrelated* restored card 100. Fenced. |
| Card edit / create (`EditCardViewModel`) | card id, deck id, link ids | Full-screen, same as above. | Fenced. |
| **Quick Lookup** (`QuickLookupActivity` + `WordLookupViewModel`) | deck list loaded **once**, selected deck id | **Yes**: a separate activity started from any other app while a restore runs or after it, in its own task. | **Real hazard**: "save word" could add the card to whichever restored deck has that id. Fenced; the sheet also closes when the data is replaced. |
| Remembered decks (`last_deck_id`, `last_vocab_deck_id`) | deck ids in preferences | Persist across the restore. | **Real hazard**: Edit card and Quick Lookup preselect the restored deck that happens to reuse the id. `RESTORE_SAFETY.md` §5 called this harmless — **corrected**: now ignored while a restore is pending and cleared with the exclusions when it completes. |
| Decks / Browse tab screens | deck/card objects from live lists; dialogs | **Yes**: bottom-navigation tabs keep their back stack and ViewModels (`saveState`) while the user is in Settings. | Lists refresh automatically, but held objects and ids are stale. Fenced; and the other tabs' saved back stacks are now cleared after a restore so they reload. |
| Reading library / book / chapter editor | book, chapter, deck ids | Full-screen. | Fenced. |
| Workspaces (`WorkspaceViewModel`) | workspace id | Full-screen (from Settings). | Fenced (rename, delete). Creating a workspace carries no old id. |
| Selective import (`BundleRepository.import`), card imports, full merge | read the **active workspace** at the start | **Yes**: started from the same Settings screen; nothing prevented overlap. | **Real hazard**: an import reading workspace *A* of the old data could write into the restored data. Now one data operation at a time; the selective import reads the workspace inside its transaction. |
| Restore twice / double tap; restore while merging | — | **Yes**. | Now refused while another data operation runs ("Another data operation is still running"). |
| Background work | — | `ReminderWorker` only reads counts; dictionary cache writes are keyed by word (no entity ids); first-run seeding runs at launch. | No hazard found. |
| Recovery-backup management (B2.0.2b) | file names | Started from Settings › Recovery backups. | Delete and Save a copy… run under the same coordinator (`DataOperations.Kind.RECOVERY_BACKUPS`); restoring one is a restore. Verified by `RecoveryBackupFlowTest`. |

## 2. Mechanism

1. **Dataset generation** (`DatasetGeneration`), kept as two values so that it can never disagree with the restore's
   transaction outcome:
   * the **fence**, which writes are checked against: the restore advances it *inside its transaction* after the last
     insert, and sets it back if the transaction rolls back. No other write transaction can run between the advance and
     the commit, because the restore holds the write lock;
   * the **published** generation, which screens capture and the UI reacts to: it changes only **after the commit**. A
     rolled-back restore is never shown to any screen, and a screen opened while a restore is still running (it reads
     the last committed data) belongs to that data.

   Generation numbers are never reused, so a screen from a rolled-back restore can never match a later restore.
2. **Sessions.** Every screen that writes captures `DatasetGeneration.session()` when it is created and launches its
   coroutines in it (11 ViewModels: edit card, review, browse, decks, word lookup, chapter editor, reading book,
   reading library, workspace, smart practice, writing practice).
3. **Fenced writes.** Every repository write that takes ids from such a screen calls `DatasetGeneration.checkCaller()`
   as the first statement **inside its write transaction**: card add / add-if-new / update / delete / links, review
   answers, deck create / update / delete (each now one transaction), reading book and chapter writes, workspace rename
   and delete. A session from an earlier generation → `StaleDatasetException`; nothing is written. Writes without a
   session (the restore itself, imports, seeding) are unaffected.
4. **Visible, not silent.** A refused write never crashes the screen (the session's handler absorbs it); the app shows
   *"Your data was replaced by a restore, so this change was not saved. The screen now shows the restored data."*
5. **UI reset.** When the published generation changes (only after a committed restore), the app clears the saved back
   stacks of the Decks, Browse and Stats tabs, so those screens (and their sessions) are recreated on the new data.
   Quick Lookup closes itself with the same notice. Every other screen that writes is either on the Home tab, whose
   sub-screens are dropped at every tab switch and never restored, or full-screen above the tab the restore was
   started from (Settings), which holds none. So after a restore every screen the user can reach is new, and editing
   and review work normally **without restarting the app**.
6. **One data operation at a time** (`DataOperations`). Full restore, full merge, card imports (JSON, CSV, Anki) and
   selective import run exclusively; a second request while one runs is **refused, not queued** — which also prevents
   duplicate submissions.
7. **Remembered decks** are ignored while a restore is pending and cleared atomically with the exclusions on completion.

**Limits.** The generation lives in memory: after a process restart every screen loads afresh, so stale *in-memory*
state cannot survive; state saved by the system across process death (`rememberSaveable`, navigation arguments) is
cleared from the other tabs immediately after a restore by the UI reset. A screen that is not converted to a session
gets no protection; all screens that write today are converted, and new ones must follow the same pattern (noted in
the code).

## 3. Tests

`DatasetFenceTest` (instrumented; isolated database and preferences; the incoming backup reuses the fixture's ids):

| Test | Shows |
|---|---|
| `withoutASessionAStaleAnswerWouldChangeAnUnrelatedRestoredCard` | the hazard is real (why sessions are required) |
| `aReviewAnswerPreparedBeforeARestoreIsRefused` | review/scheduling fenced; data unchanged |
| `cardDeckReadingAndWorkspaceWritesPreparedBeforeARestoreAreRefused` | 14 write kinds refused; restored data unchanged row by row |
| `aWriteQueuedBehindTheRestoreIsRefused` | on a real WAL database: a writer that waited for the restore is refused when it runs |
| `screensLoadedAfterTheRestoreWriteNormally` | no false refusals: card edit and creation, review, deck creation and rename, workspace rename right after a restore |
| `aRolledBackRestoreKeepsOpenScreensWorking` | rollback after the advance reverts it |
| `screensSeeTheNewGenerationOnlyAfterTheCommit` | nothing is shown inside the transaction; a rolled-back restore is never shown; a committed one is shown once |
| `aScreenOpenedDuringARestoreBelongsToTheReplacedData` | a screen opened mid-restore is refused after the commit and allowed after a rollback; numbers are not reused |
| `rememberedDecksAreForgottenByARestore` | preselection ids cleared |
| `noOtherDataOperationCanRunDuringARestore` | restore, merge, JSON/CSV import and selective import refused during a restore |

`DatasetGenerationTest` (JVM, required CI): session checks, fence before the commit, rollback never published, screens opened mid-restore, numbers never reused, refusal reporting without a crash, coordinator.
