package com.rahmanilab.yamora.domain.hierarchy

/**
 * Where a deck, or what a deleted deck leaves behind, may be placed (B2.5a; the requirements R2 and R3). Pure and
 * iterative: O(n) for one workspace, at any depth.
 *
 * The lists are what a picker offers. They never replace the checks made when an operation is planned and confirmed
 * ([DeckForest.checkMove] on the **stored** links, inside the write transaction): a list is built from one snapshot,
 * and the data may change before the user picks.
 */
object DeckDestinations {

    /**
     * Every deck of [workspaceId] outside [rootId]'s subtree, in pre-order. These are the valid new parents of [rootId]
     * (a move), and the valid parents of [rootId]'s children when [rootId] is deleted and its sub-decks are kept: a deck
     * inside that subtree would be deleted with it, or would make a child its own descendant.
     *
     * [rootId]'s current parent is included (moving there changes nothing; a picker may mark it).
     */
    fun outsideSubtree(forest: DeckForest, workspaceId: Long, rootId: Long): List<Long> {
        val excluded = forest.subtreeOf(rootId).toHashSet()
        return forest.preOrder(workspaceId).filter { it !in excluded }
    }

    /**
     * Every deck of [workspaceId] except [deckId], in pre-order: where [deckId]'s own cards may go when it is deleted
     * and its sub-decks are kept. Its sub-decks survive, so they are valid destinations too.
     */
    fun allExcept(forest: DeckForest, workspaceId: Long, deckId: Long): List<Long> =
        forest.preOrder(workspaceId).filter { it != deckId }

    /**
     * Whether every child of [deletedId] (as stored in [forest]) may be re-attached to [newParentId] (null: the top
     * level) when [deletedId] is deleted: the parent exists in the same workspace, is not [deletedId] or below it, and
     * no stored link would close a loop. Checked per child with [DeckForest.checkMove].
     */
    fun childrenMayGoTo(forest: DeckForest, deletedId: Long, children: List<Long>, newParentId: Long?): Boolean {
        val deleted = forest.record(deletedId) ?: return false
        if (newParentId != null) {
            val parent = forest.record(newParentId) ?: return false
            if (parent.workspaceId != deleted.workspaceId) return false
            if (newParentId == deletedId || forest.isInSubtree(newParentId, deletedId)) return false
        }
        // Any rejection refuses the whole destination.
        return children.all { child -> forest.checkMove(child, newParentId) !is MoveCheck.Rejected }
    }
}
