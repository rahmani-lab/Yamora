package com.rahmanilab.yamora.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.CardExportDto
import com.rahmanilab.yamora.data.backup.CardsExport
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.CardFileFormat
import com.rahmanilab.yamora.data.backup.ImportExportRepository.PreviewResult
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.TransferOutcome
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.added
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.problem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **Card files keep the hierarchy (B2.6, M1).** JSON and CSV exports carry each card's deck path; importing them
 * recreates the decks at their paths — at depth ≥ 10 and with the same names in different branches — and importing
 * again adds nothing. Malformed files are refused before any write; an import is all or nothing. Isolated in-memory
 * database and preferences.
 */
@RunWith(AndroidJUnit4::class)
class CardFileTransferTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private inner class Rig(val env: HierarchyTestEnv) {
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        val sql get() = env.db.openHelper.writableDatabase
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)

        /** word -> the path of its deck (names from the top). */
        fun cardPaths(): Map<String, List<String>> {
            val decks = runBlocking { env.db.deckDao().getAll() }.associateBy { it.id }
            return runBlocking { env.db.cardDao().getAllCards() }.groupBy { it.word }.mapValues { (_, cards) ->
                val path = ArrayList<String>()
                var cur: DeckEntity? = decks[cards.single().deckId]
                while (cur != null) { path += cur.name; cur = cur.parentId?.let { decks[it] } }
                path.reversed()
            }
        }

        fun clear() {
            sql.execSQL("DELETE FROM card_tag_cross_ref")
            sql.execSQL("DELETE FROM card_schedule")
            sql.execSQL("DELETE FROM cards")
            sql.execSQL("DELETE FROM decks")
        }
    }

    private fun rig(block: Rig.() -> Unit) {
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                runBlocking {
                    env.db.languagePairDao().insert(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main"))
                    env.settings.setActivePairId(1L)
                }
                Rig(env).block()
            }
        }
    }

    /**
     * Two branches with the same names — Spanish › Unit › Level 3 › … › Level 12 and French › Unit › … — twelve levels
     * deep, with cards at the second level and at the deepest one.
     */
    private fun Rig.buildTree() = runBlocking {
        val dao = env.db.deckDao()
        for (branch in listOf("Spanish", "French")) {
            var parent = dao.insert(DeckEntity(name = branch, createdAt = 1, languagePairId = 1))
            for (level in 2..12) {
                val name = if (level == 2) "Unit" else "Level $level"
                parent = dao.insert(DeckEntity(name = name, createdAt = level.toLong(), languagePairId = 1, parentId = parent))
                if (level == 2 || level == 12) {
                    env.db.cardDao().insert(CardEntity(deckId = parent, word = "$branch $level", meaning = "m", createdAt = 1, updatedAt = 1))
                }
            }
        }
    }

    private fun roundTrip(export: suspend ImportExportRepository.() -> String, import: suspend ImportExportRepository.(String) -> com.rahmanilab.yamora.data.backup.ImportResult) = rig {
        buildTree()
        val expected = cardPaths()
        assertEquals(12, expected.getValue("Spanish 12").size)
        val text = runBlocking { repo.export() }
        clear()

        // The preview's figures are the import's.
        val preview = (runBlocking { repo.previewCardFile(text, CardFileFormat.CARDS) } as PreviewResult.Ready).preview
        assertTrue(preview.isResolved)
        val result = runBlocking { repo.import(text) }
        assertTrue(result.message, result.success)
        assertEquals(preview.counts, result.added)
        assertEquals(4, result.added.cardsAdded)
        assertEquals(24, result.added.decksCreated)
        assertEquals("every card at its path, the same names in both branches", expected, cardPaths())

        // Again: every deck and card is there already.
        val again = runBlocking { repo.import(text) }
        assertTrue(again.message, again.success)
        assertEquals(0, again.added.cardsAdded)
        assertEquals(4, again.added.cardsAlreadyThere)
        assertEquals(0, again.added.decksCreated)
        assertEquals(24, runBlocking { env.db.deckDao().getAll() }.size)
    }

    @Test
    fun aJsonExportRoundTripsTheHierarchy() = roundTrip({ exportCardsJson() }, { importJson(it) })

    @Test
    fun aCsvExportRoundTripsTheHierarchy() = roundTrip({ exportCardsCsv() }, { importCsv(it) })

    /** Malformed files are refused before anything is written. */
    @Test
    fun malformedCardFilesAreRefusedBeforeAnyWrite() = rig {
        buildTree()
        val before = snapshot()
        for (text in listOf("{", "[", """{"version":1,"cards":5}""", """{"version":1,"cards":[{"word":3,"deckPath":"x"}]}""")) {
            val preview = runBlocking { repo.previewCardFile(text, CardFileFormat.CARDS) }
            assertEquals(text, PreviewResult.Refused(FileProblem.NotACardFile), preview)
            val result = runBlocking { repo.importJson(text) }
            assertEquals(text, FileProblem.NotACardFile, result.problem)
        }
        assertEquals(before, snapshot())
    }

    /** A hostile path thousands of levels deep is planned without overflowing, flagged past the soft limit. */
    @Test
    fun aVeryDeepPathIsPlannedSafely() = rig {
        val path = (1..3_000).map { "L$it" }
        val text = FullBackupJson.encodeToString(CardsExport.serializer(), CardsExport(cards = listOf(CardExportDto(deck = "L3000", deckPath = path, word = "deep"))))
        val preview = (runBlocking { repo.previewCardFile(text, CardFileFormat.CARDS) } as PreviewResult.Ready).preview
        assertTrue(preview.isResolved)
        assertTrue("advisory: beyond the soft level limit", preview.computation.plan.beyondSoftLevelLimit)
        assertEquals(3_000, preview.counts!!.decksCreated)
    }

    /** With a recovery backup (as a merge offers): the backup is the data from before, and Undo gives it back exactly. */
    @Test
    fun anImportWithARecoveryBackupIsUndoneExactly() = rig {
        val dir = File(ctx.noBackupFilesDir, "test-cardfile-${UUID.randomUUID()}")
        try {
            val store = RecoveryBackupStore(dir, FullBackupJson, AndroidFileSync::syncDirectory)
            val safe = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
            buildTree()
            val text = runBlocking { safe.exportCardsJson() }
            sql.execSQL("DELETE FROM cards WHERE word LIKE 'French%'")
            val before = snapshot()
            val preview = (runBlocking { safe.previewCardFile(text, CardFileFormat.CARDS) } as PreviewResult.Ready).preview
            val phases = mutableListOf<ImportExportRepository.Phase>()
            val result = runBlocking { safe.importCardFile(preview, ImportExportRepository.SafetyBackup.CREATE) { phases += it } }
            assertTrue(result.message, result.success)
            assertEquals(2, result.added.cardsAdded)
            assertEquals(listOf(ImportExportRepository.Phase.SAVING_RECOVERY_BACKUP, ImportExportRepository.Phase.IMPORTING), phases)
            val recovery = result.recoveryBackup ?: error("no recovery backup")
            assertEquals(RecoveryOperation.IMPORT, recovery.operation)
            val undo = runBlocking { safe.restoreBackupJson(recovery.file.readText(), ImportExportRepository.SafetyBackup.SKIP) }
            assertTrue(undo.message, undo.success)
            val after = snapshot()
            for (t in before.tables.keys.filter { it != "dictionary_cache" }) assertEquals("undo: $t", before.tables[t], after.tables[t])
        } finally {
            dir.deleteRecursively()
        }
    }

    /** An import that fails part-way writes nothing. */
    @Test
    fun aFailedImportWritesNothing() = rig {
        buildTree()
        val text = runBlocking { repo.exportCardsJson() }
        clear()
        val before = snapshot()
        repo.mergeObserver = { index -> if (index == 2) error("injected") }
        val result = runBlocking { repo.importJson(text) }
        repo.mergeObserver = null
        assertEquals(result.message, TransferOutcome.Failed("IllegalStateException"), result.outcome)
        assertEquals(before, snapshot())
    }
}
