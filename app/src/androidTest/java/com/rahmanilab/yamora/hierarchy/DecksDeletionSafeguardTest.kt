package com.rahmanilab.yamora.hierarchy

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.CardChoice
import com.rahmanilab.yamora.ui.decks.ChildChoice
import com.rahmanilab.yamora.ui.decks.ChoiceProblem
import com.rahmanilab.yamora.ui.decks.DeckDeletionUi
import com.rahmanilab.yamora.ui.decks.DeckPick
import com.rahmanilab.yamora.ui.decks.DecksUiState
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.decks.DeletionBlock
import com.rahmanilab.yamora.ui.decks.DeletionChoices
import com.rahmanilab.yamora.ui.decks.PickerPurpose
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The Decks screen's delete dialogs (B2.2c, B2.5b).** Every level of the hierarchy can be deleted. A deck without
 * sub-decks is deleted with its precise card count, as before. A deck with sub-decks, at any depth, asks — with nothing
 * chosen in advance — whether to delete them too or keep them, each with everything inside it, under the deleted deck's
 * parent, at the top level or under another valid deck; and, when they are kept and the deck has cards of its own,
 * whether to move those cards or delete them. "Delete" is possible only once every choice is made and its precise
 * preview exists; a confirmation made stale by a change deletes nothing. Descendant decks and cards are never deleted
 * silently. The real [DecksViewModel] and repositories, on isolated data and settings.
 */
@RunWith(AndroidJUnit4::class)
class DecksDeletionSafeguardTest {

    /** The view models are stopped, and their work has finished, before the database closes. */
    private fun env(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s ->
            HierarchyTestEnv(s.repository).use { e ->
                try {
                    block(e)
                } finally {
                    cancelViewModels()
                }
            }
        }

    /** The tests' view models; stopped after each test, so none keeps querying a database the test has closed. */
    private val models = ArrayList<DecksViewModel>()

    /** A view model whose screen is shown (its state collected, as the screen does), with its first state ready. */
    private fun HierarchyTestEnv.vm(focus: DecksViewModel.DeckFocusRoute? = null): DecksViewModel {
        val vm = decksViewModel(focus).also { models += it }
        vm.viewModelScope.launch { vm.state.collect {} }
        runBlocking { withTimeout(10_000) { vm.state.first { it is DecksUiState.Ready && vm.canOpenDeck(it) } } }
        return vm
    }

    @After
    fun cancelViewModels() {
        models.forEach { it.stopAndWait() }
        models.clear()
    }

    private fun DecksViewModel.dialog(deckId: Long): DeckDeletionUi {
        dismissDeletion()
        requestDelete(deckId)
        return runBlocking { withTimeout(10_000) { deletion.first { it != null } } }!!
    }

    private fun DecksViewModel.choices(deckId: Long): DeletionChoices = (dialog(deckId) as DeckDeletionUi.Choose).choices

    /** The choices once their preview (or the reason there is none) has been computed. */
    private fun DecksViewModel.settled(): DeletionChoices = runBlocking {
        withTimeout(10_000) {
            deletion.first { (it as? DeckDeletionUi.Choose)?.choices?.let { c -> c.preview != null || c.problem != null } == true }
        }
    }.let { (it as DeckDeletionUi.Choose).choices }

    /** Confirms and waits for the "the decks changed" message (subscribed first: messages are not replayed). */
    private fun DecksViewModel.confirmExpectingChange(confirm: DecksViewModel.() -> Unit) = runBlocking {
        val told = async(start = CoroutineStart.UNDISPATCHED) { messages.first() }
        confirm()
        withTimeout(10_000) { told.await() }
    }

    private fun HierarchyTestEnv.awaitDecks(names: Set<String>) = runBlocking {
        withTimeout(10_000) { while (deckNames() != names) delay(20) }
    }

    private fun HierarchyTestEnv.parentOf(name: String): String? {
        val all = allDecks()
        val parent = all.single { it.name == name }.parentId ?: return null
        return all.single { it.id == parent }.name
    }

    @Test
    fun aLeafDeckIsDeletedAsBeforeWithItsPreciseCount() = env { e ->
        val leaf = e.deck("Leaf")
        e.fill(leaf)
        val vm = e.vm()
        val d = vm.dialog(leaf)
        assertTrue(d is DeckDeletionUi.ConfirmDeck)
        assertEquals(5, (d as DeckDeletionUi.ConfirmDeck).preview.deletedCardIds.size)
        vm.confirmDeletion(d.preview)
        e.awaitDecks(emptySet())
        assertEquals(0, e.cardCount())
    }

    @Test
    fun aDeepLeafIsDeletedLikeAnyOther() = env { e ->
        val ids = e.chain(6) // L0 › … › L5: L5 lies beyond the inline indentation limit
        val vm = e.vm()
        val d = vm.dialog(ids.last()) as DeckDeletionUi.ConfirmDeck
        assertEquals(listOf(ids.last()), d.preview.deletedDecks.map { it.id })
        vm.confirmDeletion(d.preview)
        e.awaitDecks((0..4).map { "L$it" }.toSet())
        assertEquals(25, e.cardCount())
    }

    @Test
    fun aDeckWithSubDecksAtAnyDepthAsksWithNothingChosenAndShowsEveryCount() = env { e ->
        val ids = e.chain(5) // L1 holds L2 › L3 › L4, and cards of its own
        val vm = e.vm()
        val c = vm.choices(ids[1])
        assertEquals("L1", c.name)
        assertEquals("L0", c.parentName)
        assertEquals(3, c.subDeckCount)
        assertEquals(15, c.subDeckCardCount)
        assertEquals(1, c.childCount)
        assertEquals(5, c.ownCardCount)
        assertTrue(c.deleteAllAvailable && c.keepAvailable)
        assertNull("nothing chosen in advance", c.children)
        assertNull(c.cards)
        assertNull("no preview, so Delete is unavailable", c.preview)
        assertFalse(c.complete)
        // Keeping the sub-decks asks about the own cards before anything can be confirmed.
        vm.chooseChildren(ChildChoice.ToParent)
        val kept = (vm.deletion.value as DeckDeletionUi.Choose).choices
        assertEquals(ChildChoice.ToParent, kept.children)
        assertTrue(kept.asksForCards)
        assertFalse(kept.complete)
        assertNull(kept.preview)
        assertEquals("nothing was deleted", 5, e.allDecks().size)
    }

    @Test
    fun keptSubDecksGoUnderTheParentWithEverythingInsideAndTheOwnCardsMoveKeepingTheirHistory() = env { e ->
        val ids = e.chain(4) // L0 › L1 › L2 › L3
        val own = runBlocking { e.db.cardDao().getAllCards() }.filter { it.deckId == ids[1] }.map { it.id }
        runBlocking { own.forEach { e.db.reviewLogDao().insert(ReviewLogEntity(cardId = it, rating = 3, reviewedAt = e.now, previousIntervalDays = 1, nextIntervalDays = 3)) } }
        val schedulesBefore = runBlocking { e.db.cardScheduleDao().getAll() }.filter { it.cardId in own }.sortedBy { it.cardId }
        val vm = e.vm()
        vm.choices(ids[1])
        vm.chooseChildren(ChildChoice.ToParent)
        vm.chooseCards(CardChoice.MoveTo(ids[2], listOf("L0", "L1", "L2")))
        val c = vm.settled()
        val p = assertNotNullAnd(c.preview)
        assertNull(c.problem)
        assertEquals(listOf(ids[1]), p.deletedDecks.map { it.id })
        assertTrue("no card is deleted", p.deletedCardIds.isEmpty())
        assertEquals(own.sorted(), p.movedCardIds)
        assertEquals(listOf(ids[2]), p.reparented.map { it.deckId })
        vm.confirmDeletion(p)
        e.awaitDecks(setOf("L0", "L2", "L3"))
        assertEquals("L0", e.parentOf("L2"))
        assertEquals("L2", e.parentOf("L3"))
        assertEquals("every card kept", 20, e.cardCount())
        val cards = runBlocking { e.db.cardDao().getAllCards() }
        assertTrue(cards.filter { it.id in own }.all { it.deckId == ids[2] })
        assertEquals(schedulesBefore, runBlocking { e.db.cardScheduleDao().getAll() }.filter { it.cardId in own }.sortedBy { it.cardId })
        assertEquals(own.size, runBlocking { e.db.reviewLogDao().getAll() }.count { it.cardId in own })
    }

    @Test
    fun keptSubDecksCanBecomeTopLevelDecks() = env { e ->
        val book = e.deck("Book") // no cards of its own: no question about them
        val a = e.deck("A", book)
        e.deck("A1", a)
        e.fill(e.deck("B", book))
        val vm = e.vm()
        val c0 = vm.choices(book)
        assertNull("a top-level deck: no parent to move them to", c0.parentName)
        vm.chooseChildren(ChildChoice.ToTopLevel)
        val c = vm.settled()
        assertFalse(c.asksForCards)
        vm.confirmDeletion(assertNotNullAnd(c.preview))
        e.awaitDecks(setOf("A", "A1", "B"))
        assertNull(e.parentOf("A"))
        assertNull(e.parentOf("B"))
        assertEquals("A", e.parentOf("A1"))
        assertEquals(5, e.cardCount())
    }

    @Test
    fun keptSubDecksCanGoUnderAnotherDeckPickedFromTheValidOnes() = env { e ->
        val book = e.deck("Book")
        val a = e.deck("A", book)
        val a1 = e.deck("A1", a)
        val other = e.deck("Other")
        val otherChild = e.deck("Other child", other)
        val foreign = e.deck("Foreign", pair = e.pair + 1)
        val vm = e.vm()
        vm.choices(book)
        vm.pickChildDestination()
        val picker = runBlocking { withTimeout(10_000) { vm.picker.first { it != null } } }!!
        assertEquals(PickerPurpose.CHILDREN, picker.purpose)
        val offered = picker.shown("").toSet()
        assertEquals("only decks outside the deleted subtree, in this workspace", setOf(other, otherChild), offered)
        assertFalse(book in offered || a in offered || a1 in offered || foreign in offered)
        assertEquals(listOf(otherChild), picker.shown("child"))
        vm.pick(DeckPick.Deck(otherChild))
        val c = vm.settled()
        assertEquals(ChildChoice.ToDeck(otherChild, listOf("Other", "Other child")), c.children)
        vm.confirmDeletion(assertNotNullAnd(c.preview))
        e.awaitDecks(setOf("A", "A1", "Other", "Other child", "Foreign"))
        assertEquals("Other child", e.parentOf("A"))
        assertEquals("A", e.parentOf("A1"))
    }

    @Test
    fun deletingEverythingRemovesTheWholeSubtreeAtAnyDepthOnlyWhenChosen() = env { e ->
        val ids = e.chain(5)
        val vm = e.vm()
        vm.choices(ids[1])
        vm.chooseChildren(ChildChoice.DeleteAll)
        val c = vm.settled()
        val p = assertNotNullAnd(c.preview)
        assertEquals(ids.drop(1), p.deletedDecks.map { it.id })
        assertEquals(20, p.deletedCardIds.size)
        vm.confirmDeletion(p)
        e.awaitDecks(setOf("L0"))
        assertEquals(5, e.cardCount())
        assertTrue(e.orphanNames().isEmpty())
    }

    @Test
    fun aDestinationThatIsNoLongerValidIsReportedAndCannotBeConfirmed() = env { e ->
        val book = e.deck("Book")
        e.deck("A", book)
        val target = e.deck("Target")
        val vm = e.vm()
        vm.choices(book)
        e.deleteSubtree(target) // gone before the choice was made (e.g. from another screen)
        vm.chooseChildren(ChildChoice.ToDeck(target, listOf("Target")))
        val c = vm.settled()
        assertEquals(ChoiceProblem.CHILD_DESTINATION, c.problem)
        assertNull(c.preview)
        // Another choice clears the problem.
        vm.chooseChildren(ChildChoice.ToTopLevel)
        val again = vm.settled()
        assertNull(again.problem)
        assertNotNull(again.preview)
        assertEquals(setOf("Book", "A"), e.deckNames())
    }

    @Test
    fun linksFromOlderDataBlockTheDeletion() = env { e ->
        V9Fixture.write(e.db.openHelper.writableDatabase) // deck 25 (workspace 2) names deck 1 as its parent
        val vm = e.vm()
        assertEquals(DeckDeletionUi.Blocked("D1", DeletionBlock.OldLinks), vm.dialog(1L))
        assertTrue(e.allDecks().any { it.id == 1L })
    }

    @Test
    fun aConfirmationMadeStaleByAChangeDeletesNothing() = env { e ->
        val leaf = e.deck("Leaf")
        e.fill(leaf)
        val vm = e.vm()
        val d = vm.dialog(leaf) as DeckDeletionUi.ConfirmDeck
        runBlocking { e.db.cardDao().insert(CardEntity(deckId = leaf, word = "added while the dialog was open", meaning = "m", createdAt = e.now, updatedAt = e.now)) }
        vm.confirmExpectingChange { confirmDeletion(d.preview) }
        assertEquals(setOf("Leaf"), e.deckNames())
        assertEquals(6, e.cardCount())
    }

    @Test
    fun aChoiceMadeStaleByANewSubDeckDeletesNothing() = env { e ->
        val book = e.deck("Book")
        val a = e.deck("A", book)
        val vm = e.vm()
        vm.choices(book)
        vm.chooseChildren(ChildChoice.DeleteAll)
        val p = assertNotNullAnd(vm.settled().preview)
        e.deck("Added meanwhile", a) // would have been deleted without being shown
        vm.confirmExpectingChange { confirmDeletion(p) }
        assertEquals(setOf("Book", "A", "Added meanwhile"), e.deckNames())
    }

    @Test
    fun aFocusedViewThatDeletesItsOwnDeckGoesUpToItsParent() = env { e ->
        val ids = e.chain(3)
        val vm = e.vm(focus = e.focusRoute(ids[1]))
        vm.choices(ids[1])
        vm.chooseChildren(ChildChoice.ToParent)
        vm.chooseCards(CardChoice.Delete)
        val p = assertNotNullAnd(vm.settled().preview)
        vm.confirmDeletion(p)
        runBlocking { withTimeout(10_000) { vm.state.filterIsInstance<DecksUiState.Rejected>().first() } }
        val exit = assertNotNullAnd(vm.exitAfterOwnDeletion)
        assertEquals(e.focusRoute(ids[0]), DecksViewModel.DeckFocusRoute(assertNotNullAnd(exit.parentId), exit.workspaceId, exit.epoch))
        assertEquals("L0", e.parentOf("L2"))
        assertEquals("the own cards were deleted as chosen, the sub-deck's kept", 10, e.cardCount())
    }

    @Test
    fun aFocusedViewWhoseDeletionDidNotHappenDoesNotLeave() = env { e ->
        val leaf = e.deck("Leaf")
        val vm = e.vm(focus = e.focusRoute(leaf))
        val d = vm.dialog(leaf) as DeckDeletionUi.ConfirmDeck
        e.fill(leaf) // makes the confirmation stale
        vm.confirmExpectingChange { confirmDeletion(d.preview) }
        assertNull(vm.exitAfterOwnDeletion)
        assertEquals(setOf("Leaf"), e.deckNames())
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
