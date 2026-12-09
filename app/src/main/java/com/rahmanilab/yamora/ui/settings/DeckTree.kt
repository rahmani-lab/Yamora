package com.rahmanilab.yamora.ui.settings

import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.hierarchy.HierarchyIssue
import com.rahmanilab.yamora.domain.hierarchy.SiblingOrder

/** Just what the Study-decks tree needs from a deck. */
data class DeckLite(val id: Long, val name: String, val parentId: Long?, val cardCount: Int = 0)

/** A deck in the tree with its sub-decks and whether it takes part in global review/practice. */
data class DeckNode(
    val id: Long,
    val name: String,
    val included: Boolean,
    val children: List<DeckNode>,
    /** Cards directly in this deck (shown in the export/import pickers). */
    val cardCount: Int = 0
) {
    /** Decks in this subtree, this one included. Computed once from the children's totals: no walk, no recursion. */
    val total: Int = 1 + children.sumOf { it.total }

    /** Decks in this subtree that take part in global review. */
    val active: Int = (if (included) 1 else 0) + children.sumOf { it.active }

    /** This deck and every descendant, in pre-order. Walked iteratively, so any depth is fine. */
    val subtree: List<DeckNode>
        get() {
            val out = ArrayList<DeckNode>(total)
            val stack = ArrayDeque<DeckNode>().apply { addLast(this@DeckNode) }
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                out += node
                for (k in node.children.indices.reversed()) stack.addLast(node.children[k])
            }
            return out
        }

    val subtreeIds: List<Long> get() = subtree.map { it.id }

    /** Everything under (and including) this deck is on. */
    val allOn: Boolean get() = active == total

    /** Some, but not all, of the subtree is on. */
    val partial: Boolean get() = active in 1 until total
}

/** The two roots of the Study-decks card. */
data class StudyDecksTree(val reading: List<DeckNode>, val regular: List<DeckNode>) {
    val readingActive get() = reading.sumOf { it.active }
    val readingTotal get() = reading.sumOf { it.total }
    val regularActive get() = regular.sumOf { it.active }
    val regularTotal get() = regular.sumOf { it.total }
}

/**
 * Builds the deck forest with the hierarchy engine ([DeckForest], B2.2): siblings by name, and **every deck exactly
 * once** at any depth. A deck whose parent is missing (deleted, or in another workspace) or itself becomes a root; a
 * loop of parent links is cut at its lowest id, which becomes a root with the rest of the loop below it (HD-13).
 * Iterative throughout (HD-14).
 *
 * [decks] must hold each id once: they come from the database (where the id is the key) or from a bundle file, which
 * is refused when it repeats a deck id ([com.rahmanilab.yamora.data.backup.hasRepeatedDeckIds]). A repeated id here
 * is a programming error, never silently merged.
 */
fun buildDeckForest(decks: List<DeckLite>, excluded: Set<Long>): List<DeckNode> {
    val forest = DeckForest.build(decks.map { DeckRecord(it.id, it.parentId, workspaceId = 0L, name = it.name) }, SiblingOrder.BY_NAME)
    require(forest.issues.none { it is HierarchyIssue.DuplicateId }) { "repeated deck ids: refuse such data before building a tree" }
    val lite = HashMap<Long, DeckLite>(decks.size * 2).apply { decks.forEach { put(it.id, it) } }
    // Children before parents (reverse pre-order), so each node is built from finished children.
    val nodes = HashMap<Long, DeckNode>(decks.size * 2)
    val order = forest.preOrder()
    for (k in order.indices.reversed()) {
        val id = order[k]
        val deck = lite.getValue(id)
        nodes[id] = DeckNode(id, deck.name, id !in excluded, forest.childrenOf(id).map { nodes.getValue(it) }, deck.cardCount)
    }
    return forest.roots(0L).map { nodes.getValue(it) }
}

/**
 * Splits the forest into Reading (a root deck linked to a book/chapter, with everything under it) and
 * regular decks (all others).
 */
fun buildStudyDecksTree(decks: List<DeckLite>, excluded: Set<Long>, readingDeckIds: Set<Long>): StudyDecksTree {
    val (reading, regular) = buildDeckForest(decks, excluded).partition { it.id in readingDeckIds }
    return StudyDecksTree(reading, regular)
}
