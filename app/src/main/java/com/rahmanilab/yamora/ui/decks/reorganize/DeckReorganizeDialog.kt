package com.rahmanilab.yamora.ui.decks.reorganize

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.text.BidiFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.data.repository.ReorganizationPreview
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.ui.components.YamoraFeedbackBanner
import com.rahmanilab.yamora.ui.components.YamoraPrimaryButton
import com.rahmanilab.yamora.ui.components.YamoraProgressIndicator
import com.rahmanilab.yamora.ui.decks.ChoiceRow
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.decks.DepthMarker
import com.rahmanilab.yamora.ui.decks.KeepWindowIn
import com.rahmanilab.yamora.ui.decks.SectionHeading
import com.rahmanilab.yamora.ui.decks.SystemBarIconsFor
import com.rahmanilab.yamora.ui.decks.areaFreeOfSystemBars
import com.rahmanilab.yamora.ui.decks.atMost
import com.rahmanilab.yamora.ui.decks.deckRowDescription
import com.rahmanilab.yamora.ui.decks.pathText
import com.rahmanilab.yamora.ui.theme.tokens.YamoraStatus
import com.rahmanilab.yamora.ui.theme.yamora

/** What the flow's controls do; every one goes to the Decks screen's ViewModel. */
class ReorganizeActions(
    val onClose: () -> Unit,
    val onBack: () -> Unit,
    val onNext: () -> Unit,
    val onKind: (ReorganizationKind) -> Unit,
    val onToggle: (Long) -> Unit,
    val onScope: (Long, DeckScope) -> Unit,
    val onExpand: (Long) -> Unit,
    val onQuery: (String) -> Unit,
    val onName: (String) -> Unit,
    val onTopLevel: () -> Unit,
    val onPickPlace: () -> Unit,
    val onDeleteEmptied: (Boolean) -> Unit,
    val onDailyReview: (Boolean) -> Unit,
    val onRecoveryBackup: (Boolean) -> Unit,
    val onConfirm: () -> Unit
)

private val Indent = 16.dp
private val Slot = 48.dp

/**
 * A deck name or path inside a sentence, isolated for the paragraph's direction: a Latin name in a Persian sentence
 * (and the reverse) keeps its punctuation in place ("«Go for it! B1»", "«Vocabulary (all)»").
 */
@Composable
internal fun isolated(text: String): String =
    BidiFormatter.getInstance(LocalLayoutDirection.current == LayoutDirection.Rtl).unicodeWrap(text)

/**
 * **Merge or group decks (M2, row 13)**: full screen over the Decks screen, in four steps (R-1): the operation, the
 * decks, the form, the preview. Back goes one step back; Close leaves. Nothing changes before the preview is confirmed,
 * and then exactly the preview is carried out, or nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckReorganizeDialog(view: DecksViewModel.ReorganizeView, actions: ReorganizeActions) {
    val ui = view.ui
    val running = ui.step == ReorganizeStep.RUNNING
    val host = LocalView.current
    Dialog(
        onDismissRequest = { if (!running) actions.onBack() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        val area = remember(host, LocalConfiguration.current) { areaFreeOfSystemBars(host) }
        KeepWindowIn(area)
        SystemBarIconsFor(MaterialTheme.colorScheme.background)
        Surface(Modifier.atMost(area).fillMaxSize().testTag("reorganize"), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            ) {
                // The title wraps at large font sizes, so the step stays visible (a Material top bar has one line's height).
                Row(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!running) {
                        val first = ui.step == ReorganizeStep.OPERATION
                        IconButton(onClick = actions.onBack, modifier = Modifier.size(48.dp).testTag("reorganize-back")) {
                            Icon(
                                if (first) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(if (first) R.string.action_close else R.string.action_back)
                            )
                        }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(
                            stringResource(R.string.reorganize_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.yamora.textPrimary,
                            modifier = Modifier.semantics { heading() }
                        )
                        stepNumber(ui.step)?.let { n ->
                            Text(
                                stringResource(R.string.reorganize_step, n, 4),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.yamora.textSecondary,
                                modifier = Modifier.testTag("reorganize-step")
                            )
                        }
                    }
                    if (!running && ui.step != ReorganizeStep.OPERATION) {
                        IconButton(onClick = actions.onClose, modifier = Modifier.size(48.dp).testTag("reorganize-close")) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    }
                }
                when (ui.step) {
                    ReorganizeStep.OPERATION -> OperationStep(ui, actions)
                    ReorganizeStep.SELECT -> SelectStep(view, actions)
                    ReorganizeStep.FORM -> FormStep(ui, actions)
                    ReorganizeStep.PREVIEW -> PreviewStep(ui, actions)
                    ReorganizeStep.RUNNING -> RunningStep(ui)
                }
            }
        }
    }
}

private fun stepNumber(step: ReorganizeStep): Int? = when (step) {
    ReorganizeStep.OPERATION -> 1
    ReorganizeStep.SELECT -> 2
    ReorganizeStep.FORM -> 3
    ReorganizeStep.PREVIEW -> 4
    ReorganizeStep.RUNNING -> null
}

/** A step's scrolling content with its bottom bar (the step's main button). */
@Composable
private fun ColumnScope.Step(bottom: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
    HorizontalDivider(color = MaterialTheme.yamora.divider)
    Box(Modifier.fillMaxWidth().padding(16.dp)) { bottom() }
}

// ----------------------------------------------------------------------------------------------- 1. the operation

@Composable
private fun ColumnScope.OperationStep(ui: ReorganizeUi, actions: ReorganizeActions) = Step(
    bottom = {
        YamoraPrimaryButton(
            onClick = actions.onNext, text = stringResource(R.string.reorganize_next), enabled = ui.kind != null,
            modifier = Modifier.fillMaxWidth().testTag("reorganize-next")
        )
    }
) {
    Text(stringResource(R.string.reorganize_choose_operation), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KindCard(
            title = stringResource(R.string.reorganize_kind_merge),
            body = stringResource(R.string.reorganize_kind_merge_body),
            selected = ui.kind == ReorganizationKind.MERGE,
            tag = "reorganize-kind-merge",
            onClick = { actions.onKind(ReorganizationKind.MERGE) }
        )
        KindCard(
            title = stringResource(R.string.reorganize_kind_group),
            body = stringResource(R.string.reorganize_kind_group_body),
            selected = ui.kind == ReorganizationKind.GROUP,
            tag = "reorganize-kind-group",
            onClick = { actions.onKind(ReorganizationKind.GROUP) }
        )
    }
    if (ui.kind != null && ui.selections.isNotEmpty()) {
        Text(stringResource(R.string.reorganize_change_clears), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.yamora.textSecondary)
    }
}

@Composable
private fun KindCard(title: String, body: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val c = MaterialTheme.yamora
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.selectedContainer else c.surfaceSoft)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.Top
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (selected) c.onSelectedContainer else c.textPrimary)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = if (selected) c.onSelectedContainer else c.textSecondary)
        }
    }
}

// --------------------------------------------------------------------------------------------------- 2. the decks

@Composable
private fun ColumnScope.SelectStep(view: DecksViewModel.ReorganizeView, actions: ReorganizeActions) {
    val ui = view.ui
    val keyboard = LocalSoftwareKeyboardController.current
    Text(
        stringResource(if (ui.isMerge) R.string.reorganize_select_hint_merge else R.string.reorganize_select_hint_group),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.yamora.textSecondary,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
    OutlinedTextField(
        value = ui.query,
        onValueChange = actions.onQuery,
        singleLine = true,
        label = { Text(stringResource(R.string.decks_search)) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("reorganize-search")
    )
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth().testTag("reorganize-list"),
        contentPadding = PaddingValues(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
    ) {
        if (view.rows.isEmpty()) {
            item(key = "none", contentType = "none") {
                Text(
                    if (ui.query.isBlank()) stringResource(R.string.reorganize_no_decks) else stringResource(R.string.decks_search_none, ui.query),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        items(view.rows, key = { it.row.deckId }, contentType = { "deck" }) { r ->
            SelectRow(r, ui.kind, tree = ui.query.isBlank(), expanded = r.row.deckId in ui.expanded, actions = actions)
        }
    }
    HorizontalDivider(color = MaterialTheme.yamora.divider)
    SelectionBar(view.summary, actions)
}

@Composable
private fun SelectRow(r: SelectRowUi, kind: ReorganizationKind?, tree: Boolean, expanded: Boolean, actions: ReorganizeActions) {
    val c = MaterialTheme.yamora
    val row = r.row
    val id = row.deckId
    val covered = r.coveredBy
    val base = deckRowDescription(row)
    val state = when {
        covered != null -> stringResource(R.string.reorganize_included_with, isolated(covered.name))
        r.checked -> stringResource(R.string.reorganize_selected)
        else -> stringResource(R.string.reorganize_not_selected)
    }
    Column(Modifier.fillMaxWidth().padding(start = if (tree) Indent * row.indent else 0.dp).testTag("reorganize-row-$id")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (tree) {
                if (row.hasChildren) {
                    val label = stringResource(if (expanded) R.string.deck_action_collapse_named else R.string.deck_action_expand_named, row.name)
                    val open = stringResource(if (expanded) R.string.deck_state_expanded else R.string.deck_state_collapsed)
                    Box(
                        Modifier
                            .size(Slot)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { actions.onExpand(id) }
                            .semantics { contentDescription = label; stateDescription = open }
                            .testTag("reorganize-toggle-$id"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = c.textSecondary)
                    }
                } else {
                    Spacer(Modifier.size(Slot))
                }
            }
            // The name toggles the checkbox (one 48 dp target with it); a covered deck is checked and not changeable.
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .toggleable(value = r.checked, enabled = covered == null, role = Role.Checkbox) { actions.onToggle(id) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = base
                        stateDescription = state
                    }
                    .testTag("reorganize-check-$id"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = r.checked, onCheckedChange = null, enabled = covered == null)
                Spacer(Modifier.width(8.dp))
                if (tree && row.showsDepthMarker) DepthMarker(row.absoluteLevel)
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(
                        row.name,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
                        color = c.textPrimary,
                        fontWeight = if (row.level == 0 && tree) FontWeight.SemiBold else FontWeight.Medium
                    )
                    r.parentPath?.takeIf { it.isNotEmpty() }?.let {
                        Text(pathText(it), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), color = c.textSecondary)
                    }
                    Text(
                        rowDetail(r, kind),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (r.needsScope) c.warning.content else c.textSecondary,
                        modifier = Modifier.clearAndSetSemantics { } // the state and scope are read from the row and its choices
                    )
                }
            }
        }
        // R-2: a mixed deck in Merge mode states which cards are taken; nothing is preselected.
        if (kind == ReorganizationKind.MERGE && r.checked && covered == null && r.choices.size == 2) {
            Column(Modifier.padding(start = if (tree) Slot + 24.dp else 24.dp).selectableGroup()) {
                ChoiceRow(
                    stringResource(R.string.reorganize_scope_direct, cards(row.direct.total)),
                    selected = r.scope == DeckScope.DIRECT,
                    tag = "reorganize-scope-direct-$id",
                    onClick = { actions.onScope(id, DeckScope.DIRECT) }
                )
                ChoiceRow(
                    stringResource(R.string.reorganize_scope_subtree, cards(row.subtree.total), subDecks(r.subDecks)),
                    selected = r.scope == DeckScope.SUBTREE,
                    tag = "reorganize-scope-subtree-$id",
                    onClick = { actions.onScope(id, DeckScope.SUBTREE) }
                )
            }
        }
    }
}

@Composable
private fun cards(n: Int): String = pluralStringResource(R.plurals.deck_cards_count, n, n)

@Composable
private fun subDecks(n: Int): String = pluralStringResource(R.plurals.deck_marker_sub_decks, n, n)

/** The row's second line: what selecting it takes (or would take), in words. */
@Composable
private fun rowDetail(r: SelectRowUi, kind: ReorganizationKind?): String {
    val row = r.row
    val covered = r.coveredBy
    return when {
        covered != null -> stringResource(R.string.reorganize_included_with, isolated(covered.name))
        !r.checked -> if (row.hasChildren) pluralStringResource(R.plurals.deck_cards_count_in_all, row.subtree.total, row.subtree.total) else cards(row.direct.total)
        kind == ReorganizationKind.GROUP ->
            if (row.hasChildren) stringResource(R.string.reorganize_moves_with, subDecks(r.subDecks), cards(row.subtree.total))
            else stringResource(R.string.reorganize_moves_alone, cards(row.subtree.total))
        r.scope == null -> stringResource(R.string.reorganize_choose_cards)
        r.scope == DeckScope.DIRECT -> stringResource(R.string.reorganize_scope_direct, cards(row.direct.total))
        else -> stringResource(R.string.reorganize_scope_subtree, cards(row.subtree.total), subDecks(r.subDecks))
    }
}

@Composable
private fun SelectionBar(summary: SelectSummary, actions: ReorganizeActions) {
    val text = when {
        summary.decks == 0 -> stringResource(R.string.reorganize_none_selected)
        summary.incomplete.isNotEmpty() -> stringResource(R.string.reorganize_choose_cards_for, isolated(summary.incomplete.first().name))
        else -> pluralStringResource(R.plurals.reorganize_selected_count, summary.decks, summary.decks) +
            stringResource(R.string.deck_meta_separator) + cards(summary.cards)
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (summary.incomplete.isNotEmpty()) MaterialTheme.yamora.warning.content else MaterialTheme.yamora.textPrimary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("reorganize-summary")
        )
        YamoraPrimaryButton(
            onClick = actions.onNext, text = stringResource(R.string.reorganize_next), enabled = summary.canProceed,
            modifier = Modifier.fillMaxWidth().testTag("reorganize-next")
        )
    }
}

// ----------------------------------------------------------------------------------------------------- 3. the form

@Composable
private fun ColumnScope.FormStep(ui: ReorganizeUi, actions: ReorganizeActions) = Step(
    bottom = {
        YamoraPrimaryButton(
            onClick = actions.onNext, text = stringResource(R.string.reorganize_show_preview), enabled = ReorganizeFlow.formComplete(ui),
            modifier = Modifier.fillMaxWidth().testTag("reorganize-next")
        )
    }
) {
    val c = MaterialTheme.yamora
    SectionHeading(stringResource(R.string.reorganize_new_deck))
    OutlinedTextField(
        value = ui.name,
        onValueChange = actions.onName,
        singleLine = true,
        label = { Text(stringResource(R.string.reorganize_name)) },
        isError = ui.refusal == ReorganizationPlan.Reason.BLANK_NAME,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
        supportingText = if (ui.nameTaken) ({ Text(stringResource(R.string.deck_name_taken_warning)) }) else null,
        modifier = Modifier.fillMaxWidth().testTag("reorganize-name")
    )
    SectionHeading(stringResource(R.string.reorganize_place))
    Column(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.deck_picker_top_level), selected = ui.parentId == null, tag = "reorganize-place-top", onClick = actions.onTopLevel)
        ChoiceRow(stringResource(R.string.reorganize_place_inside_choice), selected = ui.parentId != null, tag = "reorganize-place-inside", onClick = actions.onPickPlace)
    }
    ui.parentPath?.let { path ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pathText(path),
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                modifier = Modifier.weight(1f).padding(start = 48.dp).testTag("reorganize-place-path")
            )
            TextButton(onClick = actions.onPickPlace, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.reorganize_change)) }
        }
    }
    if (ui.isMerge) {
        SectionHeading(stringResource(R.string.reorganize_sources))
        Column(Modifier.selectableGroup()) {
            ChoiceRow(stringResource(R.string.reorganize_sources_keep), selected = ui.deleteEmptied == false, tag = "reorganize-sources-keep") { actions.onDeleteEmptied(false) }
            Explain(stringResource(R.string.reorganize_sources_keep_body))
            ChoiceRow(stringResource(R.string.reorganize_sources_delete), selected = ui.deleteEmptied == true, tag = "reorganize-sources-delete") { actions.onDeleteEmptied(true) }
            Explain(stringResource(R.string.reorganize_sources_delete_body))
        }
    }
    SectionHeading(stringResource(R.string.reorganize_daily_review))
    SwitchRow(stringResource(R.string.reorganize_daily_review_switch), ui.includeInDailyReview, "reorganize-daily", actions.onDailyReview)
    if (!ui.isMerge) Explain(stringResource(R.string.reorganize_group_keeps_settings))
    CheckRow(stringResource(R.string.safety_option), ui.recoveryBackup, "reorganize-backup", actions.onRecoveryBackup)
    ui.refusal?.let { YamoraFeedbackBanner(message = refusalText(it), status = YamoraStatus.WARNING, modifier = Modifier.testTag("reorganize-refusal")) }
    Spacer(Modifier.size(4.dp))
    Text(stringResource(R.string.reorganize_nothing_yet), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
}

@Composable
private fun Explain(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.yamora.textSecondary, modifier = Modifier.padding(start = 48.dp, bottom = 8.dp))
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun CheckRow(text: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun refusalText(reason: ReorganizationPlan.Reason): String = stringResource(
    when (reason) {
        ReorganizationPlan.Reason.EMPTY_SELECTION -> R.string.reorganize_refused_empty
        ReorganizationPlan.Reason.BLANK_NAME -> R.string.reorganize_refused_name
        ReorganizationPlan.Reason.UNKNOWN_DECK, ReorganizationPlan.Reason.OTHER_WORKSPACE -> R.string.reorganize_refused_deck_gone
        ReorganizationPlan.Reason.UNKNOWN_PARENT -> R.string.reorganize_refused_place_gone
        ReorganizationPlan.Reason.PARENT_DELETED -> R.string.reorganize_refused_place_deleted
        ReorganizationPlan.Reason.PARENT_INSIDE_SELECTION -> R.string.reorganize_refused_place_inside
        ReorganizationPlan.Reason.NO_CARDS -> R.string.reorganize_refused_no_cards
        ReorganizationPlan.Reason.PART_OF_A_LOOP -> R.string.reorganize_refused_loop
        ReorganizationPlan.Reason.SURVIVING_REFERENCE -> R.string.reorganize_refused_reference
    }
)

// -------------------------------------------------------------------------------------------------- 4. the preview

@Composable
private fun ColumnScope.PreviewStep(ui: ReorganizeUi, actions: ReorganizeActions) {
    val p = ui.preview ?: return
    Step(
        bottom = {
            YamoraPrimaryButton(
                onClick = actions.onConfirm,
                text = stringResource(if (p.kind == ReorganizationKind.MERGE) R.string.reorganize_confirm_merge else R.string.reorganize_confirm_group),
                modifier = Modifier.fillMaxWidth().testTag("reorganize-confirm")
            )
        }
    ) {
        if (ui.previewChanged) {
            YamoraFeedbackBanner(message = stringResource(R.string.reorganize_preview_changed), status = YamoraStatus.INFO, modifier = Modifier.testTag("reorganize-changed"))
        }
        Column(Modifier.testTag("reorganize-preview"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (p.kind == ReorganizationKind.MERGE) MergePreview(p) else GroupPreview(p)
            SectionHeading(stringResource(R.string.reorganize_daily_review))
            Line(stringResource(if (p.includeInDailyReview) R.string.reorganize_preview_daily_in else R.string.reorganize_preview_daily_out))
            if (p.kind == ReorganizationKind.MERGE && p.cardsFromExcludedDecks > 0) {
                Line(pluralStringResource(R.plurals.reorganize_preview_from_excluded, p.cardsFromExcludedDecks, p.cardsFromExcludedDecks))
            }
            if (p.kind == ReorganizationKind.GROUP) {
                val excluded = p.movingDecks.sumOf { it.excludedInSubtree.size }
                Line(
                    if (excluded == 0) stringResource(R.string.reorganize_group_keeps_settings)
                    else pluralStringResource(R.plurals.reorganize_preview_excluded_stay, excluded, excluded)
                )
            }
            SectionHeading(stringResource(R.string.reorganize_undo_heading))
            if (ui.recoveryBackup) {
                Line(stringResource(R.string.reorganize_preview_backup))
                YamoraFeedbackBanner(message = stringResource(R.string.reorganize_preview_undo_warning), status = YamoraStatus.WARNING)
            } else {
                Line(stringResource(R.string.reorganize_preview_no_backup))
            }
        }
    }
}

@Composable
private fun Line(text: String, tag: String? = null) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
        color = MaterialTheme.yamora.textPrimary,
        modifier = if (tag != null) Modifier.testTag(tag) else Modifier
    )
}

@Composable
private fun placeText(p: ReorganizationPreview): String =
    if (p.parentId == null) stringResource(R.string.reorganize_place_top) else stringResource(R.string.reorganize_place_inside, isolated(pathText(p.parentPath)))

@Composable
private fun MergePreview(p: ReorganizationPreview) {
    val n = p.movedCardIds.size
    Line(pluralStringResource(R.plurals.reorganize_preview_merge, n, n, isolated(p.name), placeText(p)), tag = "reorganize-headline")
    Line(stringResource(R.string.reorganize_preview_progress_kept))
    SectionHeading(stringResource(R.string.reorganize_preview_sources))
    for (s in p.selections) {
        val cover = s.coveredBy?.let { id -> p.selections.firstOrNull { it.deck.id == id } }
        Line(
            when {
                cover != null -> stringResource(R.string.reorganize_preview_covered_merge, isolated(pathText(s.deck.path)), isolated(pathText(cover.deck.path)))
                s.scope == DeckScope.DIRECT -> pluralStringResource(R.plurals.reorganize_preview_from_direct, s.cardCount, s.cardCount, isolated(pathText(s.deck.path)))
                else -> pluralStringResource(R.plurals.reorganize_preview_from_subtree, s.cardCount, s.cardCount, isolated(pathText(s.deck.path)))
            }
        )
    }
    if (p.deleteEmptied) {
        SectionHeading(stringResource(R.string.reorganize_preview_deleted))
        if (p.deletedDecks.isEmpty()) Line(stringResource(R.string.reorganize_preview_none_deleted))
        else {
            Line(pluralStringResource(R.plurals.reorganize_preview_deleted_count, p.deletedDecks.size, p.deletedDecks.size), tag = "reorganize-deleted")
            for (d in p.deletedDecks) Line("• " + isolated(pathText(d.path)))
        }
        for (k in p.keptDecks) Line(stringResource(R.string.reorganize_preview_kept_deck, isolated(pathText(k.deck.path)), contents(k.cards, k.subDecks)))
    } else {
        Line(stringResource(R.string.reorganize_preview_sources_kept))
    }
}

@Composable
private fun contents(cardCount: Int, subDeckCount: Int): String = when {
    cardCount > 0 && subDeckCount > 0 -> stringResource(R.string.reorganize_and, cards(cardCount), subDecks(subDeckCount))
    subDeckCount > 0 -> subDecks(subDeckCount)
    else -> cards(cardCount)
}

@Composable
private fun GroupPreview(p: ReorganizationPreview) {
    val n = p.movingDecks.size
    val decks = p.movingDecks.sumOf { it.subtreeDeckCount }
    val cardTotal = p.movingDecks.sumOf { it.subtreeCardCount }
    Line(
        pluralStringResource(
            R.plurals.reorganize_preview_group, n, n, isolated(p.name), placeText(p),
            pluralStringResource(R.plurals.decks_count, decks, decks), cards(cardTotal)
        ),
        tag = "reorganize-headline"
    )
    SectionHeading(stringResource(R.string.reorganize_preview_moving))
    for (m in p.movingDecks) {
        val from = m.deck.path.dropLast(1)
        Line(
            if (from.isEmpty()) stringResource(R.string.reorganize_preview_from_top, isolated(m.deck.name))
            else stringResource(R.string.reorganize_preview_from_deck, isolated(m.deck.name), isolated(pathText(from)))
        )
    }
    for (s in p.selections) {
        val cover = s.coveredBy?.let { id -> p.selections.firstOrNull { it.deck.id == id } } ?: continue
        Line(stringResource(R.string.reorganize_preview_covered_group, isolated(pathText(s.deck.path)), isolated(pathText(cover.deck.path))))
    }
    if (p.formerParents.isNotEmpty()) {
        SectionHeading(stringResource(R.string.reorganize_preview_former_parents))
        for (f in p.formerParents) {
            Line(
                if (f.cards == 0 && f.subDecks == 0) stringResource(R.string.reorganize_preview_left_empty, isolated(pathText(f.deck.path)))
                else stringResource(R.string.reorganize_preview_keeps, isolated(pathText(f.deck.path)), contents(f.cards, f.subDecks))
            )
        }
    }
}

// ------------------------------------------------------------------------------------------------------- running

@Composable
private fun ColumnScope.RunningStep(ui: ReorganizeUi) {
    Column(
        Modifier.weight(1f).fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        YamoraProgressIndicator(progress = null)
        Text(
            stringResource(if (ui.isMerge) R.string.reorganize_running_merge else R.string.reorganize_running_group),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("reorganize-running")
        )
        if (ui.recoveryBackup) {
            Text(stringResource(R.string.reorganize_running_backup), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}
