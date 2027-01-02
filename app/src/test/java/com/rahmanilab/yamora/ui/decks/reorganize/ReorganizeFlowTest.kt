package com.rahmanilab.yamora.ui.decks.reorganize

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Merge and Group flow's selection rules (M2): the operation first (R-1), explicit scopes for mixed decks (R-2),
 * coverage without double counting, the selection bar, the request and the place candidates.
 */
class ReorganizeFlowTest {

    private val ws = 1L

    private fun s(id: Long, parent: Long?, total: Int) = DeckStats(id, "D$id", "", -id, ws, parent, total, 0, 0, 0)

    // 1 Book (5 own) › 2 Unit 1 (0 own) › 3 Vocab (4), 4 Grammar (3); 1 › 5 Unit 2 (2); 6 Travel (7, a leaf); 7 Empty (0).
    private val model = DeckTreeModel.build(
        listOf(s(1, null, 5), s(2, 1, 0), s(3, 2, 4), s(4, 2, 3), s(5, 1, 2), s(6, null, 7), s(7, null, 0)),
        ws, emptySet()
    )

    private fun open(pre: Long? = null) = ReorganizeFlow.open(ws, 0, pre)

    @Test
    fun theOperationComesFirstAndChangingItClearsTheSelection() {
        var ui = ReorganizeFlow.chooseKind(open(pre = 6), ReorganizationKind.MERGE, model)
        assertEquals(mapOf(6L to DeckScope.DIRECT), ui.selections)
        ui = ReorganizeFlow.toggle(ui, 5, model)
        assertEquals(setOf(6L, 5L), ui.selections.keys)
        // R-1: the other operation clears the selection; only the deck the flow was opened from is selected again.
        ui = ReorganizeFlow.chooseKind(ui, ReorganizationKind.GROUP, model)
        assertEquals(mapOf(6L to DeckScope.SUBTREE), ui.selections)
        assertSame(ui, ReorganizeFlow.chooseKind(ui, ReorganizationKind.GROUP, model))
        // Opened from a deep deck: its ancestors are expanded so it is seen selected.
        assertEquals(setOf(2L, 1L), ReorganizeFlow.chooseKind(open(pre = 3), ReorganizationKind.GROUP, model).expanded)
    }

    @Test
    fun aMixedDeckHasNoPreselectedScopeInMergeModeAndBlocksNext() {
        var ui = ReorganizeFlow.chooseKind(open(), ReorganizationKind.MERGE, model)
        ui = ReorganizeFlow.toggle(ui, 1, model) // Book: 5 own cards and sub-decks
        assertEquals(mapOf(1L to null), ui.selections)
        var sum = ReorganizeFlow.summary(ui, model)
        assertEquals(listOf(1L), sum.incomplete.map { it.deckId })
        assertFalse(sum.canProceed)
        val row = ReorganizeFlow.rows(ui, model, com.rahmanilab.yamora.ui.decks.tree.FontClass.NORMAL, null).single { it.row.deckId == 1L }
        assertTrue(row.needsScope)
        assertEquals(listOf(DeckScope.DIRECT, DeckScope.SUBTREE), row.choices)
        assertEquals("every deck below Book, not only its children", 4, row.subDecks)
        // Only its own cards: 5.
        ui = ReorganizeFlow.setScope(ui, 1, DeckScope.DIRECT, model)
        sum = ReorganizeFlow.summary(ui, model)
        assertTrue(sum.canProceed)
        assertEquals(5, sum.cards)
        // With its sub-decks: 14, and its descendants are covered (checked, not changeable, not counted twice).
        ui = ReorganizeFlow.setScope(ui, 1, DeckScope.SUBTREE, model)
        assertEquals(14, ReorganizeFlow.summary(ui, model).cards)
        assertEquals(1L, ReorganizeFlow.coveredBy(ui, 3, model))
        assertSame(ui, ReorganizeFlow.toggle(ui, 3, model))
        // A deck with only sub-decks, or only its own cards, has one scope.
        assertEquals(DeckScope.SUBTREE, ReorganizeFlow.initialScope(ReorganizationKind.MERGE, model.header(2)!!))
        assertEquals(DeckScope.DIRECT, ReorganizeFlow.initialScope(ReorganizationKind.MERGE, model.header(6)!!))
        assertEquals(listOf(DeckScope.SUBTREE), ReorganizeFlow.choices(ReorganizationKind.MERGE, model.header(2)!!))
        // A scope a deck does not offer is ignored.
        val leaf = ReorganizeFlow.toggle(ui, 6, model)
        assertSame(leaf, ReorganizeFlow.setScope(leaf, 6, DeckScope.SUBTREE, model))
    }

    @Test
    fun overlappingSelectionsAreCountedOnceAndTheOutermostCovers() {
        var ui = ReorganizeFlow.chooseKind(open(), ReorganizationKind.MERGE, model)
        ui = ReorganizeFlow.toggle(ui, 3, model)  // Vocab first
        ui = ReorganizeFlow.toggle(ui, 2, model)  // then Unit 1 with its sub-decks
        ui = ReorganizeFlow.toggle(ui, 1, model)
        ui = ReorganizeFlow.setScope(ui, 1, DeckScope.SUBTREE, model)
        val sum = ReorganizeFlow.summary(ui, model)
        assertEquals(3, sum.decks)
        assertEquals(14, sum.cards)
        assertEquals(1L, ReorganizeFlow.coveredBy(ui, 3, model))
        assertEquals(1L, ReorganizeFlow.coveredBy(ui, 2, model))
        // Book cleared: Unit 1 covers Vocab again, and Vocab's own choice was kept.
        ui = ReorganizeFlow.toggle(ui, 1, model)
        assertEquals(2L, ReorganizeFlow.coveredBy(ui, 3, model))
        assertEquals(DeckScope.DIRECT, ui.selections[3])
        assertEquals(7, ReorganizeFlow.summary(ui, model).cards)
    }

    @Test
    fun groupModeMovesWholeSubtrees() {
        var ui = ReorganizeFlow.chooseKind(open(), ReorganizationKind.GROUP, model)
        ui = ReorganizeFlow.toggle(ui, 2, model)
        ui = ReorganizeFlow.toggle(ui, 6, model)
        val sum = ReorganizeFlow.summary(ui, model)
        assertEquals(14, sum.cards)
        assertEquals(2, sum.subDecks)
        assertTrue(sum.canProceed)
        // The new deck may not go inside a deck it groups (a loop); any other deck is offered.
        assertEquals(listOf(1L, 5L, 7L), ReorganizeFlow.placeCandidates(ui, model, emptySet())) // pre-order, newest first
        // A merge: not inside the decks it deletes (from its preview).
        val merge = ReorganizeFlow.toggle(ReorganizeFlow.chooseKind(open(), ReorganizationKind.MERGE, model), 6, model)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 7L), ReorganizeFlow.placeCandidates(merge, model, setOf(6L)))
    }

    @Test
    fun theRequestCarriesExactlyWhatWasChosen() {
        var ui = ReorganizeFlow.chooseKind(open(), ReorganizationKind.MERGE, model)
        ui = ReorganizeFlow.toggle(ui, 6, model)
        ui = ui.copy(name = "  All  ", parentId = 7, includeInDailyReview = false)
        assertFalse("the source decks need an explicit choice", ReorganizeFlow.formComplete(ui))
        ui = ui.copy(deleteEmptied = true)
        assertTrue(ReorganizeFlow.formComplete(ui))
        val r = ReorganizeFlow.request(ui)
        assertEquals(ReorganizationKind.MERGE, r.kind)
        assertEquals("All", r.name)
        assertEquals(7L, r.parentId)
        assertTrue(r.deleteEmptied)
        assertFalse(r.includeInDailyReview)
        assertEquals(mapOf(6L to DeckScope.DIRECT), r.selections)
        // Group never deletes; its form has no source choice.
        val g = ReorganizeFlow.toggle(ReorganizeFlow.chooseKind(open(), ReorganizationKind.GROUP, model), 6, model).copy(name = "G", deleteEmptied = true)
        assertTrue(ReorganizeFlow.formComplete(g))
        assertFalse(ReorganizeFlow.request(g).deleteEmptied)
        assertFalse(ReorganizeFlow.formComplete(g.copy(name = " ")))
    }

    @Test
    fun searchRowsCarryTheirPath() {
        val ui = ReorganizeFlow.chooseKind(open(), ReorganizationKind.GROUP, model)
        val rows = ReorganizeFlow.rows(ui, model, com.rahmanilab.yamora.ui.decks.tree.FontClass.NORMAL, listOf(3L, 6L))
        assertEquals(listOf(listOf("D1", "D2"), emptyList()), rows.map { it.parentPath })
        assertNull(rows[0].coveredBy)
        // The tree shows top-level decks until expanded.
        assertEquals(listOf(1L, 6L, 7L), ReorganizeFlow.rows(ui, model, com.rahmanilab.yamora.ui.decks.tree.FontClass.NORMAL, null).map { it.row.deckId })
    }
}
