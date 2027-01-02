package com.rahmanilab.yamora.ui.backup

import android.content.Context
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.TransferOperation
import com.rahmanilab.yamora.data.backup.TransferQuestion
import com.rahmanilab.yamora.data.backup.WorkspaceLabel
import com.rahmanilab.yamora.domain.hierarchy.DepthAdvisory
import com.rahmanilab.yamora.domain.model.Language
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.domain.transfer.DeckChoice
import com.rahmanilab.yamora.domain.transfer.WorkspaceReason
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.ui.components.YamoraFeedbackBanner
import com.rahmanilab.yamora.ui.components.YamoraProgressIndicator
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.yamora
import java.util.Date

/** Date and time of a recovery backup in the user's locale and 12/24-hour setting. */
fun formatBackupTime(context: Context, millis: Long): String =
    DateFormat.getMediumDateFormat(context).format(Date(millis)) + ", " + DateFormat.getTimeFormat(context).format(Date(millis))

fun formatSize(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

@Composable
fun operationLabel(operation: RecoveryOperation): String = stringResource(
    when (operation) {
        RecoveryOperation.RESTORE -> R.string.recovery_op_before_restore
        RecoveryOperation.MERGE -> R.string.recovery_op_before_merge
        RecoveryOperation.IMPORT -> R.string.recovery_op_before_import
        RecoveryOperation.RECOVERY -> R.string.recovery_op_before_recovery
        RecoveryOperation.REORGANIZE -> R.string.recovery_op_before_reorganize
    }
)

@Composable
fun contentsLabel(summary: RecoveryBackupSummary?): String =
    if (summary == null) stringResource(R.string.recovery_contents_unknown)
    else stringResource(R.string.recovery_contents, summary.cards, summary.decks, summary.reviewLogs)

/** The "back up current data first" option, with an explicit warning when it is switched off. */
@Composable
private fun SafetyBackupOption(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        if (!checked) {
            YamoraFeedbackBanner(message = stringResource(R.string.safety_off_warning), status = YamoraStatus.WARNING)
        }
    }
}

/** Shows whatever [state] asks for; the screen wires the actions. */
@Composable
fun DataOperationDialogs(
    state: DataOperationUi,
    onSafetyChange: (Boolean) -> Unit,
    onMerge: () -> Unit,
    onReplace: () -> Unit,
    onConfirmRecovery: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelRunning: () -> Unit,
    onDismiss: () -> Unit,
    onAnswerWorkspace: (Long, WorkspaceTarget) -> Unit = { _, _ -> },
    onAnswerDeck: (Long, DeckChoice) -> Unit = { _, _ -> },
    onNewWorkspacesForAll: () -> Unit = {},
    onApplyAnswers: () -> Unit = {},
    onCommitPreview: () -> Unit = {}
) {
    val context = LocalContext.current
    when (state) {
        DataOperationUi.None -> Unit

        is DataOperationUi.Preview -> TransferPreviewDialog(
            state, onSafetyChange, onAnswerWorkspace, onAnswerDeck, onNewWorkspacesForAll, onApplyAnswers, onCommitPreview, onDismiss
        )

        is DataOperationUi.ConfirmFile -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(if (state.isEmpty) R.string.settings_restore_empty_title else R.string.settings_restore_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (state.isEmpty) stringResource(R.string.settings_restore_empty_message)
                        else stringResource(R.string.restore_contains, state.summary.cards, state.summary.decks, state.summary.reviewLogs)
                    )
                    if (!state.isEmpty) Text(stringResource(R.string.settings_restore_choice_message), style = MaterialTheme.typography.bodySmall)
                    SafetyBackupOption(state.safetyBackup, stringResource(R.string.safety_option), onSafetyChange)
                }
            },
            // Merge is the safe, non-destructive default; replacing is the deliberate second option.
            confirmButton = {
                if (state.isEmpty) TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                else TextButton(onClick = onMerge) { Text(stringResource(R.string.settings_restore_merge)) }
            },
            dismissButton = {
                TextButton(onClick = onReplace) {
                    Text(stringResource(if (state.isEmpty) R.string.settings_restore_empty_confirm else R.string.settings_restore_replace))
                }
            }
        )

        is DataOperationUi.ConfirmRecovery -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(if (state.undo) R.string.recovery_undo_title else R.string.recovery_restore_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val time = formatBackupTime(context, state.backup.createdAt)
                    Text(stringResource(if (state.undo) R.string.recovery_undo_message else R.string.recovery_restore_message, time))
                    Text(contentsLabel(state.backup.summary), style = MaterialTheme.typography.bodySmall)
                    // Everything changed since then is replaced, not only reviews; the review count is extra information.
                    YamoraFeedbackBanner(message = stringResource(R.string.recovery_replaces_all), status = YamoraStatus.WARNING)
                    if (state.reviewsSince > 0) {
                        Text(
                            stringResource(R.string.recovery_reviews_since, state.reviewsSince),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.yamora.textSecondary
                        )
                    }
                    SafetyBackupOption(state.safetyBackup, stringResource(R.string.safety_option), onSafetyChange)
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
            dismissButton = {
                TextButton(onClick = onConfirmRecovery) {
                    Text(stringResource(if (state.undo) R.string.action_undo else R.string.recovery_action_restore))
                }
            }
        )

        is DataOperationUi.ConfirmDelete -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.recovery_delete_title)) },
            text = {
                Text(
                    stringResource(R.string.recovery_delete_message, formatBackupTime(context, state.backup.createdAt), formatSize(context, state.backup.sizeBytes))
                )
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
            dismissButton = { TextButton(onClick = onConfirmDelete) { Text(stringResource(R.string.recovery_action_delete)) } }
        )

        is DataOperationUi.Running -> AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = null,
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    YamoraProgressIndicator(progress = null)
                    Text(phaseText(state.phase), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    if (!state.cancellable) {
                        Text(stringResource(R.string.progress_no_cancel), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            },
            confirmButton = {
                if (state.cancellable) TextButton(onClick = onCancelRunning) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun phaseText(phase: Phase): String = stringResource(
    when (phase) {
        Phase.CHECKING -> R.string.progress_checking
        Phase.SAVING_RECOVERY_BACKUP -> R.string.progress_saving
        Phase.REPLACING -> R.string.progress_replacing
        Phase.MERGING -> R.string.progress_merging
        Phase.IMPORTING -> R.string.progress_importing
        Phase.FINISHING -> R.string.progress_finishing
    }
)

// ------------------------------------------------------------------------------------------------ B2.6: the preview

/** A workspace as the user knows it: its languages (and name), or a General Learning workspace's name. */
@Composable
fun workspaceLabel(w: WorkspaceLabel): String {
    if (w.mode == WorkspaceMode.GENERAL.name) return w.name.ifBlank { stringResource(R.string.transfer_workspace_untitled) }
    val languages = stringResource(
        R.string.transfer_workspace_languages,
        Language.fromCode(w.sourceCode).displayName,
        Language.fromCode(w.targetCode).displayName
    )
    return if (w.name.isBlank()) languages else stringResource(R.string.transfer_workspace_named, languages, w.name)
}

private fun List<String>.asPath(): String = joinToString(" › ")

/**
 * What a merge or an import will write — before anything is written (B2.6, OD-9): where it goes, what it adds, and the
 * choices to make when a workspace or a deck has no single match. Nothing is preselected for a choice. Continue previews
 * again with the answers (more choices may follow below an answered deck); the last step writes exactly what is shown.
 */
@Composable
private fun TransferPreviewDialog(
    state: DataOperationUi.Preview,
    onSafetyChange: (Boolean) -> Unit,
    onAnswerWorkspace: (Long, WorkspaceTarget) -> Unit,
    onAnswerDeck: (Long, DeckChoice) -> Unit,
    onNewWorkspacesForAll: () -> Unit,
    onApplyAnswers: () -> Unit,
    onCommit: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val preview = state.preview
    val questions = preview.overview.questions
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    when (preview.operation) {
                        TransferOperation.MERGE -> R.string.transfer_preview_merge_title
                        TransferOperation.IMPORT_SELECTION -> R.string.transfer_preview_selection_title
                        else -> R.string.transfer_preview_import_title
                    }
                )
            )
        },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).testTag("transfer-preview"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(R.string.transfer_preview_nothing_changes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.yamora.textSecondary
                )
                preview.overview.usedWorkspaces.forEach { Text(stringResource(R.string.transfer_preview_into, workspaceLabel(it)), style = MaterialTheme.typography.bodyMedium) }
                preview.overview.newWorkspaces.forEach { Text(stringResource(R.string.transfer_preview_new_workspace, workspaceLabel(it)), style = MaterialTheme.typography.bodyMedium) }
                val counts = preview.counts
                if (counts != null) {
                    val items = TransferText.countItems(counts)
                    if (items.isEmpty()) {
                        Text(stringResource(R.string.transfer_nothing_added), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(stringResource(R.string.transfer_preview_adds), style = MaterialTheme.typography.titleSmall)
                        Column(Modifier.testTag("transfer-counts"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items.forEach { Text("• " + it.resolve(context), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
                if (preview.computation.plan.beyondSoftLevelLimit) {
                    YamoraFeedbackBanner(
                        message = stringResource(R.string.transfer_preview_depth, DepthAdvisory.SOFT_LEVEL_LIMIT),
                        status = YamoraStatus.WARNING
                    )
                }
                if (questions.isNotEmpty()) {
                    Text(stringResource(R.string.transfer_preview_choices), style = MaterialTheme.typography.titleSmall)
                    val unmatched = questions.count { it is TransferQuestion.Workspace && it.source != null }
                    if (unmatched > 1) {
                        TextButton(onClick = onNewWorkspacesForAll, modifier = Modifier.testTag("transfer-new-for-all")) {
                            Text(stringResource(R.string.transfer_preview_new_for_all))
                        }
                    }
                    questions.forEach { q ->
                        when (q) {
                            is TransferQuestion.Workspace -> WorkspaceQuestion(q, state.answers.workspaces[q.sourceWorkspaceId], onAnswerWorkspace)
                            is TransferQuestion.Deck -> DeckQuestion(q, state.answers.decks[q.sourceDeckId], onAnswerDeck)
                        }
                    }
                }
                // A merge or an import: the recovery backup is offered for both (B2.6; Undo then restores it).
                SafetyBackupOption(state.safetyBackup, stringResource(R.string.safety_option), onSafetyChange)
            }
        },
        confirmButton = {
            if (preview.isResolved) {
                TextButton(onClick = onCommit, modifier = Modifier.testTag("transfer-commit")) {
                    Text(stringResource(if (preview.operation == TransferOperation.MERGE) R.string.settings_restore_merge else R.string.transfer_preview_import))
                }
            } else {
                TextButton(onClick = onApplyAnswers, enabled = state.allAnswered, modifier = Modifier.testTag("transfer-continue")) {
                    Text(stringResource(R.string.transfer_preview_continue))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun WorkspaceQuestion(q: TransferQuestion.Workspace, answer: WorkspaceTarget?, onAnswer: (Long, WorkspaceTarget) -> Unit) {
    Column(Modifier.selectableGroup().testTag("q-ws-${q.sourceWorkspaceId}"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        q.source?.let { Text(stringResource(R.string.transfer_q_workspace, workspaceLabel(it)), style = MaterialTheme.typography.bodyLarge) }
        Text(
            stringResource(if (q.reason == WorkspaceReason.NO_MATCH) R.string.transfer_q_workspace_none else R.string.transfer_q_workspace_several),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.yamora.textSecondary
        )
        if (q.source != null) {
            PreviewChoiceRow(stringResource(R.string.transfer_q_workspace_new), answer == WorkspaceTarget.New, "q-ws-${q.sourceWorkspaceId}-new") {
                onAnswer(q.sourceWorkspaceId, WorkspaceTarget.New)
            }
        }
        q.candidates.forEach { c ->
            PreviewChoiceRow(workspaceLabel(c), answer == WorkspaceTarget.Existing(c.id), "q-ws-${q.sourceWorkspaceId}-${c.id}") {
                onAnswer(q.sourceWorkspaceId, WorkspaceTarget.Existing(c.id))
            }
        }
    }
}

@Composable
private fun DeckQuestion(q: TransferQuestion.Deck, answer: DeckChoice?, onAnswer: (Long, DeckChoice) -> Unit) {
    Column(Modifier.selectableGroup().testTag("q-deck-${q.sourceDeckId}"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.transfer_q_deck, q.sourcePath.asPath(), q.workspace?.let { workspaceLabel(it) }.orEmpty()),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
        )
        q.candidates.forEach { c ->
            val detail = pluralStringResource(R.plurals.deck_a11y_cards_in_this_deck, c.cards, c.cards) + " · " +
                pluralStringResource(R.plurals.deck_a11y_sub_decks, c.subDecks, c.subDecks)
            PreviewChoiceRow(stringResource(R.string.transfer_q_deck_into, c.path.asPath()), answer == DeckChoice.Into(c.deckId), "q-deck-${q.sourceDeckId}-${c.deckId}", detail) {
                onAnswer(q.sourceDeckId, DeckChoice.Into(c.deckId))
            }
        }
        PreviewChoiceRow(stringResource(R.string.transfer_q_deck_separate), answer == DeckChoice.Separate, "q-deck-${q.sourceDeckId}-separate") {
            onAnswer(q.sourceDeckId, DeckChoice.Separate)
        }
    }
}

@Composable
private fun PreviewChoiceRow(text: String, selected: Boolean, tag: String, detail: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.yamora.textSecondary) }
        }
    }
}
