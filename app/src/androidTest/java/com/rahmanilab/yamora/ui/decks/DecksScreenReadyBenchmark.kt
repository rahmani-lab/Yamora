package com.rahmanilab.yamora.ui.decks

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.AwakeDeviceRule
import com.rahmanilab.yamora.testsupport.DeviceConditions
import com.rahmanilab.yamora.testsupport.ThreadCpu
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * B2.4b: the §8 target "**screen ready from the first data emission, 5,000 decks: ≤ 300 ms on API 26**"
 * (`B2.4_RECURSIVE_DECKS_PROPOSAL.md`), measured on the emulators and logged as `YamoraTestMetrics`.
 *
 * Data: 250 top-level decks with 19 sub-decks each (5,000 decks) and 2 cards per deck (10,000 cards with schedules), in
 * an in-memory database; isolated settings.
 *
 * "Screen ready from the first data emission" = the presentation the ViewModel builds from one emission (forest,
 * roll-up, rows, overview: [DeckTreeModel.build] + [decksReadyState], off the main thread) **plus** the time from handing
 * that state to the screen until its frame is composed and idle. Measured collapsed (250 rows) and with every deck
 * expanded (5,000 rows; the lazy list composes only what is on screen). The first run (cold) and the median of 5 warm runs
 * are reported. Reported separately, for context: the deck-stats query itself, and the real ViewModel from subscription
 * to its first ready state (query, model, eligibility flows).
 *
 * Gate: as for the B2.4a timings (`DeckPresentationOnDeviceTest`), the test fails only beyond **twice** the target, so
 * that a slow shared emulator does not hide the figures; the figures are reported against the target itself.
 *
 * B2.4e (physical phone): a frame is only produced while the screen is on and unlocked. [AwakeDeviceRule] wakes and
 * unlocks the phone before each test (or fails with that device condition), the screen is kept on while the test's
 * activity shows, and every first run is logged with its parts (presentation, frame), the blocking garbage collections
 * during it and the device conditions (screen, lock, battery saver, thermal status, battery temperature). A slow first run
 * can so be attributed to the device or to the app. Targets and gates are unchanged.
 */
@RunWith(AndroidJUnit4::class)
class DecksScreenReadyBenchmark {

    private val compose = createAndroidComposeRule<ComponentActivity>()

    /** The phone is woken and unlocked before the activity starts (B2.4e). */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(AwakeDeviceRule()).around(compose)

    private fun keepScreenOn() = compose.activityRule.scenario.onActivity { DeviceConditions.keepScreenOn(it) }

    private fun metric(label: String, value: String) = Log.i("YamoraTestMetrics", "B2.4b screen ready, 5,000 decks: $label: $value")

    private fun ms(nanos: Long) = nanos / 1_000_000.0
    private fun fmt(v: Double) = "%.1f ms".format(v)
    private fun median(xs: List<Double>) = xs.sorted()[xs.size / 2]

    /** 250 top-level decks × (1 + 19 sub-decks) = 5,000 decks, 2 cards each, in [e]'s in-memory database. */
    private fun seed(e: HierarchyTestEnv) {
        val now = System.currentTimeMillis()
        runBlocking {
            val decks = ArrayList<DeckEntity>(5_000)
            var id = 1L
            repeat(250) { t ->
                val top = id++
                decks += DeckEntity(id = top, name = "Book $t", createdAt = now - top, languagePairId = e.pair)
                repeat(19) { k -> decks += DeckEntity(id = id, name = "Unit $t.$k", createdAt = now - id, languagePairId = e.pair, parentId = top); id++ }
            }
            e.db.deckDao().insertAll(decks)
            val cards = decks.flatMapIndexed { i, d ->
                listOf(CardEntity(id = 2L * i + 1, deckId = d.id, word = "w${d.id}a", meaning = "m", createdAt = now, updatedAt = now),
                    CardEntity(id = 2L * i + 2, deckId = d.id, word = "w${d.id}b", meaning = "m", createdAt = now, updatedAt = now))
            }
            e.db.cardDao().insertAll(cards)
            e.db.cardScheduleDao().insertAll(cards.mapIndexed { i, c ->
                if (i % 2 == 0) CardScheduleEntity(cardId = c.id, state = "NEW", dueAt = now)
                else CardScheduleEntity(cardId = c.id, state = "REVIEW", dueAt = now - 3_600_000, repetitions = 2, intervalDays = 3)
            })
        }
    }

    @Test
    fun fiveThousandDecks() = IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s ->
        HierarchyTestEnv(s.repository).use { e ->
            keepScreenOn()
            seed(e)

            // Context: the deck-stats query (one emission), cold then warm.
            val queryCold = runBlocking { val t = System.nanoTime(); e.decks.observeDeckStats(e.pair).first(); ms(System.nanoTime() - t) }
            val stats = runBlocking { e.decks.observeDeckStats(e.pair).first() }
            assertEquals(5_000, stats.size)
            val queryWarm = median((1..5).map { runBlocking { val t = System.nanoTime(); e.decks.observeDeckStats(e.pair).first(); ms(System.nanoTime() - t) } })

            // The presentation built from that emission (what the ViewModel runs off the main thread).
            fun present(expandAll: Boolean): DecksUiState.Ready {
                val m = DeckTreeModel.build(stats, e.pair, emptySet())
                val ids = if (expandAll) m.parentIds().toSet() else emptySet()
                return decksReadyState(m, 0, ids, FontClass.NORMAL, "Persian → English", com.rahmanilab.yamora.domain.model.WorkspaceMode.LANGUAGE, TodayReview(5_000, 20), 20, 20)
            }
            fun timePresent(expandAll: Boolean): Pair<Double, DecksUiState.Ready> {
                val t = System.nanoTime(); val r = present(expandAll); return ms(System.nanoTime() - t) to r
            }

            // The screen: from handing it the state to its composed, idle frame.
            var shown by mutableStateOf<DecksUiState>(DecksUiState.Loading)
            compose.setContent {
                YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                    DecksContent(state = shown, actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {}), onNewDeck = {}, onExpandAll = {}, onCollapseAll = {})
                }
            }
            compose.waitForIdle()
            fun timeFrame(state: DecksUiState, cpu: ThreadCpu? = null): Double {
                compose.runOnIdle { shown = DecksUiState.Loading }
                compose.waitForIdle()
                cpu?.start()
                val t = System.nanoTime()
                compose.runOnIdle { shown = state }
                compose.waitForIdle()
                compose.onNodeWithTag("decks-overview").assertExists()
                return ms(System.nanoTime() - t)
            }

            val results = LinkedHashMap<String, Double>()
            for ((label, expand) in listOf("collapsed, 250 rows" to false, "all expanded, 5,000 rows" to true)) {
                val gcBefore = DeviceConditions.gc()
                val (coldBuild, coldState) = timePresent(expand)
                val cpu = ThreadCpu.ofThisProcess()
                val coldFrame = timeFrame(coldState, cpu)
                metric("$label: first run, threads", cpu.summary())
                val coldGc = DeviceConditions.gc() - gcBefore
                metric("$label: first run, runtime during it", coldGc.toString())
                metric("$label: first run, device conditions", DeviceConditions.describe())
                val warmGcBefore = DeviceConditions.gc()
                val warm = (1..5).map { val (b, st) = timePresent(expand); b + timeFrame(st) }
                metric("$label: warm runs, runtime during them", (DeviceConditions.gc() - warmGcBefore).toString())
                val rows = coldState.rows.size
                metric("$label ($rows rows): presentation, first run", fmt(coldBuild))
                metric("$label: frame composed, first run", fmt(coldFrame))
                metric("$label: screen ready from the emission, first run (target ≤ 300 ms on API 26)", fmt(coldBuild + coldFrame))
                metric("$label: screen ready from the emission, median of 5 (target ≤ 300 ms on API 26)", fmt(median(warm)))
                results["$label first run"] = coldBuild + coldFrame
                results["$label median"] = median(warm)
            }
            metric("deck-stats query, first run", fmt(queryCold))
            metric("deck-stats query, median of 5", fmt(queryWarm))

            // Context: the real ViewModel, from subscription to its first ready state (includes the query).
            val vm = e.decksViewModel()
            try {
                val t = System.nanoTime()
                val ready = runBlocking { withTimeout(30_000) { vm.state.filterIsInstance<DecksUiState.Ready>().first() } }
                metric("real ViewModel, subscription to first ready state (query included)", fmt(ms(System.nanoTime() - t)))
                assertEquals(250, ready.rows.size)
                assertEquals(5_000, ready.overview.deckCount)
            } finally {
                vm.stopAndWait()
            }

            val failures = results.filterValues { it > 600.0 }.map { (k, v) -> "$k: ${fmt(v)} (target ≤ 300 ms)" }
            assertTrue(
                "screen-ready timings beyond twice the target:\n" + failures.joinToString("\n") +
                    "\ndevice conditions now: ${DeviceConditions.describe()}",
                failures.isEmpty()
            )
        }
    }

    /**
     * B2.4c: the same target for a **focused deck view** of the 5,000-deck workspace: the presentation for one deck (its
     * path, header and sub-decks, from the whole snapshot's forest and roll-up) plus its composed frame. The real
     * ViewModel with a focus route is reported for context, as above.
     */
    @Test
    fun fiveThousandDecksFocusedView() = IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s ->
        HierarchyTestEnv(s.repository).use { e ->
            keepScreenOn()
            seed(e)
            val stats = runBlocking { e.decks.observeDeckStats(e.pair).first() }
            assertEquals(5_000, stats.size)
            val book = stats.first { it.name == "Book 0" }.id

            fun timePresent(expandAll: Boolean): Pair<Double, DecksUiState.Ready> {
                val t = System.nanoTime()
                val m = DeckTreeModel.build(stats, e.pair, emptySet())
                val ids = if (expandAll) m.parentIds().toSet() else emptySet()
                val r = decksReadyState(m, 0, ids, FontClass.NORMAL, "Persian → English", com.rahmanilab.yamora.domain.model.WorkspaceMode.LANGUAGE, TodayReview(5_000, 20), 20, 20, focusDeckId = book)
                return ms(System.nanoTime() - t) to r
            }

            var shown by mutableStateOf<DecksUiState>(DecksUiState.Loading)
            compose.setContent {
                YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                    DeckFocusContent(state = shown, actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {}), onUp = {}, onBackToList = {}, onExpandAll = {}, onCollapseAll = {})
                }
            }
            compose.waitForIdle()
            fun timeFrame(state: DecksUiState, cpu: ThreadCpu? = null): Double {
                compose.runOnIdle { shown = DecksUiState.Loading }
                compose.waitForIdle()
                cpu?.start()
                val t = System.nanoTime()
                compose.runOnIdle { shown = state }
                compose.waitForIdle()
                compose.onNodeWithTag("focus-header").assertExists()
                return ms(System.nanoTime() - t)
            }

            val results = LinkedHashMap<String, Double>()
            for ((label, expand) in listOf("focused view, collapsed" to false, "focused view, every deck expanded" to true)) {
                val gcBefore = DeviceConditions.gc()
                val (coldBuild, coldState) = timePresent(expand)
                val cpu = ThreadCpu.ofThisProcess()
                val coldFrame = timeFrame(coldState, cpu)
                fmetric("$label: first run, threads", cpu.summary())
                val coldGc = DeviceConditions.gc() - gcBefore
                fmetric("$label: frame composed, first run", fmt(coldFrame))
                fmetric("$label: first run, runtime during it", coldGc.toString())
                fmetric("$label: first run, device conditions", DeviceConditions.describe())
                val warmGcBefore = DeviceConditions.gc()
                val warm = (1..5).map { val (b, st) = timePresent(expand); b + timeFrame(st) }
                fmetric("$label: warm runs, runtime during them", (DeviceConditions.gc() - warmGcBefore).toString())
                assertEquals(19, coldState.rows.size)
                assertEquals(book, coldState.focus!!.header.deckId)
                fmetric("$label (${coldState.rows.size} rows): presentation, first run", fmt(coldBuild))
                fmetric("$label: screen ready from the emission, first run (target ≤ 300 ms on API 26)", fmt(coldBuild + coldFrame))
                fmetric("$label: screen ready from the emission, median of 5 (target ≤ 300 ms on API 26)", fmt(median(warm)))
                results["$label first run"] = coldBuild + coldFrame
                results["$label median"] = median(warm)
            }

            val vm = e.decksViewModel(focus = e.focusRoute(book))
            try {
                val t = System.nanoTime()
                val ready = runBlocking { withTimeout(30_000) { vm.state.filterIsInstance<DecksUiState.Ready>().first() } }
                fmetric("real ViewModel, subscription to first ready state (query included)", fmt(ms(System.nanoTime() - t)))
                assertEquals(book, ready.focus!!.header.deckId)
                assertEquals(19, ready.rows.size)
            } finally {
                vm.stopAndWait()
            }

            val failures = results.filterValues { it > 600.0 }.map { (k, v) -> "$k: ${fmt(v)} (target ≤ 300 ms)" }
            assertTrue(
                "focused-view timings beyond twice the target:\n" + failures.joinToString("\n") +
                    "\ndevice conditions now: ${DeviceConditions.describe()}",
                failures.isEmpty()
            )
        }
    }

    private fun fmetric(label: String, value: String) = Log.i("YamoraTestMetrics", "B2.4c focused view ready, 5,000 decks: $label: $value")

    // ------------------------------------------------------------------------------------------- M2 (D-5, row 16)

    private fun dmetric(label: String, value: String) = Log.i("YamoraTestMetrics", "M2 deep chains ready, 5,000 decks: $label: $value")

    /** 100 top-level chains, each 50 levels deep (5,000 decks), 2 cards each, in [e]'s in-memory database. */
    private fun seedDeepChains(e: HierarchyTestEnv) {
        val now = System.currentTimeMillis()
        runBlocking {
            val decks = ArrayList<DeckEntity>(5_000)
            var id = 1L
            repeat(100) { t ->
                var parent: Long? = null
                repeat(50) { level ->
                    decks += DeckEntity(id = id, name = "Chain $t level ${level + 1}", createdAt = now - id, languagePairId = e.pair, parentId = parent)
                    parent = id
                    id++
                }
            }
            e.db.deckDao().insertAll(decks)
            val cards = decks.flatMapIndexed { i, d ->
                listOf(CardEntity(id = 2L * i + 1, deckId = d.id, word = "w${d.id}a", meaning = "m", createdAt = now, updatedAt = now),
                    CardEntity(id = 2L * i + 2, deckId = d.id, word = "w${d.id}b", meaning = "m", createdAt = now, updatedAt = now))
            }
            e.db.cardDao().insertAll(cards)
            e.db.cardScheduleDao().insertAll(cards.mapIndexed { i, c ->
                if (i % 2 == 0) CardScheduleEntity(cardId = c.id, state = "NEW", dueAt = now)
                else CardScheduleEntity(cardId = c.id, state = "REVIEW", dueAt = now - 3_600_000, repetitions = 2, intervalDays = 3)
            })
        }
    }

    /**
     * **M2, D-5: the deep-chain variant** of the list journey (row 16: "the B2.4 list targets and gates are met with the
     * deep chains expanded"). 5,000 decks in 100 chains 50 levels deep; every level now expands inline, with the
     * indentation capped and the level shown. The **same** target (≤ 300 ms screen ready on API 26) and the **same**
     * gate (twice the target), measured exactly as [fiveThousandDecks]: collapsed (100 rows) and with every deck expanded
     * (5,000 rows, 4,600 of them beyond the indentation cap).
     */
    @Test
    fun fiveThousandDecksDeepChains() = IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s ->
        HierarchyTestEnv(s.repository).use { e ->
            keepScreenOn()
            seedDeepChains(e)
            val stats = runBlocking { e.decks.observeDeckStats(e.pair).first() }
            assertEquals(5_000, stats.size)

            fun present(expandAll: Boolean): DecksUiState.Ready {
                val m = DeckTreeModel.build(stats, e.pair, emptySet())
                val ids = if (expandAll) m.parentIds().toSet() else emptySet()
                return decksReadyState(m, 0, ids, FontClass.NORMAL, "Persian → English", com.rahmanilab.yamora.domain.model.WorkspaceMode.LANGUAGE, TodayReview(5_000, 20), 20, 20)
            }
            fun timePresent(expandAll: Boolean): Pair<Double, DecksUiState.Ready> {
                val t = System.nanoTime(); val r = present(expandAll); return ms(System.nanoTime() - t) to r
            }

            var shown by mutableStateOf<DecksUiState>(DecksUiState.Loading)
            compose.setContent {
                YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                    DecksContent(state = shown, actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {}), onNewDeck = {}, onExpandAll = {}, onCollapseAll = {})
                }
            }
            compose.waitForIdle()
            fun timeFrame(state: DecksUiState, cpu: ThreadCpu? = null): Double {
                compose.runOnIdle { shown = DecksUiState.Loading }
                compose.waitForIdle()
                cpu?.start()
                val t = System.nanoTime()
                compose.runOnIdle { shown = state }
                compose.waitForIdle()
                compose.onNodeWithTag("decks-overview").assertExists()
                return ms(System.nanoTime() - t)
            }

            val results = LinkedHashMap<String, Double>()
            for ((label, expand) in listOf("collapsed, 100 rows" to false, "all expanded, 5,000 rows" to true)) {
                val gcBefore = DeviceConditions.gc()
                val (coldBuild, coldState) = timePresent(expand)
                if (expand) {
                    assertEquals(5_000, coldState.rows.size)
                    assertEquals(50, coldState.rows.maxOf { it.absoluteLevel })
                    assertEquals(3, coldState.rows.maxOf { it.indent })
                    assertEquals(4_600, coldState.rows.count { it.showsDepthMarker }) // levels 5 to 50 of each chain
                }
                val cpu = ThreadCpu.ofThisProcess()
                val coldFrame = timeFrame(coldState, cpu)
                dmetric("$label: first run, threads", cpu.summary())
                dmetric("$label: first run, runtime during it", (DeviceConditions.gc() - gcBefore).toString())
                dmetric("$label: first run, device conditions", DeviceConditions.describe())
                val warm = (1..5).map { val (b, st) = timePresent(expand); b + timeFrame(st) }
                dmetric("$label (${coldState.rows.size} rows): presentation, first run", fmt(coldBuild))
                dmetric("$label: frame composed, first run", fmt(coldFrame))
                dmetric("$label: screen ready from the emission, first run (target ≤ 300 ms on API 26)", fmt(coldBuild + coldFrame))
                dmetric("$label: screen ready from the emission, median of 5 (target ≤ 300 ms on API 26)", fmt(median(warm)))
                results["$label first run"] = coldBuild + coldFrame
                results["$label median"] = median(warm)
            }

            val failures = results.filterValues { it > 600.0 }.map { (k, v) -> "$k: ${fmt(v)} (target ≤ 300 ms)" }
            assertTrue(
                "deep-chain screen-ready timings beyond twice the target:\n" + failures.joinToString("\n") +
                    "\ndevice conditions now: ${DeviceConditions.describe()}",
                failures.isEmpty()
            )
        }
    }
}
