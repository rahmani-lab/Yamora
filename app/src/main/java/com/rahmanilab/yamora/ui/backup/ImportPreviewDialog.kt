package com.rahmanilab.yamora.ui.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rahmanilab.yamora.R

/**
 * Import Preview: the books and decks found in the chosen file, with counts and checkboxes, an
 * optional "reset progress" switch, and an Import button. Items go into the active workspace.
 */
@Composable
fun ImportPreviewDialog(viewModel: BundleImportViewModel) {
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val ui = preview ?: return

    AlertDialog(
        onDismissRequest = { if (!ui.busy) viewModel.dismiss() },
        title = { Text(stringResource(R.string.import_preview_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.import_preview_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ui.books.isNotEmpty()) {
                    SelectionRoot(
                        title = stringResource(R.string.import_books_header),
                        key = "import-books",
                        selected = ui.selectedBooks
                    ) {
                        ui.books.forEach { book ->
                            BookSelectionRow(
                                title = book.title,
                                meta = stringResource(R.string.reading_chapters_count, book.chapterCount),
                                checked = book.selected,
                                onCheckedChange = { viewModel.toggleBook(book.id, it) }
                            )
                        }
                    }
                }
                if (ui.decks.isNotEmpty()) {
                    SelectionRoot(
                        title = stringResource(R.string.import_decks_header),
                        key = "import-decks",
                        selected = ui.selectedDecks
                    ) {
                        DeckSelectionRows(ui.decks, viewModel::toggleDecks)
                    }
                }
                if (ui.hasProgress) {
                    SwitchLine(
                        label = stringResource(R.string.import_reset_progress),
                        description = null,
                        checked = ui.resetProgress,
                        onChange = viewModel::setResetProgress
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::confirm, enabled = ui.canImport) {
                Text(stringResource(R.string.transfer_preview_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismiss, enabled = !ui.busy) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
