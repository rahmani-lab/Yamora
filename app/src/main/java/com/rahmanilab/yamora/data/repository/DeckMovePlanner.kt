package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck

/**
 * The **precise** preview of moving a deck with its whole subtree (B2.5a, R2): which deck moves, from which parent to
 * which (null: the top level), every deck that moves with it, how many cards they hold, and the dataset it was computed
 * in. The move runs only if the same request, recomputed from fresh rows inside its write transaction, gives an
 * **equal** preview.
 */
data class MovePreview(
    val deckId: Long,
    val workspaceId: Long,
    /** The deck's **stored** parent now (null: the top level). */
    val fromParentId: Long?,
    /** The new parent (null: the top level). */
    val toParentId: Long?,
    /** The deck and every deck below it, in pre-order: they all move with it, their own links unchanged. */
    val subtreeDeckIds: List<Long>,
    /** The cards in the moving subtree (they keep their ids, schedules, history, tags and links). */
    val cardCount: Int,
    /** The [com.rahmanilab.yamora.data.DatasetGeneration] the preview was computed in. */
    val generation: Long
) {
    /** Decks below the moving deck. */
    val subDeckCount: Int get() = subtreeDeckIds.size - 1
}

/** A move that can be confirmed ([Ready]), changes nothing ([Unchanged]), or must not happen ([Refused]). */
sealed interface MovePlan {
    data class Ready(val preview: MovePreview) : MovePlan

    /** The deck already has that parent. */
    data object Unchanged : MovePlan

    data class Refused(val reason: MoveCheck.Reason) : MovePlan
}

/** The outcome of confirming a [MovePreview]. */
sealed interface MoveOutcome {
    /** The deck moved, with its whole subtree, atomically. */
    data object Moved : MoveOutcome

    /** Nothing moved: the data changed since the preview. [now] is the fresh plan, to show again. */
    data class Stale(val now: MovePlan) : MoveOutcome
}

/**
 * Plans deck moves on one snapshot of **stored** rows (B2.5a). Pure: no Room, no Android. Validated by
 * [DeckForest.checkMove] on the stored links: never onto itself or into its own subtree, never into another workspace,
 * never under a missing deck; moving to the top level is a normal move.
 */
object DeckMovePlanner {

    fun plan(decks: List<DeckRecord>, subtreeCardCount: Int, deckId: Long, newParentId: Long?, generation: Long): MovePlan {
        val forest = DeckForest.build(decks)
        require(forest.issues.none { it is HierarchyIssue.DuplicateId }) { "stored deck ids are unique" }
        return when (val check = forest.checkMove(deckId, newParentId)) {
            MoveCheck.Unchanged -> MovePlan.Unchanged
            is MoveCheck.Rejected -> MovePlan.Refused(check.reason)
            MoveCheck.Allowed -> {
                val deck = forest.record(deckId)!!
                MovePlan.Ready(
                    MovePreview(
                        deckId = deckId,
                        workspaceId = deck.workspaceId,
                        fromParentId = deck.parentId,
                        toParentId = newParentId,
                        subtreeDeckIds = forest.subtreeOf(deckId),
                        cardCount = subtreeCardCount,
                        generation = generation
                    )
                )
            }
        }
    }
}
