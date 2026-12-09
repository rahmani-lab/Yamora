package com.rahmanilab.yamora.data.repository

import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck

/** The outcome of confirming a [DeckDeletionPreview]. */
sealed interface DeletionOutcome {
    /** Everything in the preview happened, atomically. */
    data object Done : DeletionOutcome

    /**
     * Nothing happened: the data changed since the preview — other decks or cards, other relationships, another
     * dataset — so the confirmation no longer describes what would be deleted. [now] is the fresh plan, to show again.
     */
    data class Stale(val now: DeletionPlan) : DeletionOutcome
}

/**
 * **Hierarchy-aware deck operations (B2.2c)**: deletion of a whole subtree, deletion that keeps the descendants (with an
 * explicit choice for the deck's own cards), and moving a deck. Each runs in **one** write transaction that starts with
 * the dataset check ([DatasetGeneration.checkCaller]) and recomputes the operation from fresh rows, so a stale screen,
 * a concurrent change or a restore can never make it do something other than what was previewed and confirmed. A
 * failure part-way rolls everything back.
 *
 * Operations are serialised by the database's write lock; they are not bulk operations, so they do not take the
 * [com.rahmanilab.yamora.data.DataOperations] slot — a deletion that waited behind an import or a merge revalidates
 * against what that operation committed, and is reported [DeletionOutcome.Stale] if it changed anything relevant.
 */
class DeckOperations(private val db: YamoraDatabase) {

    private val deckDao get() = db.deckDao()
    private val cardDao get() = db.cardDao()

    /** Plans on the rows as they are now; call inside a transaction (one snapshot). */
    private suspend fun planNow(deckId: Long, kind: DeletionKind, directCards: DirectCards, generation: Long): DeletionPlan {
        // Every deck (all workspaces: the safety rules look at every stored link pointing in) and the cards of the
        // deck's subtree — the recursive query gives the same subtree as the planner's engine.
        val decks = deckDao.getAll().map { it.toDeckRecord() }
        val cards = cardDao.cardsInSubtree(deckId).groupBy({ it.deckId }, { it.id })
        return DeckDeletionPlanner.plan(decks, cards, deckId, kind, directCards, generation)
    }

    /** The preview of deleting [deckId] and its whole subtree, at any depth (read as one snapshot). */
    suspend fun previewSubtreeDeletion(deckId: Long): DeletionPlan = db.withTransaction {
        planNow(deckId, DeletionKind.SUBTREE, DirectCards.NoneExpected, DatasetGeneration.current())
    }

    /**
     * The preview of deleting [deckId] only: its children move up to its parent (the top level when it has none in
     * the hierarchy), and its own cards are handled as [directCards] says — refused when it has cards and the choice is
     * [DirectCards.NoneExpected].
     */
    suspend fun previewDeletionKeepingDescendants(deckId: Long, directCards: DirectCards): DeletionPlan = db.withTransaction {
        planNow(deckId, DeletionKind.KEEP_DESCENDANTS, directCards, DatasetGeneration.current())
    }

    /**
     * Carries out exactly [preview], atomically, or nothing. Inside the write transaction: the dataset check, then the
     * same plan recomputed from fresh rows must equal [preview] (decks, cards, links, destination — not just counts);
     * otherwise [DeletionOutcome.Stale] and nothing is written. Afterwards no more decks may point at a missing parent
     * than before (checked before the commit; a violation rolls back).
     */
    suspend fun delete(preview: DeckDeletionPreview): DeletionOutcome = db.withTransaction {
        DatasetGeneration.checkCaller()
        val fresh = planNow(preview.deckId, preview.kind, preview.directCards, DatasetGeneration.current())
        if (fresh !is DeletionPlan.Ready || fresh.preview != preview) return@withTransaction DeletionOutcome.Stale(fresh)

        val missingBefore = deckDao.countMissingParents()
        when (preview.kind) {
            DeletionKind.SUBTREE -> {
                // Children before parents, each row once; cards, schedules, history and links cascade.
                for (deck in preview.deletedDecks.asReversed()) {
                    check(deckDao.deleteById(deck.id) == 1) { "deck ${deck.id} vanished inside the transaction" }
                }
            }
            DeletionKind.KEEP_DESCENDANTS -> {
                preview.destinationDeckId?.let { to ->
                    check(cardDao.moveAllCards(preview.deckId, to) == preview.movedCardIds.size) { "the cards to move changed" }
                }
                val parent = preview.reparented.firstOrNull()?.toParentId
                check(deckDao.reparentChildren(preview.deckId, parent, preview.workspaceId) == preview.reparented.size) { "the children changed" }
                // The own cards left (only with DirectCards.Delete) cascade with the deck row.
                check(deckDao.deleteById(preview.deckId) == 1) { "deck ${preview.deckId} vanished inside the transaction" }
            }
        }
        check(deckDao.countMissingParents() <= missingBefore) { "a deletion must never leave a deck pointing at a missing parent" }
        DeletionOutcome.Done
    }

    /**
     * Moves [deckId] under [newParentId] (null: the top level), validated against the **stored** links read inside the
     * write transaction ([DeckForest.checkMove]): never into its own subtree, never onto itself, never into another
     * workspace, never under a missing deck. Two moves racing to form a loop are serialised by the write lock, so the
     * second sees the first and is rejected. Not offered by the UI yet (B2.5).
     */
    suspend fun moveDeck(deckId: Long, newParentId: Long?): MoveCheck = db.withTransaction {
        DatasetGeneration.checkCaller()
        val check = DeckForest.build(deckDao.getAll().map { it.toDeckRecord() }).checkMove(deckId, newParentId)
        if (check == MoveCheck.Allowed) check(deckDao.setParent(deckId, newParentId) == 1) { "deck $deckId vanished" }
        check
    }
}
