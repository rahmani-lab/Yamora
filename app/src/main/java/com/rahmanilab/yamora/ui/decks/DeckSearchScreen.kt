package com.rahmanilab.yamora.ui.decks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.rahmanilab.yamora.ui.components.YamoraProgressIndicator
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import com.rahmanilab.yamora.ui.theme.yamora

/*
 * Deck search on the Decks list (B2.4d, `docs/engineering/B2.4D_PLAN.md`): the search mode's top bar and its results.
 * Stateless; the query, pages and results live in DecksViewModel (decisions S-1, S-4, S-6).
 */

/** What the search mode can do. */
class DeckSearchActions(
    val onOpenSearch: () -> Unit,
    val onQueryChange: (String) -> Unit,
    val onClose: () -> Unit,
    val onShowMore: () -> Unit,
    /** Opens a result by the B2.4c rule: a deck with sub-decks in its focused view, a deck without them its card list. */
    val onOpenResult: (DeckRowUi) -> Unit,
    /** A result's whole path, top-level first, the deck itself last (built on request, for one row). */
    val fullPath: (Long) -> List<String>,
    /** M2 (row 11): a result's More menu, with the list's actions (each guarded like a tap on the result); null hides it. */
    val rowActions: DeckRowActions? = null
)

/** The list's top-bar search action: 48 dp, "Search decks". */
@Composable
internal fun DeckSearchAction(onOpen: () -> Unit) {
    IconButton(onClick = onOpen, modifier = Modifier.size(48.dp).testTag("decks-search")) {
        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.decks_search))
    }
}

/** Search mode's top bar: ← closes search, the field, × clears it. The keyboard opens for a new, empty search. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeckSearchTopBar(text: String, actions: DeckSearchActions) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = actions.onClose, modifier = Modifier.size(48.dp).testTag("search-close")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.decks_search_close))
            }
        },
        title = {
            TextField(
                value = text,
                onValueChange = actions.onQueryChange,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.decks_search)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("search-field")
            )
        },
        actions = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { actions.onQueryChange("") }, modifier = Modifier.size(48.dp).testTag("search-clear")) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.decks_search_clear))
                }
            }
        },
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
    // Only for a fresh search: coming back to the results (Back from a result) does not pop the keyboard up again.
    LaunchedEffect(Unit) { if (text.isEmpty()) focus.requestFocus() }
}

/**
 * The results: a status line (hint, count or no match; announced politely), the rows, and "Show more" while pages
 * remain. Nothing is shown for a blank query: search lists matches, not the whole workspace.
 */
@Composable
internal fun DeckSearchResults(
    search: DeckSearchUi?,
    text: String,
    actions: DeckSearchActions,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.yamora
    val blank = text.isBlank()
    val shown = search?.takeIf { !blank }
    LazyColumn(
        state = listState,
        modifier = modifier.testTag("search-results"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "status", contentType = "status") {
            val status = when {
                blank -> stringResource(R.string.decks_search_hint)
                shown == null -> ""
                shown.count == 0 && !shown.pending -> stringResource(R.string.decks_search_none, text.trim())
                shown.count == 0 -> ""
                else -> pluralStringResource(R.plurals.decks_search_count, shown.count, shown.count)
            }
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("search-status")
            )
        }
        if (shown == null && !blank) {
            // The index of the current dataset is not ready yet (opening, or right after a restore or Undo): nothing is
            // shown that could open a deck of the replaced data.
            item(key = "loading", contentType = "loading") {
                YamoraProgressIndicator(progress = null, modifier = Modifier.testTag("search-loading"))
            }
        }
        if (shown != null) {
            items(shown.rows, key = { it.deckId }, contentType = { "result" }) { r ->
                DeckSearchResultRow(r, onOpen = { actions.onOpenResult(r.row) }, fullPath = { actions.fullPath(r.deckId) }, more = actions.rowActions)
            }
            if (shown.hasMore) {
                item(key = "more", contentType = "more") {
                    TextButton(
                        onClick = actions.onShowMore,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("search-show-more")
                    ) {
                        Text(stringResource(R.string.decks_search_show_more), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

/**
 * One result: the name with the matched parts emphasised on the original text and, for identically named siblings,
 * "· 1 of 2"; the path to it ("first › … › grandparent › parent"); the subtree figures and indicator, as on the list.
 * Tap opens it; a long press shows the whole path. TalkBack reads the name, the ordinal, the whole path and the figures.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeckSearchResultRow(r: DeckSearchRowUi, onOpen: () -> Unit, fullPath: () -> List<String>, more: DeckRowActions? = null) {
    val c = MaterialTheme.yamora
    var showPath by rememberSaveable(r.deckId) { mutableStateOf(false) }
    val row = r.row
    val ordinal = r.ordinal?.let { stringResource(R.string.deck_search_ordinal, it.position, it.of) }
    val name = buildAnnotatedString {
        append(row.name)
        for (h in r.highlights) {
            val end = minOf(h.last + 1, row.name.length)
            if (h.first in 0 until end) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.accentText), h.first, end)
        }
    }
    val sep = " › "
    val pathText = when {
        r.path.isEmpty() -> null
        r.pathElided -> r.path.first() + sep + "…" + sep + r.path.drop(1).joinToString(sep)
        else -> r.path.joinToString(sep)
    }
    val openLabel = stringResource(if (row.hasChildren) R.string.deck_action_open_deck else R.string.deck_action_open_cards)
    val pathLabel = stringResource(R.string.deck_search_path, fullPath().dropLast(1).joinToString(sep).ifEmpty { "—" })
    val a11y = listOfNotNull(deckRowDescription(row), ordinal, pathLabel).joinToString("; ")
    val fullPathLabel = stringResource(R.string.deck_search_full_path)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceSoft,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        // The whole card is one target (≥ 56 dp): click, long press, label and tag on the same node.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("search-result-${row.deckId}")
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = openLabel,
                    onLongClickLabel = fullPathLabel,
                    onLongClick = { showPath = true },
                    onClick = onOpen
                )
                .semantics(mergeDescendants = true) { contentDescription = a11y }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                if (pathText != null) {
                    Text(
                        pathText,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = c.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("search-path-${row.deckId}")
                    )
                }
                Text(deckMeta(row), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                when (row.mark) {
                    EligibilityMark.NOT_IN_DAILY_REVIEW -> IndicatorChip(stringResource(R.string.deck_not_in_daily_review))
                    EligibilityMark.PARTLY_IN_DAILY_REVIEW -> IndicatorChip(stringResource(R.string.deck_partly_in_daily_review))
                    EligibilityMark.NONE -> Unit
                }
            }
            if (row.hasChildren) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = c.textSecondary)
            }
            // M2: the result's own actions, a 48 dp target of its own ("More options for Vocabulary").
            if (more != null) DeckMoreMenu(row, more)
        }
    }
    if (showPath) {
        AlertDialog(
            onDismissRequest = { showPath = false },
            title = { Text(fullPathLabel) },
            text = {
                Text(
                    fullPath().joinToString(sep),
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.testTag("search-full-path")
                )
            },
            confirmButton = { TextButton(onClick = { showPath = false }) { Text(stringResource(R.string.action_close)) } }
        )
    }
}
