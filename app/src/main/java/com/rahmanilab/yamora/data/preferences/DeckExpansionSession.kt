package com.rahmanilab.yamora.data.preferences

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * The Decks screens' expanded decks for the whole app (B2.4c, decision P-2): **one** state per workspace, shared by the
 * list and every focused deck view, so a deck expanded in one shows expanded in the others and no screen overwrites
 * another's change with a stale copy.
 *
 * * Changes show at once (kept here per workspace) and are written through [DeckExpansionWriter], debounced and fenced
 *   by the dataset epoch they were made in.
 * * A change is applied only while its epoch is still the stored state's epoch: after a dataset replacement (restore,
 *   Undo, recovery restore) or while one is pending, the old change is ignored, and the stored state is empty for the
 *   new dataset ([SettingsRepository.deckExpansion]).
 */
class DeckExpansionSession(
    private val settings: SettingsRepository,
    scope: CoroutineScope,
    debounceMillis: Long = 500L
) {
    private val writer = DeckExpansionWriter(settings, scope, debounceMillis)

    private data class Local(val epoch: Long, val ids: Set<Long>)

    private val local = MutableStateFlow<Map<Long, Local>>(emptyMap())

    /** [workspaceId]'s expanded decks for the current dataset, with the epoch they belong to. */
    fun observe(workspaceId: Long): Flow<DeckExpansion> =
        combine(settings.deckExpansion(workspaceId), local) { stored, changes ->
            val mine = changes[workspaceId]
            if (mine != null && mine.epoch == stored.epoch) DeckExpansion(stored.epoch, mine.ids.toList()) else stored
        }

    /** Sets [workspaceId]'s expanded decks, for the dataset of [epoch]; shown at once, written debounced. */
    fun set(workspaceId: Long, epoch: Long, ids: Set<Long>) = update(workspaceId, epoch, ids) { ids }

    /**
     * Changes [workspaceId]'s expanded decks by [transform], applied to the **current shared** set — the latest change made
     * by any screen for the dataset of [epoch], else [stored] (what the caller read from [observe]). A screen whose copy
     * is not yet up to date therefore never overwrites another screen's change. Atomic: concurrent changes are applied,
     * shown and handed to the writer in one order.
     */
    fun update(workspaceId: Long, epoch: Long, stored: Set<Long>, transform: (Set<Long>) -> Set<Long>) {
        synchronized(lock) {
            val mine = local.value[workspaceId]
            val current = mine?.takeIf { it.epoch == epoch }?.ids ?: stored
            val next = transform(current)
            if (mine != null && mine.epoch == epoch && next == current) return
            local.value = local.value + (workspaceId to Local(epoch, next))
            writer.update(workspaceId, epoch, next)
        }
    }

    private val lock = Any()

    /** Writes every pending change now; returns whether one was stored (false: none, or dropped by its epoch). */
    suspend fun flush(): Boolean = writer.flush()
}
