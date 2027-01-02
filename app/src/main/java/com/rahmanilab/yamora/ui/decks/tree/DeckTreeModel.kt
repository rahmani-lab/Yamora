package com.rahmanilab.yamora.ui.decks.tree

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.data.repository.directCounts
import com.rahmanilab.yamora.data.repository.subtreeCounts
import com.rahmanilab.yamora.data.repository.toDeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckForest

/**
 * The recursive Decks screen's presentation engine (B2.4a, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §3, §4, §7). Pure Kotlin:
 * no Android, no database; the existing production Decks screen does not use it yet (B2.4b).
 *
 * **One snapshot.** [build] takes the rows of **one** `observeDeckStats(workspace)` emission (each deck's own counts),
 * builds the [DeckForest] (B2.1, iterative, safe on malformed data) and rolls every subtree up once (O(n), B2.2b). No
 * query per deck.
 *
 * **Rows.** [rows] flattens only what is visible — top-level decks (or the children of a focused deck) and the children
 * of expanded decks — with an explicit stack: O(visible rows), no recursion, no traversal per row. A collapsed subtree
 * is never walked. **M2 (row 16): every deck expands inline, at any depth**; only the *indentation* is capped
 * ([FontClass.indentCap]), and rows below the cap carry their level ([DeckRowUi.showsDepthMarker]). The navigation
 * depth is never limited; a deck's focused view still opens by explicit selection (B2.4c).
 *
 * **Counts** are kept apart (§4): [DeckRowUi.subtree] (raw, every card below, what a row shows), [DeckRowUi.direct]
 * (the deck's own cards), learned within both. None depends on exclusions or the daily limit; [EligibilityMark] only
 * says whether the deck takes part in the daily (global) review.
 *
 * Immutable and thread-safe once built.
 */
class DeckTreeModel private constructor(
    val workspaceId: Long,
    private val forest: DeckForest,
    private val direct: Map<Long, DeckCounts>,
    private val subtree: Map<Long, DeckCounts>,
    private val excluded: Set<Long>,
    /** Whether the deck or any deck below it is excluded. */
    private val excludedInSubtree: Map<Long, Boolean>
) {
    /** Number of decks in this workspace. */
    val deckCount: Int get() = forest.size

    operator fun contains(deckId: Long): Boolean = deckId in forest

    /** Decks of this workspace that are excluded from the daily review (as stored: per deck, not inherited). */
    val excludedCount: Int get() = excluded.size

    /** Every deck of this workspace that has sub-decks (what "Expand all" expands), in pre-order. */
    fun parentIds(): List<Long> = forest.preOrder(workspaceId).filter { forest.childrenOf(it).isNotEmpty() }

    /** Whether [deckId] is a top-level deck of this workspace. */
    fun isTopLevel(deckId: Long): Boolean = forest.isRoot(deckId) && forest.record(deckId)?.workspaceId == workspaceId

    /** The forest of this snapshot (for search and paths). */
    fun forest(): DeckForest = forest

    /** Workspace aggregates from the raw counts (§3.2, lines 1–2): unique decks and cards, learned. No eligibility. */
    fun overview(): Overview {
        var cards = 0
        var learned = 0
        for ((_, c) in direct) {
            cards += c.total
            learned += c.learnedCount
        }
        return Overview(deckCount = forest.size, topLevelCount = forest.roots(workspaceId).size, cards = cards, learned = learned)
    }

    data class Overview(val deckCount: Int, val topLevelCount: Int, val cards: Int, val learned: Int)

    /**
     * The visible rows: the top-level decks, or the children of [focus] (B2.4c), and below every deck in [expanded] its
     * children, **at any depth** (M2). The indentation stops growing at [fontClass]'s cap. Rows are grouped by their
     * top-level row ([DeckRowUi.groupId], first/last flags for the group's rounded surface). Unknown or foreign ids in
     * [expanded] are ignored.
     */
    fun rows(expanded: Set<Long>, focus: Long? = null, fontClass: FontClass = FontClass.NORMAL): List<DeckRowUi> {
        val tops = if (focus != null) forest.childrenOf(focus) else forest.roots(workspaceId)
        val cap = fontClass.indentCap
        // The absolute depth of the list's top rows: 0 on the list, the focused deck's depth + 1 in its focused view.
        val base = if (focus != null) (forest.depthOf(focus) ?: 0) + 1 else 0
        val out = ArrayList<DeckRowUi>(tops.size * 2)
        // explicit stack of (deck, level, group); pushed in reverse so siblings come out in order
        val stackIds = ArrayList<Long>()
        val stackLevels = ArrayList<Int>()
        val stackGroups = ArrayList<Long>()
        for (k in tops.indices.reversed()) {
            stackIds += tops[k]; stackLevels += 0; stackGroups += tops[k]
        }
        while (stackIds.isNotEmpty()) {
            val last = stackIds.size - 1
            val id = stackIds.removeAt(last)
            val level = stackLevels.removeAt(last)
            val group = stackGroups.removeAt(last)
            val children = forest.childrenOf(id)
            val lead = when {
                children.isEmpty() -> RowLead.NONE
                id in expanded -> RowLead.COLLAPSE
                else -> RowLead.EXPAND
            }
            out += row(id, level, minOf(level, cap), lead, children.size, group, depth = base + level)
            if (lead == RowLead.COLLAPSE) {
                for (k in children.indices.reversed()) {
                    stackIds += children[k]; stackLevels += level + 1; stackGroups += group
                }
            }
        }
        // first/last of each group
        for (i in out.indices) {
            val first = i == 0 || out[i - 1].groupId != out[i].groupId
            val lastInGroup = i == out.size - 1 || out[i + 1].groupId != out[i].groupId
            if (first || lastInGroup) out[i] = out[i].copy(firstInGroup = first, lastInGroup = lastInGroup)
        }
        return out
    }

    /** One deck as a row on its own (the focus header, a search result). Null for an unknown deck. */
    fun header(deckId: Long): DeckRowUi? {
        if (deckId !in forest) return null
        return row(deckId, 0, 0, RowLead.NONE, forest.childrenOf(deckId).size, deckId, depth = forest.depthOf(deckId) ?: 0)
    }

    /**
     * [expanded] without what this snapshot cannot use: ids that are not decks of this workspace, and decks without
     * sub-decks. Run on load, so deleted decks drop out of the remembered state.
     */
    fun prune(expanded: Set<Long>): Set<Long> =
        expanded.filterTo(LinkedHashSet()) { it in forest && forest.record(it)!!.workspaceId == workspaceId && forest.childrenOf(it).isNotEmpty() }

    private fun row(id: Long, level: Int, indent: Int, lead: RowLead, childCount: Int, group: Long, depth: Int): DeckRowUi {
        val mark = when {
            id in excluded -> EligibilityMark.NOT_IN_DAILY_REVIEW
            excludedInSubtree[id] == true -> EligibilityMark.PARTLY_IN_DAILY_REVIEW
            else -> EligibilityMark.NONE
        }
        return DeckRowUi(
            deckId = id,
            name = forest.record(id)!!.name,
            level = level,
            indent = indent,
            depth = depth,
            lead = lead,
            subtree = subtree[id] ?: DeckCounts(),
            direct = direct[id] ?: DeckCounts(),
            childCount = childCount,
            mark = mark,
            groupId = group
        )
    }

    companion object {
        /**
         * The model of one workspace from one `observeDeckStats` emission ([stats], each deck's own counts) and the
         * current per-deck exclusions ([excluded], as stored: not inherited). Rows of other workspaces are ignored.
         */
        fun build(stats: List<DeckStats>, workspaceId: Long, excluded: Set<Long>): DeckTreeModel {
            val mine = stats.filter { it.languagePairId == workspaceId }
            val forest = DeckForest.build(mine.map { it.toDeckRecord() })
            val direct = mine.associate { it.id to it.directCounts() }
            val sub = subtreeCounts(forest, direct)
            val ex = excluded.filterTo(HashSet()) { it in forest }
            val anyExcluded = forest.rollUp({ it in ex }) { a, b -> a || b }
            return DeckTreeModel(workspaceId, forest, direct, sub, ex, anyExcluded)
        }
    }
}

/** How a row starts: nothing, or an expand or collapse chevron (M2: at any depth; there is no drill-in row any more). */
enum class RowLead { NONE, EXPAND, COLLAPSE }

/**
 * Daily-review eligibility of a deck, for the row's indicator only. Exclusion is stored per deck and is not inherited
 * (B2.4: unchanged). [PARTLY_IN_DAILY_REVIEW]: the deck is included, but some deck below it is excluded.
 */
enum class EligibilityMark { NONE, NOT_IN_DAILY_REVIEW, PARTLY_IN_DAILY_REVIEW }

/**
 * The indentation cap: three steps at normal font sizes, one at ≥ 130 % (M2, row 16: the indentation stops growing
 * there; deeper decks still expand inline and show their level).
 */
enum class FontClass(val indentCap: Int) {
    NORMAL(3),
    LARGE(1);

    companion object {
        fun of(fontScale: Float): FontClass = if (fontScale >= 1.3f) LARGE else NORMAL
    }
}

/**
 * One visible row. [deckId] is the stable key. [level] is the depth below the list's top (the workspace's top level, or
 * the focused deck's children); [indent] is the visual indentation level (capped); [depth] is the deck's absolute depth
 * in the workspace (0: top level), the same in the list and in every focused view (M2).
 */
data class DeckRowUi(
    val deckId: Long,
    val name: String,
    val level: Int,
    val indent: Int,
    val depth: Int,
    val lead: RowLead,
    /** Raw counts of the deck and every deck below it. */
    val subtree: DeckCounts,
    /** Raw counts of the deck's own cards. */
    val direct: DeckCounts,
    val childCount: Int,
    val mark: EligibilityMark,
    val groupId: Long,
    val firstInGroup: Boolean = false,
    val lastInGroup: Boolean = false
) {
    /** Holds cards of its own and sub-decks (the M1 markers show both). */
    val isMixed: Boolean get() = direct.total > 0 && childCount > 0
    val isEmpty: Boolean get() = subtree.total == 0
    val hasChildren: Boolean get() = childCount > 0

    /** The level shown to the user and to TalkBack: 1 for a top-level deck, in the list and in every focused view. */
    val absoluteLevel: Int get() = depth + 1

    /** Below the indentation cap: the indentation no longer shows the depth, so the row shows its level (M2, row 16). */
    val showsDepthMarker: Boolean get() = level > indent
}
