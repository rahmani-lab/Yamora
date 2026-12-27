package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.domain.hierarchy.DeckDestinations
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **The management dialogs' models (B2.5b)**, pure: the picker lists only its candidates, in hierarchy order, and its
 * search never brings back an excluded deck; the delete dialog is complete only once every required choice is made.
 */
class DeckManagementModelTest {

    private fun deck(id: Long, name: String, parent: Long? = null) = DeckRecord(id, parent, 1, name, 100 - id)

    private val forest = DeckForest.build(
        listOf(deck(1, "Spanish"), deck(2, "Verbs", 1), deck(3, "Irregular verbs", 2), deck(4, "Nouns", 1), deck(5, "French"), deck(6, "Verbs", 5))
    )
    private val index = DeckSearchIndex.build(forest, 1)

    private fun picker(deckId: Long) = DeckPickerUi(
        PickerPurpose.MOVE, deckId, forest.record(deckId)!!.name, index,
        DeckDestinations.outsideSubtree(forest, 1, deckId).filter { it != forest.parentOf(deckId) }.toLongArray(),
        allowTopLevel = forest.parentOf(deckId) != null, currentParentId = forest.parentOf(deckId)
    )

    @Test
    fun thePickerListsItsCandidatesInHierarchyOrderAndSearchesOnlyAmongThem() {
        val p = picker(2) // Verbs under Spanish
        assertEquals(forest.preOrder(1L).filter { it !in setOf(1L, 2L, 3L) }, p.shown(""))
        assertEquals("the other Verbs, not the moving one or its sub-deck", listOf(6L), p.shown("verbs"))
        assertEquals(listOf(5L), p.shown("french"))
        assertEquals("a path term narrows the match to the decks below it", listOf(6L), p.shown("french verbs"))
        assertTrue(p.shown("irregular").isEmpty())
        assertEquals(listOf("French", "Verbs"), index.fullPath(6))
    }

    @Test
    fun theDeleteDialogIsCompleteOnlyOnceEveryRequiredChoiceIsMade() {
        val base = DeletionChoices(1, "Spanish", null, 3, 0, 2, 4, deleteAllAvailable = true, keepAvailable = true)
        assertFalse("nothing chosen", base.complete)
        assertTrue(base.copy(children = ChildChoice.DeleteAll).complete)
        assertFalse("deleting everything never asks about the own cards", base.copy(children = ChildChoice.DeleteAll).asksForCards)
        val keep = base.copy(children = ChildChoice.ToTopLevel)
        assertTrue(keep.asksForCards)
        assertFalse("own cards need a choice", keep.complete)
        assertTrue(keep.copy(cards = CardChoice.Delete).complete)
        assertTrue(keep.copy(cards = CardChoice.MoveTo(4, listOf("Spanish", "Nouns"))).complete)
        val noOwnCards = base.copy(ownCardCount = 0, children = ChildChoice.ToDeck(5, listOf("French")))
        assertFalse(noOwnCards.asksForCards)
        assertTrue(noOwnCards.complete)
    }
}
