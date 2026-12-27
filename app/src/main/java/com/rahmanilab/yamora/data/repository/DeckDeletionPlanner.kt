package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.domain.hierarchy.DeckDestinations
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue

/** What a deck deletion removes (B2.2c). */
enum class DeletionKind {
    /** The deck and its whole subtree, at any depth, with all their cards. */
    SUBTREE,

    /** The deck only: its children go to the [ChildDestination] chosen; its own cards per [DirectCards]. */
    KEEP_DESCENDANTS
}

/**
 * Where the children of a deck deleted with [DeletionKind.KEEP_DESCENDANTS] go (B2.5a, R3). Always an explicit choice:
 * it has no default. Each child keeps its whole subtree; only its own parent link changes.
 */
sealed interface ChildDestination {
    /** Under the deleted deck's parent: the top level when the deleted deck is a top-level deck. */
    data object DeletedDecksParent : ChildDestination

    /** To the top level: independent top-level decks. */
    data object TopLevel : ChildDestination

    /**
     * Under [deckId]: a deck of the same workspace that survives the deletion, outside the deleted deck's subtree (the
     * deleted deck itself or below it would delete the children's new parent, or make a child its own descendant).
     */
    data class Deck(val deckId: Long) : ChildDestination
}

/** What happens to the selected deck's **own** cards when its descendants are kept. Never decided implicitly. */
sealed interface DirectCards {
    /** The deck has no cards of its own. If it has any, the deletion is refused: a choice is needed. */
    data object NoneExpected : DirectCards

    /**
     * Move them to [deckId]: a surviving deck of the same workspace, possibly one of the deleted deck's own sub-decks
     * (they survive). Ids, schedules, history and tags are kept.
     */
    data class MoveTo(val deckId: Long) : DirectCards

    /** Delete them permanently — only after the user explicitly confirmed exactly that. */
    data object Delete : DirectCards
}

/** A deck the deletion removes, with its **stored** parent link (which may be malformed in v9 data). */
data class DeletedDeck(val id: Long, val storedParentId: Long?, val workspaceId: Long)

/** A child of the deleted deck that is re-attached to [toParentId] (null: the top level). */
data class Reparent(val deckId: Long, val fromParentId: Long, val toParentId: Long?)

/**
 * The **precise** preview of a deletion: exactly which decks and cards it removes or moves, the relationships it changes
 * and the dataset it was computed in. The deletion runs only if the same request, recomputed from fresh rows inside
 * its write transaction, gives an **equal** preview — identities, relationships and destination, not only counts.
 */
data class DeckDeletionPreview(
    val kind: DeletionKind,
    val deckId: Long,
    val workspaceId: Long,
    val directCards: DirectCards,
    /** Where the children go ([DeletionKind.KEEP_DESCENDANTS]); null for [DeletionKind.SUBTREE]. */
    val childDestination: ChildDestination?,
    /** The [com.rahmanilab.yamora.data.DatasetGeneration] the preview was computed in. */
    val generation: Long,
    /** Every deck removed: the selected one first, then (for [DeletionKind.SUBTREE]) its subtree in pre-order. */
    val deletedDecks: List<DeletedDeck>,
    /** Cards removed, ascending (their schedules, review history and tag and card links go with them). */
    val deletedCardIds: List<Long>,
    /** The selected deck's own cards moved to [destinationDeckId], ascending. */
    val movedCardIds: List<Long>,
    val destinationDeckId: Long?,
    /** The selected deck's children re-attached per [childDestination], by ascending id ([DeletionKind.KEEP_DESCENDANTS]). */
    val reparented: List<Reparent>,
    /** Cards directly in the selected deck. */
    val directCardCount: Int,
    /** Decks below the selected one (removed for [DeletionKind.SUBTREE], kept otherwise). */
    val descendantDeckCount: Int,
    /** Cards in the decks below the selected one (removed for [DeletionKind.SUBTREE], kept otherwise). */
    val descendantCardCount: Int
)

/** A deletion that can be confirmed ([Ready]), or one that must not happen ([Refused]). */
sealed interface DeletionPlan {
    data class Ready(val preview: DeckDeletionPreview) : DeletionPlan

    /** [deckIds]: the decks that cause the refusal (the surviving decks pointing in, the loop, the destination). */
    data class Refused(val reason: Reason, val deckIds: List<Long> = emptyList()) : DeletionPlan

    enum class Reason {
        UNKNOWN_DECK,

        /**
         * A deck that would survive names a deleted deck as its **stored** parent — a deck of another workspace, or
         * the rest of a loop. Deleting would leave it pointing at a missing deck, so the deletion waits for the B2.3
         * repair. (Another workspace's data is never deleted or changed to make room.)
         */
        SURVIVING_REFERENCE,

        /** Keeping the descendants of a deck that lies on a loop would delete part of the loop: refused. */
        PART_OF_A_LOOP,

        /** The deck has cards of its own and no explicit [DirectCards] choice was made. */
        DIRECT_CARDS_NEED_A_CHOICE,

        /** The destination for the own cards is missing, the deleted deck itself, or in another workspace. */
        INVALID_DESTINATION,

        /**
         * The destination for the children is missing, in another workspace, the deleted deck itself or inside its
         * subtree, or would close a loop through the stored links (B2.5a, R3).
         */
        INVALID_CHILD_DESTINATION
    }
}

/**
 * Plans deck deletions on one snapshot of **stored** rows (B2.2c). Pure: no Room, no Android. The scope is the subtree
 * the hierarchy shows ([DeckForest], equal to the SQL subtree query); the safety rules look at the **stored** parent
 * links, so a deletion never leaves any surviving deck — of any workspace — pointing at a deleted parent. Unrelated
 * malformed data elsewhere never blocks a deletion.
 */
object DeckDeletionPlanner {

    fun plan(
        decks: List<DeckRecord>,
        cardIdsByDeck: Map<Long, List<Long>>,
        deckId: Long,
        kind: DeletionKind,
        directCards: DirectCards,
        generation: Long,
        /** Required for [DeletionKind.KEEP_DESCENDANTS] (no default: R3); ignored for [DeletionKind.SUBTREE]. */
        childDestination: ChildDestination?
    ): DeletionPlan {
        val forest = DeckForest.build(decks)
        require(forest.issues.none { it is HierarchyIssue.DuplicateId }) { "stored deck ids are unique" }
        val target = forest.record(deckId) ?: return DeletionPlan.Refused(DeletionPlan.Reason.UNKNOWN_DECK, listOf(deckId))
        fun cardsOf(id: Long) = cardIdsByDeck[id].orEmpty().sorted()
        fun deleted(id: Long) = forest.record(id)!!.let { DeletedDeck(it.id, it.parentId, it.workspaceId) }
        val own = cardsOf(deckId)
        val descendants = forest.descendantsOf(deckId)
        val descendantCards = descendants.sumOf { cardIdsByDeck[it].orEmpty().size }

        return when (kind) {
            DeletionKind.SUBTREE -> {
                val subtree = forest.subtreeOf(deckId)
                val gone = subtree.toHashSet()
                val pointingIn = decks.filter { it.id !in gone && it.parentId != null && it.parentId in gone }.map { it.id }.sorted()
                if (pointingIn.isNotEmpty()) return DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, pointingIn)
                DeletionPlan.Ready(
                    DeckDeletionPreview(
                        kind, deckId, target.workspaceId, directCards, childDestination = null, generation = generation,
                        deletedDecks = subtree.map(::deleted),
                        deletedCardIds = subtree.flatMap { cardIdsByDeck[it].orEmpty() }.sorted(),
                        movedCardIds = emptyList(), destinationDeckId = null, reparented = emptyList(),
                        directCardCount = own.size, descendantDeckCount = descendants.size, descendantCardCount = descendantCards
                    )
                )
            }

            DeletionKind.KEEP_DESCENDANTS -> {
                forest.issues.filterIsInstance<HierarchyIssue.Cycle>().firstOrNull { deckId in it.members }?.let {
                    return DeletionPlan.Refused(DeletionPlan.Reason.PART_OF_A_LOOP, it.members.sorted())
                }
                // Stored children (a self-link is the deck itself, deleted with it).
                val children = decks.filter { it.parentId == deckId && it.id != deckId }.sortedBy { it.id }
                val foreign = children.filter { it.workspaceId != target.workspaceId }.map { it.id }
                if (foreign.isNotEmpty()) return DeletionPlan.Refused(DeletionPlan.Reason.SURVIVING_REFERENCE, foreign)
                val destination = requireNotNull(childDestination) { "keeping the descendants needs an explicit destination for them (R3)" }
                val newParent: Long? = when (destination) {
                    // The parent the hierarchy shows: the stored one when valid, else the top level.
                    ChildDestination.DeletedDecksParent -> forest.parentOf(deckId)
                    ChildDestination.TopLevel -> null
                    is ChildDestination.Deck -> destination.deckId
                }
                if (!DeckDestinations.childrenMayGoTo(forest, deckId, children.map { it.id }, newParent)) {
                    return DeletionPlan.Refused(DeletionPlan.Reason.INVALID_CHILD_DESTINATION, listOfNotNull(newParent))
                }
                var moved = emptyList<Long>()
                var removedCards = emptyList<Long>()
                var cardsTo: Long? = null
                if (own.isNotEmpty()) {
                    when (directCards) {
                        DirectCards.NoneExpected -> return DeletionPlan.Refused(DeletionPlan.Reason.DIRECT_CARDS_NEED_A_CHOICE)
                        is DirectCards.MoveTo -> {
                            val to = forest.record(directCards.deckId)
                            if (to == null || to.id == deckId || to.workspaceId != target.workspaceId) {
                                return DeletionPlan.Refused(DeletionPlan.Reason.INVALID_DESTINATION, listOf(directCards.deckId))
                            }
                            moved = own
                            cardsTo = to.id
                        }
                        DirectCards.Delete -> removedCards = own
                    }
                }
                DeletionPlan.Ready(
                    DeckDeletionPreview(
                        kind, deckId, target.workspaceId, directCards, childDestination = destination, generation = generation,
                        deletedDecks = listOf(deleted(deckId)),
                        deletedCardIds = removedCards, movedCardIds = moved, destinationDeckId = cardsTo,
                        reparented = children.map { Reparent(it.id, deckId, newParent) },
                        directCardCount = own.size, descendantDeckCount = descendants.size, descendantCardCount = descendantCards
                    )
                )
            }
        }
    }
}
