package com.rahmanilab.yamora.domain.decks.reference

// Frozen copy of the B2.4a implementation (as merged in PR #62, unchanged through B2.4c), kept only as the reference
// for DeckSearchEquivalenceTest: the optimized index (B2.4d, decision S-5) must give identical answers.

import com.rahmanilab.yamora.domain.hierarchy.DeckForest

/**
 * Deck search over one workspace, at every depth (B2.4a, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §7).
 *
 * **Memory is linear.** Each deck keeps only its own normalized name ([ReferenceDeckSearchNormalizer]) and its parent position.
 * No path is ever materialized for the index: storing every deck's full path would be quadratic in the depth.
 *
 * **Matching.** The query is split into normalized terms. A deck matches when its **own** name contains at least one
 * term, and every term is contained in its own name **or in an ancestor's**. So "unit 1 vocab" finds *… › Unit 1 ›
 * Vocabulary*, and a term matched only by an ancestor never makes every descendant a result on its own. Evaluated in
 * one iterative pre-order pass that carries the ancestors' matched terms as a bit mask: O(n · terms), no recursion.
 * Up to 64 distinct terms are used; further terms are ignored.
 *
 * **Results** are every match, in pre-order (a deck before its sub-decks, siblings in the forest's order): deterministic
 * and never truncated. [ReferenceDeckSearchResult.page] hands them out in pages for lazy rendering.
 *
 * **Paths** are built only on request: [displayPath] in constant size (first › … › grandparent › parent), [fullPath] in
 * O(depth) for one deck.
 *
 * **Legacy duplicates.** Siblings with identical names (decision 1.7) get a deterministic [duplicateOrdinal] by
 * (createdAt, id). Names and ids are never changed.
 *
 * Immutable once built; built from one forest snapshot. Unknown ids are answered with empty values.
 */
class ReferenceDeckSearchIndex private constructor(
    val workspaceId: Long,
    private val ids: LongArray,              // position (pre-order) -> deck id
    private val parent: IntArray,            // position -> parent position, -1 for a top-level deck
    private val rootPos: IntArray,           // position -> position of its top-level deck
    private val depth: IntArray,
    private val names: Array<String>,
    private val normalized: Array<ReferenceDeckSearchNormalizer.Normalized>,
    private val ordinal: IntArray,           // 1-based ordinal among identical siblings, 0 when unique
    private val ordinalOf: IntArray,         // size of that group, 0 when unique
    private val position: HashMap<Long, Int>
) {
    /** Number of decks indexed. */
    val size: Int get() = ids.size

    operator fun contains(deckId: Long): Boolean = deckId in position

    /** Every deck of the workspace whose name and path match [query]; empty for a blank query. */
    fun search(query: String): ReferenceDeckSearchResult {
        val terms = ReferenceDeckSearchNormalizer.terms(query).take(64)
        if (terms.isEmpty() || ids.isEmpty()) return ReferenceDeckSearchResult(query, terms, LongArray(0))
        val all = if (terms.size == 64) -1L else (1L shl terms.size) - 1
        val inherited = LongArray(ids.size) // terms matched by the ancestors of each position
        val ownMask = LongArray(ids.size)
        val hits = ReferenceLongArrayBuilder()
        for (p in ids.indices) { // pre-order: a parent's masks are final before its children are reached
            val text = normalized[p].text
            var own = 0L
            for (k in terms.indices) if (text.contains(terms[k])) own = own or (1L shl k)
            ownMask[p] = own
            val fromAbove = if (parent[p] >= 0) inherited[parent[p]] or ownMask[parent[p]] else 0L
            inherited[p] = fromAbove
            if (own != 0L && (own or fromAbove) == all) hits.add(ids[p])
        }
        return ReferenceDeckSearchResult(query, terms, hits.toArray())
    }

    /** The deck's own name as displayed. */
    fun name(deckId: Long): String = position[deckId]?.let { names[it] }.orEmpty()

    /**
     * Ranges of the **original** name to emphasise for [terms] (from [ReferenceDeckSearchResult.terms]): every occurrence of every
     * term in the deck's own name, merged and sorted.
     */
    fun highlights(deckId: Long, terms: List<String>): List<IntRange> {
        val p = position[deckId] ?: return emptyList()
        val norm = normalized[p]
        val raw = ArrayList<IntRange>()
        for (term in terms) {
            if (term.isEmpty()) continue
            var from = norm.text.indexOf(term)
            while (from >= 0) {
                raw += norm.originalRange(from, from + term.length, names[p].length)
                from = norm.text.indexOf(term, from + 1)
            }
        }
        if (raw.isEmpty()) return raw
        raw.sortBy { it.first }
        val merged = ArrayList<IntRange>()
        var cur = raw[0]
        for (r in raw.drop(1)) cur = if (r.first <= cur.last + 1) cur.first..maxOf(cur.last, r.last) else { merged += cur; r }
        merged += cur
        return merged
    }

    /** The deck's ancestors for a result row, in constant size: see [DisplayPath]. */
    fun displayPath(deckId: Long): DisplayPath {
        val p = position[deckId] ?: return DisplayPath.EMPTY
        val par = parent[p]
        if (par < 0) return DisplayPath.EMPTY
        val gp = parent[par]
        if (gp < 0) return DisplayPath(listOf(names[par]), elided = false)
        val root = rootPos[p]
        if (gp == root) return DisplayPath(listOf(names[root], names[par]), elided = false)
        val elided = parent[gp] != root
        return DisplayPath(listOf(names[root], names[gp], names[par]), elided)
    }

    /** Every ancestor's name, top-level first, then the deck's own. O(depth). Empty for an unknown deck. */
    fun fullPath(deckId: Long): List<String> {
        var p = position[deckId] ?: return emptyList()
        val out = ArrayList<String>(depth[p] + 1)
        while (p >= 0) {
            out += names[p]
            p = parent[p]
        }
        out.reverse()
        return out
    }

    /** Depth below the top level; -1 for an unknown deck. */
    fun depthOf(deckId: Long): Int = position[deckId]?.let { depth[it] } ?: -1

    /** For a deck with identically named siblings: its 1-based place among them by (createdAt, id), and how many. */
    fun duplicateOrdinal(deckId: Long): Ordinal? {
        val p = position[deckId] ?: return null
        return if (ordinalOf[p] > 1) Ordinal(ordinal[p], ordinalOf[p]) else null
    }

    data class Ordinal(val position: Int, val of: Int)

    /**
     * A result row's path, in constant size: the top-level deck, then — when there are more levels in between —
     * an elision, then the grandparent and the parent. The deck itself is not included. [elided] marks the gap after
     * the first segment ("first › … › grandparent › parent").
     */
    data class DisplayPath(val segments: List<String>, val elided: Boolean) {
        companion object {
            val EMPTY = DisplayPath(emptyList(), false)
        }
    }

    companion object {
        /** Indexes every deck of [workspaceId] in [forest]. O(n) after the forest is built. */
        fun build(forest: DeckForest, workspaceId: Long): ReferenceDeckSearchIndex {
            val order = forest.preOrder(workspaceId)
            val n = order.size
            val ids = LongArray(n)
            val position = HashMap<Long, Int>(n * 2)
            for ((p, id) in order.withIndex()) {
                ids[p] = id
                position[id] = p
            }
            val parent = IntArray(n)
            val rootPos = IntArray(n)
            val depth = IntArray(n)
            val names = Array(n) { "" }
            val created = LongArray(n)
            for (p in 0 until n) {
                val rec = forest.record(ids[p])!!
                names[p] = rec.name
                created[p] = rec.createdAt
                val par = forest.parentOf(ids[p])?.let { position[it] } ?: -1
                parent[p] = par
                rootPos[p] = if (par < 0) p else rootPos[par] // the parent precedes in pre-order
                depth[p] = if (par < 0) 0 else depth[par] + 1
            }
            val normalized = Array(n) { ReferenceDeckSearchNormalizer.normalize(names[it]) }
            // identical sibling names: deterministic ordinal by (createdAt, id)
            val ordinal = IntArray(n)
            val ordinalOf = IntArray(n)
            val groups = HashMap<Pair<Int, String>, MutableList<Int>>()
            for (p in 0 until n) groups.getOrPut(parent[p] to names[p]) { ArrayList(1) }.add(p)
            for (members in groups.values) {
                if (members.size < 2) continue
                members.sortWith(compareBy<Int> { created[it] }.thenBy { ids[it] })
                members.forEachIndexed { i, p -> ordinal[p] = i + 1; ordinalOf[p] = members.size }
            }
            return ReferenceDeckSearchIndex(workspaceId, ids, parent, rootPos, depth, names, normalized, ordinal, ordinalOf, position)
        }
    }
}

/**
 * Every deck matching one query, in pre-order: never truncated. [count] is exact; [page] serves lazy rendering
 * ("Show more"): the first page is the initial rendering limit, not a cap on what can be reached.
 */
class ReferenceDeckSearchResult internal constructor(
    val query: String,
    /** The normalized terms used (for highlighting). */
    val terms: List<String>,
    private val matches: LongArray
) {
    val count: Int get() = matches.size

    fun isEmpty(): Boolean = matches.isEmpty()

    /** Matches `[from, from + size)`, clipped to [count]. */
    fun page(from: Int, size: Int = PAGE_SIZE): List<Long> {
        if (from >= matches.size || size <= 0) return emptyList()
        val to = minOf(matches.size, from + size)
        return (from until to).map { matches[it] }
    }

    /** All matching ids, in order. A copy. */
    fun ids(): LongArray = matches.copyOf()

    companion object {
        /** The initial rendering page (owner, 2026-12-12): a rendering limit, not a cap. */
        const val PAGE_SIZE = 200
    }
}

private class ReferenceLongArrayBuilder {
    private var a = LongArray(16)
    private var n = 0
    fun add(v: Long) {
        if (n == a.size) a = a.copyOf(a.size * 2)
        a[n++] = v
    }
    fun toArray(): LongArray = a.copyOf(n)
}
