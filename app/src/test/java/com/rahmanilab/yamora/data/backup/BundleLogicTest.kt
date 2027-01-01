package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.transfer.DeckAction
import com.rahmanilab.yamora.domain.transfer.HierarchicalImportPlanner
import com.rahmanilab.yamora.domain.transfer.NewParent
import com.rahmanilab.yamora.domain.transfer.TransferDestination
import com.rahmanilab.yamora.domain.transfer.TransferPlan
import com.rahmanilab.yamora.domain.transfer.TransferWorkspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BundleLogicTest {

    private val refs = DeckForest.build(
        listOf(DeckRecord(1, null, 1), DeckRecord(2, 1, 1), DeckRecord(3, 1, 1), DeckRecord(4, 2, 1), DeckRecord(5, null, 1))
    )

    private fun card(word: String, schedule: BundleSchedule? = null) =
        BundleCard(word = word, meaning = "m", schedule = schedule)

    private val progress = BundleSchedule(state = "REVIEW", dueAt = 1000L, repetitions = 3, intervalDays = 9)

    private val bundle = SelectiveBundle(
        includeProgress = true,
        decks = listOf(
            BundleDeck(10, null, "TOEFL", cards = listOf(card("a", progress))),
            BundleDeck(11, 10, "TPO1", cards = listOf(card("b", progress), card("c", progress))),
            BundleDeck(12, 11, "Section 1", cards = listOf(card("d", progress))),
            BundleDeck(20, null, "Verbs", cards = listOf(card("e")))
        ),
        books = listOf(
            BundleBook(
                id = 100, title = "Anatomy", deckId = 10,
                chapters = listOf(
                    BundleChapter("Ch 1", 0, "text", deckId = 11),
                    BundleChapter("Ch 2", 1, "text", deckId = 12)
                )
            )
        )
    )

    // --- subtree selection ---

    @Test
    fun descendants_includeTheWholeSubtree() {
        assertEquals(setOf(1L, 2L, 3L, 4L), descendantsOf(refs, setOf(1L)))
        assertEquals(setOf(2L, 4L), descendantsOf(refs, setOf(2L)))
        assertEquals(setOf(5L), descendantsOf(refs, setOf(5L, 99L))) // unknown id ignored
    }

    @Test
    fun descendants_surviveCyclesInBadData() {
        val cyclic = DeckForest.build(listOf(DeckRecord(1, 2, 1), DeckRecord(2, 1, 1)))
        assertEquals(setOf(1L, 2L), descendantsOf(cyclic, setOf(1L)))
        assertEquals("cut at the lowest id, as the hierarchy shows it", setOf(2L), descendantsOf(cyclic, setOf(2L)))
    }

    @Test
    fun descendants_neverCrossAWorkspace() {
        // Deck 11 (workspace 2) names deck 1 (workspace 1) as its parent: a malformed v9 link the view does not follow.
        val mixed = DeckForest.build(listOf(DeckRecord(1, null, 1), DeckRecord(2, 1, 1), DeckRecord(11, 1, 2), DeckRecord(12, 11, 2)))
        assertEquals(setOf(1L, 2L), descendantsOf(mixed, setOf(1L)))
        assertEquals(setOf(11L, 12L), descendantsOf(mixed, setOf(11L)))
    }

    @Test
    fun repeatedDeckIdsAreDetected() {
        assertFalse(hasRepeatedDeckIds(bundle))
        assertTrue(hasRepeatedDeckIds(bundle.copy(decks = bundle.decks + BundleDeck(11, null, "Another TPO1"))))
        assertFalse(hasRepeatedDeckIds(SelectiveBundle()))
    }

    @Test
    fun linkedDeckSubtrees_onlyWhenAsked() {
        assertEquals(setOf(1L, 2L, 3L, 4L), linkedDeckSubtrees(refs, setOf(1L), includeLinkedDecks = true))
        assertTrue(linkedDeckSubtrees(refs, setOf(1L), includeLinkedDecks = false).isEmpty())
    }

    // --- progress ---

    @Test
    fun withoutProgress_stripsEverySchedule() {
        val stripped = bundle.withoutProgress()
        assertFalse(stripped.includeProgress)
        assertTrue(stripped.decks.flatMap { it.cards }.all { it.schedule == null })
        // everything else is intact
        assertEquals(bundle.decks.sumOf { it.cards.size }, stripped.decks.sumOf { it.cards.size })
        assertEquals(bundle.books, stripped.books)
    }

    @Test
    fun keepProgress_needsBothTheDataAndNoReset() {
        assertTrue(shouldKeepProgress(bundle, resetProgress = false))
        assertFalse(shouldKeepProgress(bundle, resetProgress = true))
        assertFalse(shouldKeepProgress(bundle.withoutProgress(), resetProgress = false))
    }

    // --- restricting a bundle ---

    @Test
    fun restrictTo_dropsUnselectedAndOrphansTheirChildren() {
        val r = bundle.restrictTo(deckIds = setOf(11L, 12L, 20L), bookIds = emptySet())
        assertEquals(setOf(11L, 12L, 20L), r.decks.map { it.id }.toSet())
        // TOEFL (parent of 11) was left out → TPO1 is now top-level; Section 1 keeps its parent.
        assertNull(r.decks.first { it.id == 11L }.parentId)
        assertEquals(11L, r.decks.first { it.id == 12L }.parentId)
        assertTrue(r.books.isEmpty())
    }

    @Test
    fun restrictTo_clearsBookLinksToMissingDecks() {
        val r = bundle.restrictTo(deckIds = setOf(11L), bookIds = setOf(100L))
        val book = r.books.single()
        assertNull(book.deckId) // deck 10 not kept
        assertEquals(11L, book.chapters[0].deckId)
        assertNull(book.chapters[1].deckId) // deck 12 not kept
    }

    @Test
    fun restrictTo_keepsBookToDeckLinksWhenTheDecksAreIncluded() {
        val r = bundle.restrictTo(deckIds = setOf(10L, 11L, 12L), bookIds = setOf(100L))
        val book = r.books.single()
        assertEquals(10L, book.deckId)
        assertEquals(setOf(10L, 11L, 12L), book.linkedDeckIds())
    }

    // --- planning the import: ids & hierarchy (B2.6: the selection as a source for the hierarchical planner) ---

    private fun planOf(selected: Set<Long>, b: SelectiveBundle = bundle): Pair<TransferSource, TransferPlan> {
        val source = b.toTransferSource(ImportSelection(selected, emptySet(), resetProgress = false))
        val plan = HierarchicalImportPlanner.plan(emptyList(), source.decks.map { it.deck }, TransferDestination(listOf(TransferWorkspace(1, "LANGUAGE", "fa", "en", "")), emptyList(), defaultWorkspaceId = 1))
        return source to plan
    }

    @Test
    fun plan_putsParentsBeforeChildren_evenWhenTheFileListsThemBackwards() {
        val (_, plan) = planOf(setOf(10L, 11L, 12L, 20L), bundle.copy(decks = bundle.decks.reversed()))
        val position = plan.decks.mapIndexed { i, d -> d.sourceDeckId to i }.toMap()
        assertTrue(position.getValue(10) < position.getValue(11))
        assertTrue(position.getValue(11) < position.getValue(12))
        assertEquals(4, plan.decks.size)
        assertEquals(NewParent.CreatedDeck(10), (plan.deck(11)!!.action as DeckAction.Create).parent)
        assertEquals(NewParent.TopLevel, (plan.deck(10)!!.action as DeckAction.Create).parent)
    }

    @Test
    fun plan_aSelectedChildWithoutItsParentIsImportedTopLevel() {
        val (_, plan) = planOf(setOf(11L, 12L))
        assertEquals(NewParent.TopLevel, (plan.deck(11)!!.action as DeckAction.Create).parent)
        assertEquals(NewParent.CreatedDeck(11), (plan.deck(12)!!.action as DeckAction.Create).parent)
    }

    @Test
    fun plan_carriesTheCardsOfEachSelectedDeck() {
        val (source, _) = planOf(setOf(11L))
        assertEquals(listOf("b", "c"), source.cards.filter { it.template.deckId == 11L }.map { it.template.word })
        assertEquals(1, source.decks.size)
    }

    @Test
    fun plan_cutsParentCycles() {
        val cyclic = SelectiveBundle(decks = listOf(BundleDeck(1, 2, "A"), BundleDeck(2, 1, "B")))
        val (_, plan) = planOf(setOf(1L, 2L), cyclic)
        assertEquals(2, plan.decks.size)
        assertEquals("the loop is cut at its lowest id", NewParent.TopLevel, (plan.deck(1)!!.action as DeckAction.Create).parent)
        assertEquals(NewParent.CreatedDeck(1), (plan.deck(2)!!.action as DeckAction.Create).parent)
        assertEquals(1, plan.repairedLinks)
    }

    @Test
    fun matchKey_ignoresCaseAndSpacing() {
        assertEquals(matchKey("  Getting   STARTED "), matchKey("getting started"))
    }

    // --- serialization ---

    @Test
    fun bundle_roundTripsThroughJson_withHierarchyBookLinksAndProgress() {
        val json = kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val text = json.encodeToString(SelectiveBundle.serializer(), bundle)
        val back = json.decodeFromString(SelectiveBundle.serializer(), text)
        assertEquals(bundle, back)
        assertEquals(SelectiveBundle.FORMAT, back.format)
        assertEquals(10L, back.books.single().deckId)
        assertEquals(11L, back.decks.first { it.id == 12L }.parentId)
        assertEquals(progress, back.decks.first().cards.single().schedule)
    }

    @Test
    fun bundle_withoutProgressRoundTripsWithNoScheduleData() {
        val json = kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val stripped = bundle.withoutProgress()
        val back = json.decodeFromString(SelectiveBundle.serializer(), json.encodeToString(SelectiveBundle.serializer(), stripped))
        assertFalse(back.includeProgress)
        assertTrue(back.decks.flatMap { it.cards }.all { it.schedule == null })
    }
}
