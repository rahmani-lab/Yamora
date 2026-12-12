package com.rahmanilab.yamora.hierarchy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.repository.DeckCounts
import com.rahmanilab.yamora.data.repository.directCounts
import com.rahmanilab.yamora.data.repository.subtreeCounts
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.withForeignKeysSuspended
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * **Subtree study scope and counts (B2.2b).** Studying a deck covers its whole subtree by default — the deck and every
 * deck below it, at any depth, as the hierarchy shows it — and "this deck only" covers its own cards. What the Decks
 * screen counts for a deck is exactly what its study session holds (before the daily cap), each card once, on clean
 * and on malformed v9 data. Also the regression tests of HD-02 (data part), HD-03 and HD-12.
 */
@RunWith(AndroidJUnit4::class)
class SubtreeStudyScopeTest {

    private fun env(block: (HierarchyTestEnv) -> Unit) = HierarchyTestEnv().use(block)

    /** An environment whose settings are its own (active workspace 1, nothing excluded), never the app's. */
    private fun isolated(block: (HierarchyTestEnv, IsolatedSettings) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use { block(it, s) } }

    private fun HierarchyTestEnv.queueOf(deckId: Long?, scope: DeckScope = DeckScope.SUBTREE, cap: Boolean = false) =
        runBlocking { review.buildQueue(deckId, includeNew = true, respectDailyLimit = cap, scope = scope) }

    // ---------------------------------------------------------------- regressions of the fixed defects

    /** HD-03 (fixed in B2.2b). Studying a deck queues its whole subtree; "this deck only" queues its own cards. */
    @Test
    fun hd03_studyingADeckQueuesItsWholeSubtree() = env { e ->
        val ids = e.chain(5)
        assertEquals(10 to 10, e.queue(ids[0]))
        assertEquals(8 to 8, e.queue(ids[1]))
        assertEquals(2 to 2, e.queue(ids[4]))
        val direct = e.queueOf(ids[0], DeckScope.DIRECT)
        assertEquals(2 to 2, direct.dueCount to direct.newCount)
    }

    /** HD-02, data part (fixed in B2.2b; showing every depth is HD-01, B2.4). Every row counts its whole subtree. */
    @Test
    fun hd02_rowsCountTheirWholeSubtree() = env { e ->
        e.chain(5)
        val g = e.decksScreen().single()
        assertEquals("L0", g.parent.name)
        assertEquals(25, g.totalCards)
        assertEquals(10, g.dueCount)
        assertEquals(10, g.newCount)
        // "Learned" is state REVIEW: each deck's 2 overdue and 1 not-yet-due reviewed cards (HierarchyTestEnv.fill).
        assertEquals(15, g.learnedCount)
        val l1 = g.children.single()
        assertEquals(DeckCounts(total = 20, newCount = 8, dueCount = 8, learnedCount = 12), g.counts(l1))
        assertEquals("a row's own cards stay available apart", DeckCounts(5, 2, 2, 3), l1.directCounts())
    }

    /** HD-12 (fixed in B2.2b). No deck-id list is bound any more: a subtree of 40 000 decks is studied in one query. */
    @Test
    fun hd12_aSubtreeOfAnySizeIsStudiedWithoutBindingDeckIds() = env { e ->
        val root = e.deck("Root")
        val n = 40_000L
        runBlocking {
            e.db.deckDao().insertAll((1L..n).map { DeckEntity(id = 1_000_000 + it, name = "S$it", createdAt = e.now, languagePairId = e.pair, parentId = root) })
        }
        e.fill(1_000_000 + n, due = 3, new = 4, learned = 0)
        e.fill(root, due = 1, new = 1, learned = 0)
        assertEquals(4 to 5, e.queue(root))
    }

    /** The global session's exclusions are one text parameter now: thousands of excluded decks work on API 26 too. */
    @Test
    fun thousandsOfExcludedDecksDoNotBreakTheGlobalSession() = isolated { e, _ ->
        val ids = (1L..3_000L).map { 500_000 + it }
        runBlocking { e.db.deckDao().insertAll(ids.map { DeckEntity(id = it, name = "D$it", createdAt = e.now, languagePairId = e.pair) }) }
        val excluded = ids.take(2_500)
        runBlocking { e.settings.setDecksIncludedInGlobal(excluded, included = false) }
        for (id in ids.take(5) + ids.takeLast(5)) e.fill(id, due = 1, new = 1, learned = 0)
        val q = e.queueOf(null)
        assertEquals("only the five included decks' cards", 5 to 5, q.dueCount to q.newCount)
        assertTrue(q.cards.none { it.card.deckId in excluded.toSet() })
    }

    // ---------------------------------------------------------------- counts == sessions, on clean and malformed data

    /** What the Decks screen's grouped query gives (the same rows → the same snapshot), as the view model builds it. */
    private fun HierarchyTestEnv.screenCounts(pair: Long): Pair<Map<Long, DeckCounts>, Map<Long, DeckCounts>> {
        val rows = runBlocking { decks.observeDeckStats(pair).first() }
        return subtreeCounts(rows) to rows.associate { it.id to it.directCounts() }
    }

    /** For every deck of the active workspace: its subtree / own counts == its subtree / direct session, each card once. */
    private fun HierarchyTestEnv.assertCountsMatchSessions(where: String) {
        val pair = runBlocking { settings.currentActivePairId() }
        val (subtree, direct) = screenCounts(pair)
        val forest = runBlocking { decks.hierarchy() }
        val cards = runBlocking { db.cardDao().getAllWithDetails() }
        val now = System.currentTimeMillis()
        for (id in forest.preOrder(pair)) {
            val w = "$where, deck $id"
            val q = queueOf(id)
            assertEquals("$w: no card twice", q.cards.size, q.cards.map { it.card.id }.toSet().size)
            assertEquals("$w: due", subtree.getValue(id).dueCount, q.dueCount)
            assertEquals("$w: new", subtree.getValue(id).newCount, q.newCount)
            val inSubtree = forest.subtreeOf(id).toSet()
            val expected = cards.filter { c ->
                val s = c.schedule
                c.card.deckId in inSubtree && s != null && (s.state == "NEW" || s.dueAt <= now)
            }.map { it.card.id }.toSet()
            assertEquals("$w: the session holds exactly the subtree's due and new cards", expected, q.cards.map { it.card.id }.toSet())
            val d = queueOf(id, DeckScope.DIRECT)
            assertEquals("$w: direct due", direct.getValue(id).dueCount, d.dueCount)
            assertEquals("$w: direct new", direct.getValue(id).newCount, d.newCount)
            assertTrue("$w: direct = own cards", d.cards.all { it.card.deckId == id })
        }
    }

    @Test
    fun theV9FixtureCountsWhatItsSessionsHold() = isolated { e, s ->
        V9Fixture.write(e.db.openHelper.writableDatabase)
        e.assertCountsMatchSessions("v9, workspace 1")
        val (subtree, _) = e.screenCounts(1)
        assertEquals("1–6 and 26; never 25 (workspace 2)", DeckCounts(14, 7, 7, 7), subtree[1])
        assertEquals("23 does not wrap round the loop to 22", DeckCounts(4, 2, 2, 2), subtree[23])
        runBlocking { s.repository.setActivePairId(2) }
        e.assertCountsMatchSessions("v9, workspace 2")
    }

    @Test
    fun generatedMalformedHierarchiesCountWhatTheirSessionsHold() = isolated { e, _ ->
        val dao = e.db.deckDao()
        val raw = e.db.openHelper.writableDatabase
        for (seed in 0 until 60) {
            raw.execSQL("DELETE FROM decks") // cascades to cards and their schedules
            val rnd = Random(seed)
            val n = 1 + rnd.nextInt(25)
            val ids = (1L..(3L * n)).shuffled(rnd).take(n)
            raw.withForeignKeysSuspended { runBlocking { // malformed links are written past the v10 parent key (test only)
                dao.insertAll(ids.map { id ->
                    val parent = when (rnd.nextInt(100)) {
                        in 0 until 25 -> null
                        in 25 until 30 -> id
                        in 30 until 37 -> 10_000L + rnd.nextInt(50)
                        else -> ids[rnd.nextInt(ids.size)]
                    }
                    DeckEntity(id = id, name = "D$id", createdAt = id, languagePairId = 1L + rnd.nextInt(2), parentId = parent)
                })
                for (deck in ids) repeat(rnd.nextInt(4)) {
                    val card = e.db.cardDao().insert(CardEntity(deckId = deck, word = "w$deck-$it", meaning = "m", createdAt = rnd.nextLong(10), updatedAt = 0))
                    when (rnd.nextInt(5)) {
                        0 -> Unit // no schedule row: counted in the total, never studied
                        1 -> e.db.cardScheduleDao().upsert(CardScheduleEntity(cardId = card, state = "NEW", dueAt = e.now))
                        2 -> e.db.cardScheduleDao().upsert(CardScheduleEntity(cardId = card, state = "REVIEW", dueAt = e.now - 3_600_000, repetitions = 2, intervalDays = 3))
                        3 -> e.db.cardScheduleDao().upsert(CardScheduleEntity(cardId = card, state = "LEARNING", dueAt = e.now - 60_000))
                        else -> e.db.cardScheduleDao().upsert(CardScheduleEntity(cardId = card, state = "REVIEW", dueAt = e.now + 86_400_000L, repetitions = 2, intervalDays = 3))
                    }
                }
            } }
            e.assertCountsMatchSessions("seed $seed")
        }
    }

    /**
     * Exclusions keep their meaning: they apply to the global session only. Studying a deck includes its whole subtree,
     * excluded sub-decks too — as studying a book always included its excluded lessons before B2.2.
     */
    @Test
    fun exclusionsApplyToTheGlobalSessionOnly() = isolated { e, s ->
        val ids = e.chain(3)
        runBlocking { s.repository.setDecksIncludedInGlobal(listOf(ids[1]), included = false) }
        val global = e.queueOf(null)
        assertEquals("global: L1 sits out", 4 to 4, global.dueCount to global.newCount)
        assertTrue(global.cards.none { it.card.deckId == ids[1] })
        val book = e.queueOf(ids[0])
        assertEquals("studying L0 includes its excluded sub-deck L1", 6 to 6, book.dueCount to book.newCount)
        val excludedItself = e.queueOf(ids[1])
        assertEquals("studying the excluded deck itself", 4 to 4, excludedItself.dueCount to excludedItself.newCount)
    }

    /**
     * Eligibility is unchanged: due = reviewed (any state but NEW) and due now; new = NEW; a card without a schedule row
     * or not yet due is never queued — in a subtree session exactly as in a single-deck one.
     */
    @Test
    fun schedulingEligibilityIsUnchangedInASubtreeSession() = isolated { e, _ ->
        val top = e.deck("Top")
        val below = e.deck("Below", top)
        val ids = runBlocking {
            val dao = e.db.cardDao()
            val sd = e.db.cardScheduleDao()
            fun card(deck: Long, w: String) = CardEntity(deckId = deck, word = w, meaning = "m", createdAt = e.now, updatedAt = e.now)
            val unscheduled = dao.insert(card(below, "unscheduled"))
            val future = dao.insert(card(below, "future")).also { sd.upsert(CardScheduleEntity(cardId = it, state = "REVIEW", dueAt = e.now + 86_400_000L, repetitions = 1, intervalDays = 1)) }
            val learning = dao.insert(card(below, "learning")).also { sd.upsert(CardScheduleEntity(cardId = it, state = "LEARNING", dueAt = e.now - 60_000)) }
            val fresh = dao.insert(card(top, "new")).also { sd.upsert(CardScheduleEntity(cardId = it, state = "NEW", dueAt = e.now + 86_400_000L)) }
            listOf(unscheduled, future, learning, fresh)
        }
        val q = e.queueOf(top)
        assertEquals(setOf(ids[2], ids[3]), q.cards.map { it.card.id }.toSet())
        assertEquals(1 to 1, q.dueCount to q.newCount)
        val (subtree, _) = e.screenCounts(e.pair)
        assertEquals(DeckCounts(total = 4, newCount = 1, dueCount = 1, learnedCount = 1), subtree[top])
    }

    /** The daily new-card cap still applies to a subtree session, and takes the subtree's new cards only. */
    @Test
    fun theDailyNewCardCapAppliesToASubtreeSession() = isolated { e, s ->
        val ids = e.chain(3)
        e.deck("Elsewhere").also { e.fill(it, due = 0, new = 5, learned = 0) }
        runBlocking { s.repository.setDailyNewLimit(3) }
        val q = e.queueOf(ids[0], cap = true)
        assertEquals(6 to 3, q.dueCount to q.newCount)
        val subtree = ids.toSet()
        assertTrue(q.cards.all { it.card.deckId in subtree })
        assertEquals(q.cards.size, q.cards.map { it.card.id }.toSet().size)
    }
}
