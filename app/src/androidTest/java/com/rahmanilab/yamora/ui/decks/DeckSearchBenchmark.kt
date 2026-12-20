package com.rahmanilab.yamora.ui.decks

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.stopAndWait
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.decks.tree.DeckTreeModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4d: search timings against the proposal's §8 targets, logged as `YamoraTestMetrics` (`B2.4D_PLAN.md` §5).
 * * **Per keystroke** (after the debounce): the search itself plus the result rows' presentation for the first page —
 *   target ≤ 30 ms, at 5,000 decks and at a 10,000-level chain.
 * * **Opening search** with the real ViewModel at 5,000 decks: from opening search mode to the first results, which
 *   includes the lazy index build (S-4); reported (no target of its own).
 * The index build itself is measured by `DeckPresentationOnDeviceTest` (targets 60 / 120 ms, unchanged).
 *
 * Median of 5 after a warm-up. As for the other timings, the test fails only beyond **twice** the target, so a slow shared
 * emulator does not hide the figures; they are reported against the target itself.
 */
@RunWith(AndroidJUnit4::class)
class DeckSearchBenchmark {

    private fun metric(label: String, value: String) = Log.i("YamoraTestMetrics", "B2.4d search: $label: $value")
    private fun ms(nanos: Long) = nanos / 1_000_000.0
    private fun fmt(v: Double) = "%.2f ms".format(v)
    private fun median(xs: List<Double>) = xs.sorted()[xs.size / 2]

    private fun s(id: Long, name: String, parent: Long?) = DeckStats(id, name, "", -id, 1L, parent, 2, 1, 1, 1)

    /** 250 books × (1 + 19 units) = 5,000 decks, as in the screen-ready benchmark. */
    private val fiveThousand: List<DeckStats> = buildList {
        var id = 1L
        repeat(250) { t ->
            val top = id++
            add(s(top, "Book $t", null))
            repeat(19) { k -> add(s(id, "Unit $t.$k" + if (k % 5 == 0) " Vocabulary" else "", top)); id++ }
        }
    }

    private val chain: List<DeckStats> = (1L..10_000L).map { s(it, "Level $it", if (it == 1L) null else it - 1) }

    private fun keystrokes(label: String, stats: List<DeckStats>, queries: List<String>): Map<String, Double> {
        val model = DeckTreeModel.build(stats, 1L, emptySet())
        val index = DeckSearchIndex.build(model.forest(), 1L)
        val out = LinkedHashMap<String, Double>()
        for (q in queries) {
            deckSearchUi(model, index, index.search(q), 1) // warm-up
            val runs = (1..5).map {
                val t = System.nanoTime()
                val ui = deckSearchUi(model, index, index.search(q), 1)
                val d = ms(System.nanoTime() - t)
                check(ui.rows.size <= 200)
                d
            }
            val count = index.search(q).count
            val m = median(runs)
            metric("$label, \"$q\" ($count matches): search + first page, median of 5 (target ≤ 30 ms)", fmt(m))
            out["$label \"$q\""] = m
        }
        return out
    }

    @Test
    fun perKeystroke() {
        val results = keystrokes("5,000 decks", fiveThousand, listOf("u", "unit", "vocab", "book 12 unit", "unit 3.1", "zzz")) +
            keystrokes("10,000-level chain", chain, listOf("level", "level 9999", "level 1 level 2", "zzz"))
        val failures = results.filterValues { it > 60.0 }.map { (k, v) -> "$k: ${fmt(v)} (target ≤ 30 ms)" }
        assertTrue("per-keystroke timings beyond twice the target:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun openingSearchToTheFirstResultsWithTheRealViewModel() = IsolatedSettings(ApplicationProvider.getApplicationContext()).use { st ->
        HierarchyTestEnv(st.repository).use { e ->
            runBlocking { e.db.deckDao().insertAll(fiveThousand.map { DeckEntity(id = it.id, name = it.name, createdAt = it.createdAt, languagePairId = e.pair, parentId = it.parentId) }) }
            val vm = e.decksViewModel(searchDebounceMillis = 0)
            try {
                runBlocking {
                    withTimeout(30_000) {
                        vm.state.first { it is DecksUiState.Ready && it.overview.deckCount == 5_000 }
                        val t = System.nanoTime()
                        vm.openSearch()
                        vm.setSearchQuery("vocab")
                        val ui = vm.state.mapNotNull { (it as? DecksUiState.Ready)?.search }.first { it.query == "vocab" && !it.pending }
                        metric("5,000 decks, real ViewModel: open search → first results (lazy index build included)", fmt(ms(System.nanoTime() - t)))
                        assertEquals(1_000, ui.count)
                        // A second query on the built index.
                        val t2 = System.nanoTime()
                        vm.setSearchQuery("book 7 vocab")
                        val ui2 = vm.state.mapNotNull { (it as? DecksUiState.Ready)?.search }.first { it.query == "book 7 vocab" && !it.pending }
                        metric("5,000 decks, real ViewModel: next query → results (no debounce)", fmt(ms(System.nanoTime() - t2)))
                        assertTrue(ui2.count > 0)
                    }
                }
            } finally {
                vm.stopAndWait()
            }
        }
    }
}
