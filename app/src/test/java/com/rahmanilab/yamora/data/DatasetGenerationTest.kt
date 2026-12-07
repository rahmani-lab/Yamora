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

    /** A committed restore: the fence moves inside its transaction, screens are told after the commit. */
    private fun committedRestore() = DatasetGeneration.publish(DatasetGeneration.advance())

    private suspend fun writes(session: kotlin.coroutines.CoroutineContext): Boolean = try {
        withContext(session) { DatasetGeneration.checkCaller() }
        true
    } catch (e: StaleDatasetException) {
        false
    }

    @Test
    fun aWriteWithoutASessionIsNeverChecked() = runBlocking {
        val advance = DatasetGeneration.advance()
        try {
            DatasetGeneration.checkCaller() // no session: imports, seeding and the restore itself
        } finally {
            DatasetGeneration.rollBack(advance)
        }
    }

    @Test
    fun aSessionFromTheCurrentDatasetMayWrite() = runBlocking {
        assertTrue(writes(DatasetGeneration.session()))
    }

    @Test
    fun aSessionFromAReplacedDatasetIsRefused() = runBlocking {
        val session = DatasetGeneration.session()
        committedRestore()
        try {
            withContext(session) { DatasetGeneration.checkCaller() }
            fail("a write prepared before the restore must be refused")
        } catch (e: StaleDatasetException) {
            assertTrue(e.message!!.contains("not saved"))
        }
        assertTrue("a screen loaded after the restore writes normally", writes(DatasetGeneration.session()))
    }

    /** Inside the restore transaction (after the advance, before the commit) a write waiting behind it is refused. */
    @Test
    fun aWriteWaitingBehindTheRestoreIsRefusedBeforeTheCommit() = runBlocking {
        val session = DatasetGeneration.session()
        val advance = DatasetGeneration.advance()
        try {
            assertFalse(writes(session))
        } finally {
            DatasetGeneration.rollBack(advance)
        }
    }

    /** A restore that rolls back is never published, and every session from before it keeps writing. */
    @Test
    fun aRolledBackRestoreIsNeverPublishedAndKeepsSessionsValid() = runBlocking {
        val session = DatasetGeneration.session()
        val shown = DatasetGeneration.current()
        val advance = DatasetGeneration.advance()
        assertEquals("not published before the commit", shown, DatasetGeneration.current())
        DatasetGeneration.rollBack(advance)
        DatasetGeneration.publish(advance) // a late publish of a rolled-back restore has no effect
        assertEquals("never published", shown, DatasetGeneration.current())
        assertTrue(writes(session))
    }

    /**
     * A screen created while a restore is still running reads the last committed data, so it belongs to that dataset:
     * refused if the restore commits, still valid if it rolls back.
     */
    @Test
    fun aScreenCreatedDuringARestoreBelongsToTheLastCommittedData() = runBlocking {
        var advance = DatasetGeneration.advance()
        val createdDuringRolledBack = DatasetGeneration.session()
        DatasetGeneration.rollBack(advance)
        assertTrue(writes(createdDuringRolledBack))

        advance = DatasetGeneration.advance()
        val createdDuringCommitted = DatasetGeneration.session()
        DatasetGeneration.publish(advance)
        assertFalse(writes(createdDuringCommitted))
    }

    /**
     * Generation numbers are never reused: after a rolled-back restore, the next restore gets a new number, so nothing
     * prepared earlier can match it by accident.
     */
    @Test
    fun generationsAreNeverReused() = runBlocking {
        val before = DatasetGeneration.current()
        val first = DatasetGeneration.advance()
        DatasetGeneration.rollBack(first)
        val second = DatasetGeneration.advance()
        DatasetGeneration.publish(second)
        val afterSecond = DatasetGeneration.current()
        assertTrue(afterSecond > before)
        val third = DatasetGeneration.advance()
        DatasetGeneration.publish(third)
        val seen = setOf(before, afterSecond, DatasetGeneration.current())
        assertEquals("three distinct datasets, three distinct generations", 3, seen.size)
    }

    /** A refused write is reported (for the notice) and does not crash a screen that launched it in its session. */
    @Test
    fun aRefusalIsReportedAndDoesNotCrashTheSessionScope() = runBlocking {
        val session = DatasetGeneration.session()
        val reported = async { DatasetGeneration.staleWritesRejected.first() }
        yield() // let the collector subscribe before anything is emitted
        committedRestore()
        val job = CoroutineScope(session).launch { DatasetGeneration.checkCaller() }
        job.join()
        assertTrue("failed with the refusal, which the session's handler absorbed", job.isCancelled)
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
