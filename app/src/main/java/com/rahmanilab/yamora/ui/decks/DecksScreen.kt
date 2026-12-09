package com.rahmanilab.yamora.ui.decks

import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.rahmanilab.yamora.ui.backup.ExportOptionsDialog
import com.rahmanilab.yamora.ui.backup.exportFileName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.ui.components.EmptyState
import com.rahmanilab.yamora.ui.components.Pill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecksScreen(
    onStudyDeck: (Long) -> Unit,
    onOpenDeck: (Long) -> Unit,
    viewModel: DecksViewModel = viewModel(factory = DecksViewModel.Factory)
) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()

    var editing by remember { mutableStateOf<DeckStats?>(null) }
    var creating by remember { mutableStateOf(false) }
    var addingLessonTo by remember { mutableStateOf<DeckStats?>(null) }
    val deletion by viewModel.deletion.collectAsStateWithLifecycle()
    var expandedIds by remember { mutableStateOf(setOf<Long>()) }

    // Quick export: pick options -> pick a file -> write the deck (+ sub-decks) there.
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var exportOptionsFor by remember { mutableStateOf<DeckStats?>(null) }
    var pendingExport by remember { mutableStateOf<Pair<DeckStats, Boolean>?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val request = pendingExport
        pendingExport = null
        if (uri != null && request != null) {
            viewModel.exportDeck(context.contentResolver, uri, request.first.id, request.second)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it.resolve(context)) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_decks)) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.decks_new))
            }
        }
    ) { padding ->
        if (groups.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Style,
                title = stringResource(R.string.decks_empty_title),
                message = stringResource(
                    if (LocalWorkspaceMode.current == WorkspaceMode.GENERAL) R.string.decks_empty_message_general
                    else R.string.decks_empty_message
                ),
                actionLabel = stringResource(R.string.decks_new),
                onAction = { creating = true },
                modifier = Modifier.padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(groups, key = { it.parent.id }) { group ->
                    if (group.hasChildren) {
                        BookCard(
                            group = group,
                            expanded = group.parent.id in expandedIds,
                            onToggleExpand = {
                                expandedIds = if (group.parent.id in expandedIds) {
                                    expandedIds - group.parent.id
                                } else {
                                    expandedIds + group.parent.id
                                }
                            },
                            onOpenBook = { onOpenDeck(group.parent.id) },
                            onStudyAll = { onStudyDeck(group.parent.id) },
                            onEditBook = { editing = group.parent },
                            onDeleteBook = { viewModel.requestDeleteBook(group) },
                            onAddLesson = { addingLessonTo = group.parent },
                            onExportBook = { exportOptionsFor = group.parent },
                            onStudyLesson = onStudyDeck,
                            onOpenLesson = onOpenDeck,
                            onEditLesson = { editing = it },
                            onDeleteLesson = { viewModel.requestDeleteDeck(it) },
                            onExportLesson = { exportOptionsFor = it }
                        )
                    } else {
                        DeckCard(
                            deck = group.parent,
                            counts = group.counts(group.parent),
                            onOpen = { onOpenDeck(group.parent.id) },
                            onStudy = { onStudyDeck(group.parent.id) },
                            onEdit = { editing = group.parent },
                            onDelete = { viewModel.requestDeleteDeck(group.parent) },
                            onAddLesson = { addingLessonTo = group.parent },
                            onExport = { exportOptionsFor = group.parent }
                        )
                    }
                }
            }
        }
    }

    exportOptionsFor?.let { deck ->
        ExportOptionsDialog(
            name = deck.name,
            offerLinkedDeck = false,
            onDismiss = { exportOptionsFor = null },
            onConfirm = { includeProgress, _ ->
                exportOptionsFor = null
                pendingExport = deck to includeProgress
                exportLauncher.launch(exportFileName(deck.name))
            }
        )
    }

    if (creating) {
        DeckDialog(
            title = stringResource(R.string.decks_new),
            initialName = "",
            initialDescription = "",
            onConfirm = { name, description ->
                viewModel.createDeck(name, description)
                creating = false
            },
            onDismiss = { creating = false }
        )
    }

    addingLessonTo?.let { book ->
        DeckDialog(
            title = stringResource(R.string.deck_new_lesson),
            initialName = "",
            initialDescription = "",
            onConfirm = { name, description ->
                viewModel.createDeck(name, description, parentId = book.id)
                addingLessonTo = null
            },
            onDismiss = { addingLessonTo = null }
        )
    }

    editing?.let { deck ->
        DeckDialog(
            title = stringResource(R.string.deck_edit),
            initialName = deck.name,
            initialDescription = deck.description,
            onConfirm = { name, description ->
                viewModel.updateDeck(deck.id, name, description)
                editing = null
            },
            onDismiss = { editing = null }
        )
    }

    // B2.2c: every delete dialog comes from a precise preview, and confirming carries out exactly that preview (or, if
    // the decks changed meanwhile, nothing). An option this screen cannot present truthfully is not offered.
    when (val d = deletion) {
        null -> Unit
        is DeckDeletionUi.ConfirmDeck -> AlertDialog(
            onDismissRequest = viewModel::dismissDeletion,
            title = { Text(stringResource(R.string.deck_delete_title)) },
            text = { Text(stringResource(R.string.deck_delete_message, d.name, d.preview.deletedCardIds.size)) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDeletion(d.preview) }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeletion) { Text(stringResource(R.string.action_cancel)) }
            }
        )
        is DeckDeletionUi.ConfirmBook -> AlertDialog(
            onDismissRequest = viewModel::dismissDeletion,
            title = { Text(stringResource(R.string.deck_delete_book_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.deck_delete_book_message, d.name, d.lessons))
                    listOfNotNull(d.deleteAllBlock, d.keepLessonsBlock).forEach { Text(deletionBlockText(d.name, it)) }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = viewModel::dismissDeletion) { Text(stringResource(R.string.action_cancel)) }
                    d.keepLessons?.let { keep ->
                        TextButton(onClick = { viewModel.confirmDeletion(keep) }) { Text(stringResource(R.string.deck_delete_keep)) }
                    }
                    d.deleteAll?.let { all ->
                        TextButton(onClick = { viewModel.confirmDeletion(all) }) { Text(stringResource(R.string.deck_delete_all)) }
                    }
                }
            }
        )
        is DeckDeletionUi.Blocked -> AlertDialog(
            onDismissRequest = viewModel::dismissDeletion,
            title = { Text(stringResource(R.string.deck_delete_blocked_title)) },
            text = { Text(deletionBlockText(d.name, d.block)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissDeletion) { Text(stringResource(R.string.action_close)) }
            }
        )
    }
}

/** A plain, childless deck (also used for a book's lessons when studied on their own). */
@Composable
private fun DeckCard(
    deck: DeckStats,
    /** The deck's whole subtree (B2.2b): what its Study button covers. */
    counts: DeckCounts,
    onOpen: () -> Unit,
    onStudy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onAddLesson: (() -> Unit)? = null
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = deck.name,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (deck.description.isNotBlank()) {
                        Text(
                            text = deck.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                DeckOverflowMenu(onEdit = onEdit, onDelete = onDelete, onAddLesson = onAddLesson, onExport = onExport)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(stringResource(R.string.deck_count_total, counts.total))
                Pill(stringResource(R.string.deck_count_due, counts.dueCount))
                Pill(stringResource(R.string.deck_count_new, counts.newCount))
            }

            val progress = counts.learnedFraction
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(R.string.deck_learned_progress, counts.learnedCount, counts.total),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(onClick = onStudy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(stringResource(R.string.deck_study), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** A "book": a top-level deck with lessons, collapsible, with combined counts and a Study all CTA. */
@Composable
private fun BookCard(
    group: DeckGroup,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenBook: () -> Unit,
    onStudyAll: () -> Unit,
    onEditBook: () -> Unit,
    onDeleteBook: () -> Unit,
    onAddLesson: () -> Unit,
    onStudyLesson: (Long) -> Unit,
    onOpenLesson: (Long) -> Unit,
    onEditLesson: (DeckStats) -> Unit,
    onDeleteLesson: (DeckStats) -> Unit,
    onExportBook: () -> Unit,
    onExportLesson: (DeckStats) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null
                    )
                }
                Column(modifier = Modifier.weight(1f).clickable(onClick = onOpenBook)) {
                    Text(
                        text = group.parent.name,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.deck_lessons_count, group.children.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DeckOverflowMenu(onEdit = onEditBook, onDelete = onDeleteBook, onAddLesson = onAddLesson, onExport = onExportBook)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(stringResource(R.string.deck_count_total, group.totalCards))
                Pill(stringResource(R.string.deck_count_due, group.dueCount))
                Pill(stringResource(R.string.deck_count_new, group.newCount))
            }

            val progress = group.counts(group.parent).learnedFraction
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())

            Button(onClick = onStudyAll, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(stringResource(R.string.deck_study_all), modifier = Modifier.padding(start = 8.dp))
            }

            if (expanded) {
                // Sub-decks are indented under the book with a subtle connector on the start side.
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                val connector = MaterialTheme.colorScheme.outlineVariant
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val x = if (rtl) size.width - 6.dp.toPx() else 6.dp.toPx()
                            drawLine(connector, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                        }
                        .padding(start = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    group.children.forEach { lesson ->
                        LessonRow(
                            lesson = lesson,
                            counts = group.counts(lesson),
                            onStudy = { onStudyLesson(lesson.id) },
                            onOpen = { onOpenLesson(lesson.id) },
                            onEdit = { onEditLesson(lesson) },
                            onDelete = { onDeleteLesson(lesson) },
                            onExport = { onExportLesson(lesson) }
                        )
                    }
                }
            }
        }
    }
}

/** A single lesson under a book, shown when the book is expanded. */
@Composable
private fun LessonRow(
    lesson: DeckStats,
    /** The lesson's whole subtree (B2.2b): what its Study button covers. */
    counts: DeckCounts,
    onStudy: () -> Unit,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = lesson.name,
                    style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                DeckOverflowMenu(onEdit = onEdit, onDelete = onDelete, onExport = onExport)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(stringResource(R.string.deck_count_due, counts.dueCount))
                Pill(stringResource(R.string.deck_count_new, counts.newCount))
            }
            LinearProgressIndicator(
                progress = { counts.learnedFraction },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            OutlinedButton(onClick = onStudy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(stringResource(R.string.deck_study), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun DeckOverflowMenu(
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onAddLesson: (() -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_edit)) },
            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
            onClick = { expanded = false; onEdit() }
        )
        if (onAddLesson != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.deck_add_lesson)) },
                leadingIcon = { Icon(Icons.Filled.LibraryAdd, contentDescription = null) },
                onClick = { expanded = false; onAddLesson() }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_export)) },
            leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
            onClick = { expanded = false; onExport() }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_delete)) },
            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            onClick = { expanded = false; onDelete() }
        )
    }
}

@Composable
private fun DeckDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.deck_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.deck_description)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, description) },
                enabled = name.isNotBlank()
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** Why a delete is not offered here, in the user's words (B2.2c). */
@Composable
private fun deletionBlockText(name: String, block: DeletionBlock): String = when (block) {
    DeletionBlock.HiddenSubDecks -> stringResource(R.string.deck_delete_blocked_hidden, name)
    DeletionBlock.OldLinks -> stringResource(R.string.deck_delete_blocked_links, name)
    is DeletionBlock.OwnCards -> stringResource(R.string.deck_delete_keep_unavailable_cards, name, block.count)
}
