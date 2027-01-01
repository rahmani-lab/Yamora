package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.testsupport.mergePreviewOf
import com.rahmanilab.yamora.testsupport.message
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.StaleDatasetException
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.readFullBackup
import com.rahmanilab.yamora.data.backup.sha256Of
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.backup.DataOperationRunner
import com.rahmanilab.yamora.ui.backup.UndoOffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.UUID

/**
 * **Cancelling a restore, a merge or a recovery restore reports what really happened** (B2.2 acceptance investigation).
 * Each operation is cancelled at four points:
 * 1. **Before its write transaction** (while the file is checked): it reports a cancellation, and nothing changed.
 * 2. **During its transaction:** it reports a cancellation and everything rolls back. A recovery backup taken first
 *    stays listed and valid.
 * 3. **After its commit, before the result reaches the caller:** the result is returned. A committed operation is never
 *    reported as cancelled, or as failed.
 * 4. **During the post-commit publication and preference step** (restore and recovery restore): likewise. The
 *    preferences end up consistent with the restored data.
 *
 * Also checked:
 * * A screen session prepared before a restore that committed under cancellation can no longer write.
 * * The runner the screens use reports success and offers Undo for a committed operation, never "Cancelled. Your data
 *   was not changed."
 *
 * Room runs a transaction in a coroutine that is a **child** of the operation's non-cancellable scope. When the scope's
 * last step returns before that child has finished, the scope hands its result back through a *cancellable* resumption.
 * A caller cancelled by then receives a CancellationException instead of the result. [cancelWhileAChildFinishes]
 * reproduces that timing deterministically; [aCommittedMergeIsReturnedToItsCancelledCaller] lets it happen naturally,
 * many times. Isolated database, preferences and recovery folder.
 */
@RunWith(AndroidJUnit4::class)
class BulkOperationCancellationTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv, val prefs: IsolatedSettings, val dir: File) {
        val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun ids(table: String): Set<Long> =
            env.db.openHelper.readableDatabase.query("SELECT id FROM `$table`").use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
        val activePair: Long get() = runBlocking { env.settings.currentActivePairId() }
        val exclusions: Set<Long> get() = runBlocking { env.settings.currentExcludedDeckIds() }
        val restorePending: Boolean get() = runBlocking { env.settings.isFullRestorePending() }
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-cancellation-${UUID.randomUUID()}")
        val picked = File(ctx.cacheDir, "test-cancellation-picked-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { prefs ->
                HierarchyTestEnv(prefs.repository).use { env ->
                    V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                    runBlocking {
                        env.settings.setActivePairId(1L)
                        env.settings.setDecksIncludedInGlobal(setOf(4L), included = false)
                    }
                    pickedDir = picked.apply { mkdirs() }
                    Rig(env, prefs, dir).block()
                }
            }
        } finally {
            dir.deleteRecursively()
            picked.deleteRecursively()
        }
    }

    private lateinit var pickedDir: File

    private fun card(id: Long, deck: Long, word: String = "w$id") =
        CardEntity(id = id, deckId = deck, word = word, meaning = "m", createdAt = 1, updatedAt = 1)

    /** Replaces the fixture: workspace 7, and a deck 1 of its own (the fixture also has a deck 1). */
    private val restored = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = 7, sourceCode = "en", targetCode = "de", createdAt = 1, name = "Restored")),
        decks = listOf(
            DeckEntity(id = 1, name = "Restored deck 1", createdAt = 1, languagePairId = 7),
            DeckEntity(id = 501, name = "Restored child", createdAt = 1, languagePairId = 7, parentId = 1)
        ),
        cards = listOf(card(9001, 1), card(9002, 501)),
        schedules = listOf(CardScheduleEntity(cardId = 9001, dueAt = 1, state = "REVIEW"), CardScheduleEntity(cardId = 9002, dueAt = 1)),
        reviewLogs = listOf(ReviewLogEntity(id = 71, cardId = 9001, rating = 3, reviewedAt = 1, previousIntervalDays = 0, nextIntervalDays = 1))
    )

    /** Adds two new cards to a new deck "Merged deck <tag>" of the active workspace. */
    private fun incoming(tag: String = "") = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1)),
        decks = listOf(DeckEntity(id = 1, name = "Merged deck $tag", createdAt = 1)),
        cards = listOf(card(1, 1, "merge-$tag-a"), card(2, 1, "merge-$tag-b")),
        schedules = listOf(CardScheduleEntity(cardId = 1, dueAt = 1), CardScheduleEntity(cardId = 2, dueAt = 1))
    )

    private fun text(b: BackupData) = FullBackupJson.encodeToString(b)

    private fun recoveryFileOf(b: BackupData): RecoveryBackup {
        val file = File(pickedDir, "${UUID.randomUUID()}.json").apply { writeText(text(b)) }
        return RecoveryBackup(file, createdAt = 1, operation = RecoveryOperation.RESTORE, sizeBytes = file.length(), sha256 = null, summary = null)
    }

    // ---------------------------------------------------------------- running and cancelling

    /** How an operation ended for its caller. */
    private sealed interface Outcome {
        data class Returned(val result: ImportResult) : Outcome
        data object Cancelled : Outcome
        data class Failed(val error: Throwable) : Outcome
    }

    /** Runs [operation] in a job of its own; the `cancel` it receives cancels that job (the caller). */
    private fun outcomeOf(operation: suspend (cancel: () -> Unit) -> ImportResult): Outcome {
        var outcome: Outcome? = null
        lateinit var job: Job
        runBlocking {
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                outcome = try {
                    Outcome.Returned(operation { job.cancel() })
                } catch (e: CancellationException) {
                    Outcome.Cancelled
                } catch (e: Throwable) {
                    Outcome.Failed(e)
                }
            }
            job.start()
            withTimeout(30_000) { job.join() }
        }
        return outcome!!
    }

    /**
     * Cancels the caller and leaves a child of the operation's non-cancellable scope running briefly. Room's transaction
     * coroutine is such a child, and can still be finishing when the operation's last step returns. The result then
     * reaches the caller only through the resumption that a cancelled caller turns into a cancellation.
     */
    private suspend fun cancelWhileAChildFinishes(cancel: () -> Unit) {
        cancel()
        CoroutineScope(currentCoroutineContext()).launch { delay(200) }
    }

    private fun Rig.restoreOp(safety: SafetyBackup = SafetyBackup.CREATE, atChecking: Boolean = false): suspend (() -> Unit) -> ImportResult = { cancel ->
        val t = text(restored)
        repo.restoreBackup(BackupSource.of(t), t.length.toLong(), safety) { if (atChecking && it == Phase.CHECKING) cancel() }
    }

    private fun Rig.mergeOp(b: BackupData = incoming(), safety: SafetyBackup = SafetyBackup.CREATE, atChecking: Boolean = false): suspend (() -> Unit) -> ImportResult = { cancel ->
        val t = text(b)
        val preview = repo.mergePreviewOf(t)
        repo.mergeBackup(BackupSource.of(t), t.length.toLong(), safety, preview) { if (atChecking && it == Phase.CHECKING) cancel() }
    }

    private fun Rig.recoveryOp(atChecking: Boolean = false): suspend (() -> Unit) -> ImportResult {
        val picked = recoveryFileOf(restored)
        return { cancel -> repo.restoreRecoveryBackup(picked, SafetyBackup.CREATE) { if (atChecking && it == Phase.CHECKING) cancel() } }
    }

    // ---------------------------------------------------------------- assertions

    private fun Rig.assertUnchanged(before: DatabaseSnapshot, generation: Long, context: String, recoveryBackups: Int = 0) {
        assertEquals("$context: database unchanged", before, snapshot())
        assertEquals("$context: recovery backups", recoveryBackups, store.list().size)
        assertEquals("$context: exclusions kept", setOf(4L), exclusions)
        assertEquals("$context: workspace kept", 1L, activePair)
        assertFalse("$context: no restore pending", restorePending)
        assertEquals("$context: dataset generation unchanged", generation, DatasetGeneration.current())
        assertEquals("$context: no operation left running", null, DataOperations.running.value)
    }

    /** The one listed recovery backup is intact and holds the data from before the operation ([cardIds]). */
    private fun Rig.assertValidRecoveryBackupOf(cardIds: Set<Long>, context: String): RecoveryBackup {
        val backup = store.list().single()
        assertTrue("$context: the recovery backup's file exists", backup.file.isFile)
        assertEquals("$context: its checksum matches", backup.sha256, sha256Of(backup.file))
        val read = readFullBackup(BackupSource.of(backup.file), FullBackupJson, backup.file.length())
        assertTrue("$context: it reads as a full backup", read is FullBackupCheck.Valid)
        assertEquals("$context: it holds the data from before the operation", cardIds, (read as FullBackupCheck.Valid).backup.cards.map { it.id }.toSet())
        return backup
    }

    private fun Rig.assertRestored(generationBefore: Long, context: String) {
        assertEquals("$context: the backup's cards", setOf(9001L, 9002L), ids("cards"))
        assertEquals("$context: the restored workspace is active", 7L, activePair)
        assertFalse("$context: no restore pending", restorePending)
        assertEquals("$context: the old exclusions are dropped", emptySet<Long>(), exclusions)
        assertTrue("$context: the restored dataset is published", DatasetGeneration.current() != generationBefore)
        assertEquals("$context: …and matches the fence", DatasetGeneration.inTransaction(), DatasetGeneration.current())
        assertEquals("$context: no operation left running", null, DataOperations.running.value)
    }

    private fun assertReturnedSuccess(outcome: Outcome, context: String): ImportResult {
        assertTrue("$context: a committed operation must return its result, not $outcome", outcome is Outcome.Returned)
        val result = (outcome as Outcome.Returned).result
        assertTrue("$context: reported as a success: ${result.message}", result.success)
        return result
    }

    // ---------------------------------------------------------------- 1. before the write transaction

    @Test
    fun cancelledWhileTheFileIsCheckedNothingRuns() = rig {
        val before = snapshot()
        val generation = DatasetGeneration.current()
        for ((name, op) in listOf("restore" to restoreOp(atChecking = true), "merge" to mergeOp(atChecking = true), "recovery restore" to recoveryOp(atChecking = true))) {
            assertEquals(name, Outcome.Cancelled, outcomeOf(op))
            assertUnchanged(before, generation, "$name cancelled while checking")
        }
    }

    // ---------------------------------------------------------------- 2. during the transaction

    @Test
    fun aRestoreCancelledDuringItsTransactionRollsBackAndKeepsItsRecoveryBackup() = rig {
        val before = snapshot()
        val generation = DatasetGeneration.current()
        val original = ids("cards")
        lateinit var cancelCaller: () -> Unit
        repo.restoreObserver = { if (it == RestoreStage.CARDS) cancelCaller() }
        val outcome = outcomeOf { cancel -> cancelCaller = cancel; restoreOp()(cancel) }
        assertEquals(Outcome.Cancelled, outcome)
        assertUnchanged(before, generation, "restore cancelled mid-transaction", recoveryBackups = 1)
        assertValidRecoveryBackupOf(original, "restore cancelled mid-transaction")
    }

    @Test
    fun aMergeCancelledDuringItsTransactionRollsBackAndKeepsItsRecoveryBackup() = rig {
        val before = snapshot()
        val generation = DatasetGeneration.current()
        val original = ids("cards")
        lateinit var cancelCaller: () -> Unit
        repo.mergeObserver = { if (it == 0) cancelCaller() }
        val outcome = outcomeOf { cancel -> cancelCaller = cancel; mergeOp()(cancel) }
        assertEquals(Outcome.Cancelled, outcome)
        assertUnchanged(before, generation, "merge cancelled mid-transaction", recoveryBackups = 1)
        assertValidRecoveryBackupOf(original, "merge cancelled mid-transaction")
    }

    @Test
    fun aRecoveryRestoreCancelledDuringItsTransactionRollsBack() = rig {
        val before = snapshot()
        val generation = DatasetGeneration.current()
        val original = ids("cards")
        lateinit var cancelCaller: () -> Unit
        repo.restoreObserver = { if (it == RestoreStage.SCHEDULES) cancelCaller() }
        val op = recoveryOp()
        val outcome = outcomeOf { cancel -> cancelCaller = cancel; op(cancel) }
        assertEquals(Outcome.Cancelled, outcome)
        assertUnchanged(before, generation, "recovery restore cancelled mid-transaction", recoveryBackups = 1)
        assertValidRecoveryBackupOf(original, "recovery restore cancelled mid-transaction")
    }

    // ---------------------------------------------------------------- 3. after the commit, before the result

    @Test
    fun aCommittedRestoreIsNeverReportedAsCancelled() = rig {
        val generation = DatasetGeneration.current()
        val original = ids("cards")
        lateinit var cancelCaller: () -> Unit
        repo.restoreObserver = { if (it == RestoreStage.COMMITTED) cancelWhileAChildFinishes(cancelCaller) }
        val result = assertReturnedSuccess(outcomeOf { cancel -> cancelCaller = cancel; restoreOp()(cancel) }, "restore")
        assertRestored(generation, "restore cancelled after its commit")
        val backup = assertValidRecoveryBackupOf(original, "restore cancelled after its commit")
        assertEquals("the result offers Undo with the recovery backup", backup.fileName, result.recoveryBackup?.fileName)
    }

    @Test
    fun aCommittedMergeIsNeverReportedAsCancelled() = rig {
        val original = ids("cards")
        lateinit var cancelCaller: () -> Unit
        repo.mergeCommittedObserver = { cancelWhileAChildFinishes(cancelCaller) }
        val result = assertReturnedSuccess(outcomeOf { cancel -> cancelCaller = cancel; mergeOp()(cancel) }, "merge")
        assertEquals("both cards merged", 2, result.imported)
        assertEquals(2, runBlocking { env.db.cardDao().getAllCards() }.count { it.word.startsWith("merge--") })
        val backup = assertValidRecoveryBackupOf(original, "merge cancelled after its commit")
        assertEquals("the result offers Undo with the recovery backup", backup.fileName, result.recoveryBackup?.fileName)
        assertEquals(null, DataOperations.running.value)
    }

    @Test
    fun aCommittedRecoveryRestoreIsNeverReportedAsCancelled() = rig {
        val generation = DatasetGeneration.current()
        lateinit var cancelCaller: () -> Unit
        repo.restoreObserver = { if (it == RestoreStage.COMMITTED) cancelWhileAChildFinishes(cancelCaller) }
        val op = recoveryOp()
        assertReturnedSuccess(outcomeOf { cancel -> cancelCaller = cancel; op(cancel) }, "recovery restore")
        assertRestored(generation, "recovery restore cancelled after its commit")
    }

    /**
     * The same cancellation, timed naturally: the caller is cancelled inside the transaction, after its last checkpoint,
     * and nothing else delays the commit or the return. Repeated, because whether Room's transaction coroutine is still
     * finishing when the merge returns depends on thread scheduling.
     */
    @Test
    fun aCommittedMergeIsReturnedToItsCancelledCaller() = rig {
        val rounds = 30
        var lost = 0
        repeat(rounds) { round ->
            lateinit var cancelCaller: () -> Unit
            repo.pointOfNoReturnObserver = { cancelCaller() }
            val outcome = outcomeOf { cancel -> cancelCaller = cancel; mergeOp(incoming("r$round"), SafetyBackup.SKIP)(cancel) }
            if (outcome !is Outcome.Returned || !outcome.result.success) lost++
        }
        val merged = runBlocking { env.db.cardDao().getAllCards() }.count { it.word.startsWith("merge-r") }
        assertEquals("every merge committed", 2 * rounds, merged)
        assertEquals("committed merges reported to their cancelled caller as cancelled or failed", 0, lost)
    }

    @Test
    fun aCommittedRestoreIsReturnedToItsCancelledCaller() = rig {
        val rounds = 10
        var lost = 0
        repeat(rounds) {
            lateinit var cancelCaller: () -> Unit
            repo.pointOfNoReturnObserver = { cancelCaller() }
            val outcome = outcomeOf { cancel -> cancelCaller = cancel; restoreOp(SafetyBackup.SKIP)(cancel) }
            if (outcome !is Outcome.Returned || !outcome.result.success) lost++
        }
        assertEquals(setOf(9001L, 9002L), ids("cards"))
        assertEquals("committed restores reported to their cancelled caller as cancelled or failed", 0, lost)
    }

    // ---------------------------------------------------------------- 4. during post-commit publication and preferences

    @Test
    fun aRestoreCancelledWhileItsPreferencesAreWrittenStillFinishesThem() = rig {
        val generation = DatasetGeneration.current()
        lateinit var cancelCaller: () -> Unit
        var publishedBeforeThePreferenceStep = false
        // The new dataset is already published; the caller is cancelled inside the preference write itself.
        repo.restoreObserver = { stage ->
            if (stage == RestoreStage.COMMITTED) {
                publishedBeforeThePreferenceStep = DatasetGeneration.current() != generation
                prefs.beforeWrite = { cancelCaller() }
            }
        }
        val outcome = outcomeOf { cancel -> cancelCaller = cancel; restoreOp()(cancel) }
        prefs.beforeWrite = null
        assertTrue("the dataset is published before the preference step", publishedBeforeThePreferenceStep)
        assertReturnedSuccess(outcome, "restore cancelled during its preference step")
        assertRestored(generation, "restore cancelled during its preference step")
    }

    // ---------------------------------------------------------------- stale work after a committed, cancelled restore

    @Test
    fun workPreparedBeforeARestoreThatCommittedUnderCancellationCannotChangeTheRestoredData() = rig {
        val session = DatasetGeneration.session()
        val oldDeck = runBlocking { env.decks.getDeck(1) }!!
        val preview = (runBlocking { env.operations.previewSubtreeDeletion(2) } as DeletionPlan.Ready).preview
        lateinit var cancelCaller: () -> Unit
        repo.restoreObserver = { if (it == RestoreStage.COMMITTED) cancelWhileAChildFinishes(cancelCaller) }
        outcomeOf { cancel -> cancelCaller = cancel; restoreOp(SafetyBackup.SKIP)(cancel) }
        assertEquals("the restore committed", setOf(9001L, 9002L), ids("cards"))
        val after = snapshot()
        val rename = runCatching { runBlocking { withContext(session) { env.decks.updateDeck(oldDeck.copy(name = "stale rename")) } } }.exceptionOrNull()
        assertTrue("a rename prepared before the restore is refused: $rename", rename is StaleDatasetException)
        assertTrue("a deletion previewed before the restore is stale", runBlocking { env.operations.delete(preview) } is DeletionOutcome.Stale)
        assertEquals("no stale work changed the restored data", after, snapshot())
    }

    // ---------------------------------------------------------------- what the screens report

    private class Reported(val messages: List<String>, val undoOffers: List<UndoOffer>)

    /** Runs [operation] through the screens' [DataOperationRunner], whose scope [operation] may cancel (screen closed). */
    private fun reportedByTheRunner(operation: suspend (scope: CoroutineScope, progress: (Phase) -> Unit) -> ImportResult): Reported {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val runner = DataOperationRunner(scope)
        val messages = Collections.synchronizedList(mutableListOf<UiText>())
        val offers = Collections.synchronizedList(mutableListOf<UndoOffer>())
        val listeners = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        listeners.launch(start = CoroutineStart.UNDISPATCHED) { runner.messages.collect { messages += it } }
        listeners.launch(start = CoroutineStart.UNDISPATCHED) { runner.undoOffers.collect { offers += it } }
        try {
            runner.run { progress -> operation(scope, progress) }
            runBlocking {
                // The runner's job (the scope's child) to its very end: `busy` turns false as soon as it is cancelled.
                withTimeout(30_000) { scope.coroutineContext.job.children.toList().forEach { it.join() } }
                delay(100) // let the listeners receive what was emitted last
            }
        } finally {
            listeners.cancel()
            scope.cancel()
        }
        return Reported(messages.map { it.resolve(ctx) }, offers.toList())
    }

    @Test
    fun theScreensReportACommittedMergeAsDoneWithUndoNeverAsCancelled() = rig {
        val reported = reportedByTheRunner { scope, progress ->
            repo.mergeCommittedObserver = { cancelWhileAChildFinishes { scope.coroutineContext.job.cancel() } }
            val t = text(incoming())
            repo.mergeBackup(BackupSource.of(t), t.length.toLong(), SafetyBackup.CREATE, repo.mergePreviewOf(t), progress)
        }
        assertFalse("never \"Cancelled. Your data was not changed.\": ${reported.messages}", ctx.getString(R.string.operation_cancelled) in reported.messages)
        assertEquals("Undo is offered for the committed merge: ${reported.messages}", 1, reported.undoOffers.size)
        assertEquals(2, runBlocking { env.db.cardDao().getAllCards() }.count { it.word.startsWith("merge--") })
    }

    @Test
    fun theScreensReportACommittedRestoreAsDoneWithUndo() = rig {
        val reported = reportedByTheRunner { scope, progress ->
            repo.restoreObserver = { if (it == RestoreStage.COMMITTED) cancelWhileAChildFinishes { scope.coroutineContext.job.cancel() } }
            val t = text(restored)
            repo.restoreBackup(BackupSource.of(t), t.length.toLong(), SafetyBackup.CREATE, progress = progress)
        }
        assertFalse("never \"Cancelled. Your data was not changed.\": ${reported.messages}", ctx.getString(R.string.operation_cancelled) in reported.messages)
        assertEquals("Undo is offered for the committed restore: ${reported.messages}", 1, reported.undoOffers.size)
        assertEquals(setOf(9001L, 9002L), ids("cards"))
    }
}
