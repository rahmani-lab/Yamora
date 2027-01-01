package com.rahmanilab.yamora.ui.backup

import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.TransferCounts
import com.rahmanilab.yamora.data.backup.TransferOperation
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.ui.UiText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * B2.0.2b: the runner behind the restore / merge / recovery dialogs shows the operation's **real** stages, refuses a
 * second submission, offers cancellation only before data changes, and reports the outcome honestly — including a
 * cancellation that arrived after a restore had already committed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DataOperationRunnerTest {

    private fun restored(cards: Int) = TransferOutcome.Restored(cards, 1, 1, 0, 0, 0, 0, workspaceSelected = true)

    private val backup = RecoveryBackup(File("yamora-recovery-x.json"), 1L, RecoveryOperation.RESTORE, 10L, "00", null)

    private fun UiText.resId(): Int? = UiText::class.java.getDeclaredField("res").apply { isAccessible = true }.get(this) as Int?

    private class Recorder(scope: TestScope, runner: DataOperationRunner) {
        val states = mutableListOf<DataOperationUi>()
        val messages = mutableListOf<UiText>()
        val offers = mutableListOf<UndoOffer>()

        init {
            // Unconfined: every emission is recorded at once (advanceUntilIdle does not wait for background work, and a
            // StateFlow collected later would only show its latest value).
            val eager = UnconfinedTestDispatcher(scope.testScheduler)
            scope.backgroundScope.launch(eager) { runner.ui.collect { states += it } }
            scope.backgroundScope.launch(eager) { runner.messages.collect { messages += it } }
            scope.backgroundScope.launch(eager) { runner.undoOffers.collect { offers += it } }
        }
    }

    @Test
    fun theRealStagesAreShownInOrderAndASuccessOffersUndo() = runTest {
        val runner = DataOperationRunner(this)
        val seen = Recorder(this, runner)
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        runner.run { progress ->
            // yield() lets the collector see each stage (a StateFlow keeps only the latest value).
            progress(Phase.CHECKING); yield()
            progress(Phase.SAVING_RECOVERY_BACKUP); yield()
            gate.await()
            progress(Phase.REPLACING); yield()
            progress(Phase.FINISHING); yield()
            ImportResult(TransferOperation.RESTORE, restored(3), backup)
        }
        runCurrent()
        assertTrue(runner.busy)
        assertEquals(DataOperationUi.Running(Phase.SAVING_RECOVERY_BACKUP), runner.ui.value)
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(runner.busy)
        assertEquals(DataOperationUi.None, runner.ui.value)
        val phases = seen.states.filterIsInstance<DataOperationUi.Running>().map { it.phase }.distinct()
        assertEquals(listOf(Phase.CHECKING, Phase.SAVING_RECOVERY_BACKUP, Phase.REPLACING, Phase.FINISHING), phases)
        assertEquals(1, seen.offers.size)
        assertEquals(backup, seen.offers.single().backup)
        assertTrue(seen.messages.isEmpty())
    }

    @Test
    fun aSecondSubmissionWhileOneRunsIsIgnored() = runTest {
        val runner = DataOperationRunner(this)
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val op: suspend ((Phase) -> Unit) -> ImportResult = { calls++; gate.await(); ImportResult(TransferOperation.MERGE, TransferOutcome.Added(TransferCounts())) }
        runner.run(op)
        runCurrent()
        runner.run(op)
        runner.run(op)
        runCurrent()
        assertEquals(1, calls)
        // Nor can a dialog replace the progress while it runs.
        runner.show(DataOperationUi.ConfirmDelete(backup))
        runner.dismiss()
        assertTrue(runner.ui.value is DataOperationUi.Running)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, calls)
    }

    @Test
    fun cancellationIsOfferedOnlyBeforeDataChanges() {
        assertTrue(DataOperationUi.Running(Phase.CHECKING).cancellable)
        assertTrue(DataOperationUi.Running(Phase.SAVING_RECOVERY_BACKUP).cancellable)
        assertFalse(DataOperationUi.Running(Phase.REPLACING).cancellable)
        assertFalse(DataOperationUi.Running(Phase.MERGING).cancellable)
        assertFalse(DataOperationUi.Running(Phase.FINISHING).cancellable)
    }

    @Test
    fun cancelIsIgnoredOnceDataIsBeingChanged() = runTest {
        val runner = DataOperationRunner(this)
        val gate = CompletableDeferred<Unit>()
        runner.run { progress -> progress(Phase.REPLACING); gate.await(); ImportResult(TransferOperation.RESTORE, restored(1)) }
        runCurrent()
        runner.cancel()
        runCurrent()
        assertTrue("still running", runner.busy)
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(runner.busy)
    }

    @Test
    fun aCancelledCheckReportsThatNothingChanged() = runTest {
        val runner = DataOperationRunner(this)
        val seen = Recorder(this, runner)
        runCurrent()
        runner.run { progress -> progress(Phase.CHECKING); awaitCancellation() }
        runCurrent()
        runner.cancel()
        advanceUntilIdle()
        assertFalse(runner.busy)
        assertEquals(DataOperationUi.None, runner.ui.value)
        assertEquals(listOf(R.string.operation_cancelled), seen.messages.map { it.resId() })
        assertTrue(seen.offers.isEmpty())
    }

    /** A cancellation that lost the race with the commit: the dataset changed, so the user is told it completed. */
    @Test
    fun aCancellationAfterTheCommitIsReportedAsCompleted() = runTest {
        val runner = DataOperationRunner(this)
        val seen = Recorder(this, runner)
        runCurrent()
        runner.run { progress ->
            progress(Phase.SAVING_RECOVERY_BACKUP)
            DatasetGeneration.publish(DatasetGeneration.advance()) // what a committed restore does
            awaitCancellation()
        }
        runCurrent()
        runner.cancel()
        advanceUntilIdle()
        assertEquals(listOf(R.string.operation_completed_before_cancel), seen.messages.map { it.resId() })
    }

    /** A restore that rolled back changed nothing: a cancellation then is reported as such. */
    @Test
    fun aCancellationAfterARollBackReportsThatNothingChanged() = runTest {
        val runner = DataOperationRunner(this)
        val seen = Recorder(this, runner)
        runCurrent()
        runner.run { progress ->
            progress(Phase.SAVING_RECOVERY_BACKUP)
            DatasetGeneration.rollBack(DatasetGeneration.advance()) // advanced inside the transaction, then rolled back
            awaitCancellation()
        }
        runCurrent()
        runner.cancel()
        advanceUntilIdle()
        assertEquals(listOf(R.string.operation_cancelled), seen.messages.map { it.resId() })
    }

    @Test
    fun aFailureIsReportedAndOffersNoUndo() = runTest {
        val runner = DataOperationRunner(this)
        val seen = Recorder(this, runner)
        runCurrent()
        runner.run { ImportResult(TransferOperation.RESTORE, TransferOutcome.Refused(FileProblem.Damaged)) }
        advanceUntilIdle()
        runner.run { error("disk on fire") }
        advanceUntilIdle()
        assertEquals(DataOperationUi.None, runner.ui.value)
        assertEquals(2, seen.messages.size)
        assertNull(seen.messages[0].resId())
        assertTrue(seen.offers.isEmpty())
        assertFalse(runner.busy)
    }

    /** A successful merge or restore without a recovery backup (the user switched it off) reports, offers no Undo. */
    @Test
    fun withoutARecoveryBackupThereIsNoUndo() = runTest {
        val runner = DataOperationRunner(this)
        val seen = Recorder(this, runner)
        runCurrent()
        runner.run { ImportResult(TransferOperation.MERGE, TransferOutcome.Added(TransferCounts(cardsAdded = 2, cardsAlreadyThere = 1))) }
        advanceUntilIdle()
        assertTrue(seen.offers.isEmpty())
        assertEquals(1, seen.messages.size)
    }

    /** B2.6: only a committed result becomes the completion summary. */
    @Test
    fun onlyCommittedResultsAreRecorded() = runTest {
        val recorded = mutableListOf<ImportResult>()
        val runner = DataOperationRunner(this) { recorded += it }
        val committed = ImportResult(TransferOperation.MERGE, TransferOutcome.Added(TransferCounts(cardsAdded = 1)))
        runner.run { committed }
        advanceUntilIdle()
        runner.run { ImportResult(TransferOperation.MERGE, TransferOutcome.Stale) }
        advanceUntilIdle()
        runner.run { ImportResult(TransferOperation.RESTORE, TransferOutcome.Busy) }
        advanceUntilIdle()
        assertEquals(listOf(committed), recorded)
    }
}
