package com.rahmanilab.yamora.ui.decks.reorganize

import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.data.repository.ReorganizationPreview
import com.rahmanilab.yamora.data.repository.ReorganizationRequest
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass

/**
 * **Merge and Group Decks: the flow's state and selection rules (M2).** Pure: the Decks screen's ViewModel holds a
 * [ReorganizeUi], changes it through these functions and asks the repository for the preview and the commit.
 *
 * The steps (R-1): the operation first, then the decks (with the controls of that operation), then the form, then the
 * preview. Changing the operation clears the selection.
 */
enum class ReorganizeStep { OPERATION, SELECT, FORM, PREVIEW, RUNNING }

data class ReorganizeUi(
    /** The workspace and dataset epoch the flow was opened in: it closes if either changes (stale-screen protection). */
    val workspaceId: Long,
    val epoch: Long,
    val step: ReorganizeStep = ReorganizeStep.OPERATION,
    val kind: ReorganizationKind? = null,
    /**
     * The selected decks, in the order selected. A null scope: a mixed deck (its own cards and sub-decks) in Merge mode,
     * whose cards are not chosen yet (R-2). In Group mode every scope is [DeckScope.SUBTREE].
     */
    val selections: Map<Long, DeckScope?> = emptyMap(),
    /** The deck the flow was opened from (a row's More, a focused view, a search result), selected once a kind is chosen. */
    val preselected: Long? = null,
    /** The selection tree's own expanded decks (the list's expansion is not changed). */
    val expanded: Set<Long> = emptySet(),
    val query: String = "",
    val name: String = "",
    /** Where the new deck goes: null for the top level. */
    val parentId: Long? = null,
    val parentPath: List<String>? = null,
    /** Merge: keep every source deck (false) or delete those left empty (true). Never preselected (§2.5). */
    val deleteEmptied: Boolean? = null,
    /** R-3: the new deck is in the daily review unless the user turns this off before confirming. */
    val includeInDailyReview: Boolean = true,
    /** D-3: checked by default. */
    val recoveryBackup: Boolean = true,
    /** A sibling at the chosen place already has this name (a warning only; both are kept). */
    val nameTaken: Boolean = false,
    val preview: ReorganizationPreview? = null,
    /** The preview was refreshed because the decks changed since the one the user saw (the B2.5 `Stale` pattern). */
    val previewChanged: Boolean = false,
    /** Why the last preview was refused, shown on the form. */
    val refusal: ReorganizationPlan.Reason? = null
) {
    val isMerge: Boolean get() = kind == ReorganizationKind.MERGE
}

/** One row of the selection list: the deck's row, its path in search results, and its selection state. */
data class SelectRowUi(
    val row: DeckRowUi,
    /** The parent's path ("Book › Unit 1") in search results; null in the tree. */
    val parentPath: List<String>?,
    val checked: Boolean,
    /** The selected deck whose scope includes this one ("Included with Unit 1"): checked, not changeable here. */
    val coveredBy: DeckRowUi?,
    val scope: DeckScope?,
    /** The scopes a selected deck offers in Merge mode: both for a mixed deck (R-2), else the one that applies. */
    val choices: List<DeckScope>,
    /** Every deck below this one (not only its children): what moves with it, or is included with it. */
    val subDecks: Int = row.childCount
) {
    val needsScope: Boolean get() = checked && coveredBy == null && scope == null
}

/** The selection bar: how many decks are selected, how many cards they hold (each counted once), what is missing. */
data class SelectSummary(val decks: Int, val cards: Int, val subDecks: Int, val incomplete: List<DeckRowUi>) {
    val canProceed: Boolean get() = decks > 0 && incomplete.isEmpty()
}

object ReorganizeFlow {

    fun open(workspaceId: Long, epoch: Long, preselected: Long?) = ReorganizeUi(workspaceId, epoch, preselected = preselected)

    /**
     * The operation is chosen (R-1). Choosing the other one clears the selection; the deck the flow was opened from is
     * selected again, with the scope that operation gives it.
     */
    fun chooseKind(ui: ReorganizeUi, kind: ReorganizationKind, model: DeckTreeModel): ReorganizeUi {
        if (ui.kind == kind) return ui
        val pre = ui.preselected?.let { model.header(it) }
        val selections = if (pre == null) emptyMap() else mapOf(pre.deckId to initialScope(kind, pre))
        val expanded = pre?.let { model.forest().ancestorsOf(it.deckId).toSet() }.orEmpty()
        return ui.copy(
            kind = kind, selections = selections, expanded = expanded, query = "", deleteEmptied = null,
            preview = null, previewChanged = false, refusal = null
        )
    }

    /** The scope a deck gets when selected: Group, its subtree; Merge, the one that applies, none for a mixed deck (R-2). */
    fun initialScope(kind: ReorganizationKind, row: DeckRowUi): DeckScope? = when {
        kind == ReorganizationKind.GROUP -> DeckScope.SUBTREE
        row.isMixed -> null
        row.hasChildren -> DeckScope.SUBTREE
        else -> DeckScope.DIRECT
    }

    fun choices(kind: ReorganizationKind?, row: DeckRowUi): List<DeckScope> = when {
        kind != ReorganizationKind.MERGE -> listOf(DeckScope.SUBTREE)
        row.isMixed -> listOf(DeckScope.DIRECT, DeckScope.SUBTREE)
        row.hasChildren -> listOf(DeckScope.SUBTREE)
        else -> listOf(DeckScope.DIRECT)
    }

    /** Checks or clears [deckId]. A covered deck is not changed here (its ancestor's scope decides). */
    fun toggle(ui: ReorganizeUi, deckId: Long, model: DeckTreeModel): ReorganizeUi {
        val kind = ui.kind ?: return ui
        val row = model.header(deckId) ?: return ui
        if (coveredBy(ui, deckId, model) != null) return ui
        val next = if (deckId in ui.selections) ui.selections - deckId else ui.selections + (deckId to initialScope(kind, row))
        return ui.copy(selections = next, preview = null, refusal = null)
    }

    /** Merge: the cards taken from a selected deck (R-2). */
    fun setScope(ui: ReorganizeUi, deckId: Long, scope: DeckScope, model: DeckTreeModel): ReorganizeUi {
        if (deckId !in ui.selections) return ui
        val row = model.header(deckId) ?: return ui
        if (scope !in choices(ui.kind, row)) return ui
        return ui.copy(selections = ui.selections + (deckId to scope), preview = null, refusal = null)
    }

    /**
     * The selected deck whose scope includes [deckId]: the **outermost** selected ancestor taken with its sub-decks (the
     * planner's rule). A mixed deck whose cards are not chosen yet covers nothing.
     */
    fun coveredBy(ui: ReorganizeUi, deckId: Long, model: DeckTreeModel): Long? =
        model.forest().ancestorsOf(deckId).lastOrNull { ui.selections[it] == DeckScope.SUBTREE }

    /** The selection bar (a polite live region on screen). */
    fun summary(ui: ReorganizeUi, model: DeckTreeModel): SelectSummary {
        val forest = model.forest()
        val tops = ui.selections.keys.filter { it in model && coveredBy(ui, it, model) == null }
        val inScope = LinkedHashSet<Long>()
        var subDecks = 0
        for (id in tops) {
            val scope = ui.selections[id] ?: continue
            if (ui.kind == ReorganizationKind.GROUP || scope == DeckScope.SUBTREE) {
                val all = forest.subtreeOf(id)
                inScope.addAll(all)
                subDecks += all.size - 1
            } else {
                inScope += id
            }
        }
        val cards = inScope.sumOf { model.header(it)?.direct?.total ?: 0 }
        val incomplete = tops.filter { ui.selections[it] == null }.mapNotNull { model.header(it) }
        return SelectSummary(ui.selections.keys.count { it in model }, cards, subDecks, incomplete)
    }

    /**
     * The selection list: the workspace's decks as a tree (expanded at any depth, with the list's capped indentation),
     * or, while [ReorganizeUi.query] is set, the matching decks with their paths ([matches], from the search index).
     */
    fun rows(ui: ReorganizeUi, model: DeckTreeModel, font: FontClass, matches: List<Long>?): List<SelectRowUi> {
        val base: List<Pair<DeckRowUi, List<String>?>> =
            if (matches == null) model.rows(ui.expanded, fontClass = font).map { it to null }
            else matches.mapNotNull { id -> model.header(id)?.let { it to model.forest().pathNamesOf(id).dropLast(1) } }
        return base.map { (row, path) ->
            val cover = coveredBy(ui, row.deckId, model)
            SelectRowUi(
                row = row,
                parentPath = path,
                checked = row.deckId in ui.selections || cover != null,
                coveredBy = cover?.let { model.header(it) },
                scope = ui.selections[row.deckId],
                choices = choices(ui.kind, row),
                subDecks = if (row.hasChildren) model.forest().subtreeOf(row.deckId).size - 1 else 0
            )
        }
    }

    /** The request the preview and the commit are planned from. A covered mixed deck's missing scope does not matter. */
    fun request(ui: ReorganizeUi): ReorganizationRequest = ReorganizationRequest(
        kind = checkNotNull(ui.kind),
        workspaceId = ui.workspaceId,
        selections = ui.selections.mapValues { (_, scope) -> scope ?: DeckScope.DIRECT },
        name = ui.name.trim(),
        parentId = ui.parentId,
        deleteEmptied = ui.isMerge && ui.deleteEmptied == true,
        includeInDailyReview = ui.includeInDailyReview
    )

    /** The form is complete: a name, and in Merge mode an explicit choice for the source decks. */
    fun formComplete(ui: ReorganizeUi): Boolean = ui.name.isNotBlank() && (!ui.isMerge || ui.deleteEmptied != null)

    /**
     * The decks the new deck may be placed in (the place picker): every deck of the workspace, except in Group mode the
     * selected decks and everything below them (that would form a loop). A deck a Merge would delete is removed by the
     * caller from the current preview. The planner refuses both anyway.
     */
    fun placeCandidates(ui: ReorganizeUi, model: DeckTreeModel, deletedByMerge: Set<Long>): List<Long> {
        val forest = model.forest()
        val blocked = HashSet<Long>(deletedByMerge)
        if (ui.kind == ReorganizationKind.GROUP) for (id in ui.selections.keys) blocked.addAll(forest.subtreeOf(id))
        return forest.preOrder(model.workspaceId).filter { it !in blocked }
    }
}
