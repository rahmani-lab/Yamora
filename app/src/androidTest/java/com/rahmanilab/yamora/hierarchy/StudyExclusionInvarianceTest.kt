package com.rahmanilab.yamora.hierarchy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Leaving a deck out of the global study session ("Study decks" in Settings) is a preference, not a change to learning
 * data. Reported during the B2.3 device acceptance: a deck showed 5 / 2 due / 2 new / 3 of 5 learned before it was
 * excluded and 5 / 0 / 0 / 5 of 5 after. These tests pin that the exclusion itself writes no schedule, card or review
 * log and leaves every count the Decks screen shows unchanged, so a change like that comes from studying, not excluding.
 *
 * In-memory database; the exclusion is written to an isolated settings store, never the app's own.
 */
@RunWith(AndroidJUnit4::class)
class StudyExclusionInvarianceTest {

    private fun isolated(block: (HierarchyTestEnv) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use(block) }

    private fun HierarchyTestEnv.snapshot() = runBlocking {
        Triple(db.cardScheduleDao().getAll().sortedBy { it.cardId }, db.cardDao().getAllCards().sortedBy { it.id }, db.reviewLogDao().getAll().size)
    }

    private fun HierarchyTestEnv.screen(): Map<String, DeckCounts> =
        decksScreen().flatMap { g -> (listOf(g.parent) + g.children).map { it.name to g.counts(it) } }.toMap()

    @Test
    fun excludingAndIncludingADeckChangesNoLearningDataAndNoDecksScreenCount() = isolated { e ->
        val visible = e.deck("Visible deck")
        e.fill(visible, due = 2, new = 2, learned = 1)
        val book = e.deck("Book")
        val lesson = e.deck("Lesson", book)
        e.fill(lesson)

        val before = e.snapshot()
        val screenBefore = e.screen()
        assertEquals(DeckCounts(total = 5, newCount = 2, dueCount = 2, learnedCount = 3), screenBefore["Visible deck"])

        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(visible, book, lesson), included = false) }
        assertTrue(runBlocking { e.settings.excludedDeckIds.first() }.containsAll(listOf(visible, book, lesson)))
        assertEquals("schedules, cards and review logs after excluding", before, e.snapshot())
        assertEquals("Decks screen counts after excluding", screenBefore, e.screen())
        // The global session leaves the excluded decks out; studying the deck itself still offers its cards.
        assertEquals(0 to 0, e.queue(null))
        assertEquals(2 to 2, e.queue(visible))

        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(visible, book, lesson), included = true) }
        assertEquals("schedules, cards and review logs after including again", before, e.snapshot())
        assertEquals("Decks screen counts after including again", screenBefore, e.screen())
        assertEquals(4 to 4, e.queue(null))
    }
}
