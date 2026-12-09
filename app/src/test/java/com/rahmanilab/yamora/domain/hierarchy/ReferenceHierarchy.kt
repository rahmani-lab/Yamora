package com.rahmanilab.yamora.domain.hierarchy

/**
 * A deliberately naive, obviously-correct model of the hierarchy rules, written independently of [DeckForest] and
 * used only to check it on generated data (B2.1). It works straight from the definitions — "the ancestors of a deck
 * are its parent, its parent's parent, …", "a descendant is a deck that has this one among its ancestors" — with
 * quadratic costs and small recursion, which is fine for the few dozen decks per generated case.
 */
class ReferenceHierarchy(input: List<DeckRecord>, private val order: SiblingOrder) {

    /** One record per id: the first. */
    val decks: List<DeckRecord> = input.distinctBy { it.id }
    private val byId = decks.associateBy { it.id }

    /** The stored parent when it may be followed: it exists, is another deck, and is in the same workspace. */
    private fun followable(deck: DeckRecord): DeckRecord? {
        val p = deck.parentId ?: return null
        if (p == deck.id) return null
        return byId[p]?.takeIf { it.workspaceId == deck.workspaceId }
    }

    /** The decks of the loop [deck] lies on (following followable parents), or null when it lies on none. */
    fun loopOf(deck: DeckRecord): Set<Long>? {
        val seen = LinkedHashSet<Long>()
        var x: DeckRecord? = followable(deck)
        while (x != null && seen.add(x.id)) {
            if (x.id == deck.id) return seen
            x = followable(x)
        }
        return null
    }

    /** The parent in the view: the followable parent, except for the lowest-id deck of a loop. */
    private val parentCache = HashMap<Long, Long?>()

    fun parentOf(id: Long): Long? = if (id in parentCache) parentCache[id] else {
        val deck = byId[id]
        val loop = deck?.let(::loopOf)
        val p = if (deck == null || (loop != null && loop.min() == id)) null else followable(deck)?.id
        parentCache[id] = p
        p
    }

    private val ancestorCache = HashMap<Long, List<Long>>()

    fun ancestorsOf(id: Long): List<Long> = ancestorCache.getOrPut(id) {
        val out = ArrayList<Long>()
        var x = parentOf(id)
        while (x != null) {
            check(out.size <= decks.size) { "the view itself loops at $id" }
            out += x
            x = parentOf(x)
        }
        out
    }

    private val childrenCache = HashMap<Long, List<Long>>()

    fun childrenOf(id: Long): List<Long> = childrenCache.getOrPut(id) {
        decks.filter { parentOf(it.id) == id && it.id != id }.sortedWith(order.comparator).map { it.id }
    }

    fun roots(workspace: Long): List<Long> =
        decks.filter { it.workspaceId == workspace && parentOf(it.id) == null }.sortedWith(order.comparator).map { it.id }

    fun workspaces(): List<Long> = decks.map { it.workspaceId }.distinct().sorted()

    /** Pre-order by plain recursion (fine at these sizes). */
    fun preOrderFrom(id: Long): List<Long> = listOf(id) + childrenOf(id).flatMap { preOrderFrom(it) }

    fun preOrder(workspace: Long): List<Long> = roots(workspace).flatMap { preOrderFrom(it) }

    fun preOrder(): List<Long> = workspaces().flatMap { preOrder(it) }

    private val descendantsCache = HashMap<Long, Set<Long>>()

    fun descendantsOf(id: Long): Set<Long> = descendantsCache.getOrPut(id) { decks.filter { id in ancestorsOf(it.id) }.map { it.id }.toSet() }

    fun depthOf(id: Long): Int = ancestorsOf(id).size

    fun pathNames(id: Long): List<String> = (ancestorsOf(id).reversed() + id).map { byId.getValue(it).name }

    /** All the issues, by definition. */
    fun issues(original: List<DeckRecord>): Set<HierarchyIssue> {
        val out = HashSet<HierarchyIssue>()
        original.groupingBy { it.id }.eachCount().filter { it.value > 1 }.forEach { (id, n) -> out += HierarchyIssue.DuplicateId(id, n) }
        for (deck in decks) {
            val p = deck.parentId ?: continue
            val parent = byId[p]
            when {
                p == deck.id -> out += HierarchyIssue.SelfParent(deck.id)
                parent == null -> out += HierarchyIssue.MissingParent(deck.id, p)
                parent.workspaceId != deck.workspaceId ->
                    out += HierarchyIssue.CrossWorkspaceParent(deck.id, p, deck.workspaceId, parent.workspaceId)
            }
        }
        for (deck in decks) {
            val loop = loopOf(deck) ?: continue
            if (deck.id != loop.min()) continue
            val members = ArrayList<Long>()
            var x: DeckRecord = deck
            do {
                members += x.id
                x = followable(x)!!
            } while (x.id != deck.id)
            out += HierarchyIssue.Cycle(members)
        }
        return out
    }

    fun subtreeTotal(id: Long, own: (Long) -> Long): Long = own(id) + descendantsOf(id).sumOf(own)

    /** Simulates the move on the stored links and looks for a loop through the moved deck. */
    fun checkMove(deckId: Long, newParentId: Long?): MoveCheck {
        val deck = byId[deckId] ?: return MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_DECK)
        if (newParentId == null) return if (deck.parentId == null) MoveCheck.Unchanged else MoveCheck.Allowed
        if (newParentId == deckId) return MoveCheck.Rejected(MoveCheck.Reason.ONTO_ITSELF)
        val parent = byId[newParentId] ?: return MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_PARENT)
        if (parent.workspaceId != deck.workspaceId) return MoveCheck.Rejected(MoveCheck.Reason.OTHER_WORKSPACE)
        if (deck.parentId == newParentId) return MoveCheck.Unchanged
        val moved = byId + (deckId to deck.copy(parentId = newParentId))
        var x: Long? = newParentId
        repeat(decks.size + 1) {
            if (x == deckId) return MoveCheck.Rejected(MoveCheck.Reason.INTO_OWN_SUBTREE)
            x = x?.let { moved[it]?.parentId }
        }
        return MoveCheck.Allowed
    }
}
