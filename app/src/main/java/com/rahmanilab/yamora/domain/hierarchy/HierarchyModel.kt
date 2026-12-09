package com.rahmanilab.yamora.domain.hierarchy

/**
 * One deck as the hierarchy engine sees it: its stable [id] (the only identity — names are never used to identify a
 * deck), its stored [parentId] (null for a top-level deck; it may point to a missing, self or other-workspace deck in
 * dirty legacy data), the [workspaceId] it belongs to, and the [name] and [createdAt] used only for ordering and paths.
 *
 * Plain values, no persistence or UI types: callers map their own rows to it.
 */
data class DeckRecord(
    val id: Long,
    val parentId: Long?,
    val workspaceId: Long,
    val name: String = "",
    val createdAt: Long = 0L
)

/**
 * How siblings — and the top-level decks of a workspace — are ordered. Both orders are total (the id breaks every
 * tie), so the same decks always produce the same tree, whatever order they are supplied in.
 */
enum class SiblingOrder(internal val comparator: Comparator<DeckRecord>) {
    /** The Decks screen's order today (`ORDER BY createdAt DESC`): newest first; equal times by the higher id first. */
    NEWEST_FIRST(compareByDescending<DeckRecord> { it.createdAt }.thenByDescending { it.id }),

    /** The study-decks tree's order today: by name ignoring case (locale-independent), then by name, then by id. */
    BY_NAME(compareBy<DeckRecord> { it.name.lowercase() }.thenBy { it.name }.thenBy { it.id })
}

/** Which decks an operation on one deck covers. */
enum class DeckScope {
    /** Only the deck itself ("this deck only"). */
    DIRECT,

    /** The deck and every deck below it (the default for study and counts). */
    SUBTREE
}

/**
 * Something malformed in the stored hierarchy. The engine never changes stored data; it reports each issue and builds
 * its view as the approved B2.3 repair will (`HIERARCHICAL_DECKS_CONSULTATION.md` §11.1, decision 1.4): the affected
 * deck is treated as top-level in its own workspace. Nothing is dropped from the view.
 */
sealed interface HierarchyIssue {
    /** The deck the issue is about; for a cycle, the deck at which the view breaks it (its lowest id). */
    val deckId: Long

    /** The deck names itself as its parent. Treated as top-level. */
    data class SelfParent(override val deckId: Long) : HierarchyIssue

    /** The parent does not exist. Treated as top-level. */
    data class MissingParent(override val deckId: Long, val parentId: Long) : HierarchyIssue

    /** The parent is in another workspace. Treated as top-level; no traversal ever crosses workspaces. */
    data class CrossWorkspaceParent(
        override val deckId: Long,
        val parentId: Long,
        val workspaceId: Long,
        val parentWorkspaceId: Long
    ) : HierarchyIssue

    /**
     * The decks follow each other's parent links round in a loop. [members] start at the lowest id and follow the
     * parent links; the view treats that lowest-id deck as top-level, so the others hang below it in the same order.
     * In an issue reported by [DeckForest], [members] is read-only.
     */
    data class Cycle(val members: List<Long>) : HierarchyIssue {
        override val deckId: Long get() = members.first()
    }

    /**
     * The same id was supplied [count] times; the first record is used and the others are reported, not merged.
     * Diagnostic only: data from outside (import, restore, merge) must reject or explicitly resolve repeated ids
     * rather than rely on this first-wins rule (see [DeckForest.build]).
     */
    data class DuplicateId(override val deckId: Long, val count: Int) : HierarchyIssue
}

/** Whether a deck may be moved under a new parent (or to the top level). */
sealed interface MoveCheck {
    /** The move is valid. */
    data object Allowed : MoveCheck

    /** The deck already has that parent: nothing to do. */
    data object Unchanged : MoveCheck

    /** The move must not happen. */
    data class Rejected(val reason: Reason) : MoveCheck

    enum class Reason {
        /** The deck to move does not exist. */
        UNKNOWN_DECK,

        /** The new parent does not exist. */
        UNKNOWN_PARENT,

        /** A deck cannot be its own parent. */
        ONTO_ITSELF,

        /** The new parent is the deck itself or below it: the move would create a loop. */
        INTO_OWN_SUBTREE,

        /** Decks never change workspace. */
        OTHER_WORKSPACE
    }
}
