package com.rahmanilab.yamora.data.preferences

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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
    /**
     * The latest wanted state **per workspace**, recorded synchronously by [update]: a [flush] right after an update
     * always sees it, and a change for one workspace never replaces a pending change for another (switching workspace
     * within the debounce keeps both).
     */
    private val pending = LinkedHashMap<Long, Pending>()

    /** Serializes the writes: a flush returns only once every earlier write is stored, in request order. */
    private val writeLock = Mutex()

    @Volatile
    private var job: Job? = null

    private data class Pending(val workspaceId: Long, val epoch: Long, val ids: List<Long>)

    /** Schedules writing [ids] as [workspaceId]'s expanded decks, for the dataset of [epoch]. */
    fun update(workspaceId: Long, epoch: Long, ids: Collection<Long>) {
        synchronized(pending) {
            pending.remove(workspaceId) // re-inserted last: writes keep the order of the latest requests
            pending[workspaceId] = Pending(workspaceId, epoch, ids.toList())
        }
        job?.cancel()
        job = scope.launch {
            delay(debounceMillis)
            flush()
        }
    }

    /**
     * Writes everything pending now (also on screen exit), one write per workspace. Returns whether at least one write
     * was stored (false: nothing pending, or every write dropped by its epoch). It sees every [update] made before it,
     * and waits for writes already in flight.
     */
    suspend fun flush(): Boolean = writeLock.withLock {
        val batch = synchronized(pending) { pending.values.toList().also { pending.clear() } }
        // Not cancellable: a newer update cancels the debounced job, but a batch it already took must still be stored.
        withContext(NonCancellable) {
            var stored = false
            for (p in batch) if (settings.saveDeckExpansion(p.workspaceId, p.epoch, p.ids)) stored = true
            stored
        }
    }
}
