package com.rahmanilab.yamora.domain.decks

import com.rahmanilab.yamora.domain.hierarchy.DeckForest

/**
 * The sibling-name check of decision 1.7 (B2.5a): a new, renamed or moved deck **should** have a name its new
 * siblings do not already use. It only warns. There is no database constraint, and nothing is ever renamed, merged or
 * refused because of a name: legacy duplicates stay, told apart by their identity and path.
 *
 * Names are compared as deck search compares them ([DeckSearchNormalizer]: letter case, the Arabic and Persian forms of
 * yeh and kaf, the zero-width non-joiner, surrounding spaces), so "Unit 1" and "unit 1" count as the same name.
 */
object DeckSiblingNames {

    /**
     * Whether a deck named [name] under [parentId] (null: the top level of [workspaceId]) would share its name with a
     * sibling other than [ignoreDeckId] (the deck itself, when it is renamed or moved). Blank names never conflict.
     */
    fun isTaken(forest: DeckForest, workspaceId: Long, parentId: Long?, name: String, ignoreDeckId: Long? = null): Boolean {
        val wanted = key(name)
        if (wanted.isEmpty()) return false
        val siblings = if (parentId == null) forest.roots(workspaceId) else forest.childrenOf(parentId)
        return siblings.any { id ->
            id != ignoreDeckId && forest.record(id)?.let { key(it.name) == wanted } == true
        }
    }

    /**
     * The names among [movingIds] that their new siblings under [parentId] already use (for a re-parenting preview).
     * [leavingId] (the deck being deleted, when its children move up to its parent) is not counted as a sibling.
     */
    fun conflicts(forest: DeckForest, workspaceId: Long, parentId: Long?, movingIds: List<Long>, leavingId: Long? = null): List<String> {
        val moving = movingIds.toHashSet()
        val siblings = (if (parentId == null) forest.roots(workspaceId) else forest.childrenOf(parentId))
            .filter { it !in moving && it != leavingId }
        val taken = siblings.mapNotNullTo(HashSet()) { id -> forest.record(id)?.let { key(it.name) } }
        return movingIds.mapNotNull { id -> forest.record(id)?.name?.takeIf { key(it).isNotEmpty() && key(it) in taken } }
    }

    /**
     * The key two deck names are compared by: as deck search compares them (case, the Arabic and Persian forms of kaf
     * and yeh, the zero-width non-joiner, surrounding spaces). Shared with the import planner (B2.6).
     */
    fun key(name: String): String = DeckSearchNormalizer.normalize(name.trim()).text.trim()
}
