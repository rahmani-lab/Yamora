package com.rahmanilab.yamora.domain.transfer

import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **The cards of an import (B2.6, M1)**, pure: a card already in its target deck is kept as it is (never overwritten);
 * one repeated in the source is added once; everything else is added to its planned deck. The key ignores case in any
 * script and spacing, so "Äpfel" and "äpfel" are one card (a defect of the SQL duplicate rule, which folds ASCII only).
 */
class CardPlannerTest {

    private val workspaces = listOf(TransferWorkspace(1, "LANGUAGE", "en", "de", ""))
    private fun plan(current: List<DeckRecord>, decks: List<TransferDeck>) =
        HierarchicalImportPlanner.plan(listOf(TransferWorkspace(10, "LANGUAGE", "en", "de", "")), decks, TransferDestination(workspaces, current, 1))

    @Test
    fun cardsGoToTheirPlannedDecksAndExistingOnesAreKept() {
        val p = plan(listOf(DeckRecord(1, null, 1, "Nouns", 1)), listOf(TransferDeck(100, null, 10, "Nouns"), TransferDeck(101, 100, 10, "Food")))
        val cards = listOf(
            TransferCard(1, 100, CardKey.of("Äpfel", "noun")),
            TransferCard(2, 100, CardKey.of(" Haus ", "noun")),
            TransferCard(3, 101, CardKey.of("Brot", "")),
            TransferCard(4, 101, CardKey.of("brot", "")),
            TransferCard(5, 100, CardKey.of("", "")),
            TransferCard(6, 999, CardKey.of("Elsewhere", ""))
        )
        val existing = mapOf(CardKey.of("äpfel", "NOUN") to 77L)
        val result = CardPlanner.classify(p, cards, { it == 5L }) { deckId ->
            assertEquals("only merged decks are asked", 1L, deckId)
            existing
        }
        assertEquals(CardFate.AlreadyThere(77), result.fates[1])
        assertEquals(CardFate.Add(DeckRef.Existing(1)), result.fates[2])
        assertEquals(CardFate.Add(DeckRef.Created(101)), result.fates[3])
        assertEquals(CardFate.RepeatedInSource(3), result.fates[4])
        assertEquals(CardFate.Blank, result.fates[5])
        assertTrue("a card of a deck the source lacks is not placed here", 6L !in result.fates)
        assertEquals(2, result.added)
        assertEquals(1, result.alreadyThere)
        assertEquals(1, result.repeatedInSource)
        assertEquals(1, p.decksMerged)
    }

    @Test
    fun theKeyIgnoresCaseInAnyScriptAndSpacing() {
        assertEquals(CardKey.of("Äpfel", "Noun"), CardKey.of("  äpfel ", "noun "))
        assertEquals(CardKey.of("New   York", ""), CardKey.of("new york", ""))
        assertTrue(CardKey.of("read", "verb") != CardKey.of("read", "noun"))
        assertEquals(CardKey.of("سلام", ""), CardKey.of(" سلام", ""))
    }
}
