package com.rahmanilab.yamora.ui.decks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogProperties
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntRect
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.repository.DeckDeletionPreview
import com.rahmanilab.yamora.ui.theme.yamora
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * The Decks screen's management dialogs (B2.5b): the destination picker, the move confirmation and the delete dialog for
 * a deck with sub-decks. Stateless apart from what is typed or scrolled; every action goes to DecksViewModel.
 */

private const val PATH_SEPARATOR = " › "

/** A path, top-level first, as one line ("Languages › Spanish › Verbs"). */
internal fun pathText(path: List<String>): String = path.joinToString(PATH_SEPARATOR)

/**
 * The destination picker (B2.5b, R2/R3): full screen, with a search field and every valid destination in hierarchy
 * order, each with its path. Decks that cannot be chosen (the deck itself, its sub-decks, anything that would make a
 * loop, another workspace's decks) are not listed. "Top level" comes first when it is offered.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckPickerDialog(picker: DeckPickerUi, onPick: (DeckPick) -> Unit, onDismiss: () -> Unit) {
    val c = MaterialTheme.yamora
    var query by rememberSaveable(picker.purpose, picker.deckId) { mutableStateOf("") }
    // Searched off the main thread, after a short pause in typing; the whole list while the query is blank.
    val shown by produceState(initialValue = picker.candidates.asList(), picker, query) {
        if (query.isNotBlank()) delay(120)
        value = withContext(Dispatchers.Default) { picker.shown(query) }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val title = when (picker.purpose) {
        PickerPurpose.MOVE -> stringResource(R.string.deck_move_picker_title, picker.deckName)
        PickerPurpose.CHILDREN -> stringResource(R.string.deck_delete_pick_children_title)
        PickerPurpose.CARDS -> stringResource(R.string.deck_delete_pick_cards_title)
        PickerPurpose.PLACE -> stringResource(R.string.reorganize_place_picker_title)
    }
    // The screen the picker covers: the app window it is opened from, less its system bars (B2.5-UX-01).
    val host = LocalView.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val area = remember(host, LocalConfiguration.current) { areaFreeOfSystemBars(host) }
        KeepWindowIn(area)
        SystemBarIconsFor(MaterialTheme.colorScheme.background)
        Surface(
            modifier = Modifier.atMost(area).fillMaxSize().testTag("deck-picker"),
            color = MaterialTheme.colorScheme.background
        ) {
            // The keyboard (Android 15 and later: the window receives its inset) and any system bar or cutout the
            // window still overlaps: the top bar takes the top (its default insets), this column the rest, so the list
            // always ends above them and its last row can be scrolled fully into view.
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            ) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).testTag("picker-close")) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    },
                    title = {
                        Text(
                            title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() }
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
                if (picker.purpose == PickerPurpose.MOVE) {
                    val now = picker.currentParentId?.let { pathText(picker.index.fullPath(it)) }
                        ?: stringResource(R.string.deck_picker_top_level)
                    Text(
                        stringResource(R.string.deck_picker_current_place, now),
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = c.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp).testTag("picker-current")
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.deck_picker_search)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("picker-search")
                )
                val showTop = picker.allowTopLevel && query.isBlank()
                LazyColumn(
                    modifier = Modifier.weight(1f).testTag("picker-list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showTop) {
                        item(key = "top", contentType = "top") {
                            PickerRow(
                                name = stringResource(R.string.deck_picker_top_level),
                                path = null,
                                ordinal = null,
                                topLevel = true,
                                tag = "picker-top-level",
                                onClick = { onPick(DeckPick.TopLevel) }
                            )
                        }
                    }
                    if (shown.isEmpty() && !showTop) {
                        item(key = "none", contentType = "none") {
                            Text(
                                stringResource(
                                    if (query.isBlank()) R.string.deck_picker_no_destinations else R.string.deck_picker_none
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .testTag("picker-empty")
                            )
                        }
                    }
                    items(shown, key = { it }, contentType = { "deck" }) { id ->
                        val path = picker.index.displayPath(id)
                        val ordinal = picker.index.duplicateOrdinal(id)
                            ?.let { stringResource(R.string.deck_search_ordinal, it.position, it.of) }
                        PickerRow(
                            name = picker.index.name(id),
                            path = when {
                                path.segments.isEmpty() -> null
                                path.elided -> path.segments.first() + PATH_SEPARATOR + "…" + PATH_SEPARATOR +
                                    path.segments.drop(1).joinToString(PATH_SEPARATOR)
                                else -> path.segments.joinToString(PATH_SEPARATOR)
                            },
                            fullPath = { picker.index.fullPath(id).dropLast(1) },
                            ordinal = ordinal,
                            topLevel = false,
                            tag = "picker-deck-$id",
                            onClick = { onPick(DeckPick.Deck(id)) }
                        )
                    }
                }
            }
        }
    }
}

/*
 * B2.5-UX-01: the picker's window, between the system bars.
 *
 * A full-width Compose dialog (`usePlatformDefaultWidth = false`, Compose 1.7) measures its content against the
 * configuration's screen size, `screenWidthDp` × `screenHeightDp`, and then fixes its window to that size. Measured on
 * the CI emulators:
 * * Android 16 (API 36; from Android 15 for an app that targets API 35 or later): the configuration's screen size
 *   **includes** the system bars. The window is as tall as the whole screen but placed below the status bar, so its
 *   end — the last destinations — lies below the screen, behind the navigation bar, out of reach. The window fits the
 *   system bars, so it receives no navigation-bar inset: padding cannot help.
 * * Android 8 (API 26): the window has the right size but is centred on the whole screen, half the difference between
 *   the navigation and status bars too low: its last 12 dp under a three-button bar.
 *
 * So the picker's content is limited to the area the host window's system bars (and a display cutout) leave free, and
 * its window is moved into that area if the platform placed it elsewhere. Where the window already fills exactly that
 * area (expected on Android 11–14, whose screen size excludes the bars), neither changes anything.
 */

/** The host window's screen area, less its system bars and display cutout, in screen pixels; null if not known yet. */
internal fun areaFreeOfSystemBars(host: View): IntRect? {
    val root = host.rootView
    val bars = ViewCompat.getRootWindowInsets(root)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        ?: return null
    val at = IntArray(2).also { root.getLocationOnScreen(it) }
    val area = IntRect(at[0] + bars.left, at[1] + bars.top, at[0] + root.width - bars.right, at[1] + root.height - bars.bottom)
    return area.takeIf { it.width > 0 && it.height > 0 }
}

/** At most [area]'s size, exactly in pixels (the dialog's window then takes this size). */
internal fun Modifier.atMost(area: IntRect?): Modifier =
    if (area == null) this else layout { measurable, constraints ->
        val placeable = measurable.measure(
            constraints.copy(
                maxWidth = minOf(constraints.maxWidth, area.width).coerceAtLeast(constraints.minWidth),
                maxHeight = minOf(constraints.maxHeight, area.height).coerceAtLeast(constraints.minHeight)
            )
        )
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/**
 * Moves the dialog's window to [area]'s top-left corner when the platform placed it elsewhere. Measured after layout,
 * so it does not depend on how a platform version positions dialogs. At most three moves for one area, and none while
 * the window is resized (e.g. for the keyboard), so it never contends with the platform.
 */
@Composable
internal fun KeepWindowIn(area: IntRect?) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window, area) {
        if (window == null || area == null) return@DisposableEffect onDispose {}
        val decor = window.decorView
        var moves = 0
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            val attrs = window.attributes
            if (moves >= 3 || decor.width != attrs.width || decor.height != attrs.height) return@OnGlobalLayoutListener
            val at = IntArray(2).also { decor.getLocationOnScreen(it) }
            val dx = area.left - at[0]
            val dy = area.top - at[1]
            if (dx != 0 || dy != 0) {
                moves++
                attrs.x += dx
                attrs.y += dy
                window.attributes = attrs
            }
        }
        decor.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose { decor.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
}

/**
 * The picker's bar icons follow its own background (the app's Light or Dark theme), as the app's main window does
 * (B2.5-UX-01), so they stay legible with gesture and three-button navigation alike.
 */
@Composable
internal fun SystemBarIconsFor(background: Color) {
    val view = LocalView.current
    val light = background.luminance() > 0.5f
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

/** One destination: its name (and "· 1 of 2" for identically named siblings) and the path to it. ≥ 56 dp, one target. */
@Composable
private fun PickerRow(
    name: String,
    path: String?,
    ordinal: String?,
    topLevel: Boolean,
    tag: String,
    onClick: () -> Unit,
    fullPath: () -> List<String> = { emptyList() }
) {
    val c = MaterialTheme.yamora
    val pathLabel = if (topLevel) null
    else stringResource(R.string.deck_search_path, pathText(fullPath()).ifEmpty { stringResource(R.string.deck_picker_top_level) })
    val a11y = listOfNotNull(name, ordinal, pathLabel).joinToString("; ")
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = c.surfaceSoft,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) { contentDescription = a11y }
            .testTag(tag)
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (topLevel) Icons.Outlined.Home else Icons.Outlined.Folder,
                contentDescription = null,
                tint = c.textSecondary
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (ordinal != null) {
                        Text(
                            stringResource(R.string.deck_meta_separator) + ordinal,
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary
                        )
                    }
                }
                if (path != null) {
                    Text(
                        path,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = c.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Confirms a move (B2.5b, R2): where the deck goes, and that everything inside goes with it, keeping its learning
 * progress. A same-named deck already there is mentioned, never merged or renamed (decision 1.7).
 */
@Composable
fun DeckMoveDialog(move: DeckMoveUi, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val p = move.preview
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("move-dialog"),
        title = { Text(stringResource(R.string.deck_move_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (move.destination == null) stringResource(R.string.deck_move_to_top_level_message, move.name)
                    else stringResource(R.string.deck_move_to_deck_message, move.name, pathText(move.destination)),
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.testTag("move-destination")
                )
                Text(
                    stringResource(
                        R.string.deck_move_keeps,
                        pluralStringResource(R.plurals.deck_a11y_sub_decks, p.subDeckCount, p.subDeckCount),
                        pluralStringResource(R.plurals.deck_cards_count, p.cardCount, p.cardCount)
                    ),
                    modifier = Modifier.testTag("move-contents")
                )
                if (move.nameTaken) {
                    Text(
                        stringResource(R.string.deck_name_taken_there, move.name),
                        color = MaterialTheme.yamora.textSecondary,
                        modifier = Modifier.testTag("move-name-taken")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("move-confirm")) {
                Text(stringResource(R.string.deck_move_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/**
 * The delete dialog for a deck with sub-decks (B2.5b, R3). It says what the deck contains, then asks — with nothing
 * chosen in advance — what happens to its sub-decks (each kept with everything inside it, or all deleted) and, when they
 * are kept and the deck has cards of its own, to those cards. "Delete" is available only once every required choice is
 * made and its precise preview is shown; it carries out exactly that preview.
 */
@Composable
fun DeckDeletionChoicesDialog(
    choices: DeletionChoices,
    onChildren: (ChildChoice) -> Unit,
    onPickChildDeck: () -> Unit,
    onCards: (CardChoice) -> Unit,
    onPickCardDeck: () -> Unit,
    onConfirm: (DeckDeletionPreview) -> Unit,
    onDismiss: () -> Unit
) {
    val c = MaterialTheme.yamora
    val ch = choices
    val subDecks = pluralStringResource(R.plurals.deck_a11y_sub_decks, ch.subDeckCount, ch.subDeckCount)
    val subDeckCards = pluralStringResource(R.plurals.deck_cards_count, ch.subDeckCardCount, ch.subDeckCardCount)
    val ownCards = pluralStringResource(R.plurals.deck_cards_count, ch.ownCardCount, ch.ownCardCount)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("delete-choices-dialog"),
        title = { Text(stringResource(R.string.deck_delete_choose_title, ch.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.deck_delete_contains, ch.name, subDecks, subDeckCards) +
                        if (ch.ownCardCount > 0) " " + stringResource(R.string.deck_delete_contains_own, ownCards) else "",
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.testTag("delete-contents")
                )
                SectionHeading(stringResource(R.string.deck_delete_children_heading))
                Column(Modifier.selectableGroup()) {
                    if (ch.keepAvailable && ch.parentName != null) {
                        ChoiceRow(
                            text = stringResource(R.string.deck_delete_children_to_parent, ch.parentName),
                            selected = ch.children == ChildChoice.ToParent,
                            tag = "delete-choice-parent",
                            onClick = { onChildren(ChildChoice.ToParent) }
                        )
                    }
                    if (ch.keepAvailable) {
                        ChoiceRow(
                            text = stringResource(R.string.deck_delete_children_to_top_level),
                            selected = ch.children == ChildChoice.ToTopLevel,
                            tag = "delete-choice-top",
                            onClick = { onChildren(ChildChoice.ToTopLevel) }
                        )
                        val toDeck = ch.children as? ChildChoice.ToDeck
                        ChoiceRow(
                            text = if (toDeck == null) stringResource(R.string.deck_delete_children_to_deck)
                            else stringResource(R.string.deck_delete_children_to_deck_chosen, pathText(toDeck.path)),
                            selected = toDeck != null,
                            tag = "delete-choice-deck",
                            onClick = onPickChildDeck
                        )
                    }
                    if (ch.deleteAllAvailable) {
                        ChoiceRow(
                            text = stringResource(R.string.deck_delete_children_delete, subDeckCards),
                            selected = ch.children == ChildChoice.DeleteAll,
                            tag = "delete-choice-all",
                            onClick = { onChildren(ChildChoice.DeleteAll) }
                        )
                    }
                }
                if (!ch.keepAvailable || !ch.deleteAllAvailable) {
                    Text(stringResource(R.string.deck_delete_blocked_links, ch.name), color = c.textSecondary)
                }
                val keeping = ch.children != null && ch.children != ChildChoice.DeleteAll
                if (keeping) {
                    Text(
                        stringResource(R.string.deck_delete_children_keep_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary
                    )
                }
                if (ch.asksForCards) {
                    SectionHeading(stringResource(R.string.deck_delete_cards_heading, ch.name, ownCards))
                    Column(Modifier.selectableGroup()) {
                        val moveTo = ch.cards as? CardChoice.MoveTo
                        ChoiceRow(
                            text = if (moveTo == null) stringResource(R.string.deck_delete_cards_to_deck)
                            else stringResource(R.string.deck_delete_cards_to_deck_chosen, pathText(moveTo.path)),
                            selected = moveTo != null,
                            tag = "delete-cards-move",
                            onClick = onPickCardDeck
                        )
                        ChoiceRow(
                            text = stringResource(R.string.deck_delete_cards_delete, ownCards),
                            selected = ch.cards == CardChoice.Delete,
                            tag = "delete-cards-delete",
                            onClick = { onCards(CardChoice.Delete) }
                        )
                    }
                }
                ch.problem?.let { problem ->
                    Text(
                        stringResource(
                            when (problem) {
                                ChoiceProblem.CHILD_DESTINATION -> R.string.deck_delete_children_destination_invalid
                                ChoiceProblem.CARD_DESTINATION -> R.string.deck_delete_cards_destination_invalid
                                ChoiceProblem.CHANGED -> R.string.deck_operation_changed
                            }
                        ),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("delete-problem")
                    )
                }
                ch.preview?.let { p ->
                    HorizontalDivider(color = c.border)
                    Text(
                        deletionSummary(ch, p),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("delete-summary")
                    )
                    if (ch.nameConflicts.isNotEmpty()) {
                        Text(
                            stringResource(R.string.deck_delete_name_conflicts, ch.nameConflicts.joinToString(stringResource(R.string.deck_list_separator))),
                            color = c.textSecondary,
                            modifier = Modifier.testTag("delete-name-conflicts")
                        )
                    }
                }
            }
        },
        confirmButton = {
            val preview = ch.preview?.takeIf { ch.problem == null }
            TextButton(
                onClick = { preview?.let(onConfirm) },
                enabled = preview != null,
                modifier = Modifier.testTag("delete-confirm")
            ) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** What the confirmed deletion will do, from its precise preview. */
@Composable
private fun deletionSummary(ch: DeletionChoices, p: DeckDeletionPreview): String {
    val deletedDecks = p.deletedDecks.size
    val deletedCards = pluralStringResource(R.plurals.deck_cards_count, p.deletedCardIds.size, p.deletedCardIds.size)
    return if (ch.children == ChildChoice.DeleteAll) {
        stringResource(
            R.string.deck_delete_summary_all,
            pluralStringResource(R.plurals.deck_summary_decks, deletedDecks, deletedDecks),
            deletedCards
        )
    } else {
        val kept = pluralStringResource(R.plurals.deck_a11y_sub_decks, p.descendantDeckCount, p.descendantDeckCount)
        val moved = p.movedCardIds.size
        buildString {
            append(stringResource(R.string.deck_delete_summary_keep, ch.name, kept))
            if (moved > 0) append(" ").append(
                stringResource(R.string.deck_delete_summary_cards_moved, pluralStringResource(R.plurals.deck_cards_count, moved, moved))
            )
            if (p.deletedCardIds.isNotEmpty()) append(" ").append(stringResource(R.string.deck_delete_summary_cards_deleted, deletedCards))
        }
    }
}

@Composable
internal fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.yamora.textPrimary,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() }
    )
}

/** One radio choice: the whole row (≥ 48 dp) is the target, announced as a radio button with its state. */
@Composable
internal fun ChoiceRow(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
    }
}
