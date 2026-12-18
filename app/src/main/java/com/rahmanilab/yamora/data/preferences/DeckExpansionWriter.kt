package com.rahmanilab.yamora.data.preferences

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicReference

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
    /** The latest wanted state, recorded **synchronously** by [update], so a [flush] right after it always sees it. */
    private val pending = AtomicReference<Pending?>(null)

    /** Serializes the writes: a flush returns only once every earlier write is stored, in request order. */
    private val writeLock = Mutex()

    @Volatile
    private var job: Job? = null

    private data class Pending(val workspaceId: Long, val epoch: Long, val ids: List<Long>)

    /** Schedules writing [ids] as [workspaceId]'s expanded decks, for the dataset of [epoch]. */
    fun update(workspaceId: Long, epoch: Long, ids: Collection<Long>) {
        pending.set(Pending(workspaceId, epoch, ids.toList()))
        job?.cancel()
        job = scope.launch {
            delay(debounceMillis)
            flush()
        }
    }

    /**
     * Writes what is pending now (also on screen exit). Returns whether a write was stored (false: dropped or nothing).
     * It sees every [update] made before it, and waits for a write already in flight.
     */
    suspend fun flush(): Boolean = writeLock.withLock {
        val p = pending.getAndSet(null) ?: return@withLock false
        settings.saveDeckExpansion(p.workspaceId, p.epoch, p.ids)
    }
}
