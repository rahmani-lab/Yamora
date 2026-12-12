package com.rahmanilab.yamora.data.preferences

/**
 * The Decks screen's remembered expanded decks (B2.4a, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §6), as stored in one
 * preference string: the [epoch] of the dataset they belong to and, per workspace, the expanded deck ids.
 *
 * Format `2|<epoch>|<workspace>:<id>,<id>;<workspace>:<id>`. Unreadable text decodes as empty (the state is a display
 * convenience: losing it is harmless). Each workspace keeps at most [MAX_PER_WORKSPACE] ids, the most recent last.
 */
data class DeckExpansionState(val epoch: Long, val byWorkspace: Map<Long, List<Long>>) {

    fun ids(workspaceId: Long): List<Long> = byWorkspace[workspaceId].orEmpty()

    /** This state with [workspaceId]'s ids replaced by [ids] (capped, duplicates removed, order kept). */
    fun with(workspaceId: Long, ids: Collection<Long>): DeckExpansionState {
        val distinct = LinkedHashSet<Long>(ids).toList()
        val capped = if (distinct.size > MAX_PER_WORKSPACE) distinct.takeLast(MAX_PER_WORKSPACE) else distinct
        val map = LinkedHashMap(byWorkspace)
        if (capped.isEmpty()) map.remove(workspaceId) else map[workspaceId] = capped
        return copy(byWorkspace = map)
    }

    /** This state without the workspaces not in [existing]. */
    fun onlyWorkspaces(existing: Set<Long>): DeckExpansionState = copy(byWorkspace = byWorkspace.filterKeys { it in existing })

    fun encode(): String = buildString {
        append("2|").append(epoch).append('|')
        byWorkspace.entries.joinTo(this, ";") { (ws, ids) -> ids.joinToString(",", prefix = "$ws:") }
    }

    companion object {
        const val MAX_PER_WORKSPACE = 2_000

        fun empty(epoch: Long) = DeckExpansionState(epoch, emptyMap())

        /** Null when [text] is missing or unreadable. */
        fun decode(text: String?): DeckExpansionState? {
            if (text.isNullOrEmpty()) return null
            val parts = text.split('|', limit = 3)
            if (parts.size != 3 || parts[0] != "2") return null
            val epoch = parts[1].toLongOrNull() ?: return null
            val map = LinkedHashMap<Long, List<Long>>()
            if (parts[2].isNotEmpty()) {
                for (entry in parts[2].split(';')) {
                    val colon = entry.indexOf(':')
                    if (colon <= 0) return null
                    val ws = entry.substring(0, colon).toLongOrNull() ?: return null
                    val body = entry.substring(colon + 1)
                    val ids = if (body.isEmpty()) emptyList() else body.split(',').map { it.toLongOrNull() ?: return null }
                    map[ws] = ids
                }
            }
            return DeckExpansionState(epoch, map)
        }
    }
}
