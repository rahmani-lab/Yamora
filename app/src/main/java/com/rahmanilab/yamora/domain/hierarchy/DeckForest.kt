package com.rahmanilab.yamora.domain.hierarchy

/**
 * The deck hierarchy of one or more workspaces, built once from flat [DeckRecord]s and then queried (B2.1).
 *
 * **Safe on dirty data.** Stored parent links are never trusted blindly: a self-parent, a missing parent, a parent in
 * another workspace, a loop of parent links and a repeated id are each reported in [issues], and the view treats the
 * affected deck as top-level in its own workspace (a loop is broken at its lowest id). Every deck therefore appears
 * exactly once, no traversal leaves its workspace, and nothing ever loops. The stored data is not changed.
 *
 * **Iterative and linear.** No recursion anywhere (any depth works: a chain of a million decks is fine). [build]
 * costs O(n log n) — the sorting of siblings — and O(n) memory. Afterwards: parent, depth, subtree size and
 * "is in subtree" are O(1); children, descendants and subtree are O(size of the answer); ancestors and paths are
 * O(depth); a [rollUp] over every deck is O(n) in total — no subtree is ever walked twice.
 *
 * **Deterministic.** Siblings, and the top-level decks of each workspace, follow [order] (a total order). The same
 * decks give the same forest whatever order they are supplied in (except which of several records sharing one id is
 * used: the first one). Workspaces follow each other by ascending id in [preOrder].
 *
 * Unknown ids are answered with an empty list, `null` or `false` (a screen may still hold an id that was just
 * deleted).
 *
 * **Immutable and thread-safe once built.** [build] copies its input, so later changes to the caller's collection do
 * not reach the forest ([DeckRecord] is itself immutable). The collections the forest holds and hands out — [issues],
 * [workspaceIds] and a [HierarchyIssue.Cycle]'s members — are read-only at run time: any attempt to change them,
 * from Kotlin or Java, throws [UnsupportedOperationException]. Every query returns a **new** list or map owned by the
 * caller, so whatever the caller does with it cannot change the forest or another caller's answer. All state is
 * written before construction completes and never afterwards, so a forest may be shared between threads freely.
 */
class DeckForest private constructor(
    /** Dense index → record; ids are unique. */
    private val records: Array<DeckRecord>,
    private val indexById: Map<Long, Int>,
    /** Effective parent index, -1 for top level. */
    private val parent: IntArray,
    /** Children of node i, in order: `children[childStart[i] until childStart[i + 1]]`. */
    private val childStart: IntArray,
    private val children: IntArray,
    /** Every node in pre-order (workspaces by ascending id). */
    private val preorder: IntArray,
    /** Position of node i in [preorder]; its subtree is `preorder[position[i] until position[i] + subtreeSize[i]]`. */
    private val position: IntArray,
    private val subtreeSize: IntArray,
    private val depth: IntArray,
    private val rootsByWorkspace: Map<Long, IntArray>,
    /** Every malformation found, by ascending deck id then kind. Empty for a well-formed hierarchy. Read-only. */
    val issues: List<HierarchyIssue>,
    /** The sibling order this forest was built with. */
    val order: SiblingOrder
) {

    /** Number of decks (each id once). */
    val size: Int get() = records.size

    /** No malformation was found. */
    val isWellFormed: Boolean get() = issues.isEmpty()

    /** The workspaces present, ascending. Read-only. */
    val workspaceIds: List<Long> = buildList { addAll(rootsByWorkspace.keys.sorted()) }

    /** The deepest depth in the forest (a top-level deck has depth 0); -1 when empty. */
    val maxDepth: Int = depth.maxOrNull() ?: -1

    operator fun contains(id: Long): Boolean = id in indexById

    fun record(id: Long): DeckRecord? = indexById[id]?.let { records[it] }

    /** The top-level decks of [workspaceId], in [order] (including decks treated as top-level because of an issue). */
    fun roots(workspaceId: Long): List<Long> = rootsByWorkspace[workspaceId]?.map { records[it].id }.orEmpty()

    fun isRoot(id: Long): Boolean = indexById[id]?.let { parent[it] < 0 } ?: false

    /** The parent in this view; null for a top-level or unknown deck (see [isRoot] and [contains]). */
    fun parentOf(id: Long): Long? = indexById[id]?.let { i -> parent[i].takeIf { it >= 0 }?.let { records[it].id } }

    /** Direct children, in [order]. */
    fun childrenOf(id: Long): List<Long> {
        val i = indexById[id] ?: return emptyList()
        return (childStart[i] until childStart[i + 1]).map { records[children[it]].id }
    }

    /** Depth below the top level (top-level = 0); null for an unknown deck. */
    fun depthOf(id: Long): Int? = indexById[id]?.let { depth[it] }

    /** Ancestors, nearest first (parent, grandparent, …, top-level deck). O(depth). */
    fun ancestorsOf(id: Long): List<Long> {
        var i = indexById[id] ?: return emptyList()
        val out = ArrayList<Long>(depth[i])
        while (parent[i] >= 0) {
            i = parent[i]
            out += records[i].id
        }
        return out
    }

    /** The path from the top-level deck down to [id] inclusive (ids); empty for an unknown deck. O(depth). */
    fun pathOf(id: Long): List<Long> = if (id in indexById) ancestorsOf(id).asReversed() + id else emptyList()

    /** The names along [pathOf]; with duplicate names, ids (not this) identify the decks. */
    fun pathNamesOf(id: Long): List<String> = pathOf(id).map { record(it)!!.name }

    /** [id] and every deck below it, in pre-order (a deck before its children, siblings in [order]). */
    fun subtreeOf(id: Long): List<Long> {
        val i = indexById[id] ?: return emptyList()
        val from = position[i]
        return (from until from + subtreeSize[i]).map { records[preorder[it]].id }
    }

    /** Every deck below [id], in pre-order (without [id]). */
    fun descendantsOf(id: Long): List<Long> = subtreeOf(id).drop(1)

    /** How many decks [subtreeOf] holds; 0 for an unknown deck. O(1). */
    fun subtreeSizeOf(id: Long): Int = indexById[id]?.let { subtreeSize[it] } ?: 0

    /** Whether [id] is [rootId] or below it. O(1). Never true across workspaces. */
    fun isInSubtree(id: Long, rootId: Long): Boolean {
        val i = indexById[id] ?: return false
        val r = indexById[rootId] ?: return false
        return position[i] >= position[r] && position[i] < position[r] + subtreeSize[r]
    }

    /** The decks an operation on [id] covers: the deck alone, or its whole subtree. */
    fun decksIn(id: Long, scope: DeckScope): List<Long> = when (scope) {
        DeckScope.DIRECT -> if (id in indexById) listOf(id) else emptyList()
        DeckScope.SUBTREE -> subtreeOf(id)
    }

    /** Every deck of [workspaceId] in pre-order; every deck of every workspace when null. */
    fun preOrder(workspaceId: Long? = null): List<Long> =
        preorder.filter { workspaceId == null || records[it].workspaceId == workspaceId }.map { records[it].id }

    /**
     * [workspaceId]'s decks in [preOrder] order, with each deck's parent as a position in that same order (-1 for a
     * top-level deck): one pass, no per-deck lookup or boxing. For indexes built over a whole workspace (B2.4d search).
     */
    fun preOrderView(workspaceId: Long): PreOrderView {
        val at = IntArray(records.size) { -1 }
        val picked = ArrayList<DeckRecord>()
        val parents = ArrayList<Int>()
        var count = 0
        for (i in preorder) {
            if (records[i].workspaceId != workspaceId) continue
            at[i] = count++
            picked += records[i]
            parents += if (parent[i] >= 0) at[parent[i]] else -1 // a parent precedes its children in pre-order
        }
        return PreOrderView(picked, parents.toIntArray())
    }

    /** See [preOrderView]. [parentPosition] is -1 for a top-level deck (in this view). */
    class PreOrderView(val records: List<DeckRecord>, val parentPosition: IntArray)

    /**
     * Bottom-up aggregation over every subtree in one O(n) pass: each deck's value is [own] of the deck combined
     * (with [combine]) with the values of its children, so a deck holding cards *and* sub-decks counts both. Use it
     * for subtree card counts, due/new totals, sizes…
     *
     * The callbacks run synchronously on the calling thread, and the forest keeps none of the values:
     * * [own] is called exactly once per deck. If [combine] mutates values, [own] must return a **new** object for
     *   each deck, never one shared between decks.
     * * [combine] is called once per parent–child link as `combine(accumulator, childTotal)`. The accumulator starts
     *   as [own] of the parent, and the children follow in sibling order. [combine] may mutate and return its
     *   **first** argument, but must not mutate its **second**: each child's total is also an entry of the result.
     * * For a result that does not depend on the sibling order, [combine] should be associative and commutative
     *   (sum, maximum, set union, …). With immutable values such as numbers, none of this needs any care.
     *
     * The result is a new map owned by the caller, holding every deck in [preOrder] order.
     */
    fun <T> rollUp(own: (deckId: Long) -> T, combine: (T, T) -> T): Map<Long, T> {
        @Suppress("UNCHECKED_CAST")
        val value = arrayOfNulls<Any?>(records.size) as Array<T>
        for (k in preorder.indices.reversed()) { // children come after their parent in pre-order
            val i = preorder[k]
            var v = own(records[i].id)
            for (c in childStart[i] until childStart[i + 1]) v = combine(v, value[children[c]])
            value[i] = v
        }
        val out = LinkedHashMap<Long, T>(records.size * 2)
        for (i in preorder) out[records[i].id] = value[i]
        return out
    }

    /** [rollUp] for the common case of summing a number per deck. */
    fun subtreeTotals(own: (deckId: Long) -> Long): Map<Long, Long> = rollUp(own) { a, b -> a + b }

    /**
     * The decks of [workspaceId] whose path of names is [names] (top-level first). Names are not unique, so there may
     * be several matches — all are returned, in pre-order — or none. Exact comparison unless [ignoreCase].
     */
    fun resolvePath(workspaceId: Long, names: List<String>, ignoreCase: Boolean = false): List<Long> {
        if (names.isEmpty()) return emptyList()
        var level: List<Int> = rootsByWorkspace[workspaceId]?.filter { records[it].name.equals(names[0], ignoreCase) }.orEmpty()
        for (k in 1 until names.size) {
            if (level.isEmpty()) break
            val next = ArrayList<Int>()
            for (i in level) {
                for (c in childStart[i] until childStart[i + 1]) {
                    val child = children[c]
                    if (records[child].name.equals(names[k], ignoreCase)) next += child
                }
            }
            level = next
        }
        return level.map { records[it].id }
    }

    /**
     * Whether [deckId] may be moved under [newParentId] (null = to the top level). Checked against the **stored**
     * parent links, so a move is rejected exactly when it would make the stored data loop, even where the data is
     * already malformed elsewhere; and never across workspaces. O(depth of the new parent).
     */
    fun checkMove(deckId: Long, newParentId: Long?): MoveCheck {
        val d = indexById[deckId] ?: return MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_DECK)
        val current = records[d].parentId
        if (newParentId == null) return if (current == null) MoveCheck.Unchanged else MoveCheck.Allowed
        if (newParentId == deckId) return MoveCheck.Rejected(MoveCheck.Reason.ONTO_ITSELF)
        val p = indexById[newParentId] ?: return MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_PARENT)
        if (records[p].workspaceId != records[d].workspaceId) return MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE)
        if (current == newParentId) return MoveCheck.Unchanged
        // Follow the stored parent links up from the new parent: reaching the deck means the move closes a loop.
        val seen = HashSet<Int>()
        var x: Int? = p
        while (x != null && seen.add(x)) {
            if (x == d) return MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE)
            x = records[x].parentId?.let { indexById[it] }
        }
        return MoveCheck.Allowed
    }

    companion object {

        /**
         * Builds the forest of [decks] (any number of workspaces), ordering siblings by [order].
         *
         * A repeated id is reported as [HierarchyIssue.DuplicateId] and only its first record is used. That choice
         * exists so a **diagnostic** view can always be built; it is not a policy for user data. Code that brings
         * decks in from outside (import, restore, merge) must reject repeated ids, or resolve them explicitly and
         * visibly, before relying on a forest — never let this first-wins rule deduplicate them silently.
         */
        fun build(decks: Collection<DeckRecord>, order: SiblingOrder = SiblingOrder.NEWEST_FIRST): DeckForest {
            val issues = ArrayList<HierarchyIssue>()

            // 1. One record per id (the first); repeats are reported, never merged.
            val indexById = HashMap<Long, Int>(decks.size * 2)
            val list = ArrayList<DeckRecord>(decks.size)
            val occurrences = HashMap<Long, Int>()
            for (deck in decks) {
                if (indexById.putIfAbsent(deck.id, list.size) == null) list += deck
                else occurrences[deck.id] = (occurrences[deck.id] ?: 1) + 1
            }
            occurrences.forEach { (id, count) -> issues += HierarchyIssue.DuplicateId(id, count) }
            val records = list.toTypedArray()
            val n = records.size

            // 2. Parent links that can be followed: same workspace, existing, not itself.
            val parent = IntArray(n) { -1 }
            for (i in 0 until n) {
                val deck = records[i]
                val p = deck.parentId ?: continue
                val j = indexById[p]
                when {
                    p == deck.id -> issues += HierarchyIssue.SelfParent(deck.id)
                    j == null -> issues += HierarchyIssue.MissingParent(deck.id, p)
                    records[j].workspaceId != deck.workspaceId ->
                        issues += HierarchyIssue.CrossWorkspaceParent(deck.id, p, deck.workspaceId, records[j].workspaceId)
                    else -> parent[i] = j
                }
            }

            // 3. Loops: each node has at most one parent, so walking up from every unvisited node finds every loop in
            //    O(n) overall. A loop is broken at its lowest id (that deck becomes top-level in the view).
            val state = ByteArray(n) // 0 new, 1 on the current walk, 2 done
            val walk = IntArray(n)
            for (start in 0 until n) {
                if (state[start] != 0.toByte()) continue
                var length = 0
                var x = start
                while (x >= 0 && state[x] == 0.toByte()) {
                    state[x] = 1
                    walk[length++] = x
                    x = parent[x]
                }
                if (x >= 0 && state[x] == 1.toByte()) {
                    var lowest = x
                    var y = parent[x]
                    while (y != x) {
                        if (records[y].id < records[lowest].id) lowest = y
                        y = parent[y]
                    }
                    val members = buildList { // read-only: the issue is shared by every caller of `issues`
                        var z = lowest
                        do {
                            add(records[z].id)
                            z = parent[z]
                        } while (z != lowest)
                    }
                    issues += HierarchyIssue.Cycle(members)
                    parent[lowest] = -1
                }
                for (k in 0 until length) state[walk[k]] = 2
            }

            // 4. Children lists (CSR) and top-level decks per workspace, each in the sibling order.
            val comparator = order.comparator
            val byOrder = Comparator<Int> { a, b -> comparator.compare(records[a], records[b]) }
            val childCount = IntArray(n + 1)
            for (i in 0 until n) if (parent[i] >= 0) childCount[parent[i]]++
            val childStart = IntArray(n + 1)
            for (i in 0 until n) childStart[i + 1] = childStart[i] + childCount[i]
            val fill = childStart.copyOf()
            val childArray = IntArray(childStart[n])
            val rootLists = HashMap<Long, ArrayList<Int>>()
            for (i in 0 until n) {
                val p = parent[i]
                if (p >= 0) childArray[fill[p]++] = i else rootLists.getOrPut(records[i].workspaceId) { ArrayList() } += i
            }
            for (i in 0 until n) {
                val from = childStart[i]
                val to = childStart[i + 1]
                if (to - from > 1) {
                    val sorted = (from until to).map { childArray[it] }.sortedWith(byOrder)
                    for (k in sorted.indices) childArray[from + k] = sorted[k]
                }
            }
            val rootsByWorkspace = rootLists.mapValues { (_, roots) -> roots.sortedWith(byOrder).toIntArray() }

            // 5. One iterative depth-first pass: pre-order, depths; then subtree sizes bottom-up.
            val preorder = IntArray(n)
            val position = IntArray(n)
            val depth = IntArray(n)
            val stack = IntArray(n)
            var filled = 0
            for (workspace in rootsByWorkspace.keys.sorted()) {
                val roots = rootsByWorkspace.getValue(workspace)
                var top = 0
                for (k in roots.indices.reversed()) stack[top++] = roots[k]
                while (top > 0) {
                    val i = stack[--top]
                    position[i] = filled
                    preorder[filled++] = i
                    for (c in childStart[i + 1] - 1 downTo childStart[i]) {
                        val child = childArray[c]
                        depth[child] = depth[i] + 1
                        stack[top++] = child
                    }
                }
            }
            check(filled == n) { "internal error: $filled of $n decks reached" } // impossible: every chain ends at a root
            val subtreeSize = IntArray(n) { 1 }
            for (k in n - 1 downTo 0) {
                val i = preorder[k]
                if (parent[i] >= 0) subtreeSize[parent[i]] += subtreeSize[i]
            }

            val sortedIssues = buildList { addAll(issues.sortedWith(compareBy<HierarchyIssue> { it.deckId }.thenBy { it::class.simpleName })) }
            return DeckForest(
                records, indexById, parent, childStart, childArray, preorder, position, subtreeSize, depth,
                rootsByWorkspace, sortedIssues, order
            )
        }
    }
}
