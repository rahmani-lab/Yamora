package com.rahmanilab.yamora.domain.hierarchy

/**
 * The approved **soft** depth warning (`HIERARCHICAL_DECKS_CONSULTATION.md` §11.1, decision 1.10): 64 levels is a
 * point at which an import is *warned about*, not a product limit. Kept apart from [DeckForest] on purpose — the
 * engine itself works at any depth and never refuses or truncates a deep hierarchy.
 */
object DepthAdvisory {

    /** Levels counted from 1 (a top-level deck is level 1). */
    const val SOFT_LEVEL_LIMIT = 64

    /** The [forest] goes deeper than [levelLimit]: its deepest level, and the decks below the limit, in pre-order. */
    data class Advice(val deepestLevel: Int, val levelLimit: Int, val decksBeyond: List<Long>)

    /** An [Advice] when some deck lies deeper than [levelLimit] levels; null otherwise. O(n). */
    fun check(forest: DeckForest, levelLimit: Int = SOFT_LEVEL_LIMIT): Advice? {
        if (forest.maxDepth + 1 <= levelLimit) return null
        val beyond = forest.preOrder().filter { (forest.depthOf(it) ?: 0) + 1 > levelLimit }
        return Advice(forest.maxDepth + 1, levelLimit, beyond)
    }
}
