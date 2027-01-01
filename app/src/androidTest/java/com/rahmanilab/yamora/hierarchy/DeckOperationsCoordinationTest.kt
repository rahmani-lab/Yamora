package com.rahmanilab.yamora.hierarchy

import com.rahmanilab.yamora.domain.transfer.DeckChoice
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.data.repository.ChildDestination
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.StaleDatasetException
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.repository.DeckDeletionPreview
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.InvalidDeckParentException
import com.rahmanilab.yamora.domain.hierarchy.MoveCheck
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * **Deck operations waiting for the database (B2.2c coordination).** A deck operation does not take the bulk-operation
 * slot: it waits for the database's write lock and revalidates against what it finds. These tests pin what that must
 * guarantee — a queued operation never touches a restored dataset; a merge that changes the affected identities
 * invalidates the confirmation while an unrelated merge does not; destinations are re-checked; cancellation before the
 * first change means nothing happens; a failed bulk operation leaves a waiting operation valid; concurrent create, move,
 * rename and delete keep the hierarchy intact; and waiting never blocks the main thread. Isolated database and settings.
 */
@RunWith(AndroidJUnit4::class)
class DeckOperationsCoordinationTest {

    private class Rig(val env: HierarchyTestEnv) {
        val db = env.db
        val ops = env.operations
        /** As in production: renames and creations in their own transaction. */
        val decks = DeckRepository(env.db.deckDao(), env.db)
        val repo = ImportExportRepository(env.db, decks, env.cards, env.settings)
        fun snapshot() = DatabaseSnapshot.take(db.openHelper.readableDatabase)
        fun subtree(id: Long) = (runBlocking { ops.previewSubtreeDeletion(id) } as DeletionPlan.Ready).preview
        fun deckIds() = env.allDecks().map { it.id }.toSet()
        fun missingParents() = runBlocking { db.deckDao().countMissingParents() }

        /**
         * Holds the database's write lock on another thread (optionally changing something first) until released, so
         * that an operation started meanwhile has to wait for it.
         */
        fun holdWriteLock(change: () -> Unit = {}): Held {
            val acquired = CountDownLatch(1)
            val release = CountDownLatch(1)
            val t = thread {
                db.runInTransaction {
                    change()
                    acquired.countDown()
                    release.await(30, TimeUnit.SECONDS)
                }
            }
            assertTrue("write lock taken", acquired.await(10, TimeUnit.SECONDS))
            return Held(release, t)
        }
    }

    private class Held(private val release: CountDownLatch, private val t: Thread) {
        fun release() {
            release.countDown()
            t.join(30_000)
        }
    }

    private fun rig(block: Rig.() -> Unit) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                V9Fixture.write(env.db.openHelper.writableDatabase)
                runBlocking { env.settings.setActivePairId(1L) }
                Rig(env).block()
            }
        }
    }

    /** Lets a started operation reach its wait for the database before the test goes on. */
    private fun settle() = Thread.sleep(400)

    private fun <T> background(block: suspend () -> T): Deferred<T> = CoroutineScope(Dispatchers.IO).async { block() }

    /**
     * A backup with [cards] in the deck at [path]. B2.6: a merge places decks by their path, so the backup names it
     * from the top.
     */
    private fun mergeJson(vararg cards: Pair<String, String>, path: List<String>) = FullBackupJson.encodeToString(
        BackupData.serializer(),
        BackupData(
            version = 3,
            decks = path.mapIndexed { i, name -> DeckEntity(id = i + 1L, name = name, createdAt = 1, parentId = if (i == 0) null else i.toLong()) },
            cards = cards.mapIndexed { i, (word, _) -> CardEntity(id = 1L + i, deckId = path.size.toLong(), word = word, meaning = "m", createdAt = 1, updatedAt = 1) }
        )
    )

    /** D3 of the fixture: below D1 › D2 — and D1 has two sub-decks named "D2" (2 and 26), so the merge is told which. */
    private val d3 = listOf("D1", "D2", "D3")
    private val intoD2 = TransferChoices(decks = mapOf(2L to DeckChoice.Into(2)))

    // ---------------------------------------------------------------- 1. restore

    /**
     * A deletion queued behind a full restore — which restores the **same** data, so identities and links coincide —
     * never runs on the restored dataset: with a screen session it is refused; without one it is stale, because it
     * compares the generation seen inside the transactions, which the restore advanced before committing.
     */
    @Test
    fun aDeletionQueuedBehindARestoreNeverTouchesTheRestoredData() = rig {
        val sameData = runBlocking { repo.exportBackupJson() }
        for (withSession in listOf(false, true)) {
            val preview = subtree(2)
            val session = DatasetGeneration.session()
            val reached = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            repo.restoreObserver = { stage ->
                if (stage == RestoreStage.READING_CHAPTERS) { reached.complete(Unit); release.await() } // advanced, not committed
            }
            val restore = background { repo.restoreBackupJson(sameData, SafetyBackup.SKIP) }
            runBlocking { withTimeout(10_000) { reached.await() } }
            val deletion = background {
                runCatching { if (withSession) withContext(session) { ops.delete(preview) } else ops.delete(preview) }
            }
            settle()
            release.complete(Unit)
            assertTrue(runBlocking { restore.await() }.success)
            repo.restoreObserver = null
            val restored = snapshot()
            val outcome = runBlocking { deletion.await() }
            if (withSession) assertTrue("refused: $outcome", outcome.exceptionOrNull() is StaleDatasetException)
            else assertTrue("stale: $outcome", outcome.getOrNull() is DeletionOutcome.Stale)
            assertEquals("the restored data is untouched (session: $withSession)", restored, snapshot())
            assertTrue(2L in deckIds())
        }
    }

    // ---------------------------------------------------------------- 2–3. merges

    /** A merge that adds a card to the subtree invalidates the confirmation — also when the count ends up the same. */
    @Test
    fun aMergeThatChangesTheAffectedIdentitiesInvalidatesTheConfirmation() = rig {
        val preview = subtree(2) // decks 2–6
        assertTrue(runBlocking { repo.mergeBackupJson(mergeJson("merged-in" to "m", path = d3), SafetyBackup.SKIP, intoD2) }.success)
        // Same count as previewed again: one card of the subtree removed, the merged one in its place.
        runBlocking { db.cardDao().deleteById(400) }
        assertEquals(preview.deletedCardIds.size, subtree(2).deletedCardIds.size)
        val before = snapshot()
        assertTrue(runBlocking { ops.delete(preview) } is DeletionOutcome.Stale)
        assertEquals(before, snapshot())
    }

    /** A merge elsewhere — cards into another deck, a new deck — leaves a confirmation of an unrelated subtree valid. */
    @Test
    fun anUnrelatedMergeDoesNotInvalidateASafeDeletion() = rig {
        val preview = subtree(2)
        assertTrue(runBlocking { repo.mergeBackupJson(mergeJson("elsewhere" to "m", path = listOf("D10")), SafetyBackup.SKIP) }.success)
        assertTrue(runBlocking { repo.mergeBackupJson(mergeJson("brand new" to "m", path = listOf("A deck the merge creates")), SafetyBackup.SKIP) }.success)
        assertEquals(DeletionOutcome.Done, runBlocking { ops.delete(preview) })
        assertTrue(deckIds().none { it in 2L..6L })
        assertTrue("the merged cards stay", runBlocking { db.cardDao().getAllCards() }.map { it.word }.containsAll(listOf("elsewhere", "brand new")))
    }

    // ---------------------------------------------------------------- 4. destinations re-checked

    @Test
    fun aDestinationThatDisappearsWhileTheOperationWaitsIsNeverUsed() = rig {
        // A move: deck 13 under deck 12, while 12 is being deleted.
        var held = holdWriteLock { db.openHelper.writableDatabase.execSQL("DELETE FROM decks WHERE id = 12") }
        val move = background { ops.moveDeck(13, 12) }
        settle()
        held.release()
        assertEquals(MoveCheck.Rejected(MoveCheck.Reason.UNKNOWN_PARENT), runBlocking { move.await() })
        assertEquals(10L, env.allDecks().single { it.id == 13L }.parentId)

        // Own cards moved to deck 11 when deleting 10 but keeping its lessons, while 11 is being deleted.
        val keep = (runBlocking { ops.previewDeletionKeepingDescendants(10, ChildDestination.DeletedDecksParent, DirectCards.MoveTo(11)) } as DeletionPlan.Ready).preview
        held = holdWriteLock { db.openHelper.writableDatabase.execSQL("DELETE FROM decks WHERE id = 11") }
        val deletion = background { ops.delete(keep) }
        settle()
        held.release()
        val before = snapshot()
        assertTrue(runBlocking { deletion.await() } is DeletionOutcome.Stale)
        assertEquals(before, snapshot())
        assertEquals("deck 10's own cards were not moved", 2, runBlocking { db.cardDao().cardIdsInDeck(10) }.size)
    }

    // ---------------------------------------------------------------- 5. cancellation

    @Test
    fun aQueuedOperationCancelledBeforeItsTransactionBeginsNeverRuns() = rig {
        val preview = subtree(2) // computed first: a preview made under the held lock would wait as well
        val before = snapshot()
        val held = holdWriteLock()
        val deletion = background { ops.delete(preview) }
        val move = background { ops.moveDeck(13, 11) }
        settle()
        deletion.cancel()
        move.cancel()
        held.release()
        runBlocking {
            for (job in listOf(deletion, move)) {
                try {
                    job.await()
                    fail("a cancelled operation completed")
                } catch (_: CancellationException) {
                    // expected: cancelled before its first change
                }
            }
        }
        assertEquals("nothing was deleted or moved", before, snapshot())
        assertEquals(DeletionOutcome.Done, runBlocking { ops.delete(preview) })
    }

    /**
     * Cancelled once past the point of no return: the transaction runs to its end and commits, and the operation reports
     * what really happened (Done) instead of a cancellation.
     */
    @Test
    fun anOperationCancelledAfterItsLastCheckpointCommitsAndReportsDone() = rig {
        val preview = subtree(2)
        var reported: DeletionOutcome? = null
        val caller = CoroutineScope(Dispatchers.IO).async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            reported = ops.delete(preview)
        }
        ops.pointOfNoReturnObserver = { caller.cancel() }
        try {
            caller.start()
            runBlocking { runCatching { withTimeout(10_000) { caller.await() } } }
        } finally {
            ops.pointOfNoReturnObserver = null
        }
        assertEquals("the operation reported the commit", DeletionOutcome.Done, reported)
        assertTrue("committed", deckIds().none { it in 2L..6L })
        assertTrue(caller.isCancelled)
    }

    // ---------------------------------------------------------------- 6. a failing bulk operation

    @Test
    fun aMergeOrRestoreFailingWhileADeletionWaitsLeavesTheDeletionValid() = rig {
        // A merge that fails part-way (at its first card) while the deletion waits: rolled back, so the deletion's
        // preview still describes the data exactly, and it runs.
        val first = subtree(2)
        val mergeReached = CompletableDeferred<Unit>()
        val mergeRelease = CompletableDeferred<Unit>()
        repo.mergeObserver = { mergeReached.complete(Unit); mergeRelease.await(); throw IllegalStateException("injected merge failure") }
        val merge = background { repo.mergeBackupJson(mergeJson("never" to "m", path = d3), SafetyBackup.SKIP, intoD2) }
        runBlocking { withTimeout(10_000) { mergeReached.await() } }
        val firstDeletion = background { ops.delete(first) }
        settle()
        mergeRelease.complete(Unit)
        assertFalse(runBlocking { merge.await() }.success)
        repo.mergeObserver = null
        assertEquals(DeletionOutcome.Done, runBlocking { firstDeletion.await() })
        assertTrue(deckIds().none { it in 2L..6L })

        // A restore that fails before its last step (the generation is not advanced): the same.
        val second = subtree(10)
        val restoreReached = CompletableDeferred<Unit>()
        val restoreRelease = CompletableDeferred<Unit>()
        val current = runBlocking { repo.exportBackupJson() }
        repo.restoreObserver = { stage ->
            if (stage == RestoreStage.CARDS) { restoreReached.complete(Unit); restoreRelease.await(); throw IllegalStateException("injected restore failure") }
        }
        val restore = background { repo.restoreBackupJson(current, SafetyBackup.SKIP) }
        runBlocking { withTimeout(10_000) { restoreReached.await() } }
        val secondDeletion = background { ops.delete(second) }
        settle()
        restoreRelease.complete(Unit)
        assertFalse(runBlocking { restore.await() }.success)
        repo.restoreObserver = null
        assertEquals(DeletionOutcome.Done, runBlocking { secondDeletion.await() })
        assertTrue(deckIds().none { it in 10L..13L })
    }

    // ---------------------------------------------------------------- 7. concurrent create, move, rename, delete

    @Test
    fun concurrentRenameAndMoveKeepBothChanges() = rig {
        repeat(20) { round ->
            val top = runBlocking { decks.createDeck("Top$round", "", 1L) }
            val a = runBlocking { decks.createDeck("A$round", "", 1L, top) }
            val b = runBlocking { decks.createDeck("B$round", "", 1L, top) }
            val child = runBlocking { decks.createDeck("C$round", "", 1L, a) }
            val stale = env.deckEntity(child) // read before the move: still under A
            runBlocking {
                listOf(
                    async(Dispatchers.IO) { decks.updateDeck(stale.copy(name = "Renamed$round")) },
                    async(Dispatchers.IO) { assertEquals(MoveCheck.Allowed, ops.moveDeck(child, b)) }
                ).awaitAll()
            }
            val stored = env.deckEntity(child)
            assertEquals("round $round", "Renamed$round", stored.name)
            assertEquals("round $round: the rename never undoes the move", b, stored.parentId)
        }
    }

    @Test
    fun concurrentCreateAndDeleteNeverLeaveAnOrphan() = rig {
        val missingBefore = missingParents()
        repeat(20) { round ->
            val book = runBlocking { decks.createDeck("Book$round", "", 1L) }
            val preview = subtree(book)
            val results = runBlocking {
                listOf(
                    async(Dispatchers.IO) { runCatching { decks.createDeck("Late$round", "", 1L, book) } },
                    async(Dispatchers.IO) { runCatching { ops.delete(preview) } }
                ).awaitAll()
            }
            val created = results[0]
            val deleted = results[1].getOrThrow()
            if (deleted == DeletionOutcome.Done) {
                assertTrue("round $round: created under a deleted book", created.exceptionOrNull() is InvalidDeckParentException)
            } else {
                assertTrue("round $round: $deleted", deleted is DeletionOutcome.Stale)
                assertTrue(created.isSuccess)
            }
            assertEquals("round $round: no orphan", missingBefore, missingParents())
        }
    }

    // ---------------------------------------------------------------- the main thread

    @Test
    fun waitingForTheDatabaseNeverBlocksTheMainThread() = rig {
        val preview = subtree(2)
        val held = holdWriteLock()
        val deletion = CoroutineScope(Dispatchers.Main).async { ops.delete(preview) }
        settle()
        val ran = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { ran.countDown() }
        assertTrue("the main thread runs while the deletion waits for the database", ran.await(2, TimeUnit.SECONDS))
        assertFalse(deletion.isCompleted)
        held.release()
        assertEquals(DeletionOutcome.Done, runBlocking { withTimeout(10_000) { deletion.await() } })
    }
}
