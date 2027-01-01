package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.testsupport.message
import android.content.Context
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
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * B2.5 physical-device acceptance: the package's synthetic backups (`assets/acceptance/b25-accept*.json`, the same files
 * as in `yamora-b2.5-acceptance.zip`) restored through the real restore path, and **the checklist's steps replayed in
 * its order** through the real [DecksViewModel], each figure the checklist states asserted. If this test passes, the
 * checklist's numbers are the app's.
 *
 * In-memory database, isolated settings, a recovery folder of the test's own. Daily limit 50, as the checklist sets it.
 */
@RunWith(AndroidJUnit4::class)
class DeckManagementAcceptanceDataTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open("acceptance/$name").bufferedReader().use { it.readText() }

    private class Rig(val e: HierarchyTestEnv, val repo: ImportExportRepository, val recovery: RecoveryBackupRepository)

    private val models = ArrayList<DecksViewModel>()

    private fun rig(block: Rig.() -> Unit) {
        val dir = File(ctx.noBackupFilesDir, "test-b25-acceptance-${UUID.randomUUID()}")
        try {
            IsolatedSettings(ctx).use { s ->
                HierarchyTestEnv(s.repository).use { e ->
                    try {
                        val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
                        val repo = ImportExportRepository(e.db, e.decks, e.cards, e.settings, store)
                        val r = runBlocking { repo.restoreBackupJson(asset("b25-accept.json"), SafetyBackup.SKIP) }
                        assertTrue(r.message, r.success)
                        runBlocking { e.settings.setDailyNewLimit(50); e.settings.setActivePairId(1) }
                        Rig(e, repo, RecoveryBackupRepository(store, repo, e.db)).block()
                    } finally {
                        models.forEach { it.stopAndWait() }
                        models.clear()
                    }
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun Rig.vm(focus: DecksViewModel.DeckFocusRoute? = null): DecksViewModel {
        val vm = e.decksViewModel(focus).also { models += it }
        vm.viewModelScope.launch { vm.state.collect {} }
        runBlocking { withTimeout(10_000) { vm.state.first { it is DecksUiState.Ready && vm.canOpenDeck(it) } } }
        return vm
    }

    private fun DecksViewModel.ready(until: (DecksUiState.Ready) -> Boolean): DecksUiState.Ready = runBlocking {
        withTimeout(10_000) { state.filterIsInstance<DecksUiState.Ready>().first(until) }
    }

    /** The overview line's figures and Today's review, once they are [decks], [top], [cards], [learned], [due] · [new]. */
    private fun DecksViewModel.overview(decks: Int, top: Int, cards: Int, learned: Int, due: Int, new: Int): DecksUiState.Ready =
        ready { s ->
            with(s.overview) { deckCount == decks && topLevelCount == top && this.cards == cards && this.learned == learned && today == TodayReview(due, new) }
        }

    private fun DecksViewModel.pickerFor(open: DecksViewModel.() -> Unit): DeckPickerUi {
        dismissPicker()
        open()
        return runBlocking { withTimeout(10_000) { picker.first { it != null } } }!!
    }

    private fun DeckPickerUi.names(query: String = ""): List<String> = shown(query).map { pathText(index.fullPath(it)) }

    private fun DecksViewModel.choices(deckId: Long): DeletionChoices {
        dismissDeletion()
        requestDelete(deckId)
        return (runBlocking { withTimeout(10_000) { deletion.first { it != null } } } as DeckDeletionUi.Choose).choices
    }

    private fun DecksViewModel.settled(): DeletionChoices = runBlocking {
        withTimeout(10_000) { deletion.first { (it as? DeckDeletionUi.Choose)?.choices?.let { c -> c.preview != null || c.problem != null } == true } }
    }.let { (it as DeckDeletionUi.Choose).choices }

    private fun Rig.id(name: String): Long = e.allDecks().filter { it.languagePairId == 1L }.single { it.name == name }.id
    private fun Rig.awaitDeck(name: String) = runBlocking { withTimeout(10_000) { while (e.allDecks().none { it.name == name }) delay(20) } }
    private fun counts(total: Int, due: Int, new: Int, learned: Int) = DeckCounts(total = total, newCount = new, dueCount = due, learnedCount = learned)

    @Test
    fun theChecklistInItsOrder() = rig {
        val vm = vm()
        // §5: the restored data.
        var s = vm.overview(decks = 18, top = 6, cards = 75, learned = 45, due = 30, new = 30)
        assertEquals("Manage A", s.overview.workspaceName)
        assertEquals(listOf("Spanish", "French", "Inbox", "Archive", "Unit 1", "Empty"), s.rows.map { it.name })
        assertEquals(counts(50, 20, 20, 30), s.rows.single { it.name == "Spanish" }.subtree)

        // §6 R1: a sub-deck at depth 6, under a leaf; another under a parent, after the sibling-name warning.
        val practice = id("Practice")
        vm.createDeck("Drills", "", parentId = practice)
        awaitDeck("Drills")
        vm.overview(decks = 19, top = 6, cards = 75, learned = 45, due = 30, new = 30)
        val focusPractice = vm(focus = e.focusRoute(practice))
        assertEquals(
            listOf("Spanish", "Grammar", "Verbs", "Irregular", "Ser and estar", "Practice"),
            focusPractice.ready { st -> st.rows.any { it.name == "Drills" } }.focus!!.path.map { it.name }
        )
        val vocabulary = id("Vocabulary")
        assertTrue(runBlocking { vm.siblingNameTaken(vocabulary, "food") })
        assertFalse(runBlocking { vm.siblingNameTaken(vocabulary, "Phrases") })
        vm.createDeck("Phrases", "", parentId = vocabulary)
        awaitDeck("Phrases")
        vm.overview(decks = 20, top = 6, cards = 75, learned = 45, due = 30, new = 30)

        // §7 R2: Verbs, with its 4 sub-decks and 20 cards, into Inbox.
        val verbs = e.allDecks().single { it.name == "Verbs" && it.parentId == id("Grammar") }.id
        var p = vm.pickerFor { requestMove(verbs) }
        assertEquals("Now in: Spanish › Grammar", "Now in: " + pathText(p.index.fullPath(p.currentParentId!!)))
        assertTrue(p.allowTopLevel)
        assertEquals(
            listOf("Spanish", "Spanish › Grammar › Nouns", "Spanish › Vocabulary", "Spanish › Vocabulary › Phrases",
                "Spanish › Vocabulary › Food", "Spanish › Vocabulary › Travel", "French", "French › Basics", "French › Verbs",
                "Inbox", "Archive", "Archive › Unit 1", "Unit 1", "Empty"),
            p.names()
        )
        assertEquals(listOf("French › Verbs"), p.names("verbs"))
        vm.pick(DeckPick.Deck(id("Inbox")))
        var m = runBlocking { withTimeout(10_000) { vm.move.first { it != null } } }!!
        assertEquals(listOf("Inbox"), m.destination)
        assertEquals(4, m.preview.subDeckCount)
        assertEquals(20, m.preview.cardCount)
        vm.confirmMove(m)
        s = vm.ready { st -> st.rows.singleOrNull { it.name == "Inbox" }?.subtree?.total == 25 }
        assertEquals(counts(30, 12, 12, 18), s.rows.single { it.name == "Spanish" }.subtree)
        vm.overview(decks = 20, top = 6, cards = 75, learned = 45, due = 30, new = 30)

        // §7: Ser and estar promoted to the top level.
        val serEstar = id("Ser and estar")
        p = vm.pickerFor { requestMove(serEstar) }
        assertEquals("Inbox › Verbs › Irregular", pathText(p.index.fullPath(p.currentParentId!!)))
        vm.pick(DeckPick.TopLevel)
        m = runBlocking { withTimeout(10_000) { vm.move.first { it != null } } }!!
        assertNull(m.destination)
        assertEquals(2, m.preview.subDeckCount)
        assertEquals(10, m.preview.cardCount)
        vm.confirmMove(m)
        vm.overview(decks = 20, top = 7, cards = 75, learned = 45, due = 30, new = 30)

        // §7: the top-level Unit 1 into Archive, which already has a Unit 1: a warning, both kept.
        val unitTop = e.allDecks().single { it.name == "Unit 1" && it.parentId == null }.id
        vm.pickerFor { requestMove(unitTop) }
        vm.pick(DeckPick.Deck(id("Archive")))
        m = runBlocking { withTimeout(10_000) { vm.move.first { it != null } } }!!
        assertTrue(m.nameTaken)
        vm.confirmMove(m)
        vm.overview(decks = 20, top = 6, cards = 75, learned = 45, due = 30, new = 30)
        vm.openSearch()
        vm.setSearchQuery("unit 1")
        val found = vm.ready { st -> st.search?.rows?.size == 2 }.search!!
        assertEquals(listOf(listOf("Archive"), listOf("Archive")), found.rows.map { it.path })
        assertEquals(setOf(1, 2), found.rows.map { it.ordinal!!.position }.toSet())
        assertEquals(listOf(2, 2), found.rows.map { it.ordinal!!.of })
        vm.closeSearch()

        // §7: Spanish's picker — never its own subtree, no Top level (it is top-level), nothing of Manage B.
        p = vm.pickerFor { requestMove(id("Spanish")) }
        assertFalse(p.allowTopLevel)
        assertEquals(
            listOf("Ser and estar", "Ser and estar › Practice", "Ser and estar › Practice › Drills", "French", "French › Basics",
                "French › Verbs", "Inbox", "Inbox › Verbs", "Inbox › Verbs › Irregular", "Archive", "Archive › Unit 1",
                "Archive › Unit 1", "Empty"),
            p.names()
        )
        vm.dismissPicker()

        // §8 R3: Grammar — its sub-deck to its parent, its own cards moved to Spanish.
        val grammar = id("Grammar")
        var c = vm.choices(grammar)
        assertEquals(listOf("Spanish", 1, 5, 5), listOf(c.parentName, c.subDeckCount, c.subDeckCardCount, c.ownCardCount))
        vm.chooseChildren(ChildChoice.ToParent)
        vm.chooseCards(CardChoice.MoveTo(id("Spanish"), listOf("Spanish")))
        c = vm.settled()
        assertEquals(5, c.preview!!.movedCardIds.size)
        assertTrue(c.preview!!.deletedCardIds.isEmpty())
        vm.confirmDeletion(c.preview!!)
        s = vm.overview(decks = 19, top = 6, cards = 75, learned = 45, due = 30, new = 30)
        assertEquals(10, s.rows.single { it.name == "Spanish" }.direct.total)

        // §8: Vocabulary — its 3 sub-decks to the top level, its own 5 cards deleted.
        c = vm.choices(vocabulary)
        assertEquals(listOf(3, 10, 5), listOf(c.subDeckCount, c.subDeckCardCount, c.ownCardCount))
        vm.chooseChildren(ChildChoice.ToTopLevel)
        vm.chooseCards(CardChoice.Delete)
        c = vm.settled()
        assertEquals(5, c.preview!!.deletedCardIds.size)
        vm.confirmDeletion(c.preview!!)
        vm.overview(decks = 18, top = 9, cards = 70, learned = 42, due = 28, new = 28)

        // §8: French (no cards of its own) — its sub-decks into Archive, picked from the valid decks.
        val french = id("French")
        c = vm.choices(french)
        assertEquals(0, c.ownCardCount)
        vm.pickChildDestination()
        p = runBlocking { withTimeout(10_000) { vm.picker.first { it != null } } }!!
        assertFalse(p.names().any { it.startsWith("French") })
        vm.pick(DeckPick.Deck(id("Archive")))
        c = vm.settled()
        assertFalse(c.asksForCards)
        vm.confirmDeletion(c.preview!!)
        s = vm.overview(decks = 17, top = 8, cards = 70, learned = 42, due = 28, new = 28)
        assertEquals(counts(20, 8, 8, 12), s.rows.single { it.name == "Archive" }.subtree)

        // §8: Archive and everything in it, only when chosen.
        c = vm.choices(id("Archive"))
        assertEquals(listOf(4, 20, 0), listOf(c.subDeckCount, c.subDeckCardCount, c.ownCardCount))
        vm.chooseChildren(ChildChoice.DeleteAll)
        c = vm.settled()
        assertEquals(5, c.preview!!.deletedDecks.size)
        assertEquals(20, c.preview!!.deletedCardIds.size)
        vm.confirmDeletion(c.preview!!)
        vm.overview(decks = 12, top = 7, cards = 50, learned = 30, due = 20, new = 20)

        // §8: a leaf, as before.
        vm.dismissDeletion()
        vm.requestDelete(id("Empty"))
        val leaf = runBlocking { withTimeout(10_000) { vm.deletion.first { it != null } } } as DeckDeletionUi.ConfirmDeck
        assertEquals(0, leaf.preview.deletedCardIds.size)
        vm.confirmDeletion(leaf.preview)
        vm.overview(decks = 11, top = 6, cards = 50, learned = 30, due = 20, new = 20)

        // §8: from Inbox's focused view — its sub-deck to the top level, its own cards into that sub-deck; back to the list.
        val inbox = id("Inbox")
        val focusInbox = vm(focus = e.focusRoute(inbox))
        c = focusInbox.choices(inbox)
        assertNull("a top-level deck", c.parentName)
        focusInbox.chooseChildren(ChildChoice.ToTopLevel)
        focusInbox.chooseCards(CardChoice.MoveTo(verbs, listOf("Inbox", "Verbs")))
        c = focusInbox.settled()
        focusInbox.confirmDeletion(c.preview!!)
        runBlocking { withTimeout(10_000) { focusInbox.state.filterIsInstance<DecksUiState.Rejected>().first() } }
        assertNull("back to the list", focusInbox.exitAfterOwnDeletion!!.parentId)
        s = vm.overview(decks = 10, top = 6, cards = 50, learned = 30, due = 20, new = 20)
        // Newest first: Phrases was created during the run; the others keep their creation times.
        assertEquals(listOf("Phrases", "Spanish", "Verbs", "Ser and estar", "Food", "Travel"), s.rows.filter { it.level == 0 }.map { it.name })
        assertEquals("Verbs, Inbox's 5 cards, Irregular", counts(15, 6, 6, 9), s.rows.single { it.name == "Verbs" }.subtree)
        // Study follows: Spanish's session covers Grammar's moved cards and Nouns.
        assertEquals(6 to 6, runBlocking { e.review.buildQueue(id("Spanish")).let { it.dueCount to it.newCount } })
        assertEquals(20 to 20, runBlocking { e.review.buildQueue(null).let { it.dueCount to it.newCount } })

        // §9: Manage B is untouched and isolated.
        runBlocking { e.settings.setActivePairId(2) }
        s = vm.ready { it.workspaceId == 2L && it.rows.isNotEmpty() }
        assertEquals("Manage B", s.overview.workspaceName)
        assertEquals(listOf(2, 1, 10), listOf(s.overview.deckCount, s.overview.topLevelCount, s.overview.cards))
        val rome = e.allDecks().single { it.name == "Rome" }.id
        p = vm.pickerFor { requestMove(rome) }
        assertTrue(p.allowTopLevel)
        assertTrue("only History, its current parent, exists here", p.names().isEmpty())
        vm.dismissPicker()
        runBlocking { e.settings.setActivePairId(1) }
        vm.overview(decks = 10, top = 6, cards = 50, learned = 30, due = 20, new = 20)
    }

    @Test
    fun theReusedDataAndItsUndo() = rig {
        // §10: the reused backup gives the same ids to "R " decks; managing them works on them; Undo brings the first back.
        val restored = runBlocking { repo.restoreBackupJson(asset("b25-accept-reused.json"), SafetyBackup.CREATE) }
        assertTrue(restored.message, restored.success)
        runBlocking { e.settings.setActivePairId(1) }
        val vm = vm()
        vm.overview(decks = 18, top = 6, cards = 75, learned = 45, due = 30, new = 30)
        assertEquals("R Verbs", e.allDecks().single { it.id == 12L }.name)
        vm.pickerFor { requestMove(12) }
        vm.pick(DeckPick.Deck(id("R Inbox")))
        vm.confirmMove(runBlocking { withTimeout(10_000) { vm.move.first { it != null } } }!!)
        vm.ready { st -> st.rows.singleOrNull { it.name == "R Inbox" }?.subtree?.total == 25 }

        val undo = runBlocking { recovery.restore(restored.recoveryBackup!!, SafetyBackup.CREATE) }
        assertTrue(undo.message, undo.success)
        runBlocking { e.settings.setActivePairId(1) }
        val after = vm()
        val s = after.overview(decks = 18, top = 6, cards = 75, learned = 45, due = 30, new = 30)
        assertEquals(listOf("Spanish", "French", "Inbox", "Archive", "Unit 1", "Empty"), s.rows.map { it.name })
        assertEquals("the first data's Verbs is under Grammar, as before", id("Grammar"), e.allDecks().single { it.id == 12L }.parentId)
    }
}
