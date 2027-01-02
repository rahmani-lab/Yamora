package com.rahmanilab.yamora.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Bulk data operations that read or replace large parts of the database — full restore, full-backup merge, card
 * imports and selective import, and (B2.0.2b) restoring or deleting recovery backups. At most **one** runs at a time:
 * a second request while one is running is refused, not queued, so a double tap cannot run a restore twice and an
 * import can never interleave with a restore (it would read the active workspace of one dataset and write into the
 * other).
 */
object DataOperations {

    enum class Kind { RESTORE, MERGE, IMPORT, RECOVERY_BACKUPS, REORGANIZE }

    private val mutex = Mutex()
    private val state = MutableStateFlow<Kind?>(null)

    /** The operation in progress, or null. */
    val running: StateFlow<Kind?> = state.asStateFlow()

    /** Runs [block] exclusively, or returns [busy] without running it when another operation is in progress. */
    suspend fun <T> runExclusive(kind: Kind, busy: () -> T, block: suspend () -> T): T {
        if (!mutex.tryLock()) return busy()
        state.value = kind
        try {
            return block()
        } finally {
            state.value = null
            mutex.unlock()
        }
    }

    const val BUSY_MESSAGE = "Another data operation is still running. Try again when it has finished."
}

/** A bulk data operation was requested while another one was running; nothing was done. */
class DataOperationBusyException : IllegalStateException(DataOperations.BUSY_MESSAGE)
