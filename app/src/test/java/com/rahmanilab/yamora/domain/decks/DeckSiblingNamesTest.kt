package com.rahmanilab.yamora.domain.decks

import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **The sibling-name warning of decision 1.7 (B2.5)**, pure: names are compared as deck search compares them (case,
 * the Arabic and Persian forms of kaf and yeh, the zero-width non-joiner, surrounding spaces), among the new siblings
 * only, never across workspaces; the deck being renamed or moved is not its own sibling.
 */
class DeckSiblingNamesTest {

    private fun deck(id: Long, name: String, parent: Long? = null, ws: Long = 1) = DeckRecord(id, parent, ws, name, id)

    private val forest = DeckForest.build(
        listOf(
            deck(1, "Book"), deck(2, "Unit 1", 1), deck(3, "كتاب", 1), deck(4, "می‌خواهم"),
            deck(5, "Other"), deck(6, "Unit 1", 5), deck(7, "Book", ws = 2)
        )
    )

    @Test
    fun namesAreComparedAsSearchComparesThem() {
        assertTrue(DeckSiblingNames.isTaken(forest, 1, 1, "unit 1"))
        assertTrue(DeckSiblingNames.isTaken(forest, 1, 1, "  UNIT 1 "))
        assertTrue("Arabic kaf = Persian keheh", DeckSiblingNames.isTaken(forest, 1, 1, "کتاب"))
        assertTrue("with or without the zero-width non-joiner", DeckSiblingNames.isTaken(forest, 1, null, "میخواهم"))
        assertFalse(DeckSiblingNames.isTaken(forest, 1, 1, "Unit 2"))
        assertFalse("blank never conflicts", DeckSiblingNames.isTaken(forest, 1, 1, "   "))
    }

    @Test
    fun onlyTheNewSiblingsInTheSameWorkspaceCount() {
        assertTrue(DeckSiblingNames.isTaken(forest, 1, null, "book"))
        assertFalse("a deck is not its own sibling", DeckSiblingNames.isTaken(forest, 1, 1, "Unit 1", ignoreDeckId = 2))
        assertFalse("another workspace's Book is not a sibling", DeckSiblingNames.isTaken(forest, 1, null, "Book", ignoreDeckId = 1))
        assertTrue(DeckSiblingNames.isTaken(forest, 2, null, "book"))
        assertFalse("a cousin is not a sibling", DeckSiblingNames.isTaken(forest, 1, 1, "Other"))
    }

    @Test
    fun conflictsOfAReparentingIgnoreTheMovingAndTheLeavingDecks() {
        // Deleting Book (1) and keeping its children at the top level: none of them shares a name with Other or the rest.
        assertEquals(emptyList<String>(), DeckSiblingNames.conflicts(forest, 1, null, listOf(2, 3), leavingId = 1))
        // Moving Other's children under Book: "Unit 1" is already there.
        assertEquals(listOf("Unit 1"), DeckSiblingNames.conflicts(forest, 1, 1, listOf(6)))
        // Only the decks staying there count: moving both "Unit 1" decks under Book together finds no other sibling of that name.
        assertEquals(emptyList<String>(), DeckSiblingNames.conflicts(forest, 1, 1, listOf(2, 6)))
    }
}
