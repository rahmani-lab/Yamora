package com.rahmanilab.yamora.domain.decks

import com.rahmanilab.yamora.domain.decks.reference.ReferenceDeckSearchIndex
import com.rahmanilab.yamora.domain.decks.reference.ReferenceDeckSearchNormalizer
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/**
 * B2.4d, decision S-5: the optimized search index and normalizer give **exactly** the answers of the B2.4a
 * implementation (frozen in `reference/`) — results and their order, counts, terms, highlights, display and full paths,
 * depths, duplicate ordinals and the normalized text with its mapping — on randomized forests (several workspaces,
 * malformed and cross-workspace parents, identical siblings, scrambled ids) with Latin, Persian, Arabic, accented and
 * other non-ASCII names, and on the B2.4a benchmark shapes.
 */
class DeckSearchEquivalenceTest {

    private val pieces = listOf(
        "Unit", "unit", "Vocabulary", "VOCAB", "Grammar", "B1", "1", "2", "Café", "naïve", "فارسی", "فارسي", "كتاب", "کتاب",
        "می‌روم", "کِتاب", "أحمد", "إسلام", "ـتطويل", "Ⅻ", "ǅ", "ß", "İstanbul", "Ω", "x", " ", "  ", "-", "·", "\u0301e", "ﷲ", "ﻻ",
        "\uD83D\uDE00", "Ä", "ŉ", "ﬁ"
    )

    private fun name(r: Random) = (1..r.nextInt(1, 5)).joinToString(if (r.nextBoolean()) " " else "") { pieces[r.nextInt(pieces.size)] }

    private fun assertSame(f: DeckForest, ws: Long, all: List<DeckRecord>, queries: List<String>) {
        val a = DeckSearchIndex.build(f, ws)
        val b = ReferenceDeckSearchIndex.build(f, ws)
        assertEquals(b.size, a.size)
        for (d in all) {
            val id = d.id
            assertEquals(b.contains(id), a.contains(id))
            assertEquals(b.name(id), a.name(id))
            assertEquals(b.fullPath(id), a.fullPath(id))
            assertEquals(b.depthOf(id), a.depthOf(id))
            assertEquals(b.displayPath(id).segments, a.displayPath(id).segments)
            assertEquals(b.displayPath(id).elided, a.displayPath(id).elided)
            assertEquals(b.duplicateOrdinal(id)?.let { it.position to it.of }, a.duplicateOrdinal(id)?.let { it.position to it.of })
            val na = DeckSearchNormalizer.normalize(d.name)
            val nb = ReferenceDeckSearchNormalizer.normalize(d.name)
            assertEquals(d.name, nb.text, na.text)
            assertArrayEquals(d.name, nb.origin, na.origin)
        }
        for (q in queries) {
            val ra = a.search(q)
            val rb = b.search(q)
            assertEquals(q, rb.terms, ra.terms)
            assertEquals(q, rb.count, ra.count)
            assertArrayEquals(q, rb.ids(), ra.ids())
            for (id in ra.ids()) assertEquals("$q / $id", b.highlights(id, rb.terms), a.highlights(id, ra.terms))
        }
    }

    @Test
    fun randomForestsGiveIdenticalAnswers() {
        for (seed in 1..300) {
            val r = Random(seed)
            val n = r.nextInt(1, 120)
            val raw = (1..n).map { i ->
                DeckRecord(i.toLong() * (if (r.nextBoolean()) 1 else 7919), null, if (r.nextInt(10) == 0) 2L else 1L, name(r), r.nextLong(0, 5))
            }
            val ids = raw.map { it.id }
            val decks = raw.mapIndexed { i, d -> d.copy(parentId = if (i == 0 || r.nextInt(4) == 0) null else ids[r.nextInt(i)]) }
            val forest = DeckForest.build(decks)
            val queries = List(15) { (1..r.nextInt(1, 4)).joinToString(" ") { pieces[r.nextInt(pieces.size)].take(r.nextInt(1, 6)) } }
            for (ws in listOf(1L, 2L, 3L)) assertSame(forest, ws, decks, queries)
        }
    }

    @Test
    fun theBenchmarkShapesGiveIdenticalAnswers() {
        val shapes = listOf(
            listOf(DeckRecord(1, null, 1, "Root", 0)) + (2L..20_001L).map { DeckRecord(it, 1, 1, "Deck $it" + if (it % 97 == 0L) " Vocabulary" else "", -it) },
            (1L..3_000L).map { DeckRecord(it, if (it == 1L) null else it - 1, 1, "Level $it", -it) },
            (1L..2_000L).map { DeckRecord(it, null, 1, (if (it % 2 == 0L) "واژگان فارسي " else "كتاب درس ") + it, -it) },
            (1L..2_000L).map { DeckRecord(it, null, 1, "Vocabulary", it % 7) }
        )
        for (decks in shapes) assertSame(DeckForest.build(decks), 1, decks, listOf("vocab", "deck 4", "level 29", "فارسی", "کتاب 1", "vocabulary", "x"))
    }
}
