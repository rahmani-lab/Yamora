package com.rahmanilab.yamora.ui.decks.tree

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.preferences.DeckExpansionWriter
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * B2.4b regression tests for [DeckExpansionWriter], the debounced, epoch-fenced store of the Decks screen's expanded
 * decks: an immediate flush sees the last update; rapid updates collapse into one write of the latest state; a
 * workspace switch within the debounce keeps every workspace's change; writes prepared before a restore are dropped;
 * a flush waits for a write in flight, and a newer update never cancels a write already taken.
 *
 * Isolated preferences only (never the app's); the store's writes are counted through [IsolatedSettings.beforeWrite].
 */
@RunWith(AndroidJUnit4::class)
class DeckExpansionWriterTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private class Rig(val prefs: IsolatedSettings, val scope: CoroutineScope) {
        val settings get() = prefs.repository
        val writes = AtomicInteger()
        fun epoch() = runBlocking { settings.currentDatasetEpoch() }
        fun stored(ws: Long) = runBlocking { settings.deckExpansion(ws).first().ids }
        fun writer(debounce: Long = 60_000L) = DeckExpansionWriter(settings, scope, debounce)
    }

    private fun rig(block: Rig.() -> Unit) = IsolatedSettings(ctx).use { prefs ->
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val r = Rig(prefs, scope)
            prefs.beforeWrite = { r.writes.incrementAndGet() }
            r.block()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun aFlushRightAfterAnUpdateStoresIt() = rig {
        val w = writer() // the debounce never elapses during the test: only the flush writes
        w.update(7, epoch(), listOf(1L, 2L))
        assertTrue(runBlocking { w.flush() })
        assertEquals(listOf(1L, 2L), stored(7))
        // Nothing is left pending: a second flush writes nothing.
        val before = writes.get()
        assertFalse(runBlocking { w.flush() })
        assertEquals(before, writes.get())
    }

    @Test
    fun rapidUpdatesCollapseIntoOneWriteOfTheLatestState() = rig {
        val w = writer(debounce = 300)
        val e = epoch()
        val before = writes.get()
        for (k in 1L..25L) w.update(7, e, (1L..k).toList())
        runBlocking { delay(1_500) } // the debounce elapses once, after the last update
        assertEquals((1L..25L).toList(), stored(7))
        assertEquals("one write for 25 rapid updates", before + 1, writes.get())

        // Rapid updates, then an immediate flush: the latest state, and the debounced job later finds nothing to write.
        for (k in 1L..10L) w.update(7, e, listOf(k))
        assertTrue(runBlocking { w.flush() })
        val afterFlush = writes.get()
        runBlocking { delay(1_000) }
        assertEquals(listOf(10L), stored(7))
        assertEquals(afterFlush, writes.get())
    }

    @Test
    fun aWorkspaceSwitchWithinTheDebounceKeepsEveryWorkspacesChange() = rig {
        val e = epoch()
        // Flushed: both workspaces' pending changes are stored.
        val w = writer()
        w.update(7, e, listOf(70L))
        w.update(8, e, listOf(80L))
        w.update(7, e, listOf(70L, 71L)) // a later change of the first workspace replaces only its own
        assertTrue(runBlocking { w.flush() })
        assertEquals(listOf(70L, 71L), stored(7))
        assertEquals(listOf(80L), stored(8))

        // Debounced, no flush: the same.
        val d = writer(debounce = 300)
        d.update(7, e, listOf(72L))
        d.update(8, e, listOf(82L))
        runBlocking { delay(1_500) }
        assertEquals(listOf(72L), stored(7))
        assertEquals(listOf(82L), stored(8))
    }

    @Test
    fun writesPreparedBeforeARestoreAreDroppedForEveryWorkspace() = rig {
        val w = writer()
        val a = epoch()
        w.update(7, a, listOf(1L))
        w.update(8, a, listOf(2L))
        runBlocking { settings.beginFullRestore() } // the epoch advances with the restore marker
        assertFalse("dropped while the restore is pending", runBlocking { w.flush() })
        runBlocking { settings.completeFullRestore(7) }
        assertTrue(stored(7).isEmpty())
        assertTrue(stored(8).isEmpty())

        // The same when the delayed write runs after the restore committed.
        val d = writer(debounce = 300)
        val b = epoch()
        d.update(7, b, listOf(3L))
        runBlocking { settings.beginFullRestore(); settings.completeFullRestore(7) }
        runBlocking { delay(1_000) }
        assertTrue(stored(7).isEmpty())
        // A write for the current dataset is stored.
        d.update(7, epoch(), listOf(4L))
        assertTrue(runBlocking { d.flush() })
        assertEquals(listOf(4L), stored(7))
    }

    @Test
    fun aFlushWaitsForAWriteInFlight() = rig {
        val w = writer()
        val e = epoch()
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        prefs.beforeWrite = { writes.incrementAndGet(); if (!entered.isCompleted) { entered.complete(Unit); gate.await() } }
        runBlocking {
            withTimeout(10_000) {
                w.update(7, e, listOf(1L))
                val first = async(Dispatchers.Default) { w.flush() }
                entered.await() // the first write is in flight, held at the gate
                w.update(7, e, listOf(1L, 2L))
                val second = async(Dispatchers.Default) { w.flush() }
                delay(300)
                assertFalse("the second flush waits for the first write", second.isCompleted)
                gate.complete(Unit)
                assertTrue(first.await())
                assertTrue(second.await())
            }
        }
        assertEquals("the newest state is stored last", listOf(1L, 2L), stored(7))
    }

    @Test
    fun aNewerUpdateDoesNotCancelABatchTheDebouncedWriteAlreadyTook() = rig {
        val w = writer(debounce = 100)
        val e = epoch()
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        prefs.beforeWrite = { if (!entered.isCompleted) { entered.complete(Unit); gate.await() } }
        runBlocking {
            withTimeout(10_000) {
                w.update(7, e, listOf(1L))
                w.update(8, e, listOf(2L))
                entered.await() // the debounced job took both and holds at its first write
                w.update(9, e, listOf(3L)) // cancels that job: its batch must still be stored
                gate.complete(Unit)
                delay(1_000)
                w.flush()
            }
        }
        assertEquals(listOf(1L), stored(7))
        assertEquals("the rest of the cancelled job's batch", listOf(2L), stored(8))
        assertEquals(listOf(3L), stored(9))
    }
}
