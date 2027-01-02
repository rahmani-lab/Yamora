package com.rahmanilab.yamora.hierarchy

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.backup.DatabaseSnapshot
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.repository.DeckReorganizer
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.backup.DataOperationUi
import com.rahmanilab.yamora.ui.backup.UndoOffer
import com.rahmanilab.yamora.ui.decks.DecksUiState
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeStep
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeUi
import com.rahmanilab.yamora.ui.navigation.Routes
import com.rahmanilab.yamora.ui.review.ReviewViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.UUID

/**
 * **Merge and Group through the real Decks ViewModel (M2)**: the flow's steps and safeguards as the screen drives them,
 * on an in-memory database with isolated settings and a real recovery-backup store.
 *
 * * R-1: the operation comes first; changing it clears the selection.
 * * R-2: a mixed deck in Merge mode blocks Next until its cards are chosen.
 * * R-3: the new deck's daily-review setting is applied as chosen.
 * * The result offers Undo (the recovery restore), which gives every row back.
 * * A stale preview is replaced by the fresh one; a restore closes the flow.
 * * Study this deck only: the review queue holds the deck's own cards alone.
 */
@RunWith(AndroidJUnit4::class)
class DeckReorganizeViewModelTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private class Rig(val env: HierarchyTestEnv, dir: File) : AutoCloseable {
        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings, store)
        val recovery = RecoveryBackupRepository(store, repo, env.db)
        val reorganizer = DeckReorganizer(env.operations, env.settings, repo)
        val vm: DecksViewModel = env.decksViewModel(reorganizer = reorganizer, recovery = recovery)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val messages: MutableList<UiText> = Collections.synchronizedList(ArrayList())
        val undos: MutableList<UndoOffer> = Collections.synchronizedList(ArrayList())
        private val keep: Job = scope.launch {
            launch { vm.state.collect {} }
            launch { vm.reorganizeView.collect {} }
            launch { vm.messages.collect { messages += it } }
            launch { vm.undoOffers.collect { undos += it } }
        }

        // The active workspace's own row, as a real database always has it (a restore recreates it otherwise).
        private val workspace = runBlocking {
            env.db.languagePairDao().insert(com.rahmanilab.yamora.data.local.entity.LanguagePairEntity(id = env.pair, sourceCode = "fa", targetCode = "en", createdAt = 1))
        }

        // Book (own cards) › Unit 1 (own cards) › Vocab; Travel (a leaf).
        val book = env.deck("Book")
        val unit1 = env.deck("Unit 1", book)
        val vocab = env.deck("Vocab", unit1)
        val travel = env.deck("Travel")

        init {
            for (d in listOf(book, unit1, vocab, travel)) env.fill(d)
            ready()
        }

        fun ready(): DecksUiState.Ready = runBlocking {
            withTimeout(10_000) { vm.state.filterIsInstance<DecksUiState.Ready>().first { it.overview.deckCount == env.allDecks().size } }
        }

        fun until(what: String, test: (ReorganizeUi?) -> Boolean): ReorganizeUi? = runBlocking {
            withTimeout(10_000) {
                while (!test(vm.reorganize.value)) kotlinx.coroutines.delay(20)
                vm.reorganize.value
            }.also { assertTrue(what, test(it)) }
        }

        fun snapshot(): DatabaseSnapshot = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)

        override fun close() {
            keep.cancel()
            scope.cancel()
            vm.stopAndWait()
        }
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-reorganize-vm-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { s -> HierarchyTestEnv(s.repository).use { e -> Rig(e, dir).use(block) } }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aMergeFromARowWithItsScopeChosenThenUndone() = rig {
        val before = snapshot()
        vm.openReorganize(book)
        until("opened") { it?.step == ReorganizeStep.OPERATION }
        // R-1: nothing is selected, and Next does nothing, until the operation is chosen.
        vm.reorganizeNext()
        assertEquals(ReorganizeStep.OPERATION, vm.reorganize.value!!.step)
        vm.chooseReorganizeKind(ReorganizationKind.MERGE)
        until("the row's deck selected, no scope yet (R-2)") { it?.selections == mapOf(book to null) }
        vm.reorganizeNext()
        until("on the selection step") { it?.step == ReorganizeStep.SELECT }
        // R-2: Book has its own cards and sub-decks: Next is blocked until its cards are chosen.
        vm.reorganizeNext()
        assertEquals(ReorganizeStep.SELECT, vm.reorganize.value!!.step)
        vm.setReorganizeScope(book, DeckScope.SUBTREE)
        until("scope chosen") { it?.selections?.get(book) == DeckScope.SUBTREE }
        vm.toggleReorganizeSelection(travel)
        vm.reorganizeNext()
        until("on the form") { it?.step == ReorganizeStep.FORM }
        vm.setReorganizeName("Everything")
        vm.setReorganizeDailyReview(false)
        // The source decks need an explicit choice: the preview is not computed without it.
        vm.reorganizeNext()
        assertEquals(ReorganizeStep.FORM, vm.reorganize.value!!.step)
        vm.setReorganizeDeleteEmptied(true)
        until("delete chosen") { it?.deleteEmptied == true }
        vm.reorganizeNext()
        val preview = until("the preview") { it?.step == ReorganizeStep.PREVIEW }!!.preview!!
        assertEquals(20, preview.movedCardIds.size)
        assertEquals(setOf(book, unit1, vocab, travel), preview.deletedDecks.map { it.id }.toSet())
        assertTrue(preview.deletedDecks.indexOfFirst { it.id == vocab } < preview.deletedDecks.indexOfFirst { it.id == book })
        vm.confirmReorganize()
        until("closed after the commit") { it == null }
        val offer = runBlocking { withTimeout(10_000) { while (undos.isEmpty()) kotlinx.coroutines.delay(20); undos.first() } }
        val decks = env.allDecks()
        assertEquals(listOf("Everything"), decks.map { it.name })
        assertTrue("R-3: not in the daily review, as chosen", decks.single().id in runBlocking { env.settings.currentExcludedDeckIds() })

        // Undo: the recovery restore, after its confirmation, gives every row back.
        vm.requestUndo(offer)
        runBlocking { withTimeout(10_000) { vm.dataOperations.ui.first { it is DataOperationUi.ConfirmRecovery } } }
        vm.setUndoSafetyBackup(false)
        vm.confirmUndo()
        runBlocking { withTimeout(30_000) { vm.dataOperations.ui.first { it == DataOperationUi.None } } }
        val undone = snapshot()
        for (table in before.tables.keys) assertEquals("table $table after Undo", before.tables[table], undone.tables[table])
    }

    @Test
    fun changingTheOperationClearsTheSelection() = rig {
        vm.openReorganize()
        vm.chooseReorganizeKind(ReorganizationKind.GROUP)
        vm.reorganizeNext()
        until("selecting") { it?.step == ReorganizeStep.SELECT }
        vm.toggleReorganizeSelection(travel)
        vm.toggleReorganizeSelection(unit1)
        until("two selected") { it?.selections?.size == 2 }
        vm.reorganizeBack()
        until("back to the operation") { it?.step == ReorganizeStep.OPERATION }
        vm.chooseReorganizeKind(ReorganizationKind.MERGE)
        until("cleared (R-1)") { it?.kind == ReorganizationKind.MERGE && it.selections.isEmpty() }
    }

    @Test
    fun aStalePreviewIsReplacedByTheFreshOne() = rig {
        vm.openReorganize(travel)
        vm.chooseReorganizeKind(ReorganizationKind.GROUP)
        vm.reorganizeNext()
        until("selecting") { it?.step == ReorganizeStep.SELECT }
        vm.reorganizeNext()
        until("form") { it?.step == ReorganizeStep.FORM }
        vm.setReorganizeName("Trips")
        vm.reorganizeNext()
        until("preview") { it?.step == ReorganizeStep.PREVIEW }
        env.fill(travel, due = 0, new = 1, learned = 0) // the decks change after the preview
        vm.confirmReorganize()
        val fresh = until("the fresh preview") { it?.step == ReorganizeStep.PREVIEW && it.previewChanged }!!
        assertEquals(6, fresh.preview!!.movingDecks.single().subtreeCardCount)
        assertEquals(setOf(book, unit1, vocab, travel), env.allDecks().map { it.id }.toSet()) // nothing changed
        vm.confirmReorganize()
        until("done") { it == null }
        assertEquals("Trips", env.deckEntity(env.deckEntity(travel).parentId!!).name)
    }

    @Test
    fun aRestoreClosesTheFlow() = rig {
        vm.openReorganize()
        until("open") { it != null }
        val backup = runBlocking { repo.exportBackupJson() }
        val restored = runBlocking { repo.restoreBackupJson(backup, SafetyBackup.SKIP) }
        assertTrue(restored.message, restored.success)
        until("closed by the restore") { it == null }
        assertTrue(messages.isNotEmpty())
    }

    @Test
    fun studyThisDeckOnlyQueuesItsOwnCardsAlone() = rig {
        fun review(scope: String?): ReviewViewModel {
            val args = buildMap<String, Any?> { put(Routes.ARG_DECK_ID, book); if (scope != null) put(Routes.ARG_SCOPE, scope) }
            return ReviewViewModel(env.review, env.settings, SavedStateHandle(args), deckName = { id -> env.deckEntity(id).name })
        }
        val only = review(Routes.SCOPE_DIRECT)
        val all = review(null)
        try {
            val o = runBlocking { withTimeout(10_000) { only.uiState.first { !it.loading } } }
            val a = runBlocking { withTimeout(10_000) { all.uiState.first { !it.loading } } }
            assertEquals("Book's own due cards", 2, o.dueCount)
            assertEquals("Book, Unit 1 and Vocab", 6, a.dueCount)
            assertEquals("Book", o.deckOnlyName)
            assertNull(a.deckOnlyName)
        } finally {
            only.stopAndWait()
            all.stopAndWait()
        }
        assertNotNull(Routes.reviewDeckOnly(book))
    }
}
