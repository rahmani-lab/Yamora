package com.rahmanilab.yamora.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FileProblem
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.CardFileFormat
import com.rahmanilab.yamora.data.backup.ImportExportRepository.PreviewResult
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.backup.TransferCounts
import com.rahmanilab.yamora.data.backup.TransferPreview
import com.rahmanilab.yamora.data.backup.TransferQuestion
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.domain.transfer.DeckChoice
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.domain.transfer.WorkspaceReason
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.added
import com.rahmanilab.yamora.testsupport.mergePreviewOf
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.problem
import com.rahmanilab.yamora.testsupport.restored
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * **M1 (B2.6) physical-device acceptance: the checklist's figures.** The package's files (`assets/acceptance/b26-*`, the
 * same files as in `yamora-b2.6-acceptance.zip`) go through the real repository **in the checklist's order**, and every
 * figure the checklist states is asserted. If this test passes, the checklist's numbers are the app's.
 *
 * In-memory database, isolated settings, a recovery folder of the test's own.
 */
@RunWith(AndroidJUnit4::class)
class BackupAcceptanceDataTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open("acceptance/$name").use { it.readBytes().decodeToString() }

    private class Rig(val env: HierarchyTestEnv, val repo: ImportExportRepository) {
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun decks(): List<DeckEntity> = runBlocking { env.db.deckDao().getAll() }
        fun pathOf(deckId: Long): String {
            val byId = decks().associateBy { it.id }
            return generateSequence(byId[deckId]) { d -> d.parentId?.let { byId[it] } }.map { it.name }.toList().reversed().joinToString(" / ")
        }
        fun deckAt(workspace: Long, path: String): DeckEntity = decks().single { it.languagePairId == workspace && pathOf(it.id) == path }
        fun card(word: String) = runBlocking { env.db.cardDao().getAllCards() }.single { it.word == word }
        fun cardsIn(deckId: Long) = runBlocking { env.db.cardDao().getAllCards() }.filter { it.deckId == deckId }.map { it.word }.toSet()
        fun cardFilePreview(text: String): TransferPreview =
            (runBlocking { repo.previewCardFile(text, CardFileFormat.CARDS) } as PreviewResult.Ready).preview
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-b26-acceptance-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { s ->
                HierarchyTestEnv(s.repository).use { env ->
                    val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
                    Rig(env, ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)).block()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private val deutschNew = TransferChoices(workspaces = mapOf(2L to WorkspaceTarget.New))

    @Test
    fun theChecklistInItsOrder() = rig {
        // ---- B. Restore the starting data.
        val restored = runBlocking { repo.restoreBackupJson(asset("b26-base.json"), SafetyBackup.CREATE) }
        assertTrue(restored.message, restored.success)
        assertEquals(9, restored.restored.cards)
        assertEquals(6, restored.restored.decks)
        assertEquals(1, restored.restored.workspaces)
        assertEquals(4, restored.restored.reviewRecords)
        assertEquals(RecoveryOperation.RESTORE, restored.recoveryBackup!!.operation)
        val ws = decks().single { it.name == "English File" }.languagePairId

        // ---- C. Import the deep card file: 22 decks created, 6 cards added.
        val csv = asset("b26-cards.csv")
        val first = cardFilePreview(csv)
        assertTrue(first.isResolved)
        assertEquals(TransferCounts(workspacesUsed = 1, decksCreated = 22, cardsAdded = 6), first.counts)
        val imported = runBlocking { repo.importCardFile(first, SafetyBackup.CREATE) }
        assertTrue(imported.message, imported.success)
        assertEquals(first.counts, imported.added)
        assertEquals(RecoveryOperation.IMPORT, imported.recoveryBackup!!.operation)
        assertEquals("Spanish / Level 1", pathOf(card("hola").deckId))
        assertEquals("Spanish / " + (1..10).joinToString(" / ") { "Level $it" }, pathOf(card("adiós").deckId))
        assertEquals("French / " + (1..10).joinToString(" / ") { "Level $it" }, pathOf(card("merci").deckId))

        // ---- D. The same file again: nothing new.
        val again = cardFilePreview(csv)
        assertEquals(TransferCounts(workspacesUsed = 1, decksMerged = 22, cardsAlreadyThere = 6), again.counts)
        assertTrue(runBlocking { repo.importCardFile(again) }.success)

        // ---- E. Round trips: the app's own JSON and CSV exports import as "nothing new".
        for ((name, text) in listOf("JSON" to runBlocking { repo.exportCardsJson() }, "CSV" to runBlocking { repo.exportCardsCsv() })) {
            val p = cardFilePreview(text)
            assertEquals(name, TransferCounts(workspacesUsed = 1, decksMerged = 28, cardsAlreadyThere = 15), p.counts)
            assertTrue(name, runBlocking { repo.importCardFile(p) }.success)
        }
        assertEquals(28, decks().size)

        // ---- F. A second top-level "Travel", created by hand (B2.5 warns and keeps both).
        val secondTravel = runBlocking { env.decks.createDeck("Travel", "", ws, null) }
        val beforeMerge = snapshot()

        // ---- G. Merge: two questions, then the figures.
        val merge = asset("b26-merge.json")
        val open = runBlocking { repo.mergePreviewOf(merge) }
        assertFalse(open.isResolved)
        val wsQ = open.overview.questions.filterIsInstance<TransferQuestion.Workspace>().single()
        assertEquals(WorkspaceReason.NO_MATCH, wsQ.reason)
        assertEquals("Deutsch", wsQ.source!!.name)
        val deckQ = open.overview.questions.filterIsInstance<TransferQuestion.Deck>().single()
        assertEquals(listOf("Travel"), deckQ.sourcePath)
        val travel = decks().filter { it.name == "Travel" && it.parentId == null }.minBy { it.id } // the restored one
        assertEquals(listOf(travel.id, secondTravel), deckQ.candidates.map { it.deckId })
        assertEquals("cards in each candidate", listOf(3, 0), deckQ.candidates.map { it.cards })
        assertEquals("sub-decks in each candidate", listOf(1, 0), deckQ.candidates.map { it.subDecks })
        val answers = deutschNew.copy(decks = mapOf(deckQ.sourceDeckId to DeckChoice.Into(travel.id)))
        val ready = runBlocking { repo.mergePreviewOf(merge, answers) }
        assertTrue(ready.isResolved)
        val expected = TransferCounts(
            workspacesCreated = 1, workspacesUsed = 1, decksCreated = 6, decksMerged = 4, cardsAdded = 8, cardsAlreadyThere = 2,
            cardsRepeated = 1, schedules = 1, reviewRecords = 2, tagLinks = 1, cardLinks = 1, books = 1, chapters = 1
        )
        assertEquals(expected, ready.counts)
        val merged = runBlocking { repo.mergeBackup(BackupSource.of(merge), merge.length.toLong(), SafetyBackup.CREATE, ready) }
        assertTrue(merged.message, merged.success)
        assertEquals(expected, merged.added)
        assertEquals(RecoveryOperation.MERGE, merged.recoveryBackup!!.operation)

        // ---- H. Where everything went; the cards already here unchanged.
        val deutsch = runBlocking { env.db.languagePairDao().getAll() }.single { it.name == "Deutsch" }.id
        assertEquals(emptySet<String>(), cardsIn(deckAt(ws, "English File / Unit 1 / Grammar").id))
        assertEquals(setOf("library"), cardsIn(deckAt(ws, "English File / Unit 3").id))
        assertEquals(setOf("novel", "chapter"), cardsIn(deckAt(ws, "English File / Unit 3 / Reading").id))
        assertEquals("Phrases is below the chosen Travel", travel.id, deckAt(ws, "Travel / Phrases").parentId)
        assertEquals(setOf("Where is the gate?", "One ticket, please"), cardsIn(deckAt(ws, "Travel / Phrases").id))
        assertEquals(setOf("sein", "haben"), cardsIn(deckAt(deutsch, "Verben / Unregelmäßig").id))
        assertEquals(setOf("resilient", "brave", "calm", "determined"), cardsIn(deckAt(ws, "English File / Unit 1 / Vocabulary").id))
        val resilient = card("resilient")
        assertEquals("مقاوم", resilient.meaning)
        assertEquals(12, runBlocking { env.db.cardScheduleDao().getByCardId(resilient.id) }!!.intervalDays)
        assertEquals(3, runBlocking { env.db.reviewLogDao().getAll() }.count { it.cardId == resilient.id })
        val determined = card("determined")
        assertEquals(9, runBlocking { env.db.cardScheduleDao().getByCardId(determined.id) }!!.intervalDays)
        assertEquals(2, runBlocking { env.db.reviewLogDao().getAll() }.count { it.cardId == determined.id })

        // ---- I. Undo the merge: the data exactly as before it.
        val undo = runBlocking { repo.restoreBackupJson(merged.recoveryBackup!!.file.readText(), SafetyBackup.SKIP) }
        assertTrue(undo.message, undo.success)
        val afterUndo = snapshot()
        for (t in beforeMerge.tables.keys.filter { it != "dictionary_cache" }) assertEquals("undo: $t", beforeMerge.tables[t], afterUndo.tables[t])

        // ---- J. Merge again (the same answers), then a third time: nothing new; only the Travel question remains.
        val redo = runBlocking { repo.mergeBackupJson(merge, SafetyBackup.SKIP, answers) }
        assertEquals(expected, redo.added)
        val third = runBlocking { repo.mergePreviewOf(merge) }
        assertEquals("the new workspace matches now; Travel is still two decks", listOf(deckQ.sourceDeckId), third.overview.questions.map { (it as TransferQuestion.Deck).sourceDeckId })
        val thirdReady = runBlocking { repo.mergePreviewOf(merge, TransferChoices(decks = mapOf(deckQ.sourceDeckId to DeckChoice.Into(travel.id)))) }
        // Both copies of "library" in the file are cards already here now (a repeat is counted only among added cards).
        assertEquals(TransferCounts(workspacesUsed = 2, decksMerged = 10, cardsAlreadyThere = 11), thirdReady.counts)

        // ---- K. Refusals, with nothing changed.
        val beforeRefusals = snapshot()
        assertEquals(FileProblem.NotAFullBackup, runBlocking { repo.restoreBackupJson(csv, SafetyBackup.CREATE) }.problem)
        assertEquals(PreviewResult.Refused(FileProblem.NotACardFile), runBlocking { repo.previewCardFile(asset("b26-not-a-card-file.json"), CardFileFormat.CARDS) })
        assertEquals(beforeRefusals, snapshot())
    }
}
