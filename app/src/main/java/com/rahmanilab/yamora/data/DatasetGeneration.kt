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
 * How it is used:
 * * A screen captures a [session] when it is created (the generation its data was loaded under) and launches its
 *   writes in that context.
 * * Every repository write that takes ids from such a screen calls [checkCaller] **inside its write transaction**.
 * * The restore calls [advance] inside its own transaction, after its last insert, so no other write transaction can
 *   run between the advance and the commit; a write that was waiting behind the restore therefore sees the new
 *   generation and is refused ([StaleDatasetException]). If the restore then rolls back, [revertTo] undoes the advance.
 *
 * Writes launched without a session (the restore itself, imports, first-run seeding) are not checked: they do not
 * carry ids from an earlier dataset. The value lives in memory: after a process restart every screen loads afresh.
 */
object DatasetGeneration {

    private val state = MutableStateFlow(0L)
    private val rejections = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** The current generation; observed by long-lived screens (e.g. Quick Lookup) to close when it changes. */
    val value: StateFlow<Long> = state.asStateFlow()

    /** Emits once per write refused because it was prepared against an earlier dataset (shown to the user). */
    val staleWritesRejected: SharedFlow<Unit> = rejections.asSharedFlow()

    fun current(): Long = state.value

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
        if (session.generation != state.value) {
            rejections.tryEmit(Unit)
            throw StaleDatasetException()
        }
    }

    /** Restore only, inside its transaction after the last insert. Returns the previous generation for [revertTo]. */
    internal fun advance(): Long {
        val previous = state.value
        state.value = previous + 1
        return previous
    }

    /** Restore only: its transaction rolled back after [advance], so the data is again the previous dataset. */
    internal fun revertTo(previous: Long) {
        state.value = previous
    }
}

/** The dataset generation a screen's data was loaded under. */
class DatasetSession(val generation: Long) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<DatasetSession>
}

/** A write was prepared against data that a restore has since replaced; nothing was written. */
class StaleDatasetException : IllegalStateException("The data was replaced by a restore; this change was not saved.")
