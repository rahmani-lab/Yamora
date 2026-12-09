package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.hierarchy.DeckForest

/**
 * Card counts of one deck's **own** cards ([DeckStats.directCounts]) or of a deck's whole **subtree** ([subtreeCounts]).
 * The two are kept apart on purpose (B2.2b): a deck's own cards are what "this deck only" covers; its subtree is what a
 * Study session covers by default and what the Decks screen shows.
 *
 * Counts are added, never averaged: a subtree's progress is its learned cards over its cards ([learnedFraction]), so
 * every card weighs the same — not an unweighted average of its decks' percentages.
 */
data class DeckCounts(val total: Int = 0, val newCount: Int = 0, val dueCount: Int = 0, val learnedCount: Int = 0) {

    operator fun plus(other: DeckCounts) = DeckCounts(
        total + other.total, newCount + other.newCount, dueCount + other.dueCount, learnedCount + other.learnedCount
    )

    /** Learned cards over all cards (0 when there are none) — the existing definition of learning progress. */
    val learnedFraction: Float get() = if (total > 0) learnedCount.toFloat() / total else 0f
}

/** The deck's own cards only, as the grouped query counted them. */
fun DeckStats.directCounts() = DeckCounts(total, newCount, dueCount, learnedCount)

/**
 * Every deck's subtree counts: its own counts plus those of every deck below it, at any depth, **as [forest] shows the
 * hierarchy** — the same subtrees the study queue's recursive query covers. One O(n) pass ([DeckForest.rollUp]); [direct]
 * and [forest] must come from the same rows (one query: one snapshot). A deck missing from [direct] counts as empty.
 */
fun subtreeCounts(forest: DeckForest, direct: Map<Long, DeckCounts>): Map<Long, DeckCounts> =
    forest.rollUp({ direct[it] ?: DeckCounts() }) { a, b -> a + b }

/** [subtreeCounts] for the rows of one grouped query (one snapshot), with the forest built from the same rows. */
fun subtreeCounts(stats: List<DeckStats>): Map<Long, DeckCounts> =
    subtreeCounts(DeckForest.build(stats.map { it.toDeckRecord() }), stats.associate { it.id to it.directCounts() })
