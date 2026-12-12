package com.rahmanilab.yamora.domain.hierarchy

/**
 * **The approved repair of stored parent links** (B2.3; `HIERARCHICAL_DECKS_CONSULTATION.md` §11.1, decision 1.4), shared
 * by the v9 → v10 migration and by the full-backup restore so both produce exactly the same result.
 *
 * The repair is [DeckForest]'s effective view, written back: every deck keeps its id, workspace, name and contents, and
 * only a malformed parent link is removed, so the deck becomes a top-level deck of its own workspace:
 * * a **missing** parent — the deck becomes top-level;
 * * a parent in **another workspace** — the deck becomes top-level (decks never change workspace);
 * * a **self**-parent — the link is removed;
 * * a **loop** — broken at its lowest id, which becomes top-level; the other members keep their links and hang below it.
 *
 * Nothing is deleted, merged or renumbered, and every valid link (at any depth) is kept unchanged. After the repair the
 * stored links are exactly the view the app already showed before it (B2.1/B2.2), so nothing moves on screen.
 *
 * Pure Kotlin: no persistence or Android types.
 */
object HierarchyRepair {

    /** Why a stored link is removed. */
    enum class Reason {
        MISSING_PARENT,
        CROSS_WORKSPACE_PARENT,
        SELF_PARENT,
        CYCLE
    }

    /** One stored link that the repair removes: [deckId]'s parent [storedParentId] becomes null for [reason]. */
    data class Change(val deckId: Long, val storedParentId: Long, val reason: Reason)

    /**
     * The repair of one set of decks. [changes] are sorted by deck id. [forest] is built from the stored links and is
     * also the repaired hierarchy: its [DeckForest.parentOf] is every deck's parent after the repair.
     */
    class Plan internal constructor(val forest: DeckForest, val changes: List<Change>) {

        val isEmpty: Boolean get() = changes.isEmpty()

        /** How many links each [Reason] removes (only reasons that occur). */
        val counts: Map<Reason, Int> get() = changes.groupingBy { it.reason }.eachCount()

        /** The parent of [deckId] after the repair (null: top-level, or an unknown deck). */
        fun repairedParentOf(deckId: Long): Long? = forest.parentOf(deckId)

        /**
         * Every deck id with each parent before its children (the repaired hierarchy's pre-order, all workspaces). Inserting
         * in this order satisfies a parent foreign key that is checked after every statement.
         */
        fun parentsFirst(): List<Long> = forest.preOrder()

        /** A short summary without names or other user content, e.g. `2 of 18 deck links repaired (MISSING_PARENT=1, CYCLE=1)`. */
        fun summary(): String =
            if (isEmpty) "no deck links repaired (${forest.size} decks)"
            else "${changes.size} of ${forest.size} deck links repaired (" +
                Reason.entries.mapNotNull { r -> counts[r]?.let { "${r.name}=$it" } }.joinToString(", ") + ")"
    }

    /**
     * Plans the repair of [decks]. The ids must be distinct: a repeated id is ambiguous, and data from outside (restore,
     * import) must reject it before planning (it does: `BackupData.restoreProblems`), so here it is a programming error.
     *
     * @throws IllegalArgumentException if an id is repeated.
     */
    fun plan(decks: Collection<DeckRecord>): Plan {
        val forest = DeckForest.build(decks)
        val reasons = HashMap<Long, Reason>()
        for (issue in forest.issues) {
            when (issue) {
                is HierarchyIssue.DuplicateId -> throw IllegalArgumentException("deck id ${issue.deckId} appears ${issue.count} times")
                is HierarchyIssue.MissingParent -> reasons[issue.deckId] = Reason.MISSING_PARENT
                is HierarchyIssue.CrossWorkspaceParent -> reasons[issue.deckId] = Reason.CROSS_WORKSPACE_PARENT
                is HierarchyIssue.SelfParent -> reasons[issue.deckId] = Reason.SELF_PARENT
                is HierarchyIssue.Cycle -> reasons[issue.deckId] = Reason.CYCLE
            }
        }
        val changes = ArrayList<Change>(reasons.size)
        for (deck in decks.sortedBy { it.id }) {
            val stored = deck.parentId
            val repaired = forest.parentOf(deck.id)
            if (stored == repaired) continue
            // The view only ever cuts a link (never re-points one), and only where it reports an issue.
            check(stored != null && repaired == null) { "deck ${deck.id}: the view re-pointed $stored to $repaired" }
            val reason = checkNotNull(reasons[deck.id]) { "deck ${deck.id}: link $stored cut without an issue" }
            changes += Change(deck.id, stored, reason)
        }
        check(changes.size == reasons.size) { "an issue was reported for a link that the view kept" }
        return Plan(forest, changes)
    }
}
