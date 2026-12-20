package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.domain.decks.DeckSearchResult
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.EligibilityMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B2.4d: the search results' pure presentation ([deckSearchUi]) — rows in the index's order with the list's figures,
 * highlights, constant-size paths, ordinals and real depths, exact counts and paging to the very last match, and
 * matches the model no longer holds left out.
 */
class DeckSearchUiTest {

    private val ws = 1L

    private fun s(id: Long, name: String, parent: Long? = null, total: Int = 3, created: Long = -id) =
        DeckStats(id, name, "", created, ws, parent, total, 1, 1, 1)

    private fun build(stats: List<DeckStats>, excluded: Set<Long> = emptySet()): Pair<DeckTreeModel, DeckSearchIndex> {
        val model = DeckTreeModel.build(stats, ws, excluded)
        return model to DeckSearchIndex.build(model.forest(), ws)
    }

    @Test
    fun rowsCarryTheListsFiguresHighlightsPathsAndDepth() {
        val stats = listOf(
            s(1, "University", total = 0), s(2, "Artificial intelligence", 1), s(3, "Mathematics", 2), s(4, "Linear algebra", 3),
            s(5, "Spectral theory", 4), s(6, "Eigen vocabulary", 5, total = 7), s(7, "Vocabulary", null, total = 2)
        )
        val (model, index) = build(stats, excluded = setOf(6L))
        val ui = deckSearchUi(model, index, index.search("vocab"), pages = 1)
        assertEquals(2, ui.count)
        assertFalse(ui.hasMore)
        assertEquals(listOf(6L, 7L), ui.rows.map { it.deckId }) // pre-order: University's subtree first
        val deep = ui.rows.first()
        assertEquals(model.header(6)!!.subtree, deep.row.subtree)
        assertEquals(EligibilityMark.NOT_IN_DAILY_REVIEW, deep.row.mark)
        assertEquals(5, deep.row.level)
        assertEquals(listOf("University", "Linear algebra", "Spectral theory"), deep.path)
        assertTrue(deep.pathElided)
        assertEquals(listOf(6..10), deep.highlights) // "vocab" in "Eigen vocabulary"
        val top = ui.rows.last()
        assertEquals(emptyList<String>(), top.path)
        assertEquals(0, top.row.level)
        assertNull(top.ordinal)
    }

    @Test
    fun identicalSiblingsGetOrdinalsAndIdenticalNamesElsewhereDifferentPaths() {
        val stats = listOf(
            s(1, "IELTS"), s(2, "Vocabulary", 1, created = 200), s(3, "Vocabulary", 1, created = 100),
            s(4, "Unit 1"), s(5, "Vocabulary", 4)
        )
        val (model, index) = build(stats)
        val ui = deckSearchUi(model, index, index.search("vocabulary"), pages = 1)
        fun row(id: Long) = ui.rows.single { it.deckId == id }
        assertEquals(1 to 2, row(3).ordinal!!.let { it.position to it.of }) // older first
        assertEquals(2 to 2, row(2).ordinal!!.let { it.position to it.of })
        assertEquals(listOf("IELTS"), row(2).path)
        assertEquals(listOf("Unit 1"), row(5).path)
        assertNull(row(5).ordinal)
    }

    @Test
    fun pagingReachesEveryMatchAndCountsAreExact() {
        val stats = listOf(s(1, "Lessons")) + (2L..452L).map { s(it, "Lesson $it", 1) }
        val (model, index) = build(stats)
        val result = index.search("lesson")
        assertEquals(452, result.count)
        for ((pages, shown) in listOf(1 to 200, 2 to 400, 3 to 452, 9 to 452)) {
            val ui = deckSearchUi(model, index, result, pages)
            assertEquals(shown, ui.rows.size)
            assertEquals(452, ui.count)
            assertEquals(shown < 452, ui.hasMore)
        }
        assertEquals(result.ids().toList(), deckSearchUi(model, index, result, 3).rows.map { it.deckId })
        assertEquals(DeckSearchResult.PAGE_SIZE, deckSearchUi(model, index, result, 0).rows.size) // at least one page
    }

    @Test
    fun aMatchTheModelNoLongerHoldsIsLeftOut() {
        val (_, oldIndex) = build(listOf(s(1, "Vocabulary"), s(2, "Vocabulary 2")))
        val (newModel, _) = build(listOf(s(1, "Vocabulary"))) // deck 2 deleted since the index was built
        val ui = deckSearchUi(newModel, oldIndex, oldIndex.search("vocab"), pages = 1, pending = true)
        assertEquals(listOf(1L), ui.rows.map { it.deckId })
        assertTrue(ui.pending)
    }

    @Test
    fun aBlankQueryHasNoResults() {
        val (model, index) = build(listOf(s(1, "Vocabulary")))
        val ui = deckSearchUi(model, index, index.search("   "), pages = 1)
        assertTrue(ui.isBlank)
        assertEquals(0, ui.count)
        assertTrue(ui.rows.isEmpty())
    }
}
