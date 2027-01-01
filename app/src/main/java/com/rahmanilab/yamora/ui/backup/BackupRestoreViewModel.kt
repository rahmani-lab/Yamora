package com.rahmanilab.yamora.ui.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.backup.CompletedTransfer
import com.rahmanilab.yamora.data.backup.CompletedTransferStore
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.CardFileFormat
import com.rahmanilab.yamora.data.backup.ImportExportRepository.PreviewResult
import com.rahmanilab.yamora.data.backup.ImportLimits
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.MigrationRepair
import com.rahmanilab.yamora.data.backup.MigrationRepairStore
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.backup.TransferOperation
import com.rahmanilab.yamora.data.backup.TransferPreview
import com.rahmanilab.yamora.data.backup.completedTransferOf
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.domain.transfer.DeckChoice
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.ui.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** The last committed operation, with whether its Undo is still possible. */
data class LastOperationUi(val transfer: CompletedTransfer, val undo: RecoveryBackup?)

/** The migration repair summary, with the names of the moved decks that still exist. */
data class RepairUi(val repair: MigrationRepair, val movedDeckNames: List<String>)

/**
 * Backup & Restore (B2.6, M1): every operation on the user's data in one place — full backups (back up, restore, merge,
 * recovery backups, Undo), card files (export and import) and selections (the import's second step) — with the merge and
 * import previews, the completion summary of the last operation, and the migration repair summary.
 */
class BackupRestoreViewModel(
    private val importExport: ImportExportRepository,
    private val bundles: BundleRepository,
    private val recovery: RecoveryBackupRepository,
    private val deckRepository: DeckRepository,
    private val completed: CompletedTransferStore,
    private val repairs: MigrationRepairStore
) : ViewModel() {

    /** Restore, merge, import and Undo: dialogs, real stages, one operation at a time. */
    val operations = DataOperationRunner(viewModelScope) { result ->
        val record = completedTransferOf(result, System.currentTimeMillis())
        viewModelScope.launch {
            if (record != null) withContext(Dispatchers.IO) { runCatching { completed.record(record) } }
            refreshRecords()
        }
    }
    private var inspection: Job? = null

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    /** Results of exports (the operations report through [operations]). */
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    private val _last = MutableStateFlow<LastOperationUi?>(null)
    val last: StateFlow<LastOperationUi?> = _last.asStateFlow()

    private val _repair = MutableStateFlow<RepairUi?>(null)
    val repair: StateFlow<RepairUi?> = _repair.asStateFlow()

    init {
        refreshRecords()
    }

    fun refreshRecords() {
        viewModelScope.launch {
            val transfer = withContext(Dispatchers.IO) { completed.last() }
            _last.value = transfer?.let { t ->
                val undo = t.recoveryBackupFile?.let { name -> runCatching { recovery.list() }.getOrNull()?.firstOrNull { it.file.name == name } }
                LastOperationUi(t, undo)
            }
            val repair = withContext(Dispatchers.IO) { repairs.current() }
            _repair.value = repair?.let { r ->
                val names = runCatching { r.movedDeckIds.mapNotNull { deckRepository.getDeck(it)?.name } }.getOrDefault(emptyList())
                RepairUi(r, names)
            }
        }
    }

    fun dismissLast() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { completed.dismiss() }
            _last.value = null
        }
    }

    fun dismissRepair() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repairs.dismiss() }
            _repair.value = null
        }
    }

    // ------------------------------------------------------------ exports

    fun exportCards(resolver: ContentResolver, uri: Uri, asJson: Boolean) = viewModelScope.launch {
        runCatching {
            val text = if (asJson) importExport.exportCardsJson() else importExport.exportCardsCsv()
            writeText(resolver, uri, text)
        }.onSuccess { _messages.tryEmit(UiText.of(R.string.backup_exported)) }
            .onFailure { _messages.tryEmit(UiText.join(listOf(UiText.of(R.string.backup_export_failed), UiText.of(R.string.transfer_technical, it::class.java.simpleName)))) }
    }

    fun exportBackup(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        runCatching { writeText(resolver, uri, importExport.exportBackupJson()) }
            .onSuccess { _messages.tryEmit(UiText.of(R.string.backup_saved)) }
            .onFailure { _messages.tryEmit(UiText.join(listOf(UiText.of(R.string.backup_save_failed), UiText.of(R.string.transfer_technical, it::class.java.simpleName)))) }
    }

    // ------------------------------------------------------------ full backups: Merge or Replace

    /** A file was picked: read it as a full backup (nothing is changed), then ask Merge or Replace. */
    fun onBackupFilePicked(resolver: ContentResolver, uri: Uri) {
        if (operations.busy || inspection?.isActive == true) return
        val file = pickedFile(resolver, uri)
        operations.update { DataOperationUi.Running(ImportExportRepository.Phase.CHECKING) }
        inspection = viewModelScope.launch {
            val check = try {
                importExport.inspectBackup(BackupSource { file.open() }, file.sizeBytes)
            } catch (e: CancellationException) {
                operations.update { DataOperationUi.None }
                throw e
            } catch (e: Exception) {
                FullBackupCheck.Invalid(FileProblem.Unreadable)
            }
            when (check) {
                is FullBackupCheck.Invalid -> {
                    operations.update { DataOperationUi.None }
                    operations.message(UiText.join(listOf(TransferText.problem(check.problem), UiText.of(R.string.transfer_not_changed))))
                }
                is FullBackupCheck.Valid -> operations.update { DataOperationUi.ConfirmFile(file, RecoveryBackupSummary.of(check.backup)) }
            }
        }
    }

    fun setSafetyBackup(on: Boolean) = operations.update {
        when (it) {
            is DataOperationUi.ConfirmFile -> it.copy(safetyBackup = on)
            is DataOperationUi.ConfirmRecovery -> it.copy(safetyBackup = on)
            is DataOperationUi.Preview -> it.copy(safetyBackup = on)
            else -> it
        }
    }

    /** Merge chosen: preview it first (nothing is written until the preview is confirmed). */
    fun confirmMerge() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmFile ?: return
        previewing {
            when (val p = importExport.previewMerge(BackupSource { confirm.source.open() }, confirm.source.sizeBytes)) {
                is PreviewResult.Ready -> DataOperationUi.Preview(p.preview, confirm.source, safetyBackup = confirm.safetyBackup)
                is PreviewResult.Refused -> refused(p.problem)
                PreviewResult.Busy -> busy()
            }
        }
    }

    /** Replaces all current data with the backup (atomically); an empty backup was already confirmed in the dialog. */
    fun confirmReplace() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmFile ?: return
        operations.run { progress ->
            importExport.restoreBackup(
                BackupSource { confirm.source.open() }, confirm.source.sizeBytes, confirm.safety(),
                allowEmptyBackup = confirm.isEmpty, progress = progress
            )
        }
    }

    // ------------------------------------------------------------ card files

    /** A card file was picked: read it (within the size limit) and preview the import. */
    fun onCardFilePicked(resolver: ContentResolver, uri: Uri, format: CardFileFormat) {
        if (operations.busy || inspection?.isActive == true) return
        previewing {
            val text = when (val read = readLimited(resolver, uri)) {
                is ImportLimits.TextRead.Text -> read.text
                is ImportLimits.TextRead.Refused -> return@previewing refused(read.problem)
            }
            when (val p = importExport.previewCardFile(text, format)) {
                is PreviewResult.Ready -> DataOperationUi.Preview(p.preview)
                is PreviewResult.Refused -> refused(p.problem)
                PreviewResult.Busy -> busy()
            }
        }
    }

    // ------------------------------------------------------------ selections (after the selection dialog)

    fun onSelectionChosen(bundle: SelectiveBundle, selection: ImportSelection) {
        if (operations.busy || inspection?.isActive == true) return
        previewing {
            try {
                DataOperationUi.Preview(bundles.preview(bundle, selection))
            } catch (e: DataOperationBusyException) {
                busy()
            }
        }
    }

    // ------------------------------------------------------------ the preview dialog

    fun answerWorkspace(sourceWorkspaceId: Long, target: WorkspaceTarget) = operations.update {
        if (it is DataOperationUi.Preview) it.copy(answers = it.answers.copy(workspaces = it.answers.workspaces + (sourceWorkspaceId to target))) else it
    }

    fun answerDeck(sourceDeckId: Long, choice: DeckChoice) = operations.update {
        if (it is DataOperationUi.Preview) it.copy(answers = it.answers.copy(decks = it.answers.decks + (sourceDeckId to choice))) else it
    }

    /** Every unmatched workspace of the file becomes a new workspace (a shortcut for "A new workspace" on each). */
    fun newWorkspacesForAllUnmatched() = operations.update { state ->
        if (state !is DataOperationUi.Preview) return@update state
        val unmatched = state.preview.overview.questions.filterIsInstance<com.rahmanilab.yamora.data.backup.TransferQuestion.Workspace>()
            .filter { it.source != null }.map { it.sourceWorkspaceId }
        state.copy(answers = state.answers.copy(workspaces = state.answers.workspaces + unmatched.associateWith { WorkspaceTarget.New }))
    }

    /** Preview again with the answers given (more questions may follow below an answered deck). */
    fun applyAnswers() {
        val state = operations.ui.value as? DataOperationUi.Preview ?: return
        val choices = TransferChoices(
            workspaces = state.preview.choices.workspaces + state.answers.workspaces,
            decks = state.preview.choices.decks + state.answers.decks
        )
        previewing {
            val next = when (state.preview.operation) {
                TransferOperation.MERGE -> {
                    val file = checkNotNull(state.file)
                    when (val p = importExport.previewMerge(BackupSource { file.open() }, file.sizeBytes, choices)) {
                        is PreviewResult.Ready -> p.preview
                        is PreviewResult.Refused -> return@previewing refused(p.problem)
                        PreviewResult.Busy -> return@previewing busy()
                    }
                }
                TransferOperation.IMPORT_SELECTION -> try {
                    bundles.previewAgain(state.preview, choices)
                } catch (e: DataOperationBusyException) {
                    return@previewing busy()
                }
                else -> importExport.previewAgain(state.preview, choices)
            }
            DataOperationUi.Preview(next, state.file, TransferChoices(), state.safetyBackup)
        }
    }

    /** Writes exactly what the preview shows (or nothing: refused as stale when the data changed since). */
    fun commitPreview() {
        val state = operations.ui.value as? DataOperationUi.Preview ?: return
        if (!state.preview.isResolved) return
        val preview = state.preview
        when (preview.operation) {
            TransferOperation.MERGE -> {
                val file = checkNotNull(state.file)
                val safety = if (state.safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP
                operations.run { progress -> importExport.mergeBackup(BackupSource { file.open() }, file.sizeBytes, safety, preview, progress) }
            }
            else -> {
                val safety = if (state.safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP
                operations.run { progress -> importExport.importCardFile(preview, safety, progress) }
            }
        }
    }

    // ------------------------------------------------------------ Undo and recovery backups

    /** Undo after a restore or merge: restore the recovery backup made just before it (asks first). */
    fun requestUndo(backup: RecoveryBackup, finishedAt: Long) {
        viewModelScope.launch {
            operations.show(DataOperationUi.ConfirmRecovery(backup, undo = true, reviewsSince = recovery.reviewsSince(finishedAt)))
        }
    }

    /** Undo from the last-operation summary. */
    fun undoLast() {
        val last = _last.value ?: return
        val backup = last.undo ?: return
        requestUndo(backup, last.transfer.finishedAt)
    }

    fun confirmRecovery() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmRecovery ?: return
        val safety = if (confirm.safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP
        operations.run { progress -> recovery.restore(confirm.backup, safety, progress) }
    }

    fun cancelOperation() {
        if (inspection?.isActive == true) inspection?.cancel() else operations.cancel()
    }

    fun dismissOperation() = operations.dismiss()

    // ------------------------------------------------------------ helpers

    /** Runs a preview step with the "checking" stage shown; cancellable; its result becomes the dialog state. */
    private fun previewing(block: suspend () -> DataOperationUi) {
        operations.update { DataOperationUi.Running(ImportExportRepository.Phase.CHECKING) }
        inspection = viewModelScope.launch {
            val next = try {
                block()
            } catch (e: CancellationException) {
                operations.update { DataOperationUi.None }
                throw e
            } catch (e: Exception) {
                refused(FileProblem.Unreadable)
            }
            operations.update { next }
        }
    }

    private fun refused(problem: FileProblem): DataOperationUi {
        operations.message(UiText.join(listOf(TransferText.problem(problem), UiText.of(R.string.transfer_not_changed))))
        return DataOperationUi.None
    }

    private fun busy(): DataOperationUi {
        operations.message(UiText.of(R.string.data_operation_busy))
        return DataOperationUi.None
    }

    private fun DataOperationUi.ConfirmFile.safety() =
        if (safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP

    private fun pickedFile(resolver: ContentResolver, uri: Uri) = PickedFile(
        label = uri.lastPathSegment.orEmpty(),
        sizeBytes = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()?.takeIf { it >= 0 },
        open = { resolver.openInputStream(uri) ?: throw IOException("The file could not be opened.") }
    )

    /** Reads a card file as text, refusing one larger than [ImportLimits] (by its size, or while reading). */
    private suspend fun readLimited(resolver: ContentResolver, uri: Uri): ImportLimits.TextRead = withContext(Dispatchers.IO) {
        val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()?.takeIf { it >= 0 }
        ImportLimits.readText({ resolver.openInputStream(uri) }, size)
    }

    private suspend fun writeText(resolver: ContentResolver, uri: Uri, text: String) =
        withContext(Dispatchers.IO) {
            resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: throw IOException("Could not open file for writing")
        }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                BackupRestoreViewModel(
                    appContainer.importExportRepository,
                    appContainer.bundleRepository,
                    appContainer.recoveryBackupRepository,
                    appContainer.deckRepository,
                    appContainer.completedTransferStore,
                    appContainer.migrationRepairStore
                )
            }
        }
    }
}
