package com.rahmanilab.yamora.ui.decks

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.repository.DeckReorganizer
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.ui.backup.DataOperationUi
import com.rahmanilab.yamora.ui.backup.UndoOffer
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeStep
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeUi
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.navigation.Routes
import com.rahmanilab.yamora.ui.review.ReviewViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.UUID

/**
 * **M2 physical-device acceptance data:** the package's synthetic backup (`assets/acceptance/m2-decks.json`, the same
 * file as in `yamora-m2-acceptance.zip`) restored through the real restore path, then **the checklist's steps replayed in
 * its order** through the real [DecksViewModel] (with Merge and Group and their Undo) and the review queue. Each figure
 * the checklist states is asserted. If this test passes, the checklist's numbers are the app's.
 *
 * In-memory database, isolated settings, a recovery folder of the test's own.
 */
@RunWith(AndroidJUnit4::class)
class M2AcceptanceDataTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open("acceptance/$name").bufferedReader().use { it.readText() }

    private class Rig(val e: HierarchyTestEnv, val repo: ImportExportRepository, val recovery: RecoveryBackupRepository) {
        val reorganizer = DeckReorganizer(e.operations, e.settings, repo)
        val vm: DecksViewModel = e.decksViewModel(reorganizer = reorganizer, recovery = recovery)
        val undos: MutableList<UndoOffer> = Collections.synchronizedList(ArrayList())

        init {
            vm.viewModelScope.launch { vm.state.collect {} }
            vm.viewModelScope.launch { vm.reorganizeView.collect {} }
            vm.viewModelScope.launch { vm.undoOffers.collect { undos += it } }
        }

        fun ready(until: (DecksUiState.Ready) -> Boolean = { true }): DecksUiState.Ready = runBlocking {
            withTimeout(10_000) { vm.state.filterIsInstance<DecksUiState.Ready>().first { vm.canOpenDeck(it) && until(it) } }
        }

        fun id(name: String): Long = e.allDecks().single { it.name == name }.id

        fun flow(what: String, test: (ReorganizeUi?) -> Boolean): ReorganizeUi? = runBlocking {
            withTimeout(10_000) {
                while (!test(vm.reorganize.value)) delay(20)
                vm.reorganize.value
            }
        }.also { assertTrue(what, test(it)) }

        fun names(): Set<String> = e.allDecks().map { it.name }.toSet()
    }

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-m2-acceptance-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { s ->
                HierarchyTestEnv(s.repository).use { e ->
                    val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
                    val repo = ImportExportRepository(e.db, e.decks, e.cards, e.settings, store)
                    val r = runBlocking { repo.restoreBackupJson(asset("m2-decks.json"), SafetyBackup.SKIP) }
                    assertTrue(r.message, r.success)
                    runBlocking { e.settings.setActivePairId(1) }
                    val rig = Rig(e, repo, RecoveryBackupRepository(store, repo, e.db))
                    try {
                        rig.block()
                    } finally {
                        rig.vm.stopAndWait()
                    }
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Checklist §6: the restored data, inline expansion at any depth (row 16) and the FU-4 figures. */
    @Test
    fun s6_theDataEveryLevelInlineAndTheCounts() = rig {
        val s = ready { it.overview.deckCount == 20 }
        with(s.overview) {
            assertEquals(6, topLevelCount)
            assertEquals(34, cards)
            assertEquals(16, today?.due)
        }
        assertEquals(listOf("English File", "Phrasal verbs", "Spanish", "French", "Old stuff", "Empty"), s.rows.map { it.name })
        // FU-4: "13 cards in all" on English File, with "3 here" and "2 sub-decks".
        val ef = s.rows.single { it.name == "English File" }
        assertEquals(13, ef.subtree.total)
        assertEquals(3, ef.direct.total)
        assertEquals(2, ef.childCount)
        assertTrue(ef.isMixed)
        assertEquals(4, s.rows.single { it.name == "Phrasal verbs" }.subtree.total)

        // Expand all: the Spanish chain is inline to Nivel 9 (level 9); the indentation stops at level 4.
        vm.expandAll()
        val all = ready { r -> r.rows.none { it.lead == com.rahmanilab.yamora.ui.decks.tree.RowLead.EXPAND } }
        val nivel9 = all.rows.single { it.name == "Nivel 9" }
        assertEquals(9, nivel9.absoluteLevel)
        assertEquals(3, nivel9.indent)
        assertEquals((5..9).map { "Nivel $it" }, all.rows.filter { it.showsDepthMarker }.map { it.name })
        assertEquals(20, all.rows.size)
        // At ≥ 130 %: one indentation step; chips from level 3.
        vm.setFontClass(FontClass.LARGE)
        val large = ready { r -> r.rows.size == 20 && r.rows.all { it.indent <= 1 } }
        assertEquals(
            listOf("Vocabulary", "Grammar") + (3..9).map { "Nivel $it" },
            large.rows.filter { it.showsDepthMarker }.map { it.name }
        )
    }

    /** Checklist §7: Study this deck only (row 10). */
    @Test
    fun s7_studyThisDeckOnly() = rig {
        ready { it.overview.deckCount == 20 }
        val ef = id("English File")
        fun review(direct: Boolean): ReviewViewModel {
            val args = buildMap<String, Any?> { put(Routes.ARG_DECK_ID, ef); if (direct) put(Routes.ARG_SCOPE, Routes.SCOPE_DIRECT) }
            return ReviewViewModel(e.review, e.settings, SavedStateHandle(args), deckName = { e.deckEntity(it).name })
        }
        val only = review(true)
        val all = review(false)
        try {
            val o = runBlocking { withTimeout(10_000) { only.uiState.first { !it.loading } } }
            val a = runBlocking { withTimeout(10_000) { all.uiState.first { !it.loading } } }
            assertEquals("English File", o.deckOnlyName)
            assertEquals(2, o.dueCount)
            assertEquals(1, o.newCount)
            assertEquals(6, a.dueCount)
        } finally {
            only.stopAndWait()
            all.stopAndWait()
        }
        // "Unit 1" has no cards of its own: no "Study this deck only" (not a mixed deck); Old stuff is mixed.
        val s = ready { it.overview.deckCount == 20 }
        assertTrue(s.rows.single { it.name == "English File" }.isMixed)
        assertTrue(s.rows.single { it.name == "Old stuff" }.isMixed)
        vm.expandAll()
        assertFalse(ready { r -> r.rows.any { it.name == "Unit 1" } }.rows.single { it.name == "Unit 1" }.isMixed)
    }

    /** Checklist §8: actions from a search result (row 11): German moved to the top level and back. */
    @Test
    fun s8_aMoveFromASearchResult() = rig {
        ready { it.overview.deckCount == 20 }
        val german = id("German")
        vm.openSearch()
        vm.setSearchQuery("german")
        val found = ready { r -> r.search?.rows?.any { it.deckId == german } == true }
        assertEquals(listOf("Old stuff"), found.search!!.rows.single { it.deckId == german }.path)
        assertTrue(vm.canOpenSearchResult(found, german))
        vm.requestMove(german)
        runBlocking { withTimeout(10_000) { vm.picker.first { it != null } } }
        vm.pick(DeckPick.TopLevel)
        val move = runBlocking { withTimeout(10_000) { vm.move.first { it != null } } }!!
        vm.confirmMove(move)
        val moved = ready { r -> r.search?.rows?.singleOrNull { it.deckId == german }?.path?.isEmpty() == true }
        assertEquals("search stays open with its query", "german", moved.search!!.query)
        vm.requestMove(german)
        runBlocking { withTimeout(10_000) { vm.picker.first { it != null } } }
        vm.pick(DeckPick.Deck(id("Old stuff")))
        vm.confirmMove(runBlocking { withTimeout(10_000) { vm.move.first { it != null } } }!!)
        ready { r -> r.search?.rows?.singleOrNull { it.deckId == german }?.path == listOf("Old stuff") }
    }

    /** Checklist §9 and §10: the merge (R-1, R-2, R-4, R-5), its Undo, and a merge with no cards refused. */
    @Test
    fun s9_s10_theMergeItsUndoAndARefusal() = rig {
        ready { it.overview.deckCount == 20 }
        val ef = id("English File")
        val pv = id("Phrasal verbs")
        vm.openReorganize()
        vm.chooseReorganizeKind(ReorganizationKind.MERGE)
        vm.reorganizeNext()
        flow("selecting") { it?.step == ReorganizeStep.SELECT }
        vm.toggleReorganizeSelection(ef)
        val incomplete = runBlocking { withTimeout(10_000) { vm.reorganizeView.first { it?.summary?.incomplete?.isNotEmpty() == true } } }!!
        assertEquals("English File", incomplete.summary.incomplete.single().name)
        vm.setReorganizeScope(ef, DeckScope.SUBTREE)
        vm.toggleReorganizeSelection(pv)
        val two = runBlocking { withTimeout(10_000) { vm.reorganizeView.first { it?.summary?.decks == 2 && it.summary.canProceed } } }!!
        assertEquals(17, two.summary.cards)
        // Expanded, its sub-decks show as included with it: checked, not changeable, counted once.
        vm.toggleReorganizeExpanded(ef)
        val open = runBlocking { withTimeout(10_000) { vm.reorganizeView.first { v -> v?.rows?.any { it.row.name == "Unit 1" } == true } } }!!
        assertEquals("English File", open.rows.single { it.row.name == "Unit 1" }.coveredBy?.name)
        assertTrue(open.rows.single { it.row.name == "Unit 1" }.checked)
        vm.reorganizeNext()
        flow("form") { it?.step == ReorganizeStep.FORM }
        vm.setReorganizeName("All English")
        vm.setReorganizeDeleteEmptied(true)
        flow("delete chosen") { it?.deleteEmptied == true }
        vm.reorganizeNext()
        val p = flow("preview") { it?.step == ReorganizeStep.PREVIEW }!!.preview!!
        assertEquals(17, p.movedCardIds.size)
        assertEquals(listOf(13, 4), p.selections.map { it.cardCount })
        // Children before parents, in the order the preview lists them.
        assertEquals(listOf("Phrasal verbs", "Unit 2", "Grammar", "Vocabulary", "Unit 1", "English File"), p.deletedDecks.map { it.name })
        assertTrue(p.includeInDailyReview)
        vm.confirmReorganize()
        flow("done") { it == null }
        val offer = runBlocking { withTimeout(10_000) { while (undos.isEmpty()) delay(20); undos.first() } }
        val after = ready { it.overview.deckCount == 15 }
        assertEquals(34, after.overview.cards)
        assertEquals("the due cards are still due: their schedules are kept", 16, after.overview.today?.due)
        val all = e.allDecks().single { it.name == "All English" }
        assertEquals(null, all.parentId)
        assertEquals(17, runBlocking { e.db.cardDao().countInDeck(all.id) })

        // Undo: the recovery restore, with its confirmation.
        vm.requestUndo(offer)
        runBlocking { withTimeout(10_000) { vm.dataOperations.ui.first { it is DataOperationUi.ConfirmRecovery } } }
        vm.confirmUndo()
        runBlocking { withTimeout(30_000) { vm.dataOperations.ui.first { it == DataOperationUi.None } } }
        val undone = ready { it.overview.deckCount == 20 }
        assertEquals(16, undone.overview.today?.due)
        assertTrue("English File" in names() && "All English" !in names())

        // A merge of a deck with no cards is refused in the form; no deck is created.
        vm.openReorganize()
        vm.chooseReorganizeKind(ReorganizationKind.MERGE)
        vm.reorganizeNext()
        flow("selecting") { it?.step == ReorganizeStep.SELECT }
        vm.toggleReorganizeSelection(id("Empty"))
        runBlocking { withTimeout(10_000) { vm.reorganizeView.first { it?.summary?.canProceed == true } } }
        vm.reorganizeNext()
        flow("form") { it?.step == ReorganizeStep.FORM }
        vm.setReorganizeName("Nothing")
        vm.setReorganizeDeleteEmptied(false)
        flow("keep chosen") { it?.deleteEmptied == false }
        vm.reorganizeNext()
        flow("refused") { it?.refusal == ReorganizationPlan.Reason.NO_CARDS }
        vm.closeReorganize()
        assertEquals(20, e.allDecks().size)
    }

    /** Checklist §11: the group into a nested place, not in the daily review (R-3). */
    @Test
    fun s11_theGroupInsideOldStuff() = rig {
        ready { it.overview.deckCount == 20 }
        val spanish = id("Spanish")
        val french = id("French")
        val old = id("Old stuff")
        vm.openReorganize()
        vm.chooseReorganizeKind(ReorganizationKind.GROUP)
        vm.reorganizeNext()
        flow("selecting") { it?.step == ReorganizeStep.SELECT }
        vm.toggleReorganizeSelection(spanish)
        vm.toggleReorganizeSelection(french)
        val sel = runBlocking { withTimeout(10_000) { vm.reorganizeView.first { it?.summary?.decks == 2 } } }!!
        assertEquals(14, sel.summary.cards)
        // "Moves with its 8 sub-decks · 10 cards" and "Moves with its 1 sub-deck · 4 cards".
        assertEquals(8 to 10, sel.rows.single { it.row.name == "Spanish" }.let { it.subDecks to it.row.subtree.total })
        assertEquals(1 to 4, sel.rows.single { it.row.name == "French" }.let { it.subDecks to it.row.subtree.total })
        vm.reorganizeNext()
        flow("form") { it?.step == ReorganizeStep.FORM }
        vm.setReorganizeName("Languages")
        vm.pickReorganizePlace()
        val picker = runBlocking { withTimeout(10_000) { vm.picker.first { it != null } } }!!
        assertFalse("a grouped deck is not offered", spanish in picker.candidates.toList() || french in picker.candidates.toList())
        vm.pick(DeckPick.Deck(old))
        flow("placed") { it?.parentId == old }
        vm.setReorganizeDailyReview(false)
        vm.reorganizeNext()
        val p = flow("preview") { it?.step == ReorganizeStep.PREVIEW }!!.preview!!
        assertEquals(listOf("Old stuff"), p.parentPath)
        assertEquals(2, p.movingDecks.size)
        assertEquals(11, p.movingDecks.sumOf { it.subtreeDeckCount })
        assertEquals(14, p.movingDecks.sumOf { it.subtreeCardCount })
        assertFalse(p.includeInDailyReview)
        vm.confirmReorganize()
        flow("done") { it == null }
        val languages = e.allDecks().single { it.name == "Languages" }
        assertEquals(old, languages.parentId)
        assertEquals(languages.id, e.deckEntity(spanish).parentId)
        assertEquals(languages.id, e.deckEntity(french).parentId)
        assertEquals(setOf(languages.id), runBlocking { e.settings.currentExcludedDeckIds() })
        val s = ready { it.overview.deckCount == 21 }
        assertEquals("the moved decks stay in the daily review", 16, s.overview.today?.due)
        assertEquals(4, s.overview.topLevelCount)
    }
}
