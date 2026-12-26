package com.rahmanilab.yamora.ui.decks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.yamora

/**
 * A deck's focused view (B2.4c, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §3.4), stateless:
 * * the top bar: one level up, and the deck's name;
 * * the breadcrumb: Decks › path, middle-collapsed beyond 3 segments, every segment reachable;
 * * the header: subtree and direct counts, learned, the indicator, Study (the whole subtree) and More;
 * * "Cards in this deck" (when it has cards of its own), then its sub-decks as rows (the same rows as the list).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckFocusContent(
    state: DecksUiState,
    actions: DeckRowActions,
    onUp: () -> Unit,
    onBackToList: () -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    listState: LazyListState = rememberLazyListState()
) {
    val large = FontClass.of(LocalDensity.current.fontScale) == FontClass.LARGE
    val narrow = LocalConfiguration.current.screenWidthDp < 400
    val ready = state as? DecksUiState.Ready
    val focus = ready?.focus
    Scaffold(
        // The app shell already applies the system bars (KNOWN_ISSUE_SYSTEM_INSETS.md): not a second time here.
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    // An explicit 48 dp target (the Material icon button lays out at 40 dp).
                    IconButton(onClick = onUp, modifier = Modifier.size(48.dp).testTag("focus-up")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.deck_focus_up))
                    }
                },
                title = {
                    Text(
                        focus?.header?.name.orEmpty(),
                        style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() }
                    )
                },
                actions = { if (ready?.rows?.any { it.hasChildren } == true) DecksMoreMenu(onExpandAll, onCollapseAll) },
                windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val content = Modifier
            .fillMaxSize()
            .padding(padding)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        if (ready == null || focus == null) {
            Box(content) // loading, or rejected (the screen returns to the list)
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            modifier = content.testTag("focus-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp)
        ) {
            item(key = "breadcrumb", contentType = "breadcrumb") {
                Breadcrumb(focus.path, onBackToList, actions.onOpenFocus, Modifier.padding(bottom = 8.dp))
            }
            item(key = "header", contentType = "header") {
                FocusHeader(
                    focus = focus,
                    studyEnabled = studyAvailable(focus.header, ready.remainingNewToday),
                    compactStudy = large || narrow,
                    actions = actions,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
            if (focus.header.direct.total > 0) {
                item(key = "own-cards", contentType = "own-cards") {
                    OwnCardsRow(focus, onOpen = { actions.onOpenCards(focus.header.deckId) }, modifier = Modifier.padding(bottom = 16.dp))
                }
            }
            item(key = "sub-decks", contentType = "section") {
                Text(
                    stringResource(R.string.deck_focus_sub_decks),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.yamora.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp).semantics { heading() }
                )
            }
            if (ready.rows.isEmpty()) {
                item(key = "no-sub-decks") {
                    Text(
                        stringResource(R.string.deck_focus_no_sub_decks),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.yamora.textSecondary
                    )
                }
            }
            items(ready.rows, key = { it.deckId }, contentType = { if (it.level == 0) "top" else "sub" }) { row ->
                DeckRow(
                    row = row,
                    topLevelDeck = row.level == 0,
                    compactStudy = large || narrow,
                    large = large,
                    studyEnabled = studyAvailable(row, ready.remainingNewToday),
                    actions = actions,
                    modifier = if (row.firstInGroup && row !== ready.rows.first()) Modifier.padding(top = 12.dp) else Modifier,
                    canAddSubDeck = false
                )
            }
        }
    }
}

/**
 * Decks › top-level deck › … › parent › deck. The first item returns to the list; each ancestor opens its focused view;
 * "…" lists the hidden ancestors in order. 48 dp targets; scrolls horizontally, opening at its end; mirrored in RTL.
 */
@Composable
private fun Breadcrumb(
    path: List<PathSegment>,
    onList: () -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.yamora
    // Opens scrolled to its end, so the deck itself and its parent are always visible (at 200 % or on a narrow screen
    // the row is wider than the screen); the earlier levels are a scroll away, and all of them are in "…". A reversed
    // scroll starts at the end in its first layout (in either direction), with no effect and no second layout pass
    // after the first frame (B2.4e).
    val scroll = rememberScrollState()
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(scroll, reverseScrolling = true).testTag("focus-breadcrumb"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CrumbTarget(stringResource(R.string.nav_decks), stringResource(R.string.deck_breadcrumb_list), onList, "crumb-list")
        val crumbs = breadcrumb(path)
        crumbs.forEachIndexed { i, crumb ->
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
            when (crumb) {
                is Crumb.Segment -> {
                    val level = path.indexOf(crumb.segment) + 1
                    val last = i == crumbs.lastIndex
                    if (last) {
                        Text(
                            crumb.segment.name,
                            style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                            color = c.textPrimary,
                            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 14.dp)
                                .semantics { contentDescription = "" + crumb.segment.name }
                        )
                    } else {
                        CrumbTarget(
                            crumb.segment.name,
                            stringResource(R.string.deck_breadcrumb_go, crumb.segment.name, level),
                            { onOpen(crumb.segment.deckId) },
                            "crumb-${crumb.segment.deckId}"
                        )
                    }
                }
                is Crumb.Collapsed -> CollapsedCrumb(crumb.hidden, path, onOpen)
            }
        }
    }
}

@Composable
private fun CrumbTarget(text: String, description: String, onClick: () -> Unit, tag: String) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = 8.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.yamora.accentText
        )
    }
}

@Composable
private fun CollapsedCrumb(hidden: List<PathSegment>, path: List<PathSegment>, onOpen: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Composed from its first opening on, then kept (its animations unchanged): B2.4e.
    var used by remember { mutableStateOf(false) }
    Box {
        CrumbTarget("…", pluralStringResource(R.plurals.deck_breadcrumb_hidden, hidden.size, hidden.size), { used = true; open = true }, "crumb-hidden")
        if (used) DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            hidden.forEach { seg ->
                DropdownMenuItem(
                    text = { Text(seg.name, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)) },
                    onClick = { open = false; onOpen(seg.deckId) },
                    modifier = Modifier.semantics {
                        contentDescription = "" + seg.name + " (" + (path.indexOf(seg) + 1) + ")"
                    }.testTag("crumb-${seg.deckId}")
                )
            }
        }
    }
}

/** The focused deck's figures (§3.4), in the overview's style; Study covers its whole subtree. */
@Composable
private fun FocusHeader(
    focus: DeckFocusUi,
    studyEnabled: Boolean,
    compactStudy: Boolean,
    actions: DeckRowActions,
    modifier: Modifier = Modifier
) {
    val c = MaterialTheme.yamora
    val h = focus.header
    Surface(
        modifier = modifier.fillMaxWidth().testTag("focus-header").diagFirstDraw("focus header"),
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceSoft,
        border = BorderStroke(1.dp, c.border)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(deckMeta(h), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            val sep = stringResource(R.string.deck_meta_separator)
            val parts = buildList {
                if (h.direct.total > 0) add(pluralStringResource(R.plurals.deck_a11y_cards_in_this_deck, h.direct.total, h.direct.total))
                add(pluralStringResource(R.plurals.deck_a11y_sub_decks, h.childCount, h.childCount))
                if (h.subtree.total > 0) add(stringResource(R.string.deck_learned_progress, h.subtree.learnedCount, h.subtree.total))
            }
            Text(parts.joinToString(sep), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            if (!h.isEmpty) ProgressBar(fraction = h.subtree.learnedFraction, height = 6.dp, modifier = Modifier.padding(top = 6.dp))
            when (h.mark) {
                EligibilityMark.NOT_IN_DAILY_REVIEW -> IndicatorChip(stringResource(R.string.deck_not_in_daily_review))
                EligibilityMark.PARTLY_IN_DAILY_REVIEW -> IndicatorChip(stringResource(R.string.deck_partly_in_daily_review))
                EligibilityMark.NONE -> Unit
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    StudyButton(h, labelled = !compactStudy, enabled = studyEnabled, onClick = { actions.onStudy(h.deckId) })
                }
                DeckMoreMenu(h, topLevelDeck = focus.parentId == null, actions = actions)
            }
        }
    }
}

/** "Cards in this deck" (its own cards, not its sub-decks'): opens the deck's card list. */
@Composable
private fun OwnCardsRow(focus: DeckFocusUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.yamora
    val n = focus.header.direct.total
    val count = pluralStringResource(R.plurals.deck_cards_count, n, n)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag("focus-own-cards"),
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceSoft,
        border = BorderStroke(1.dp, c.border),
        onClick = onOpen
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Style, null, tint = c.textSecondary)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(stringResource(R.string.deck_open_own_cards), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(count, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.textSecondary)
        }
    }
}
