package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeActions
import com.rahmanilab.yamora.ui.decks.reorganize.DeckReorganizeDialog
import com.rahmanilab.yamora.ui.backup.DataOperationDialogs
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material.icons.filled.AccountTree
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.rememberUpdatedState
import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.ui.backup.ExportOptionsDialog
import com.rahmanilab.yamora.ui.backup.exportFileName
import com.rahmanilab.yamora.ui.components.EmptyState
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import com.rahmanilab.yamora.ui.theme.yamora

/** What a row's actions do; one instance for the whole list. */
class DeckRowActions(
    /** Expand or collapse a deck with sub-decks. */
    val onToggle: (Long) -> Unit,
    /** Open a deck's own cards (Browse, filtered to it): how a deck without sub-decks opens (D3). */
    val onOpenCards: (Long) -> Unit,
    /** Open a deck with sub-decks in its focused view (B2.4c, P-1). */
    val onOpenFocus: (Long) -> Unit,
    /** Study a deck and everything below it. */
    val onStudy: (Long) -> Unit,
    val onEdit: (Long) -> Unit,
    /** Add a sub-deck: offered on every deck, at any depth (B2.5a, R1). */
    val onAddSubDeck: (Long) -> Unit,
    val onExport: (Long) -> Unit,
    val onDelete: (Long) -> Unit,
    /** Move a deck, with its whole subtree, under another deck or to the top level (B2.5b, R2). */
    val onMove: (Long) -> Unit = {},
    /** Study a mixed deck's own cards only, without its sub-decks (M2, row 10). */
    val onStudyOnly: (Long) -> Unit = {},
    /** Whether a mixed deck's own cards can be studied now (its due cards, or new ones within today's limit). */
    val studyOnlyEnabled: (DeckRowUi) -> Boolean = { true },
    /** Merge or group, starting from this deck (M2, row 13); null hides the entry. */
    val onReorganize: ((Long) -> Unit)? = null
)

/**
 * The Decks list, or (with [focused]) a deck's focused view (B2.4c): the same ViewModel logic, dialogs and safeguards.
 *
 * Navigation (`ui/navigation/DeckNavigation.kt`): [onOpenFocus] opens a deck with sub-decks in its focused view;
 * [onOpenDeck] opens a deck's own cards; in a focused view, [onFocusUp] goes one level up (Back, the top bar's arrow) and
 * [onBackToList] returns to the list (the breadcrumb's first item, or a rejected route).
 */
@Composable
fun DecksScreen(
    onStudyDeck: (Long) -> Unit,
    onOpenDeck: (Long) -> Unit,
    onOpenFocus: (deckId: Long, workspaceId: Long, epoch: Long) -> Unit = { _, _, _ -> },
    focused: Boolean = false,
    onFocusUp: (parentId: Long?, workspaceId: Long, epoch: Long) -> Unit = { _, _, _ -> },
    onBackToList: () -> Unit = {},
    /** Opens a search result's focused view, marked as opened from search (B2.4d, S-2). */
    onOpenFocusFromSearch: (deckId: Long, workspaceId: Long, epoch: Long) -> Unit = onOpenFocus,
    /** This focused view was opened from a search result: Back returns to the results (S-2); Up keeps the hierarchy. */
    backToResults: Boolean = false,
    /** Studies a deck's own cards only (M2, "Study this deck only"). */
    onStudyDeckOnly: (Long) -> Unit = {},
    viewModel: DecksViewModel = viewModel(factory = if (focused) DecksViewModel.FocusFactory else DecksViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val searchText by viewModel.searchText.collectAsStateWithLifecycle()
    val latest by rememberUpdatedState(state)
    val deletion by viewModel.deletion.collectAsStateWithLifecycle()
    val picker by viewModel.picker.collectAsStateWithLifecycle()
    val move by viewModel.move.collectAsStateWithLifecycle()
    val reorganize by viewModel.reorganizeView.collectAsStateWithLifecycle()
    val dataOperation by viewModel.dataOperations.ui.collectAsStateWithLifecycle()

    // Inline indentation follows the font size: three levels, one at ≥ 130 % (§3.3).
    val fontScale = LocalDensity.current.fontScale
    LaunchedEffect(fontScale) { viewModel.setFontClass(FontClass.of(fontScale)) }
    // A pending expansion change is written when the screen stops (before a possible process death).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flushExpansion() }

    var editing by remember { mutableStateOf<DeckStats?>(null) }
    var creating by remember { mutableStateOf(false) }
    var addingSubDeckTo by remember { mutableStateOf<DeckStats?>(null) }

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
    LaunchedEffect(viewModel) {
        viewModel.dataOperations.messages.collect { snackbarHostState.showSnackbar(it.resolve(context)) }
    }
    // M2: the result of a merge or group that made a recovery backup, with Undo (restoring it, after a confirmation).
    LaunchedEffect(viewModel) {
        viewModel.undoOffers.collect { offer ->
            val answer = snackbarHostState.showSnackbar(
                message = offer.message.resolve(context),
                actionLabel = context.getString(R.string.action_undo),
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (answer == SnackbarResult.ActionPerformed) viewModel.requestUndo(offer)
        }
    }

    // A rejected route (§6.3): a short notice, then back to the list. Nothing of the stale deck is shown or acted on.
    // When the user deleted this very deck here (B2.5b), the view goes up to where the deck was instead, without the notice.
    if (focused && state is DecksUiState.Rejected) {
        LaunchedEffect(Unit) {
            val exit = viewModel.exitAfterOwnDeletion
            if (exit != null) onFocusUp(exit.parentId, exit.workspaceId, exit.epoch)
            else {
                Toast.makeText(context, context.getString(R.string.deck_route_rejected), Toast.LENGTH_SHORT).show()
                onBackToList()
            }
        }
    }
    // Back in a focused view goes one level up (§5.2).
    val focusState = (state as? DecksUiState.Ready)?.takeIf { focused }
    // One level up, only from a state of the current dataset; otherwise (a restore or its Undo has just replaced the
    // data, so the parent's id may name another deck now) back to the list.
    val goUp = { s: DecksUiState.Ready ->
        if (s.focus?.parentId == null || viewModel.canOpenDeck(s)) onFocusUp(s.focus?.parentId, s.workspaceId, s.epoch)
        else onBackToList()
    }
    BackHandler(enabled = focusState?.focus != null) {
        // Opened from a search result (S-2): back to the results, in one step; otherwise one level up.
        if (backToResults) onBackToList() else focusState?.let(goUp)
    }
    // On the list, Back first leaves search mode (B2.4d).
    BackHandler(enabled = !focused && searchText != null) { viewModel.closeSearch() }
    val searchActions = remember(viewModel, onOpenDeck, onOpenFocusFromSearch, onStudyDeck, onStudyDeckOnly) {
        DeckSearchActions(
            onOpenSearch = viewModel::openSearch,
            onQueryChange = viewModel::setSearchQuery,
            onClose = viewModel::closeSearch,
            onShowMore = viewModel::showMoreResults,
            onOpenResult = { row ->
                // Only a result of the current dataset opens (never one shown just before a restore or its Undo).
                if (viewModel.canOpenSearchResult(latest, row.deckId)) {
                    if (row.hasChildren) (latest as? DecksUiState.Ready)?.let { onOpenFocusFromSearch(row.deckId, it.workspaceId, it.epoch) }
                    else onOpenDeck(row.deckId)
                }
            },
            fullPath = viewModel::searchFullPath,
            // M2 (row 11): a result's More offers the list's actions, each guarded like a tap on the result, so a result
            // kept from before a restore or its Undo never acts on the deck that reuses its id.
            rowActions = DeckRowActions(
                onToggle = {},
                onOpenCards = { id -> if (viewModel.canOpenSearchResult(latest, id)) onOpenDeck(id) },
                onOpenFocus = {},
                onStudy = { id -> if (viewModel.canOpenSearchResult(latest, id)) onStudyDeck(id) },
                onEdit = { id -> if (viewModel.canOpenSearchResult(latest, id)) editing = viewModel.deck(id) },
                onAddSubDeck = { id -> if (viewModel.canOpenSearchResult(latest, id)) addingSubDeckTo = viewModel.deck(id) },
                onExport = { id -> if (viewModel.canOpenSearchResult(latest, id)) exportOptionsFor = viewModel.deck(id) },
                onDelete = { id -> if (viewModel.canOpenSearchResult(latest, id)) viewModel.requestDelete(id) },
                onMove = { id -> if (viewModel.canOpenSearchResult(latest, id)) viewModel.requestMove(id) },
                onStudyOnly = { id -> if (viewModel.canOpenSearchResult(latest, id)) onStudyDeckOnly(id) },
                studyOnlyEnabled = { row -> studyOnlyAvailable(row, (latest as? DecksUiState.Ready)?.remainingNewToday) },
                onReorganize = { id -> if (viewModel.canOpenSearchResult(latest, id)) viewModel.openReorganize(id) }
            )
        )
    }

    val actions = remember(viewModel, onStudyDeck, onOpenDeck, onOpenFocus, onStudyDeckOnly) {
        // A deck opens (its cards, its focused view, a breadcrumb, Study) only from a state of the current dataset: a
        // tap on rows kept from before a restore or its Undo is ignored, since their ids may name other decks now.
        DeckRowActions(
            onToggle = viewModel::toggleExpanded,
            onOpenCards = { id -> if (viewModel.canOpenDeck(latest)) onOpenDeck(id) },
            onOpenFocus = { id ->
                (latest as? DecksUiState.Ready)?.takeIf { viewModel.canOpenDeck(it) }?.let { onOpenFocus(id, it.workspaceId, it.epoch) }
            },
            onStudy = { id -> if (viewModel.canOpenDeck(latest)) onStudyDeck(id) },
            // Managing a deck (B2.5) likewise starts only from a state of the current dataset.
            onEdit = { id -> if (viewModel.canOpenDeck(latest)) editing = viewModel.deck(id) },
            onAddSubDeck = { id -> if (viewModel.canOpenDeck(latest)) addingSubDeckTo = viewModel.deck(id) },
            onMove = { id -> if (viewModel.canOpenDeck(latest)) viewModel.requestMove(id) },
            onExport = { id -> exportOptionsFor = viewModel.deck(id) },
            onDelete = { id -> if (viewModel.canOpenDeck(latest)) viewModel.requestDelete(id) },
            // M2: Study this deck only (a mixed deck), and Merge or group starting from this deck.
            onStudyOnly = { id -> if (viewModel.canOpenDeck(latest)) onStudyDeckOnly(id) },
            studyOnlyEnabled = { row -> studyOnlyAvailable(row, (latest as? DecksUiState.Ready)?.remainingNewToday) },
            onReorganize = { id -> if (viewModel.canOpenDeck(latest)) viewModel.openReorganize(id) }
        )
    }

    if (focused) {
        DeckFocusContent(
            state = state,
            actions = actions,
            onUp = { focusState?.let(goUp) },
            onBackToList = onBackToList,
            onExpandAll = viewModel::expandAll,
            onCollapseAll = viewModel::collapseAll,
            snackbarHostState = snackbarHostState
        )
    } else {
        DecksContent(
            state = state,
            actions = actions,
            onNewDeck = { creating = true },
            onExpandAll = viewModel::expandAll,
            onCollapseAll = viewModel::collapseAll,
            snackbarHostState = snackbarHostState,
            searchText = searchText,
            search = searchActions,
            onReorganize = { if (viewModel.canOpenDeck(latest)) viewModel.openReorganize() }
        )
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
            nameTaken = { viewModel.siblingNameTaken(null, it) },
            onConfirm = { name, description ->
                viewModel.createDeck(name, description)
                creating = false
            },
            onDismiss = { creating = false }
        )
    }

    addingSubDeckTo?.let { parent ->
        DeckDialog(
            title = stringResource(R.string.deck_new_sub_deck),
            initialName = "",
            initialDescription = "",
            nameTaken = { viewModel.siblingNameTaken(parent.id, it) },
            onConfirm = { name, description ->
                viewModel.createDeck(name, description, parentId = parent.id)
                addingSubDeckTo = null
            },
            onDismiss = { addingSubDeckTo = null }
        )
    }

    editing?.let { deck ->
        DeckDialog(
            title = stringResource(R.string.deck_edit),
            initialName = deck.name,
            initialDescription = deck.description,
            nameTaken = { viewModel.siblingNameTaken(deck.parentId, it, ignoreDeckId = deck.id) },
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
        is DeckDeletionUi.Choose -> DeckDeletionChoicesDialog(
            choices = d.choices,
            onChildren = viewModel::chooseChildren,
            onPickChildDeck = viewModel::pickChildDestination,
            onCards = viewModel::chooseCards,
            onPickCardDeck = viewModel::pickCardDestination,
            onConfirm = viewModel::confirmDeletion,
            onDismiss = viewModel::dismissDeletion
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
    // B2.5b: the destination picker (Move to…, and the delete dialog's "another deck…"), then the move's confirmation.
    picker?.takeIf { it.purpose != PickerPurpose.PLACE }?.let { p -> DeckPickerDialog(p, onPick = viewModel::pick, onDismiss = viewModel::dismissPicker) }
    move?.let { m -> DeckMoveDialog(m, onConfirm = { viewModel.confirmMove(m) }, onDismiss = viewModel::dismissMove) }
    // M2: Merge or group decks, full screen; then Undo's confirmation and progress (the recovery-restore path).
    reorganize?.let { view ->
        val reorganizeActions = remember(viewModel) {
            ReorganizeActions(
                onClose = viewModel::closeReorganize,
                onBack = viewModel::reorganizeBack,
                onNext = viewModel::reorganizeNext,
                onKind = viewModel::chooseReorganizeKind,
                onToggle = viewModel::toggleReorganizeSelection,
                onScope = viewModel::setReorganizeScope,
                onExpand = viewModel::toggleReorganizeExpanded,
                onQuery = viewModel::setReorganizeQuery,
                onName = viewModel::setReorganizeName,
                onTopLevel = viewModel::reorganizeAtTopLevel,
                onPickPlace = viewModel::pickReorganizePlace,
                onDeleteEmptied = viewModel::setReorganizeDeleteEmptied,
                onDailyReview = viewModel::setReorganizeDailyReview,
                onRecoveryBackup = viewModel::setReorganizeRecoveryBackup,
                onConfirm = viewModel::confirmReorganize
            )
        }
        DeckReorganizeDialog(view, reorganizeActions)
        // The place picker opens over the flow.
        picker?.takeIf { it.purpose == PickerPurpose.PLACE }?.let { p -> DeckPickerDialog(p, onPick = viewModel::pick, onDismiss = viewModel::dismissPicker) }
    }
    DataOperationDialogs(
        state = dataOperation,
        onSafetyChange = viewModel::setUndoSafetyBackup,
        onMerge = {},
        onReplace = {},
        onConfirmRecovery = viewModel::confirmUndo,
        onConfirmDelete = {},
        onCancelRunning = viewModel::cancelDataOperation,
        onDismiss = viewModel::dismissDataOperation
    )
}

/** "Study this deck only" is offered on a mixed deck, and enabled when its own cards have something to study now. */
internal fun studyOnlyAvailable(row: DeckRowUi, remainingNewToday: Int?): Boolean =
    row.direct.dueCount > 0 || (row.direct.newCount > 0 && (remainingNewToday == null || remainingNewToday > 0))


/**
 * The recursive Decks list (B2.4b), stateless: the top bar (New deck, More: Expand all / Collapse all; **no floating
 * action button**), the workspace overview as the list's first item, then one tonal group per top-level deck with its
 * visible descendants as light rows (`B2.4_RECURSIVE_DECKS_PROPOSAL.md` §3). Every level is shown inline up to the
 * indentation limit; deeper decks carry a drill-in mark, which (like their name) opens their focused view (B2.4c, §5.3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecksContent(
    state: DecksUiState,
    actions: DeckRowActions,
    onNewDeck: () -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    listState: LazyListState = rememberLazyListState(),
    /** The search field's text while the list is in search mode (B2.4d), or null. */
    searchText: String? = null,
    /** Search mode's actions; null hides the search action (e.g. in previews). */
    search: DeckSearchActions? = null,
    resultsState: LazyListState = rememberLazyListState(),
    /** More → "Merge or group decks…" (M2); null hides it. */
    onReorganize: (() -> Unit)? = null
) {
    val large = FontClass.of(LocalDensity.current.fontScale) == FontClass.LARGE
    val narrow = LocalConfiguration.current.screenWidthDp < 400
    val ready = state as? DecksUiState.Ready
    if (searchText != null && search != null) {
        Scaffold(
            contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            topBar = { DeckSearchTopBar(searchText, search) },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            DeckSearchResults(
                search = ready?.search,
                text = searchText,
                actions = search,
                listState = resultsState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            )
        }
        return
    }
    Scaffold(
        // The app shell already applies the system bars (KNOWN_ISSUE_SYSTEM_INSETS.md): not a second time here.
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = {
            DecksTopBar(
                large = large,
                // An empty workspace has one primary action, the empty state's (mockup G).
                showNewDeck = ready?.isEmpty == false,
                hasParents = ready?.hasParents == true,
                onNewDeck = onNewDeck,
                onExpandAll = onExpandAll,
                onCollapseAll = onCollapseAll,
                onSearch = search?.takeIf { ready?.isEmpty == false }?.onOpenSearch,
                onReorganize = onReorganize?.takeIf { ready?.isEmpty == false }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val content = Modifier
            .fillMaxSize()
            .padding(padding)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        when {
            ready == null -> Box(content) // loading: nothing rather than another workspace's numbers
            ready.isEmpty -> EmptyState(
                icon = Icons.Filled.Style,
                title = stringResource(R.string.decks_empty_title),
                message = stringResource(
                    if (LocalWorkspaceMode.current == WorkspaceMode.GENERAL) R.string.decks_empty_message_general
                    else R.string.decks_empty_message
                ),
                actionLabel = stringResource(R.string.decks_new),
                onAction = onNewDeck,
                modifier = content
            )
            else -> LazyColumn(
                state = listState,
                modifier = content.testTag("decks-list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)
            ) {
                item(key = "overview", contentType = "overview") {
                    DecksOverview(ready.overview, Modifier.padding(bottom = 12.dp))
                }
                items(ready.rows, key = { it.deckId }, contentType = { if (it.level == 0) "top" else "sub" }) { row ->
                    DeckRow(
                        row = row,
                        topLevelDeck = row.level == 0,
                        compactStudy = large || narrow,
                        large = large,
                        studyEnabled = studyAvailable(row, ready.remainingNewToday),
                        actions = actions,
                        modifier = if (row.firstInGroup && row !== ready.rows.first()) Modifier.padding(top = 12.dp) else Modifier
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DecksTopBar(
    large: Boolean,
    showNewDeck: Boolean,
    hasParents: Boolean,
    onNewDeck: () -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    /** Opens search mode (B2.4d); null when there is nothing to search. */
    onSearch: (() -> Unit)? = null,
    /** Merge or group decks (M2); null when there are no decks. */
    onReorganize: (() -> Unit)? = null
) {
    val newDeck: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedButton(
            onClick = onNewDeck,
            modifier = modifier.heightIn(min = 40.dp).testTag("decks-new"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.yamora.border),
            contentPadding = PaddingValues(horizontal = 14.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.yamora.accentText, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.decks_new),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.yamora.accentText,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
    Column {
        TopAppBar(
            title = {
                Text(
                    stringResource(R.string.nav_decks),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
            },
            actions = {
                if (onSearch != null) DeckSearchAction(onSearch)
                if (showNewDeck && !large) newDeck(Modifier)
                if (hasParents || onReorganize != null) DecksMoreMenu(onExpandAll, onCollapseAll, hasParents, onReorganize)
            },
            // Insets: see DecksContent.
            windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )
        // At ≥ 130 % the button goes below the title, at full width (§3.1).
        if (showNewDeck && large) newDeck(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
    }
}

@Composable
internal fun DecksMoreMenu(
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    hasParents: Boolean = true,
    /** "Merge or group decks…" (M2); null hides it. */
    onReorganize: (() -> Unit)? = null
) {
    var open by remember { mutableStateOf(false) }
    // Composed from its first opening on (then kept, so its open and close animations are unchanged): B2.4e.
    var used by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { used = true; open = true }, modifier = Modifier.testTag("decks-more")) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        if (used) DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (hasParents) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.decks_expand_all)) },
                    leadingIcon = { Icon(Icons.Filled.ExpandMore, contentDescription = null) },
                    onClick = { open = false; onExpandAll() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.decks_collapse_all)) },
                    leadingIcon = { Icon(Icons.Filled.ExpandLess, contentDescription = null) },
                    onClick = { open = false; onCollapseAll() }
                )
            }
            if (onReorganize != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reorganize_menu_list)) },
                    leadingIcon = { Icon(Icons.Filled.AccountTree, contentDescription = null) },
                    onClick = { open = false; onReorganize() },
                    modifier = Modifier.testTag("decks-reorganize")
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------------- overview

/**
 * The workspace overview (§3.2): identity, learning progress (raw counts), today's review (the global session's
 * figures, the same as Home's). It scrolls with the list; at large font sizes its lines wrap, nothing is hidden.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DecksOverview(o: DecksOverviewUi, modifier: Modifier = Modifier) {
    val c = MaterialTheme.yamora
    Surface(
        modifier = modifier.fillMaxWidth().testTag("decks-overview"),
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceSoft,
        border = BorderStroke(1.dp, c.border)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // 1. identity
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.CenterVertically)) {
                    Icon(Icons.Outlined.Language, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
                    Text(
                        o.workspaceName,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        color = c.textPrimary,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
                Surface(shape = RoundedCornerShape(8.dp), color = c.accentContainer, modifier = Modifier.align(Alignment.CenterVertically)) {
                    Text(
                        stringResource(if (o.mode == WorkspaceMode.GENERAL) R.string.workspace_mode_general else R.string.workspace_mode_language),
                        style = MaterialTheme.typography.labelMedium,
                        color = c.onAccentContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                stringResource(
                    R.string.decks_overview_totals,
                    pluralStringResource(R.plurals.decks_count, o.deckCount, o.deckCount),
                    pluralStringResource(R.plurals.decks_top_level_count, o.topLevelCount, o.topLevelCount),
                    pluralStringResource(R.plurals.deck_cards_count, o.cards, o.cards)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
            // 2. learning progress (raw: independent of exclusions and the daily limit)
            ProgressBar(fraction = if (o.cards > 0) o.learned.toFloat() / o.cards else 0f, height = 6.dp, modifier = Modifier.padding(top = 8.dp))
            Text(
                stringResource(R.string.deck_learned_progress, o.learned, o.cards),
                style = MaterialTheme.typography.bodyMedium,
                color = c.textPrimary
            )
            // 3. today's review (the global session's selection: exclusions and the remaining daily limit applied)
            Text(
                stringResource(R.string.decks_today_review),
                style = MaterialTheme.typography.labelLarge,
                color = c.textSecondary,
                modifier = Modifier.padding(top = 10.dp)
            )
            val today = o.today
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.testTag("decks-today").semantics(mergeDescendants = true) {}
            ) {
                val figure = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                Text(
                    if (today == null) "…" else stringResource(R.string.deck_count_due, today.due),
                    style = figure,
                    color = c.accentText
                )
                Text(
                    if (today == null) "…" else stringResource(R.string.deck_count_new, today.new),
                    style = figure,
                    color = c.accentText
                )
            }
            val limit = stringResource(R.string.decks_new_card_limit, o.dailyNewLimit)
            Text(
                if (o.decksNotInDailyReview == 0) limit
                else stringResource(
                    R.string.decks_secondary_line,
                    limit,
                    pluralStringResource(R.plurals.decks_not_in_daily_review_count, o.decksNotInDailyReview, o.decksNotInDailyReview)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary
            )
        }
    }
}

// ----------------------------------------------------------------------------------------------------------- rows

private val Indent = 16.dp
private val LeadSlot = 48.dp
private val GroupRadius = 16.dp

/**
 * One deck row (§3.3): lead slot (expand / collapse / drill-in / none), the name with the D2 markers, one meta line of
 * **subtree** counts, the learned bar, the daily-review indicator, then Study and More (48 dp targets).
 *
 * Tapping (B2.4c, decision P-1): the lead slot's chevron (48 dp) expands or collapses a deck's inline sub-decks; the name
 * opens a deck with sub-decks in its focused view — also beyond the inline limit, where the lead is a drill-in mark (48 dp)
 * that opens the focused view too (B2.4c-UX-01) — and a deck without sub-decks its cards (D3). Study never navigates by
 * name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeckRow(
    row: DeckRowUi,
    topLevelDeck: Boolean,
    compactStudy: Boolean,
    large: Boolean,
    studyEnabled: Boolean,
    actions: DeckRowActions,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.yamora
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val start = 4.dp + Indent * row.indent
    val a11y = deckRowDescription(row)
    val toggles = row.lead == RowLead.EXPAND || row.lead == RowLead.COLLAPSE
    // B2.4c (decision P-1): the name opens a deck with sub-decks in its focused view, a deck without them its cards; the
    // chevron, its own 48 dp target, expands or collapses the deck in place.
    val opensFocus = row.hasChildren
    val clickLabel = stringResource(if (opensFocus) R.string.deck_action_open_deck else R.string.deck_action_open_cards)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .groupSurface(
                first = row.firstInGroup,
                last = row.lastInGroup,
                fill = c.surfaceSoft,
                line = c.border,
                separatorStart = start + LeadSlot,
                guides = (1..row.indent).map { k -> 4.dp + Indent * (k - 1) + LeadSlot / 2 },
                rtl = rtl
            )
            .padding(start = start)
            .testTag("deck-row-${row.deckId}"),
        verticalAlignment = Alignment.Top
    ) {
        LeadSlotTarget(row, actions, Modifier.padding(top = 4.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 64.dp)
                .clickable(onClickLabel = clickLabel, role = Role.Button) {
                    if (opensFocus) actions.onOpenFocus(row.deckId) else actions.onOpenCards(row.deckId)
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = a11y
                }
                .padding(top = 12.dp, bottom = 10.dp)
                .testTag("deck-open-${row.deckId}")
        ) {
            // The name keeps priority: the markers wrap after it when space is short and never truncate it.
            NameAndMarkers {
                if (row.showsDepthMarker) DepthMarker(row.absoluteLevel)
                Text(
                    row.name,
                    style = (if (topLevelDeck) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
                        .copy(textDirection = TextDirection.Content),
                    color = c.textPrimary,
                    fontWeight = if (topLevelDeck) FontWeight.SemiBold else FontWeight.Medium
                )
                DeckMarkers(row)
            }
            Text(
                deckMeta(row),
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                modifier = Modifier.padding(top = 2.dp)
            )
            if (!row.isEmpty) {
                ProgressBar(
                    fraction = row.subtree.learnedFraction,
                    height = if (topLevelDeck) 4.dp else 3.dp,
                    alpha = if (topLevelDeck) 1f else 0.7f,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            when (row.mark) {
                EligibilityMark.NOT_IN_DAILY_REVIEW -> IndicatorChip(stringResource(R.string.deck_not_in_daily_review))
                EligibilityMark.PARTLY_IN_DAILY_REVIEW -> IndicatorChip(stringResource(R.string.deck_partly_in_daily_review))
                EligibilityMark.NONE -> Unit
            }
        }
        Row(
            modifier = Modifier.heightIn(min = 64.dp).padding(top = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudyButton(row, labelled = topLevelDeck && !compactStudy, enabled = studyEnabled, onClick = { actions.onStudy(row.deckId) })
            DeckMoreMenu(row, actions)
        }
    }
}

/**
 * A row's name followed by its markers (B2.4b, D2): each item follows the previous one on its line when it fits and
 * starts a new line when it does not, so the markers wrap below the name when space is short and never truncate it; the
 * items of a line are centred vertically; mirrored in RTL. The behaviour of the `FlowRow` it replaces (B2.4e: a general
 * flow layout runs far more code on a screen's first frame than this, once per row).
 */
@Composable
private fun NameAndMarkers(content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val maxWidth = constraints.maxWidth
        // Lines: [start, end) indices into placeables, with each line's width and height.
        val starts = ArrayList<Int>()
        val widths = ArrayList<Int>()
        val heights = ArrayList<Int>()
        var lineWidth = 0
        placeables.forEachIndexed { i, p ->
            if (i == 0 || (lineWidth > 0 && lineWidth + p.width > maxWidth)) {
                starts += i; widths += 0; heights += 0; lineWidth = 0
            }
            lineWidth += p.width
            widths[widths.lastIndex] = lineWidth
            heights[heights.lastIndex] = maxOf(heights.last(), p.height)
        }
        val width = (widths.maxOrNull() ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = heights.sum().coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            var y = 0
            starts.forEachIndexed { line, start ->
                val end = if (line + 1 < starts.size) starts[line + 1] else placeables.size
                var x = 0
                for (i in start until end) {
                    val p = placeables[i]
                    p.placeRelative(x, y + (heights[line] - p.height) / 2)
                    x += p.width
                }
                y += heights[line]
            }
        }
    }
}

/**
 * The row's lead slot, a 48 dp square (§3.3, B2.4c):
 * * a deck with sub-decks shown inline: the expand / collapse chevron, its own target, labelled "Expand Unit 1" /
 *   "Collapse Unit 1", with the state "Collapsed" / "Expanded";
 * * a deck with sub-decks below the inline limit: the drill-in chevron, a 48 dp target opening its focused view (as the name does);
 * * a deck without sub-decks: empty.
 */
@Composable
private fun LeadSlotTarget(row: DeckRowUi, actions: DeckRowActions, modifier: Modifier = Modifier) {
    val c = MaterialTheme.yamora
    when (row.lead) {
        RowLead.EXPAND, RowLead.COLLAPSE -> {
            val expanded = row.lead == RowLead.COLLAPSE
            val label = stringResource(if (expanded) R.string.deck_action_collapse_named else R.string.deck_action_expand_named, row.name)
            val state = stringResource(if (expanded) R.string.deck_state_expanded else R.string.deck_state_collapsed)
            Box(
                modifier = modifier
                    .size(LeadSlot)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { actions.onToggle(row.deckId) }
                    .semantics {
                        contentDescription = label
                        stateDescription = state
                    }
                    .testTag("deck-toggle-${row.deckId}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = c.textSecondary)
            }
        }
        RowLead.NONE -> Spacer(modifier.size(LeadSlot))
    }
}

/**
 * The D2 markers (M1), in words since M2 (FU-4, option A): the deck's own cards ("12 here", mixed decks only) and its
 * sub-decks ("3 sub-decks", any deck with sub-decks), so they read apart from the meta line's total ("170 cards in all").
 */
@Composable
private fun DeckMarkers(row: DeckRowUi, modifier: Modifier = Modifier) {
    if (!row.isMixed && !row.hasChildren) return
    val c = MaterialTheme.yamora
    Row(modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (row.isMixed) Marker(Icons.Outlined.Style, pluralStringResource(R.plurals.deck_marker_here, row.direct.total, row.direct.total), c.textSecondary)
        if (row.hasChildren) Marker(Icons.Outlined.Folder, pluralStringResource(R.plurals.deck_marker_sub_decks, row.childCount, row.childCount), c.textSecondary)
    }
}

/**
 * A row's level, where the indentation no longer shows it (M2, row 16): a small tonal chip with the level number before
 * the name. TalkBack reads the level from the row's description, so the chip itself is not read.
 */
@Composable
internal fun DepthMarker(level: Int, modifier: Modifier = Modifier) {
    val c = MaterialTheme.yamora
    Box(
        modifier
            .padding(end = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(c.accentContainer)
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .testTag("deck-depth-$level")
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Text(stringResource(R.string.deck_number, level), style = MaterialTheme.typography.labelMedium, color = c.onAccentContainer)
    }
}

@Composable
private fun Marker(icon: ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.padding(start = 3.dp))
    }
}

/**
 * "170 cards · **21 due** · 11 new" (subtree, raw): zero due and new are left out; "all learned" when it is. The separator is
 * localized (a comma in Persian and Arabic, where a middle dot beside digits reads as a zero).
 */
@Composable
internal fun deckMeta(row: DeckRowUi) = buildAnnotatedString {
    val s = row.subtree
    val sep = stringResource(R.string.deck_meta_separator)
    if (s.total == 0) {
        append(stringResource(R.string.deck_no_cards_yet))
        return@buildAnnotatedString
    }
    // FU-4 (option A): a deck with sub-decks counts them in ("170 cards in all"); a deck without keeps "48 cards".
    append(
        if (row.hasChildren) pluralStringResource(R.plurals.deck_cards_count_in_all, s.total, s.total)
        else pluralStringResource(R.plurals.deck_cards_count, s.total, s.total)
    )
    if (s.dueCount > 0) {
        append(sep)
        withStyle(SpanStyle(color = MaterialTheme.yamora.accentText, fontWeight = FontWeight.SemiBold)) {
            append(stringResource(R.string.deck_count_due, s.dueCount))
        }
    }
    if (s.newCount > 0) {
        append(sep)
        append(stringResource(R.string.deck_count_new, s.newCount))
    }
    if (s.learnedCount == s.total) {
        append(sep)
        append(stringResource(R.string.deck_all_learned))
    }
}

/**
 * What TalkBack reads for a row: the name, its level, the markers spelled out ("12 cards in this deck, 3 sub-decks;
 * 170 cards in total"), due and new, learned, and the daily-review indicator.
 */
@Composable
internal fun deckRowDescription(row: DeckRowUi): String {
    val parts = ArrayList<String>()
    val s = row.subtree
    val head = buildList {
        if (row.isMixed) add(pluralStringResource(R.plurals.deck_a11y_cards_in_this_deck, row.direct.total, row.direct.total))
        if (row.hasChildren) add(pluralStringResource(R.plurals.deck_a11y_sub_decks, row.childCount, row.childCount))
    }
    parts += row.name
    parts += stringResource(R.string.deck_a11y_level, row.absoluteLevel)
    if (head.isNotEmpty()) parts += head.joinToString(", ")
    parts += if (s.total == 0) stringResource(R.string.deck_no_cards_yet) else pluralStringResource(R.plurals.deck_a11y_cards_in_total, s.total, s.total)
    if (s.total > 0) {
        parts += stringResource(R.string.deck_count_due, s.dueCount)
        parts += stringResource(R.string.deck_count_new, s.newCount)
        parts += stringResource(R.string.deck_learned_progress, s.learnedCount, s.total)
    }
    when (row.mark) {
        EligibilityMark.NOT_IN_DAILY_REVIEW -> parts += stringResource(R.string.deck_not_in_daily_review)
        EligibilityMark.PARTLY_IN_DAILY_REVIEW -> parts += stringResource(R.string.deck_partly_in_daily_review)
        EligibilityMark.NONE -> Unit
    }
    return parts.joinToString("; ")
}

@Composable
internal fun IndicatorChip(text: String) {
    val c = MaterialTheme.yamora
    // Neutral and outlined: not "done" (no check mark, no success colour) and not "disabled" (normal contrast) — D1.
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, c.textSecondary),
        modifier = Modifier.padding(top = 6.dp).heightIn(min = 24.dp)
    ) {
        Box(Modifier.heightIn(min = 24.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        }
    }
}

/** A plain bar: [fraction] of the track filled from the start side (mirrored in RTL). */
@Composable
internal fun ProgressBar(fraction: Float, height: Dp, modifier: Modifier = Modifier, alpha: Float = 1f) {
    val c = MaterialTheme.yamora
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(c.border)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(c.accent.copy(alpha = alpha))
        )
    }
}

/**
 * Study: a tonal "▶ Study" pill on top-level rows; a tonal 40 dp circle in a 48 dp target on sub-deck rows, below
 * 400 dp width and at ≥ 130 %. Always labelled with its scope; disabled only when the deck's queue would be empty.
 */
@Composable
internal fun StudyButton(row: DeckRowUi, labelled: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.yamora
    val scope = if (row.hasChildren) pluralStringResource(R.plurals.deck_study_a11y_subtree, row.childCount, row.name, row.childCount)
    else stringResource(R.string.deck_study_a11y, row.name)
    val description = if (enabled) scope else stringResource(R.string.deck_study_a11y_unavailable, scope)
    val container = if (enabled) c.accentContainer else c.disabledContainer
    val content = if (enabled) c.onAccentContainer else c.disabledContent
    // The 48 dp target is the clickable box; the tonal pill (40 dp high) or circle (40 dp) is drawn inside it.
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag("deck-study-${row.deckId}"),
        contentAlignment = Alignment.Center
    ) {
        // The tonal pill or circle is decoration only (the 48 dp box above is the target), so it is drawn as a clipped
        // background with the content colour provided, as the Material Surface did, without its extra layers (B2.4e).
        CompositionLocalProvider(LocalContentColor provides content) {
            Box(
                Modifier
                    .padding(horizontal = if (labelled) 4.dp else 0.dp)
                    .clip(if (labelled) RoundedCornerShape(20.dp) else CircleShape)
                    .background(container)
            ) {
                if (labelled) {
                    Row(Modifier.height(40.dp).padding(start = 10.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.deck_study), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
                    }
                } else {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeckMoreMenu(row: DeckRowUi, actions: DeckRowActions) {
    var expanded by remember { mutableStateOf(false) }
    // The menu is composed from its first opening on, then kept (its animations unchanged). Until then a row composes
    // no menu at all: one per row on a screen's first frame (B2.4e).
    var used by remember { mutableStateOf(false) }
    val id = row.deckId
    Box {
        val description = stringResource(R.string.deck_more_a11y, row.name)
        // An explicit 48 dp target (the Material icon button lays out at 40 dp).
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { used = true; expanded = true }
                .semantics { contentDescription = description }
                .testTag("deck-more-$id"),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = null, tint = MaterialTheme.yamora.textSecondary)
        }
        if (used) DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (row.hasChildren) {
                // A deck with sub-decks opens its focused view when tapped; its own cards stay reachable here (P-4).
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.deck_open_own_cards)) },
                    leadingIcon = { Icon(Icons.Outlined.Style, contentDescription = null) },
                    onClick = { expanded = false; actions.onOpenCards(id) }
                )
            }
            if (row.isMixed) {
                // M2 (row 10): the deck's own cards, without its sub-decks; disabled, with its reason, when there is
                // nothing to study there now (as Study is).
                val enabled = actions.studyOnlyEnabled(row)
                val only = stringResource(R.string.deck_study_only_a11y, row.name, pluralStringResource(R.plurals.deck_marker_sub_decks, row.childCount, row.childCount))
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(pluralStringResource(R.plurals.deck_study_only, row.direct.total, row.direct.total))
                            if (!enabled) Text(stringResource(R.string.deck_study_only_nothing), style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    enabled = enabled,
                    onClick = { expanded = false; actions.onStudyOnly(id) },
                    modifier = Modifier.semantics { contentDescription = only }.testTag("deck-study-only-$id")
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_edit)) },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = { expanded = false; actions.onEdit(id) }
            )
            // Every deck may have sub-decks, at any depth (B2.5a, R1).
            DropdownMenuItem(
                text = { Text(stringResource(R.string.deck_add_sub_deck)) },
                leadingIcon = { Icon(Icons.Filled.LibraryAdd, contentDescription = null) },
                onClick = { expanded = false; actions.onAddSubDeck(id) },
                modifier = Modifier.testTag("deck-add-sub-deck-$id")
            )
            // With its whole subtree: under another deck, or to the top level (B2.5b, R2).
            DropdownMenuItem(
                text = { Text(stringResource(R.string.deck_move_to)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                onClick = { expanded = false; actions.onMove(id) },
                modifier = Modifier.testTag("deck-move-$id")
            )
            actions.onReorganize?.let { reorganize ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reorganize_menu_deck)) },
                    leadingIcon = { Icon(Icons.Filled.AccountTree, contentDescription = null) },
                    onClick = { expanded = false; reorganize(id) },
                    modifier = Modifier.testTag("deck-reorganize-$id")
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_export)) },
                leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
                onClick = { expanded = false; actions.onExport(id) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = { expanded = false; actions.onDelete(id) },
                modifier = Modifier.testTag("deck-delete-$id")
            )
        }
    }
}

/**
 * The row's part of its group's tonal surface: rounded at the group's first and last rows, side borders throughout,
 * a hairline separator above every row but the first (starting at the row's name), and the indentation guides at the
 * centre of each ancestor's lead slot. Mirrored in RTL. There is never a card inside a card.
 */
private fun Modifier.groupSurface(
    first: Boolean,
    last: Boolean,
    fill: Color,
    line: Color,
    separatorStart: Dp,
    guides: List<Dp>,
    rtl: Boolean
): Modifier = drawBehind {
    val w = size.width
    val h = size.height
    val sw = 1.dp.toPx()
    val r = GroupRadius.toPx()
    val top = CornerRadius(if (first) r else 0f)
    val bottom = CornerRadius(if (last) r else 0f)
    drawPath(Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, top, top, bottom, bottom)) }, fill)
    // The outline: open at the top and bottom where the group continues (the path runs past the clip there).
    val ext = 2 * sw
    val outline = RoundRect(
        sw / 2, if (first) sw / 2 else -ext, w - sw / 2, if (last) h - sw / 2 else h + ext,
        top, top, bottom, bottom
    )
    clipRect(0f, 0f, w, h) { drawPath(Path().apply { addRoundRect(outline) }, line, style = Stroke(sw)) }
    fun x(d: Dp): Float = if (rtl) w - d.toPx() else d.toPx()
    if (!first) drawLine(line, Offset(x(separatorStart), sw / 2), Offset(if (rtl) sw else w - sw, sw / 2), sw)
    for (g in guides) drawLine(line, Offset(x(g), 0f), Offset(x(g), h), sw)
}

@Composable
private fun DeckDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    /** Whether a sibling already has this name (decision 1.7): a warning only, the deck is still saved as typed. */
    nameTaken: suspend (String) -> Boolean = { false },
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    var taken by remember { mutableStateOf(false) }
    LaunchedEffect(name) {
        if (name.isBlank() || name.trim() == initialName.trim()) {
            taken = false
            return@LaunchedEffect
        }
        delay(150)
        taken = nameTaken(name)
    }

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
                    supportingText = if (taken) {
                        { Text(stringResource(R.string.deck_name_taken_warning), modifier = Modifier.testTag("deck-name-taken")) }
                    } else null,
                    modifier = Modifier.fillMaxWidth().testTag("deck-name-field")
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
    DeletionBlock.OldLinks -> stringResource(R.string.deck_delete_blocked_links, name)
}
