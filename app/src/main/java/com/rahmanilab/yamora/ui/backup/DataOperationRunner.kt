package com.rahmanilab.yamora.ui.backup

import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.ImportResult
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.backup.TransferPreview
import com.rahmanilab.yamora.data.backup.TransferQuestion
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.ui.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the restore / merge / recovery dialogs show (B2.0.2b). */
sealed interface DataOperationUi {
    data object None : DataOperationUi

    /** A full-backup file was read: choose Merge or Replace. [summary] is what the file contains. */
    data class ConfirmFile(
        val source: PickedFile,
        val summary: RecoveryBackupSummary,
        val safetyBackup: Boolean = true
    ) : DataOperationUi {
        val isEmpty: Boolean get() = summary.decks == 0 && summary.cards == 0 && summary.reviewLogs == 0 && summary.readingBooks == 0
    }

    /** Restore a recovery backup — from the list, or Undo after a restore or merge. */
    data class ConfirmRecovery(
        val backup: RecoveryBackup,
        val undo: Boolean,
        val reviewsSince: Int,
        val safetyBackup: Boolean = true
    ) : DataOperationUi

    data class ConfirmDelete(val backup: RecoveryBackup) : DataOperationUi

    /**
     * B2.6: what a merge or an import would write, with the choices still open ([answers]: the choices made here and
     * not yet previewed). [file] is the full backup a merge reads again at the commit; null for card files and
     * selections (their preview keeps them).
     */
    data class Preview(
        val preview: TransferPreview,
        val file: PickedFile? = null,
        val answers: TransferChoices = TransferChoices(),
        val safetyBackup: Boolean = true
    ) : DataOperationUi {
        /** Every open question has an answer here: the preview can be made again with them. */
        val allAnswered: Boolean
            get() = preview.overview.questions.all { q ->
                when (q) {
                    is TransferQuestion.Workspace -> q.sourceWorkspaceId in answers.workspaces
                    is TransferQuestion.Deck -> q.sourceDeckId in answers.decks
                }
            }
    }

    /** Running: the real stage the operation has reached. */
    data class Running(val phase: Phase) : DataOperationUi {
        /** Cancelling is offered only before any data is changed (checking, or writing the recovery backup). */
        val cancellable: Boolean get() = phase == Phase.CHECKING || phase == Phase.SAVING_RECOVERY_BACKUP
    }
}

/** A file the user picked, readable more than once, with its size when known. */
data class PickedFile(val label: String, val sizeBytes: Long?, val open: () -> java.io.InputStream)

/** Offered after a successful restore or merge that made a recovery backup. */
data class UndoOffer(val message: UiText, val backup: RecoveryBackup, val finishedAt: Long)

/**
 * Runs one restore / merge / recovery restore at a time for a screen: publishes its real stages, refuses a second
 * submission while one runs, offers cancellation only before data changes, and reports the outcome — including after a
 * cancellation, where the dataset generation tells whether a restore had already committed.
 */
class DataOperationRunner(
    private val scope: CoroutineScope,
    /** Called with every result that committed (B2.6: it becomes the completion summary). */
    private val onCommitted: (ImportResult) -> Unit = {}
) {

    private val _ui = MutableStateFlow<DataOperationUi>(DataOperationUi.None)
    val ui: StateFlow<DataOperationUi> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    private val _undoOffers = MutableSharedFlow<UndoOffer>(extraBufferCapacity = 1)
    val undoOffers: SharedFlow<UndoOffer> = _undoOffers.asSharedFlow()

    private var job: Job? = null

    val busy: Boolean get() = job?.isActive == true

    fun show(state: DataOperationUi) {
        if (!busy) _ui.value = state
    }

    fun dismiss() {
        if (!busy) _ui.value = DataOperationUi.None
    }

    fun update(transform: (DataOperationUi) -> DataOperationUi) {
        _ui.value = transform(_ui.value)
    }

    fun message(text: UiText) {
        _messages.tryEmit(text)
    }

    /** Starts [operation] unless one is already running (a second tap does nothing). */
    fun run(operation: suspend (progress: (Phase) -> Unit) -> ImportResult) {
        if (busy) return
        val generationBefore = DatasetGeneration.current()
        _ui.value = DataOperationUi.Running(Phase.CHECKING)
        job = scope.launch {
            val result = try {
                operation { phase -> _ui.value = DataOperationUi.Running(phase) }
            } catch (e: CancellationException) {
                _ui.value = DataOperationUi.None
                _messages.tryEmit(
                    if (DatasetGeneration.current() != generationBefore) UiText.of(R.string.operation_completed_before_cancel)
                    else UiText.of(R.string.operation_cancelled)
                )
                throw e
            } catch (e: Exception) {
                _ui.value = DataOperationUi.None
                _messages.tryEmit(UiText.join(listOf(UiText.of(R.string.transfer_problem_unreadable), UiText.of(R.string.transfer_technical, e::class.java.simpleName))))
                return@launch
            }
            _ui.value = DataOperationUi.None
            if (result.success) runCatching { onCommitted(result) }
            val backup = result.recoveryBackup
            val text = TransferText.result(result)
            if (result.success && backup != null) {
                _undoOffers.tryEmit(UndoOffer(text, backup, System.currentTimeMillis()))
            } else {
                _messages.tryEmit(text)
            }
        }
    }

    fun cancel() {
        val running = _ui.value as? DataOperationUi.Running ?: return
        if (running.cancellable) job?.cancel()
    }
}
