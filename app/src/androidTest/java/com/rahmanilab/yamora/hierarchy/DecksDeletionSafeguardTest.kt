package com.rahmanilab.yamora.hierarchy

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.DeckDeletionUi
import com.rahmanilab.yamora.ui.decks.DeckGroup
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.decks.DeletionBlock
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The Decks screen's delete dialogs stay truthful (B2.2c).** Today's screen shows top-level decks and their direct
 * sub-decks only, so its existing delete buttons must never silently remove decks it does not show: a deck holding
 * hidden sub-decks cannot be deleted from here; "Delete everything" is offered only when every affected deck is on
 * the screen; "Keep lessons" only when the book has no cards of its own (their destination cannot be chosen here yet);
 * a leaf deck is deleted as before. Every option carries its precise preview, and a confirmation made stale by a change
 * deletes nothing. The real [DecksViewModel] and repositories, on isolated data and settings.
 */
@RunWith(AndroidJUnit4::class)
class DecksDeletionSafeguardTest {

    /** The view models are cancelled before the database closes. */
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

    /** The tests' view models; cancelled after each test, so none keeps querying a database the test has closed. */
    private val models = ArrayList<DecksViewModel>()

    private fun HierarchyTestEnv.vm() = DecksViewModel(decks, settings, bundle, operations).also { models += it }

    @After
    fun cancelViewModels() {
        models.forEach { it.viewModelScope.cancel() }
        models.clear()
    }

    private fun DecksViewModel.groupsNow(): List<DeckGroup> = runBlocking { withTimeout(10_000) { groups.first { it.isNotEmpty() } } }

    private fun DecksViewModel.dialog(request: DecksViewModel.() -> Unit): DeckDeletionUi {
        dismissDeletion()
        request()
        return runBlocking { withTimeout(10_000) { deletion.first { it != null } } }!!
    }

    private fun HierarchyTestEnv.awaitDecks(names: Set<String>) = runBlocking {
        withTimeout(10_000) { while (deckNames() != names) kotlinx.coroutines.delay(20) }
    }

    @Test
    fun aLeafDeckIsDeletedAsBeforeWithItsPreciseCount() = env { e ->
        val leaf = e.deck("Leaf")
        e.fill(leaf)
        val vm = e.vm()
        val d = vm.dialog { requestDeleteDeck(groupsNow().single().parent) }
        assertTrue(d is DeckDeletionUi.ConfirmDeck)
        assertEquals(5, (d as DeckDeletionUi.ConfirmDeck).preview.deletedCardIds.size)
        vm.confirmDeletion(d.preview)
        e.awaitDecks(emptySet())
        assertEquals(0, e.cardCount())
    }

    @Test
    fun aLessonHoldingHiddenSubDecksCannotBeDeletedFromHere() = env { e ->
        val ids = e.chain(3) // L0 › L1 › L2: the screen shows L0 and L1 only
        val vm = e.vm()
        val lesson = vm.groupsNow().single().children.single()
        assertEquals("L1", lesson.name)
        val d = vm.dialog { requestDeleteDeck(lesson) }
        assertEquals(DeckDeletionUi.Blocked("L1", DeletionBlock.HiddenSubDecks), d)
        assertEquals(setOf("L0", "L1", "L2"), e.deckNames())
        assertEquals(ids.size, e.allDecks().size)
    }

    @Test
    fun aBookWithHiddenDescendantsOffersOnlyToKeepItsLessons() = env { e ->
        val book = e.deck("Book") // no cards of its own
        val lesson = e.deck("Lesson", book)
        val sub = e.deck("Sub", lesson) // not on the screen
        e.fill(lesson)
        e.fill(sub)
        val vm = e.vm()
        val d = vm.dialog { requestDeleteBook(groupsNow().single()) } as DeckDeletionUi.ConfirmBook
        assertNull("no Delete everything: Sub is not on the screen", d.deleteAll)
        assertEquals(DeletionBlock.HiddenSubDecks, d.deleteAllBlock)
        val keep = assertNotNullAnd(d.keepLessons)
        assertEquals(listOf(lesson), keep.reparented.map { it.deckId })
        vm.confirmDeletion(keep)
        e.awaitDecks(setOf("Lesson", "Sub"))
        assertNull(e.allDecks().single { it.name == "Lesson" }.parentId)
        assertEquals(lesson, e.allDecks().single { it.name == "Sub" }.parentId)
        assertEquals("every card kept", 10, e.cardCount())
    }

    @Test
    fun aBookWhoseLessonsAreAllShownCanBeDeletedCompletely() = env { e ->
        val book = e.deck("Book")
        e.fill(book)
        e.fill(e.deck("A", book))
        e.fill(e.deck("B", book))
        val vm = e.vm()
        val d = vm.dialog { requestDeleteBook(groupsNow().single()) } as DeckDeletionUi.ConfirmBook
        val all = assertNotNullAnd(d.deleteAll)
        assertEquals(3, all.deletedDecks.size)
        assertEquals(15, all.deletedCardIds.size)
        assertNull("the book has cards of its own: their destination can't be chosen here yet", d.keepLessons)
        assertEquals(DeletionBlock.OwnCards(5), d.keepLessonsBlock)
        vm.confirmDeletion(all)
        e.awaitDecks(emptySet())
        assertEquals(0, e.cardCount())
    }

    @Test
    fun whenNoOptionIsSafeTheDialogOnlyExplains() = env { e ->
        e.chain(3) // L0 has cards of its own and a hidden L2
        val vm = e.vm()
        val d = vm.dialog { requestDeleteBook(groupsNow().single()) }
        assertEquals(DeckDeletionUi.Blocked("L0", DeletionBlock.HiddenSubDecks), d)
        assertEquals(3, e.allDecks().size)
    }

    @Test
    fun linksFromOlderDataBlockTheDeletion() = env { e ->
        V9Fixture.write(e.db.openHelper.writableDatabase) // deck 25 (workspace 2) names deck 1 as its parent
        val vm = e.vm()
        val one = vm.groupsNow().single { it.parent.id == 1L }
        assertEquals(DeckDeletionUi.Blocked("D1", DeletionBlock.OldLinks), vm.dialog { requestDeleteBook(one) })
        assertTrue(e.allDecks().any { it.id == 1L })
    }

    @Test
    fun aConfirmationMadeStaleByAChangeDeletesNothing() = env { e ->
        val leaf = e.deck("Leaf")
        e.fill(leaf)
        val vm = e.vm()
        val d = vm.dialog { requestDeleteDeck(groupsNow().single().parent) } as DeckDeletionUi.ConfirmDeck
        runBlocking { e.db.cardDao().insert(CardEntity(deckId = leaf, word = "added while the dialog was open", meaning = "m", createdAt = e.now, updatedAt = e.now)) }
        runBlocking {
            // Subscribed before confirming: the message is not replayed to a late collector.
            val told = async(start = CoroutineStart.UNDISPATCHED) { vm.messages.first() }
            vm.confirmDeletion(d.preview)
            withTimeout(10_000) { told.await() }
        }
        assertEquals(setOf("Leaf"), e.deckNames())
        assertEquals(6, e.cardCount())
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
