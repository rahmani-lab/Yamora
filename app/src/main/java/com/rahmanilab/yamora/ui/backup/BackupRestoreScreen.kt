package com.rahmanilab.yamora.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.BackupFileNames
import com.rahmanilab.yamora.data.backup.ImportExportRepository.CardFileFormat
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.domain.hierarchy.HierarchyRepair
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.components.YamoraCard
import com.rahmanilab.yamora.ui.components.YamoraPrimaryButton
import com.rahmanilab.yamora.ui.components.YamoraSecondaryButton
import com.rahmanilab.yamora.ui.theme.yamora

/**
 * Settings › Backup & restore (B2.6, M1): the one place for the user's data.
 * * **Repairs after the update** (when a migration repaired deck links; roadmap §8.5) and **Last operation** (the
 *   completion summary of the last restore, merge or import, with Undo while its recovery backup exists; §8.4 item 2),
 *   each until dismissed.
 * * **Full backup**: back up everything; restore or merge a backup (a merge is previewed first); recovery backups.
 * * **Cards**: export as JSON or CSV (with deck paths); import cards or an Anki text export (previewed first).
 * * **Selective export & import**.
 * Every action the Settings › Data section offered before is here (feature parity).
 */
@Composable
fun BackupRestoreScreen(
    onBack: () -> Unit,
    onOpenRecoveryBackups: () -> Unit,
    onOpenSelectiveExport: () -> Unit,
    viewModel: BackupRestoreViewModel = viewModel(factory = BackupRestoreViewModel.Factory)
) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val operation by viewModel.operations.ui.collectAsStateWithLifecycle()
    val last by viewModel.last.collectAsStateWithLifecycle()
    val repair by viewModel.repair.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.action_undo)

    // Back from the Recovery backups screen (where a restore may have run): read the summaries again.
    LaunchedEffect(Unit) { viewModel.refreshRecords() }
    LaunchedEffect(viewModel) { viewModel.operations.messages.collect { snackbar.showSnackbar(it.resolve(context)) } }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it.resolve(context)) } }
    LaunchedEffect(viewModel) {
        // After a restore or merge that made a recovery backup: offer Undo (it stays available below and in Recovery backups).
        viewModel.operations.undoOffers.collect { offer ->
            val choice = snackbar.showSnackbar(offer.message.resolve(context), actionLabel = undoLabel, duration = SnackbarDuration.Long)
            if (choice == SnackbarResult.ActionPerformed) viewModel.requestUndo(offer.backup, offer.finishedAt)
        }
    }

    val exportCardsJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportCards(resolver, uri, asJson = true)
    }
    val exportCardsCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportCards(resolver, uri, asJson = false)
    }
    val exportBackupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(resolver, uri)
    }
    val importCardsFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onCardFilePicked(resolver, uri, CardFileFormat.CARDS)
    }
    val importAnkiFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onCardFilePicked(resolver, uri, CardFileFormat.ANKI_TEXT)
    }
    val restoreBackupFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onBackupFilePicked(resolver, uri)
    }
    val selection: BundleImportViewModel = viewModel(factory = BundleImportViewModel.Factory)
    val pickBundleFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) selection.load(resolver, uri)
    }
    LaunchedEffect(selection) { selection.messages.collect { snackbar.showSnackbar(it.resolve(context)) } }
    LaunchedEffect(selection) { selection.chosen.collect { (bundle, choice) -> viewModel.onSelectionChosen(bundle, choice) } }
    ImportPreviewDialog(selection)

    BackupRestoreContent(
        last = last,
        repair = repair,
        snackbar = snackbar,
        onBack = onBack,
        onUndoLast = viewModel::undoLast,
        onDismissLast = viewModel::dismissLast,
        onDismissRepair = viewModel::dismissRepair,
        onBackUpEverything = { exportBackupFile.launch(BackupFileNames.FULL_BACKUP) },
        onRestoreOrMerge = { restoreBackupFile.launch(arrayOf("application/json", "text/*")) },
        onOpenRecoveryBackups = onOpenRecoveryBackups,
        onExportJson = { exportCardsJson.launch(BackupFileNames.CARDS_JSON) },
        onExportCsv = { exportCardsCsv.launch(BackupFileNames.CARDS_CSV) },
        onImportCards = { importCardsFile.launch(arrayOf("application/json", "text/*")) },
        onImportAnki = { importAnkiFile.launch(arrayOf("text/*", "application/octet-stream")) },
        onSelectiveExport = onOpenSelectiveExport,
        onImportSelection = { pickBundleFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
    )

    DataOperationDialogs(
        state = operation,
        onSafetyChange = viewModel::setSafetyBackup,
        onMerge = viewModel::confirmMerge,
        onReplace = viewModel::confirmReplace,
        onConfirmRecovery = viewModel::confirmRecovery,
        onConfirmDelete = {},
        onCancelRunning = viewModel::cancelOperation,
        onDismiss = viewModel::dismissOperation,
        onAnswerWorkspace = viewModel::answerWorkspace,
        onAnswerDeck = viewModel::answerDeck,
        onNewWorkspacesForAll = viewModel::newWorkspacesForAllUnmatched,
        onApplyAnswers = viewModel::applyAnswers,
        onCommitPreview = viewModel::commitPreview
    )
}

/** The screen without its ViewModel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreContent(
    last: LastOperationUi?,
    repair: RepairUi?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onUndoLast: () -> Unit,
    onDismissLast: () -> Unit,
    onDismissRepair: () -> Unit,
    onBackUpEverything: () -> Unit,
    onRestoreOrMerge: () -> Unit,
    onOpenRecoveryBackups: () -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImportCards: () -> Unit,
    onImportAnki: () -> Unit,
    onSelectiveExport: () -> Unit,
    onImportSelection: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("backup-restore"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repair?.let { r -> item(key = "repair") { RepairCard(r, onDismissRepair) } }
            last?.let { l -> item(key = "last") { LastOperationCard(l, onUndoLast, onDismissLast) } }
            item(key = "full") {
                Section(Icons.Filled.Inventory2, stringResource(R.string.settings_full_backup), stringResource(R.string.backup_full_desc), "backup-full") {
                    YamoraPrimaryButton(onClick = onBackUpEverything, text = stringResource(R.string.settings_backup_all), modifier = Modifier.fillMaxWidth().testTag("backup-all"))
                    YamoraSecondaryButton(onClick = onRestoreOrMerge, text = stringResource(R.string.backup_restore_or_merge), modifier = Modifier.fillMaxWidth().testTag("backup-restore-or-merge"))
                    YamoraSecondaryButton(onClick = onOpenRecoveryBackups, text = stringResource(R.string.recovery_title), modifier = Modifier.fillMaxWidth().testTag("backup-recovery"))
                    Text(stringResource(R.string.settings_backup_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.yamora.textSecondary)
                }
            }
            item(key = "cards") {
                Section(Icons.Filled.Description, stringResource(R.string.settings_cards), stringResource(R.string.backup_cards_desc), "backup-cards") {
                    YamoraSecondaryButton(onClick = onExportJson, text = stringResource(R.string.settings_export_json), modifier = Modifier.fillMaxWidth().testTag("backup-export-json"))
                    YamoraSecondaryButton(onClick = onExportCsv, text = stringResource(R.string.settings_export_csv), modifier = Modifier.fillMaxWidth().testTag("backup-export-csv"))
                    YamoraSecondaryButton(onClick = onImportCards, text = stringResource(R.string.settings_import_cards), modifier = Modifier.fillMaxWidth().testTag("backup-import-cards"))
                    YamoraSecondaryButton(onClick = onImportAnki, text = stringResource(R.string.settings_import_anki), modifier = Modifier.fillMaxWidth().testTag("backup-import-anki"))
                }
            }
            item(key = "selection") {
                Section(Icons.Filled.Checklist, stringResource(R.string.settings_selective_title), stringResource(R.string.backup_selection_desc), "backup-selection") {
                    YamoraSecondaryButton(onClick = onSelectiveExport, text = stringResource(R.string.settings_selective_export), modifier = Modifier.fillMaxWidth().testTag("backup-selective-export"))
                    YamoraSecondaryButton(onClick = onImportSelection, text = stringResource(R.string.settings_import_bundle), modifier = Modifier.fillMaxWidth().testTag("backup-import-selection"))
                }
            }
        }
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, description: String, tag: String, content: @Composable () -> Unit) {
    YamoraCard(modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.yamora.accent, modifier = Modifier.size(24.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.yamora.textSecondary,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** The completion summary of the last committed operation (roadmap §8.4 item 2). */
@Composable
private fun LastOperationCard(last: LastOperationUi, onUndo: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val t = last.transfer
    YamoraCard(modifier = Modifier.fillMaxWidth().testTag("backup-last")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.yamora.accent, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.backup_last_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(TransferText.operationName(t.operation)) + " · " +
                        stringResource(R.string.backup_last_finished, formatBackupTime(context, t.finishedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.yamora.textSecondary
                )
            }
        }
        val summary: UiText? = t.restored?.let { r ->
            UiText.join(TransferText.restored(TransferOutcome.Restored(r.cards, r.decks, r.workspaces, r.reviewRecords, r.books, r.chapters, r.repairedLinks, r.workspaceSelected)))
        } ?: t.added?.let { TransferText.added(t.operation, it) }
        summary?.let {
            Text(
                it.resolve(context),
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                modifier = Modifier.padding(top = 8.dp).testTag("backup-last-summary")
            )
        }
        Text(
            stringResource(
                when {
                    t.recoveryBackupFile == null -> R.string.backup_last_no_recovery
                    last.undo != null -> R.string.backup_last_undo_available
                    else -> R.string.backup_last_undo_gone
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.yamora.textSecondary,
            modifier = Modifier.padding(top = 8.dp)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (last.undo != null) TextButton(onClick = onUndo, modifier = Modifier.testTag("backup-last-undo")) { Text(stringResource(R.string.action_undo)) }
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("backup-last-dismiss")) { Text(stringResource(R.string.backup_dismiss)) }
        }
    }
}

/** What a migration repaired (roadmap §8.5): counts by reason, the decks now at the top level, and what was kept. */
@Composable
private fun RepairCard(repair: RepairUi, onDismiss: () -> Unit) {
    val r = repair.repair
    YamoraCard(modifier = Modifier.fillMaxWidth().testTag("backup-repair")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Build, contentDescription = null, tint = MaterialTheme.yamora.accent, modifier = Modifier.size(24.dp))
            Text(stringResource(R.string.backup_repair_title), style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(pluralStringResource(R.plurals.backup_repair_intro, r.total, r.total), style = MaterialTheme.typography.bodyMedium)
            r.reasons.entries.sortedBy { it.key }.forEach { (reason, count) ->
                val label = when (reason) {
                    HierarchyRepair.Reason.MISSING_PARENT.name -> R.string.backup_repair_missing
                    HierarchyRepair.Reason.SELF_PARENT.name -> R.string.backup_repair_self
                    HierarchyRepair.Reason.CYCLE.name -> R.string.backup_repair_cycle
                    HierarchyRepair.Reason.CROSS_WORKSPACE_PARENT.name -> R.string.backup_repair_workspace
                    else -> null
                }
                if (label != null) Text(stringResource(R.string.transfer_problem_count, stringResource(label), count), style = MaterialTheme.typography.bodySmall)
            }
            if (repair.movedDeckNames.isNotEmpty()) {
                Text(
                    stringResource(R.string.backup_repair_moved, repair.movedDeckNames.joinToString(stringResource(R.string.transfer_list_separator))),
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                )
            }
            Text(stringResource(R.string.backup_repair_kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.yamora.textSecondary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("backup-repair-dismiss")) { Text(stringResource(R.string.backup_dismiss)) }
        }
    }
}
