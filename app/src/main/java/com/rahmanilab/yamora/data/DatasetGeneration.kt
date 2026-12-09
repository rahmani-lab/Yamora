package com.rahmanilab.yamora.data

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Identity of the dataset the app is working on. A full restore (or an undo, which is a restore) replaces every row;
 * afterwards the same deck or card id can name a **different** entity. This counter changes exactly when that happens,
 * so a write prepared against the previous dataset can be recognised and refused instead of silently changing an
 * unrelated restored entity.
 *
 * Two values, so that the generation and the restore's transaction outcome can never disagree:
 * * The **fence** is what writes are checked against, inside their write transaction ([checkCaller]). The restore
 *   advances it inside its own transaction after its last insert ([advance]), so no other write transaction can run
 *   between the advance and the commit: a write waiting behind the restore sees the new fence and is refused. If the
 *   restore rolls back, the fence goes back ([rollBack]).
 * * The **published** generation ([value], [current]) is what screens see: the one a [session] captures and the one the
 *   UI reacts to (forgetting the other tabs' screens, closing Quick Lookup). It changes only after the commit
 *   ([publish]); a rolled-back restore is never published. A screen created while a restore is still running reads the
 *   last committed data, and accordingly captures the last committed generation.
 *
 * Generation numbers are never reused: a restore that rolled back after advancing has used its number up, so a later
 * restore gets a new one.
 *
 * Writes launched without a session (the restore itself, imports, first-run seeding) are not checked: they do not
 * carry ids from an earlier dataset. The values live in memory: after a process restart every screen loads afresh.
 */
object DatasetGeneration {

    private val lock = Any()

    /** Checked inside write transactions. */
    @Volatile
    private var fence = 0L

    /** The highest generation ever issued (never reused). Guarded by [lock]. */
    private var issued = 0L

    private val published = MutableStateFlow(0L)
    private val rejections = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** The committed dataset's generation; observed by long-lived screens (e.g. Quick Lookup) to close when it changes. */
    val value: StateFlow<Long> = published.asStateFlow()

    /** Emits once per write refused because it was prepared against an earlier dataset (shown to the user). */
    val staleWritesRejected: SharedFlow<Unit> = rejections.asSharedFlow()

    /** The committed dataset's generation. */
    fun current(): Long = published.value

    /** The context for a screen's writes: its generation, and a handler that reports (not crashes on) a refusal. */
    fun session(): CoroutineContext = DatasetSession(current()) + CoroutineExceptionHandler { _, e ->
        if (e is StaleDatasetException) {
            // Already reported by checkCaller(); a refused write must not crash the app.
        } else {
            // Not ours: behave exactly like an unhandled coroutine exception.
            val thread = Thread.currentThread()
            thread.uncaughtExceptionHandler?.uncaughtException(thread, e) ?: throw e
        }
    }

    /**
     * Refuses a write whose caller loaded its data from an earlier dataset. Call it **inside** the write transaction (so
     * the restore cannot commit between the check and the write). No session in the context: nothing to check.
     */
    suspend fun checkCaller() {
        val session = currentCoroutineContext()[DatasetSession] ?: return
        if (session.generation != fence) {
            rejections.tryEmit(Unit)
            throw StaleDatasetException()
        }
    }

    /**
     * The generation of the data the database holds **as seen from inside a transaction**: the fence (B2.2c). Data read
     * in a transaction can be stamped with it and compared inside a later write transaction; since a restore advances the
     * fence inside its own transaction, a restore that committed in between is always noticed — also before its
     * generation is [publish]ed, and also by a caller that has no [session]. Read it only inside a transaction.
     */
    internal fun inTransaction(): Long = fence

    /** What [advance] changed, for [publish] or [rollBack]. */
    class Advance internal constructor(internal val previous: Long, internal val next: Long)

    /** Restore only, inside its transaction after the last insert: from now on, writes from earlier screens are refused. */
    internal fun advance(): Advance = synchronized(lock) {
        val previous = fence
        issued = maxOf(issued, fence) + 1
        fence = issued
        Advance(previous, issued)
    }

    /** Restore only, after its transaction committed: screens learn that the data was replaced. */
    internal fun publish(advance: Advance) {
        val current = synchronized(lock) { fence == advance.next }
        if (current) published.value = advance.next
    }

    /** Restore only: its transaction rolled back after [advance], so the database again holds the previous dataset. */
    internal fun rollBack(advance: Advance) {
        synchronized(lock) {
            if (fence == advance.next) fence = advance.previous
            Unit
        }
    }
}

/** The dataset generation a screen's data was loaded under. */
class DatasetSession(val generation: Long) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<DatasetSession>
}

/** A write was prepared against data that a restore has since replaced; nothing was written. */
class StaleDatasetException : IllegalStateException("The data was replaced by a restore; this change was not saved.")
