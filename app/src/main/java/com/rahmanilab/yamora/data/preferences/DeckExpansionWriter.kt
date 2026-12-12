package com.rahmanilab.yamora.data.preferences

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Debounced persistence of the Decks screen's expanded decks (B2.4a). Expanding never waits on storage: [update] keeps
 * the latest wanted state and writes it after [debounceMillis]. Every write carries the dataset **epoch the screen
 * loaded under**, and [SettingsRepository.saveDeckExpansion] re-checks it inside its atomic transaction: after a
 * restore (or while one is pending) a delayed write from the previous dataset is dropped, never applied.
 */
class DeckExpansionWriter(
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val debounceMillis: Long = 500L
) {
    private val lock = Mutex()
    private var pending: Pending? = null
    private var job: Job? = null

    private data class Pending(val workspaceId: Long, val epoch: Long, val ids: List<Long>)

    /** Schedules writing [ids] as [workspaceId]'s expanded decks, for the dataset of [epoch]. */
    fun update(workspaceId: Long, epoch: Long, ids: Collection<Long>) {
        val next = Pending(workspaceId, epoch, ids.toList())
        job?.cancel()
        job = scope.launch {
            lock.withLock { pending = next }
            delay(debounceMillis)
            flush()
        }
    }

    /** Writes what is pending now (also on screen exit). Returns whether a write was stored (false: dropped or nothing). */
    suspend fun flush(): Boolean {
        val p = lock.withLock { pending.also { pending = null } } ?: return false
        return settings.saveDeckExpansion(p.workspaceId, p.epoch, p.ids)
    }
}
