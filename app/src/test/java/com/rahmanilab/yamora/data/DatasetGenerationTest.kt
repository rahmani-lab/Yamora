package com.rahmanilab.yamora.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** B2.0.2 concurrent-write safety: the dataset generation fence and the one-operation-at-a-time coordinator. */
class DatasetGenerationTest {

    @Test
    fun aWriteWithoutASessionIsNeverChecked() = runBlocking {
        val before = DatasetGeneration.advance()
        try {
            DatasetGeneration.checkCaller() // no session: imports, seeding and the restore itself
        } finally {
            DatasetGeneration.revertTo(before)
        }
    }

    @Test
    fun aSessionFromTheCurrentDatasetMayWrite() = runBlocking {
        withContext(DatasetGeneration.session()) { DatasetGeneration.checkCaller() }
    }

    @Test
    fun aSessionFromAReplacedDatasetIsRefused() = runBlocking {
        val session = DatasetGeneration.session()
        val before = DatasetGeneration.advance()
        try {
            withContext(session) { DatasetGeneration.checkCaller() }
            fail("a write prepared before the restore must be refused")
        } catch (e: StaleDatasetException) {
            assertTrue(e.message!!.contains("not saved"))
        } finally {
            DatasetGeneration.revertTo(before)
        }
    }

    /** A restore that rolls back restores the previous generation, so sessions from it stay valid. */
    @Test
    fun aRolledBackRestoreKeepsSessionsValid() = runBlocking {
        val session = DatasetGeneration.session()
        val before = DatasetGeneration.advance()
        DatasetGeneration.revertTo(before)
        withContext(session) { DatasetGeneration.checkCaller() }
    }

    /** A refused write is reported (for the notice) and does not crash a screen that launched it in its session. */
    @Test
    fun aRefusalIsReportedAndDoesNotCrashTheSessionScope() = runBlocking {
        val session = DatasetGeneration.session()
        val reported = async { DatasetGeneration.staleWritesRejected.first() }
        yield() // let the collector subscribe before anything is emitted
        val before = DatasetGeneration.advance()
        try {
            val job = CoroutineScope(session).launch { DatasetGeneration.checkCaller() }
            job.join()
            assertTrue("failed with the refusal, which the session's handler absorbed", job.isCancelled)
        } finally {
            DatasetGeneration.revertTo(before)
        }
        assertEquals(Unit, withTimeout(5_000) { reported.await() })
    }

    @Test
    fun onlyOneDataOperationRunsAtATime() = runBlocking {
        val inside = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = async {
            DataOperations.runExclusive(DataOperations.Kind.RESTORE, { "busy" }) {
                inside.complete(Unit)
                release.await()
                "first done"
            }
        }
        inside.await()
        assertEquals(DataOperations.Kind.RESTORE, DataOperations.running.value)
        assertEquals("busy", DataOperations.runExclusive(DataOperations.Kind.MERGE, { "busy" }) { "merged" })
        assertEquals("busy", DataOperations.runExclusive(DataOperations.Kind.RESTORE, { "busy" }) { "restored twice" })
        release.complete(Unit)
        assertEquals("first done", first.await())
        assertEquals(null, DataOperations.running.value)
        assertEquals("merged", DataOperations.runExclusive(DataOperations.Kind.MERGE, { "busy" }) { "merged" })
    }

    @Test
    fun aFailedOperationReleasesTheLock() = runBlocking {
        try {
            DataOperations.runExclusive(DataOperations.Kind.IMPORT, { Unit }) { error("boom") }
            fail()
        } catch (e: IllegalStateException) {
            assertFalse(DataOperations.running.value != null)
        }
        assertEquals("ran", DataOperations.runExclusive(DataOperations.Kind.IMPORT, { "busy" }) { "ran" })
    }
}
