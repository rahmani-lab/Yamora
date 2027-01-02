package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupException
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue

/**
 * **Merge and Group Decks** (M2, B2.7; `docs/design/M2_DESIGN_PROPOSAL.md` §2 and the owner's refinements R-1 to R-8).
 *
 * * **Merge** moves the cards of the selected scopes into **one new deck**. Per selected deck the scope is its own cards
 *   ([DeckScope.DIRECT]) or its whole subtree's cards ([DeckScope.SUBTREE]), chosen explicitly for a deck that has both
 *   (R-2). The source decks are kept, or those of the selected scopes left empty are deleted ([deleteEmptied], R-4).
 * * **Group** moves the selected decks, each with its whole hierarchy, under **one new parent deck** (D-1). Nothing is
 *   deleted, and every moved deck keeps its own daily-review setting (R-3).
 *
 * The new deck is placed at the top level or under [parentId]; [includeInDailyReview] is its daily-review setting
 * (on by default, R-3).
 */
enum class ReorganizationKind { MERGE, GROUP }

data class ReorganizationRequest(
    val kind: ReorganizationKind,
    val workspaceId: Long,
    /** The selected decks and their scopes. For [ReorganizationKind.GROUP] every deck moves with its subtree. */
    val selections: Map<Long, DeckScope>,
    val name: String,
    val parentId: Long?,
    /** Merge only: delete the decks **inside the selected scopes** that are left with no cards and no sub-decks (R-4). */
    val deleteEmptied: Boolean,
    val includeInDailyReview: Boolean
)

/** A deck as the preview names it: its id and its whole path, top-level first, the deck itself last (R-6). */
data class AffectedDeck(val id: Long, val path: List<String>) {
    val name: String get() = path.last()
}

/**
 * One selected deck: its [scope], the top selected deck that already includes it ([coveredBy]: it is processed once, with
 * that deck), the cards its own scope holds, and whether it is excluded from the daily review.
 */
data class SelectedScope(
    val deck: AffectedDeck,
    val scope: DeckScope,
    val coveredBy: Long?,
    val cardCount: Int,
    val excluded: Boolean
)

/** Group: a top selected deck that moves, from [fromParentId] (its stored parent), with everything below it. */
data class MovingDeck(
    val deck: AffectedDeck,
    val fromParentId: Long?,
    val subtreeDeckCount: Int,
    val subtreeCardCount: Int,
    /** Decks of the moving subtree excluded from the daily review (kept as they are, R-3). */
    val excludedInSubtree: List<Long>
)

/** A deck that stays, with what it still holds afterwards (a kept source deck, or a former parent). */
data class RemainingDeck(val deck: AffectedDeck, val cards: Int, val subDecks: Int)

/**
 * The **precise** preview of a merge or a group (R-6). The operation runs only if the same request, planned again from
 * fresh rows and the current exclusions inside its write transaction, gives an **equal** preview: every affected deck's
 * id and path, the selections with their scopes and coverage, the cards moved, the moving decks and their parents, the
 * new deck's name, place and daily-review setting, the affected decks' exclusions, the decks to delete (in order), what
 * the kept and former parents keep, and the dataset generation.
 */
data class ReorganizationPreview(
    val kind: ReorganizationKind,
    val workspaceId: Long,
    val name: String,
    val parentId: Long?,
    /** The new deck's parent path (empty: the top level). */
    val parentPath: List<String>,
    val includeInDailyReview: Boolean,
    /** Every selected deck, in the hierarchy's order. */
    val selections: List<SelectedScope>,
    /** Merge: the cards that move into the new deck, in id order, each once. */
    val movedCardIds: List<Long>,
    /** Merge: of [movedCardIds], how many come from decks excluded from the daily review. */
    val cardsFromExcludedDecks: Int,
    /** Group: the top selected decks, in the hierarchy's order. */
    val movingDecks: List<MovingDeck>,
    /** Merge with [ReorganizationRequest.deleteEmptied]: the decks deleted, children before parents. */
    val deletedDecks: List<AffectedDeck>,
    /** Merge: the selected decks kept because they still hold cards or sub-decks afterwards. */
    val keptDecks: List<RemainingDeck>,
    /** Group: the former parents of the moving decks, with what they keep. */
    val formerParents: List<RemainingDeck>,
    val deleteEmptied: Boolean,
    val generation: Long
) {
    val selectedDeckCount: Int get() = selections.size
    val coveredCount: Int get() = selections.count { it.coveredBy != null }
    val movedCardCount: Int get() = movedCardIds.size
    val movingSubtreeDeckCount: Int get() = movingDecks.sumOf { it.subtreeDeckCount }
    val movingSubtreeCardCount: Int get() = movingDecks.sumOf { it.subtreeCardCount }
}

sealed interface ReorganizationPlan {
    data class Ready(val preview: ReorganizationPreview) : ReorganizationPlan

    data class Refused(val reason: Reason, val deckIds: List<Long> = emptyList()) : ReorganizationPlan

    enum class Reason {
        /** Nothing is selected. */
        EMPTY_SELECTION,

        /** The new deck needs a name. */
        BLANK_NAME,

        /** A selected deck no longer exists. */
        UNKNOWN_DECK,

        /** A selected deck or the chosen parent belongs to another workspace. */
        OTHER_WORKSPACE,

        /** The chosen parent no longer exists. */
        UNKNOWN_PARENT,

        /** The chosen parent is a deck this merge would delete. */
        PARENT_DELETED,

        /** Group: the chosen parent is a selected deck or below one (the move would form a loop). */
        PARENT_INSIDE_SELECTION,

        /** Merge: the selected scopes hold no cards; no (empty) deck is created (R-4). */
        NO_CARDS,

        /** A selected deck is part of a loop in older, malformed data: moving it is refused (B2.2c rule). */
        PART_OF_A_LOOP,

        /** A deck to delete is still the stored parent of a deck outside the deletion (malformed data, B2.2c rule). */
        SURVIVING_REFERENCE
    }
}

/** The outcome of confirming a [ReorganizationPreview]. */
sealed interface ReorganizationOutcome {
    /** Everything in the preview happened, atomically. [recoveryBackup]: the backup made just before, if requested. */
    data class Done(val newDeckId: Long, val recoveryBackup: RecoveryBackup?) : ReorganizationOutcome

    /** Nothing happened: the data, the exclusions or the dataset changed since the preview. [now] is the fresh plan. */
    data class Stale(val now: ReorganizationPlan) : ReorganizationOutcome

    /** The recovery backup could not be made, so nothing was changed (R-5). */
    data class RecoveryBackupFailed(val reason: RecoveryBackupException.Reason) : ReorganizationOutcome

    /** Another restore, merge or import is running; nothing was done. */
    data object Busy : ReorganizationOutcome
}

/**
 * Plans merges and groups on one snapshot of **stored** rows (M2). Pure: no Room, no Android. [decks] are every deck of
 * every workspace (the safety rules look at every stored link); [cardIdsByDeck] are the card ids of the workspace's
 * decks; [excluded] the decks currently excluded from the daily review.
 */
object DeckReorganizationPlanner {

    fun plan(
        decks: List<DeckRecord>,
        cardIdsByDeck: Map<Long, List<Long>>,
        excluded: Set<Long>,
        request: ReorganizationRequest,
        generation: Long
    ): ReorganizationPlan {
        val forest = DeckForest.build(decks)
        require(forest.issues.none { it is HierarchyIssue.DuplicateId }) { "stored deck ids are unique" }
        val ws = request.workspaceId
        val name = request.name.trim()
        if (request.selections.isEmpty()) return ReorganizationPlan.Refused(ReorganizationPlan.Reason.EMPTY_SELECTION)
        if (name.isEmpty()) return ReorganizationPlan.Refused(ReorganizationPlan.Reason.BLANK_NAME)

        request.selections.keys.filter { forest.record(it) == null }.sorted().takeIf { it.isNotEmpty() }?.let {
            return ReorganizationPlan.Refused(ReorganizationPlan.Reason.UNKNOWN_DECK, it)
        }
        request.selections.keys.filter { forest.record(it)!!.workspaceId != ws }.sorted().takeIf { it.isNotEmpty() }?.let {
            return ReorganizationPlan.Refused(ReorganizationPlan.Reason.OTHER_WORKSPACE, it)
        }
        val parent = request.parentId?.let { id ->
            val p = forest.record(id) ?: return ReorganizationPlan.Refused(ReorganizationPlan.Reason.UNKNOWN_PARENT, listOf(id))
            if (p.workspaceId != ws) return ReorganizationPlan.Refused(ReorganizationPlan.Reason.OTHER_WORKSPACE, listOf(id))
            p
        }

        fun affected(id: Long) = AffectedDeck(id, forest.pathNamesOf(id))
        fun cardsOf(id: Long): List<Long> = cardIdsByDeck[id].orEmpty()
        val scopes: Map<Long, DeckScope> =
            if (request.kind == ReorganizationKind.GROUP) request.selections.mapValues { DeckScope.SUBTREE } else request.selections

        // The selections in the hierarchy's (pre-)order; each covered by its nearest selected ancestor that includes it.
        val order = forest.preOrder(ws)
        val position = HashMap<Long, Int>(order.size * 2).apply { order.forEachIndexed { i, id -> put(id, i) } }
        val selected = scopes.keys.sortedWith(compareBy({ position[it] ?: Int.MAX_VALUE }, { it }))
        // The outermost selected ancestor that includes it: the deck it is actually processed with (a top).
        fun coveringAncestor(id: Long): Long? =
            forest.ancestorsOf(id).lastOrNull { a -> scopes[a] == DeckScope.SUBTREE }
        val covered: Map<Long, Long?> = selected.associateWith { coveringAncestor(it) }
        val tops = selected.filter { covered[it] == null }

        // Decks in a loop (malformed older data) never move or lose their cards here (B2.2c rule).
        val loops = forest.issues.filterIsInstance<HierarchyIssue.Cycle>()
        tops.forEach { t ->
            val inScope = forest.decksIn(t, scopes.getValue(t)).toHashSet()
            loops.firstOrNull { loop -> loop.members.any { it in inScope } }?.let {
                return ReorganizationPlan.Refused(ReorganizationPlan.Reason.PART_OF_A_LOOP, it.members.sorted())
            }
        }

        val selections = selected.map { id ->
            SelectedScope(
                deck = affected(id),
                scope = scopes.getValue(id),
                coveredBy = covered[id],
                cardCount = forest.decksIn(id, scopes.getValue(id)).sumOf { cardsOf(it).size },
                excluded = id in excluded
            )
        }

        return when (request.kind) {
            ReorganizationKind.MERGE -> planMerge(forest, request, name, parent, tops, scopes, selections, excluded, ::cardsOf, ::affected, generation)
            ReorganizationKind.GROUP -> planGroup(forest, request, name, parent, tops, selections, excluded, ::cardsOf, ::affected, decks, generation)
        }
    }

    private fun planMerge(
        forest: DeckForest,
        request: ReorganizationRequest,
        name: String,
        parent: DeckRecord?,
        tops: List<Long>,
        scopes: Map<Long, DeckScope>,
        selections: List<SelectedScope>,
        excluded: Set<Long>,
        cardsOf: (Long) -> List<Long>,
        affected: (Long) -> AffectedDeck,
        generation: Long
    ): ReorganizationPlan {
        // The decks inside the selected scopes: the only decks whose cards move, and the only ones that may be deleted (R-4).
        // Only a SUBTREE selection covers the decks below it. An ancestor selected DIRECT and a descendant selected SUBTREE
        // are therefore both tops; the union counts every card once.
        val inScope = LinkedHashSet<Long>()
        tops.forEach { inScope += forest.decksIn(it, scopes.getValue(it)) }
        val moved = inScope.flatMap(cardsOf).distinct().sorted()
        if (moved.isEmpty()) return ReorganizationPlan.Refused(ReorganizationPlan.Reason.NO_CARDS)
        val fromExcluded = inScope.filter { it in excluded }.sumOf { cardsOf(it).size }

        // Left empty: no cards of its own left (all of them move) and every sub-deck deleted too. Bottom-up.
        val deletable = HashSet<Long>()
        if (request.deleteEmptied) {
            for (id in forest.preOrder(request.workspaceId).asReversed()) {
                if (id !in inScope) continue
                if (forest.childrenOf(id).all { it in deletable }) deletable += id
            }
        }
        val deleted = forest.preOrder(request.workspaceId).asReversed().filter { it in deletable }
        if (parent != null && parent.id in deletable) {
            return ReorganizationPlan.Refused(ReorganizationPlan.Reason.PARENT_DELETED, listOf(parent.id))
        }
        // A deck to delete must not still be the stored parent of a deck that stays (malformed data, B2.2c rule).
        val pointingIn = forest.preOrder().filter { id ->
            id !in deletable && forest.record(id)!!.parentId.let { it != null && it != id && it in deletable }
        }
        if (pointingIn.isNotEmpty()) return ReorganizationPlan.Refused(ReorganizationPlan.Reason.SURVIVING_REFERENCE, pointingIn.sorted())

        // With "delete emptied": the decks of the selected scopes that stay, because sub-decks outside the scopes remain
        // below them (only a deck selected with its own cards can keep any). Every card of a selected scope moves.
        val kept = if (!request.deleteEmptied) emptyList() else
            forest.preOrder(request.workspaceId).filter { it in inScope && it !in deletable }.map { id ->
                RemainingDeck(affected(id), cards = 0, subDecks = forest.childrenOf(id).count { it !in deletable })
            }

        return ReorganizationPlan.Ready(
            ReorganizationPreview(
                kind = ReorganizationKind.MERGE,
                workspaceId = request.workspaceId,
                name = name,
                parentId = parent?.id,
                parentPath = parent?.let { forest.pathNamesOf(it.id) }.orEmpty(),
                includeInDailyReview = request.includeInDailyReview,
                selections = selections,
                movedCardIds = moved,
                cardsFromExcludedDecks = fromExcluded,
                movingDecks = emptyList(),
                deletedDecks = deleted.map(affected),
                keptDecks = kept,
                formerParents = emptyList(),
                deleteEmptied = request.deleteEmptied,
                generation = generation
            )
        )
    }

    private fun planGroup(
        forest: DeckForest,
        request: ReorganizationRequest,
        name: String,
        parent: DeckRecord?,
        tops: List<Long>,
        selections: List<SelectedScope>,
        excluded: Set<Long>,
        cardsOf: (Long) -> List<Long>,
        affected: (Long) -> AffectedDeck,
        decks: List<DeckRecord>,
        generation: Long
    ): ReorganizationPlan {
        if (parent != null && tops.any { parent.id == it || forest.isInSubtree(parent.id, it) }) {
            return ReorganizationPlan.Refused(ReorganizationPlan.Reason.PARENT_INSIDE_SELECTION, listOf(parent.id))
        }
        val moving = tops.map { t ->
            val subtree = forest.subtreeOf(t)
            MovingDeck(
                deck = affected(t),
                fromParentId = forest.record(t)!!.parentId,
                subtreeDeckCount = subtree.size,
                subtreeCardCount = subtree.sumOf { cardsOf(it).size },
                excludedInSubtree = subtree.filter { it in excluded }.sorted()
            )
        }
        val movingIds = tops.toHashSet()
        // The former parents (as the hierarchy shows them), with what they keep.
        val formerParents = tops.mapNotNull { forest.parentOf(it) }.distinct()
            .sortedWith(compareBy({ forest.pathNamesOf(it).joinToString("\u0000") }, { it }))
            .map { p ->
                RemainingDeck(affected(p), cards = cardsOf(p).size, subDecks = forest.childrenOf(p).count { it !in movingIds })
            }
        return ReorganizationPlan.Ready(
            ReorganizationPreview(
                kind = ReorganizationKind.GROUP,
                workspaceId = request.workspaceId,
                name = name,
                parentId = parent?.id,
                parentPath = parent?.let { forest.pathNamesOf(it.id) }.orEmpty(),
                includeInDailyReview = request.includeInDailyReview,
                selections = selections,
                movedCardIds = emptyList(),
                cardsFromExcludedDecks = 0,
                movingDecks = moving,
                deletedDecks = emptyList(),
                keptDecks = emptyList(),
                formerParents = formerParents,
                deleteEmptied = false,
                generation = generation
            )
        )
    }
}
