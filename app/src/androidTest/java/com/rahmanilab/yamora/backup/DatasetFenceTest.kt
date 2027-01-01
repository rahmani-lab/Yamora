package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.ImportExportRepository.PreviewResult
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.repository.ChildDestination
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.StaleDatasetException
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.RestoreStage
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.ImportSelection
import com.rahmanilab.yamora.data.backup.SelectiveBundle
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckOperations
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.data.repository.ReadingRepository
import com.rahmanilab.yamora.data.repository.ReviewRepository
import com.rahmanilab.yamora.domain.model.Rating
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.domain.scheduler.FsrsScheduler
import com.rahmanilab.yamora.domain.scheduler.Sm2Scheduler
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext

/**
 * **Concurrent-write safety across a restore (B2.0.2).** After a full restore the same ids name different entities. A
 * write prepared against the replaced data — a review answer, a card edit, a deck change, a Quick Lookup save — must
 * never land on an unrelated restored entity. Screens run their writes in a [DatasetGeneration.session]; the
 * repositories check it inside their write transaction.
 *
 * The incoming backup deliberately **reuses** the fixture's ids (workspace 1, decks 1 and 2, cards 100 and 101) for
 * different content. Isolated databases and preferences only.
 */
@RunWith(AndroidJUnit4::class)
class DatasetFenceTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private class Rig(val db: YamoraDatabase, val prefs: IsolatedSettings) {
        val settings = prefs.repository
        val decks = DeckRepository(db.deckDao(), db)
        val ops = DeckOperations(db)
        val cards = CardRepository(db)
        val review = ReviewRepository(db, Sm2Scheduler(), FsrsScheduler(), settings)
        val reading = ReadingRepository(db, decks, settings)
        val workspaces = LanguagePairRepository(db, settings)
        val bundles = BundleRepository(db, cards, decks, settings)
        val repo = ImportExportRepository(db, decks, cards, settings)
        fun snapshot() = DatabaseSnapshot.take(db.openHelper.readableDatabase)
        fun restoreIncoming(): Boolean = runBlocking { repo.restoreBackupJson(incoming(), SafetyBackup.SKIP) }.success
    }

    private fun rig(fileDb: Boolean = false, block: Rig.() -> Unit) {
        val name = "fence-${UUID.randomUUID()}.db"
        val db = if (fileDb) Room.databaseBuilder(ctx, YamoraDatabase::class.java, name).build()
        else Room.inMemoryDatabaseBuilder(ctx, YamoraDatabase::class.java).build()
        try {
            IsolatedSettings(ctx).use { prefs ->
                V9Fixture.writeMigrated(db.openHelper.writableDatabase)
                runBlocking { prefs.repository.setActivePairId(1L) }
                Rig(db, prefs).block()
            }
        } finally {
            db.close()
            if (fileDb) ctx.deleteDatabase(name)
        }
    }

    companion object {
        /** Same ids as the fixture's workspace 1, decks 1–2 and cards 100–101 — different content. */
        fun incoming(): String = FullBackupJson.encodeToString(
            BackupData.serializer(),
            BackupData(
                version = 3,
                languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "en", targetCode = "de", createdAt = 9, name = "Restored")),
                decks = listOf(
                    DeckEntity(id = 1, name = "Restored deck A", createdAt = 9, languagePairId = 1),
                    DeckEntity(id = 2, name = "Restored deck B", createdAt = 9, languagePairId = 1)
                ),
                cards = listOf(
                    CardEntity(id = 100, deckId = 1, word = "restored-100", meaning = "restored", createdAt = 9, updatedAt = 9),
                    CardEntity(id = 101, deckId = 2, word = "restored-101", meaning = "restored", createdAt = 9, updatedAt = 9)
                ),
                schedules = listOf(
                    CardScheduleEntity(cardId = 100, state = "REVIEW", dueAt = 9, repetitions = 7, intervalDays = 30),
                    CardScheduleEntity(cardId = 101, state = "NEW", dueAt = 9)
                )
            )
        )
    }

    /** Runs [write] in [session] and asserts it is refused. */
    private fun assertRefused(what: String, session: CoroutineContext, write: suspend () -> Unit) {
        try {
            runBlocking { withContext(session) { write() } }
            fail("$what prepared before the restore must be refused")
        } catch (e: StaleDatasetException) {
            // refused, nothing written
        }
    }

    // ---------------------------------------------------------------- the hazard

    /**
     * Why the fence exists: without a session, an answer prepared for the old card 100 lands on the **unrelated**
     * restored card 100 (its schedule and review history change). Screens therefore always write within a session.
     */
    @Test
    fun withoutASessionAStaleAnswerWouldChangeAnUnrelatedRestoredCard() = rig {
        val oldCard = runBlocking { cards.getCard(100) }!!
        assertTrue(restoreIncoming())
        val restoredBefore = runBlocking { db.cardScheduleDao().getByCardId(100) }!!
        runBlocking { review.answer(oldCard, Rating.AGAIN) }
        val restoredAfter = runBlocking { db.cardScheduleDao().getByCardId(100) }!!
        assertNotEquals("the hazard: the restored card's schedule was changed by a stale answer", restoredBefore, restoredAfter)
    }

    // ---------------------------------------------------------------- refused writes

    @Test
    fun aReviewAnswerPreparedBeforeARestoreIsRefused() = rig {
        val session = DatasetGeneration.session()
        val oldCard = runBlocking { cards.getCard(100) }!!
        assertTrue(restoreIncoming())
        val after = snapshot()
        assertRefused("a review answer", session) { review.answer(oldCard, Rating.AGAIN) }
        assertEquals(after, snapshot())
    }

    @Test
    fun cardDeckReadingAndWorkspaceWritesPreparedBeforeARestoreAreRefused() = rig {
        val session = DatasetGeneration.session()
        val oldCard = runBlocking { cards.getCard(100) }!!.card
        val oldDeck1 = runBlocking { decks.getDeck(1) }!!
        val oldDeck2 = runBlocking { decks.getDeck(2) }!!
        val oldChapter = runBlocking { db.readingDao().getAllChapters() }.single()
        val oldWorkspace = runBlocking { workspaces.getPair(2) }!!
        // Deck operations previewed on the old data (B2.2c): a subtree deletion and a keep-the-lessons deletion.
        val oldSubtreeDeletion = (runBlocking { ops.previewSubtreeDeletion(2) } as DeletionPlan.Ready).preview
        val oldKeepDeletion = (runBlocking { ops.previewDeletionKeepingDescendants(10, ChildDestination.DeletedDecksParent, DirectCards.Delete) } as DeletionPlan.Ready).preview
        assertTrue(restoreIncoming())
        // The restored data has a chapter and a workspace 2 again, so stale writes would have targets.
        runBlocking {
            db.languagePairDao().insert(LanguagePairEntity(id = 2, sourceCode = "fr", targetCode = "en", createdAt = 9, name = "Restored 2"))
            val book = db.readingDao().insertBook(ReadingBookEntity(title = "Restored book", createdAt = 9, updatedAt = 9, workspaceId = 1))
            db.readingDao().insertChapter(ReadingChapterEntity(id = oldChapter.id, bookId = book, title = "Restored chapter", orderIndex = 0, content = "x", createdAt = 9, updatedAt = 9))
        }
        val after = snapshot()

        assertRefused("a card edit", session) { cards.updateCard(oldCard.copy(word = "stale edit"), emptyList()) }
        assertRefused("a card delete", session) { cards.deleteCard(oldCard) }
        assertRefused("a card delete by id", session) { cards.deleteCardById(oldCard.id) }
        assertRefused("card links", session) { cards.setLinkedCards(100, listOf(101)) }
        assertRefused("a new card in an old deck", session) { cards.addCard(oldCard.copy(id = 0, word = "new"), emptyList()) }
        assertRefused("a Quick Lookup save", session) { cards.addCardIfNew(oldCard.copy(id = 0, word = "looked up"), emptyList()) }
        assertRefused("a deck rename", session) { decks.updateDeck(oldDeck1.copy(name = "stale rename")) }
        assertRefused("a sub-deck under an old parent", session) { decks.createDeck("Stale child", "", 1L, parentId = 1L) }
        assertRefused("a deck's subtree deletion", session) { ops.delete(oldSubtreeDeletion) }
        assertRefused("a deletion keeping the lessons", session) { ops.delete(oldKeepDeletion) }
        assertRefused("a deck move", session) { ops.moveDeck(oldDeck2.id, null) }
        assertRefused("a chapter edit", session) { reading.updateChapter(oldChapter, "stale", "stale") }
        assertRefused("a chapter delete", session) { reading.deleteChapter(oldChapter) }
        assertRefused("a workspace rename", session) { workspaces.updateWorkspace(oldWorkspace.id, "stale", WorkspaceMode.LANGUAGE) }
        assertRefused("a workspace delete", session) { workspaces.deletePair(oldWorkspace) }

        assertEquals("no stale write changed the restored data", after, snapshot())
    }

    /**
     * B2.2c: a deletion previewed before a restore and confirmed after it — even without a screen session — is reported
     * stale and deletes nothing: the preview carries its dataset generation, and the restored decks 1 and 2 are others.
     */
    @Test
    fun aDeletionPreviewedBeforeARestoreDeletesNothingAfterIt() = rig {
        val preview = (runBlocking { ops.previewSubtreeDeletion(2) } as DeletionPlan.Ready).preview
        assertTrue(restoreIncoming())
        val after = snapshot()
        assertTrue(runBlocking { ops.delete(preview) } is DeletionOutcome.Stale)
        assertEquals(after, snapshot())
    }

    /** A write waiting behind the restore's lock is refused when it finally runs; it never lands in the restored data. */
    @Test
    fun aWriteQueuedBehindTheRestoreIsRefused() = rig(fileDb = true) {
        val session = DatasetGeneration.session()
        val oldCard = runBlocking { cards.getCard(100) }!!.card
        var outcome: Throwable? = null
        val writerDone = CountDownLatch(1)
        var writerFinishedDuringRestore = true
        repo.restoreObserver = { stage ->
            if (stage == RestoreStage.CLEARED) {
                thread {
                    outcome = runCatching { runBlocking { withContext(session) { cards.updateCard(oldCard.copy(word = "queued stale edit"), emptyList()) } } }.exceptionOrNull()
                    writerDone.countDown()
                }
                writerFinishedDuringRestore = writerDone.await(700, TimeUnit.MILLISECONDS)
            }
        }
        assertTrue(restoreIncoming())
        assertTrue(writerDone.await(20, TimeUnit.SECONDS))
        assertTrue("the writer waited for the restore", !writerFinishedDuringRestore)
        assertTrue("refused after the restore committed: $outcome", outcome is StaleDatasetException)
        assertEquals("restored-100", runBlocking { cards.getCard(100) }!!.card.word)
    }

    // ---------------------------------------------------------------- allowed writes

    /** Editing and review work right after a restore, without restarting the app: screens loaded afterwards write normally. */
    @Test
    fun screensLoadedAfterTheRestoreWriteNormally() = rig {
        assertTrue(restoreIncoming())
        val session = DatasetGeneration.session()
        val restored = runBlocking { cards.getCard(100) }!!
        runBlocking {
            withContext(session) {
                cards.updateCard(restored.card.copy(word = "edited after"), emptyList())
                review.answer(restored, Rating.GOOD)
                val deck = decks.createDeck("Created after", "", 1L, parentId = 1L)
                cards.addCard(CardEntity(deckId = deck, word = "added after", meaning = "m", createdAt = 10, updatedAt = 10), emptyList())
                decks.updateDeck(decks.getDeck(2)!!.copy(name = "Renamed after"))
                workspaces.updateWorkspace(1L, "Renamed workspace", WorkspaceMode.LANGUAGE)
            }
        }
        assertEquals("edited after", runBlocking { cards.getCard(100) }!!.card.word)
        assertEquals("Renamed after", runBlocking { decks.getDeck(2) }!!.name)
        assertTrue(runBlocking { db.cardDao().getAllCards() }.any { it.word == "added after" })
        assertEquals(1, runBlocking { db.reviewLogDao().getAll() }.count { it.cardId == 100L })
    }

    /** A restore that rolls back (here after the generation was advanced) leaves the old data — and old sessions — valid. */
    @Test
    fun aRolledBackRestoreKeepsOpenScreensWorking() = rig {
        val session = DatasetGeneration.session()
        val generation = DatasetGeneration.current()
        repo.restoreObserver = { if (it == RestoreStage.READING_CHAPTERS) error("injected after the generation advanced") }
        assertTrue(!restoreIncoming())
        assertEquals(generation, DatasetGeneration.current())
        val oldCard = runBlocking { cards.getCard(100) }!!
        runBlocking { withContext(session) { cards.updateCard(oldCard.card.copy(word = "still fine"), emptyList()) } }
        assertEquals("still fine", runBlocking { cards.getCard(100) }!!.card.word)
    }

    /**
     * The generation screens see changes only when the restore's transaction has committed: a restore that rolls back
     * after advancing the fence is never shown (no tab is reset, Quick Lookup stays open), and a committed one is shown
     * once, after the commit.
     */
    @Test
    fun screensSeeTheNewGenerationOnlyAfterTheCommit() = rig {
        val start = DatasetGeneration.current()
        val seen = java.util.Collections.synchronizedList(mutableListOf<Long>())
        val watcher = CoroutineScope(Dispatchers.Default).launch { DatasetGeneration.value.collect { seen += it } }
        Thread.sleep(200)
        var insideTransaction = -1L
        repo.restoreObserver = {
            if (it == RestoreStage.READING_CHAPTERS) {
                insideTransaction = DatasetGeneration.current()
                error("injected after the fence advanced")
            }
        }
        assertTrue(!restoreIncoming())
        assertEquals("not shown inside the transaction", start, insideTransaction)
        assertEquals("a rolled-back restore is never shown", start, DatasetGeneration.current())

        var atCommit = -1L
        repo.restoreObserver = {
            if (it == RestoreStage.READING_CHAPTERS) insideTransaction = DatasetGeneration.current()
            if (it == RestoreStage.COMMITTED) atCommit = DatasetGeneration.current()
        }
        assertTrue(restoreIncoming())
        assertEquals("still not shown inside the transaction", start, insideTransaction)
        assertNotEquals("shown once committed", start, atCommit)
        Thread.sleep(300)
        watcher.cancel()
        assertEquals("screens saw exactly two values: before, and after the committed restore", listOf(start, atCommit), seen.toList().distinct())
    }

    /**
     * A screen opened while a restore is still running reads the last committed data, so its writes belong to that data:
     * refused once the restore commits (they would land on restored entities with the same ids), allowed if it rolls back.
     * Generation numbers are never reused, so a screen from a rolled-back restore cannot match a later one.
     */
    @Test
    fun aScreenOpenedDuringARestoreBelongsToTheReplacedData() = rig {
        var openedDuringRolledBack: CoroutineContext? = null
        repo.restoreObserver = {
            if (it == RestoreStage.READING_CHAPTERS) {
                openedDuringRolledBack = DatasetGeneration.session()
                error("injected")
            }
        }
        assertTrue(!restoreIncoming())
        val oldCard = runBlocking { cards.getCard(100) }!!.card
        runBlocking { withContext(openedDuringRolledBack!!) { cards.updateCard(oldCard.copy(word = "fine after rollback"), emptyList()) } }

        var openedDuringCommitted: CoroutineContext? = null
        repo.restoreObserver = { if (it == RestoreStage.READING_CHAPTERS) openedDuringCommitted = DatasetGeneration.session() }
        assertTrue(restoreIncoming())
        val after = snapshot()
        assertRefused("a write from a screen opened during the restore", openedDuringCommitted!!) {
            cards.updateCard(oldCard.copy(word = "stale"), emptyList())
        }
        assertRefused("a write from a screen opened during the rolled-back restore", openedDuringRolledBack!!) {
            cards.updateCard(oldCard.copy(word = "stale"), emptyList())
        }
        assertEquals(after, snapshot())
    }

    @Test
    fun rememberedDecksAreForgottenByARestore() = rig {
        runBlocking {
            settings.setLastDeckId(2)
            settings.setLastVocabularyDeckId(2)
        }
        assertTrue(restoreIncoming())
        assertEquals(-1L, runBlocking { settings.currentLastDeckId() })
        assertEquals(-1L, runBlocking { settings.currentLastVocabularyDeckId() })
    }

    // ---------------------------------------------------------------- one data operation at a time

    @Test
    fun noOtherDataOperationCanRunDuringARestore() = rig {
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        repo.restoreObserver = { if (it == RestoreStage.CARDS) { inside.countDown(); release.await(20, TimeUnit.SECONDS) } }
        var restored = false
        val restore = thread { restored = restoreIncoming() }
        assertTrue(inside.await(20, TimeUnit.SECONDS))
        assertEquals(DataOperations.Kind.RESTORE, DataOperations.running.value)
        val busy = TransferOutcome.Busy
        assertEquals(busy, runBlocking { repo.restoreBackupJson(incoming(), SafetyBackup.SKIP) }.outcome)
        assertEquals(busy, runBlocking { repo.mergeBackupJson(incoming(), SafetyBackup.SKIP) }.outcome)
        assertEquals(busy, runBlocking { repo.importJson("""{"version":1,"cards":[]}""") }.outcome)
        assertEquals(busy, runBlocking { repo.importCsv("word,meaning\na,b") }.outcome)
        val previewText = incoming()
        assertEquals("a preview is refused too", PreviewResult.Busy, runBlocking { repo.previewMerge(BackupSource.of(previewText), previewText.length.toLong()) })
        try {
            runBlocking { bundles.import(SelectiveBundle(), ImportSelection(emptySet(), emptySet(), false)) }
            fail("selective import must be refused during a restore")
        } catch (e: DataOperationBusyException) {
            // refused
        }
        release.countDown()
        restore.join(30_000)
        assertTrue(restored)
        assertEquals(null, DataOperations.running.value)
    }
}
