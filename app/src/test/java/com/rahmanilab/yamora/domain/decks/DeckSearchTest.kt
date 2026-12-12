package com.rahmanilab.yamora.domain.decks

import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B2.4a: search normalization, path matching, highlighting, duplicates and paging (`B2.4_RECURSIVE_DECKS_PROPOSAL.md` §7). */
class DeckSearchTest {

    private val ws = 1L

    private fun forest(vararg decks: DeckRecord) = DeckForest.build(decks.toList())
    /** Siblings are shown newest first; `created = -id` lists them in id order. */
    private fun d(id: Long, name: String, parent: Long? = null, created: Long = -id, wsId: Long = ws) = DeckRecord(id, parent, wsId, name, created)

    // ---------------------------------------------------------------- normalization

    @Test
    fun normalizationIgnoresCaseArabicFormsJoinersAndMarks() {
        val n = DeckSearchNormalizer
        assertEquals("vocabulary", n.normalize("VocABulary").text)
        assertEquals(n.normalize("فارسی").text, n.normalize("فارسي").text)          // Arabic yeh
        assertEquals(n.normalize("کتاب").text, n.normalize("كتاب").text)            // Arabic kaf
        assertEquals(n.normalize("می‌روم").text, n.normalize("میروم").text)         // zero-width non-joiner
        assertEquals(n.normalize("کِتاب").text, n.normalize("کتاب").text)           // kasra
        assertEquals("cafe", n.normalize("Café").text)                               // combining accent
        assertEquals(listOf("unit", "1", "vocab"), n.terms("  Unit  1 VOCAB "))
        assertEquals(emptyList<String>(), n.terms("   "))
    }

    @Test
    fun highlightRangesMapToTheOriginalDisplayedName() {
        val f = forest(d(1, "Café Vocabulary"), d(2, "می‌روم به خانه"), d(3, "VOCAB vocab"))
        val index = DeckSearchIndex.build(f, ws)
        val r = index.search("vocab")
        assertEquals(listOf(1L, 3L), r.page(0))
        assertEquals(listOf(5..9), index.highlights(1, r.terms))
        assertEquals("Vocab", "Café Vocabulary".substring(5..9))
        assertEquals(listOf(0..4, 6..10), index.highlights(3, r.terms))
        // the joiner is skipped in matching but kept in the highlighted original text
        val fa = index.search("میروم")
        assertEquals(listOf(2L), fa.page(0))
        assertEquals("می‌روم", "می‌روم به خانه".substring(index.highlights(2, fa.terms).single()))
        val accent = index.search("cafe")
        assertEquals("Café", "Café Vocabulary".substring(index.highlights(1, accent.terms).single()))
    }

    // ---------------------------------------------------------------- matching

    private val book = forest(
        d(1, "Go for it! B1"),
        d(2, "Unit 1", 1), d(3, "Vocabulary", 2), d(4, "Grammar", 2),
        d(5, "Unit 2", 1), d(6, "Vocabulary", 5),
        d(7, "IELTS Writing"), d(8, "Vocabulary", 7),
        d(9, "Other workspace vocabulary", wsId = 2)
    )

    @Test
    fun aNameMatchFindsEveryLevelOfTheActiveWorkspaceOnly() {
        val index = DeckSearchIndex.build(book, ws)
        assertEquals(listOf(3L, 6L, 8L), index.search("vocab").page(0)) // pre-order; workspace 2 excluded
        assertTrue(index.search("zzx").isEmpty())
        assertTrue(index.search("   ").isEmpty())
    }

    @Test
    fun termsMayBeMatchedByAncestorsButTheDeckItselfMustMatchOne() {
        val index = DeckSearchIndex.build(book, ws)
        assertEquals(listOf(6L), index.search("unit 2 vocab").page(0))
        // "1" is also found in the ancestor "Go for it! B1", so both vocabularies qualify (documented behaviour)
        assertEquals(listOf(3L, 6L), index.search("unit 1 vocab").page(0))
        assertEquals(listOf(8L), index.search("ielts vocabulary").page(0))
        // a term found only in an ancestor never lists every descendant by itself
        assertEquals(listOf(2L, 5L), index.search("unit").page(0))
        assertEquals(listOf(1L), index.search("go for").page(0)) // ("it" would also match "Unit")
        // every term must be covered somewhere on the path
        assertTrue(index.search("unit vocab ielts").isEmpty())
    }

    @Test
    fun identicalSiblingsGetADeterministicOrdinalWithoutRenaming() {
        val f = forest(d(1, "Unit 2"), d(10, "Vocabulary", 1, created = 500), d(11, "Vocabulary", 1, created = 500), d(12, "Vocabulary", 1, created = 100), d(13, "Grammar", 1))
        val index = DeckSearchIndex.build(f, ws)
        assertEquals(DeckSearchIndex.Ordinal(1, 3), index.duplicateOrdinal(12)) // oldest first
        assertEquals(DeckSearchIndex.Ordinal(2, 3), index.duplicateOrdinal(10)) // same time: lower id first
        assertEquals(DeckSearchIndex.Ordinal(3, 3), index.duplicateOrdinal(11))
        assertNull(index.duplicateOrdinal(13))
        assertEquals("Vocabulary", index.name(11))
        // the same build from a reordered input gives the same answer
        val again = DeckSearchIndex.build(DeckForest.build(listOf(d(13, "Grammar", 1), d(11, "Vocabulary", 1, created = 500), d(1, "Unit 2"), d(12, "Vocabulary", 1, created = 100), d(10, "Vocabulary", 1, created = 500))), ws)
        assertEquals(index.search("vocabulary").page(0), again.search("vocabulary").page(0))
        assertEquals(DeckSearchIndex.Ordinal(3, 3), again.duplicateOrdinal(11))
    }

    // ---------------------------------------------------------------- paths

    @Test
    fun displayPathsAreConstantSizeAndFullPathsAreExact() {
        val chain = forest(*(1L..8L).map { d(it, "L$it", if (it == 1L) null else it - 1) }.toTypedArray())
        val index = DeckSearchIndex.build(chain, ws)
        assertEquals(DeckSearchIndex.DisplayPath.EMPTY, index.displayPath(1))
        assertEquals(DeckSearchIndex.DisplayPath(listOf("L1"), false), index.displayPath(2))
        assertEquals(DeckSearchIndex.DisplayPath(listOf("L1", "L2"), false), index.displayPath(3))
        assertEquals(DeckSearchIndex.DisplayPath(listOf("L1", "L2", "L3"), false), index.displayPath(4))
        assertEquals(DeckSearchIndex.DisplayPath(listOf("L1", "L6", "L7"), true), index.displayPath(8))
        assertEquals((1..8).map { "L$it" }, index.fullPath(8))
        assertEquals(7, index.depthOf(8))
        assertEquals(emptyList<String>(), index.fullPath(999))
    }

    // ---------------------------------------------------------------- scale

    @Test
    fun everyMatchIsReachableBeyondTheFirstPage() {
        val decks = (1L..450L).map { d(it, "Vocabulary $it") } + (451L..500L).map { d(it, "Grammar $it") }
        val index = DeckSearchIndex.build(DeckForest.build(decks), ws)
        val r = index.search("vocab")
        assertEquals(450, r.count)
        val pages = listOf(r.page(0), r.page(200), r.page(400), r.page(450))
        assertEquals(listOf(200, 200, 50, 0), pages.map { it.size })
        assertEquals((1L..450L).toSet(), pages.flatten().toSet()) // nothing silently discarded
        assertEquals(pages.flatten(), r.ids().toList())
    }

    @Test
    fun aFiftyThousandLevelChainIsIndexedAndSearchedWithoutRecursion() {
        val n = 50_000L
        val decks = (1L..n).map { d(it, if (it % 1000 == 0L) "Level $it vocabulary" else "Level $it", if (it == 1L) null else it - 1) }
        val index = DeckSearchIndex.build(DeckForest.build(decks), ws)
        val r = index.search("vocabulary")
        assertEquals(50, r.count)
        assertEquals(n.toInt(), index.fullPath(n).size)
        assertEquals(DeckSearchIndex.DisplayPath(listOf("Level 1", "Level 49998", "Level 49999"), true), index.displayPath(n))
        // multi-term over a 50,000-level path: the deck must match a term itself, ancestors cover the rest
        assertEquals(listOf(50_000L), index.search("level 50000 vocabulary 49999").page(0))
        assertFalse(index.search("vocabulary zzx").count > 0)
    }
}
