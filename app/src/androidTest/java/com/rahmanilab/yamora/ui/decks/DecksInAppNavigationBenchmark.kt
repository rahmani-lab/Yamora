package com.rahmanilab.yamora.ui.decks

import android.util.Log
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.testsupport.AwakeDeviceRule
import com.rahmanilab.yamora.testsupport.BenchmarkDecks
import com.rahmanilab.yamora.testsupport.DeviceConditions
import com.rahmanilab.yamora.testsupport.ThreadCpu
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * B2.4e, complementary to [DecksScreenReadyBenchmark]: the real app, as a user reaches the screens. In a fresh process,
 * after Home has rendered, a tap on the Decks tab until the list's overview is shown and idle, then a tap on a deck with
 * sub-decks until its focused view's header is shown and idle. Each includes what the app does on the way: navigation,
 * the ViewModel, the deck query, the presentation and the frame. The first of each is reported (the screen's first
 * opening in that process), then the median of 5 more, each after Back to Home. Reported against the same 300 ms
 * target; as for the other timings, the test fails only beyond twice it.
 *
 * Data safety: this test uses the app's own database and settings, so it runs **only** in the benchmark build
 * (`com.rahmanilab.yamora.benchmark`), whose data belongs to no user; in any other build it is skipped before touching
 * anything. The 5,000 decks (250 books of 20) go into that build's active workspace, beside its starter deck.
 */
@RunWith(AndroidJUnit4::class)
class DecksInAppNavigationBenchmark {

    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(AwakeDeviceRule()).around(compose)

    private fun metric(label: String, value: String) = Log.i("YamoraTestMetrics", "B2.4e in-app navigation, 5,000 decks: $label: $value")
    private fun fmt(v: Double) = "%.1f ms".format(v)
    private fun median(xs: List<Double>) = xs.sorted()[xs.size / 2]

    @Test
    fun homeToDecksToAFocusedView() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(
            "the in-app benchmark uses the app's own data, so it runs only in the benchmark build",
            target.packageName == BenchmarkDecks.BENCHMARK_PACKAGE
        )
        val container = (target.applicationContext as YamoraApplication).container
        // The app's own first-launch work (a workspace and its starter deck), then this benchmark's decks.
        val book = runBlocking { BenchmarkDecks.seed(container) } // "Book 0"

        val decksTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(target.getString(R.string.nav_decks))
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { DeviceConditions.keepScreenOn(it) }
            // Home has rendered: the bottom bar is shown and the app is idle.
            compose.waitUntil(20_000) { compose.onAllNodes(decksTab).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            metric("device conditions", DeviceConditions.describe())

            fun timeTo(tag: String, action: () -> Unit): Double {
                compose.waitForIdle()
                val t = System.nanoTime()
                action()
                compose.waitUntil(20_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
                compose.onNodeWithTag(tag).assertExists()
                return (System.nanoTime() - t) / 1e6
            }
            fun openList() = timeTo("decks-overview") { compose.onNode(decksTab).performClick() }
            fun openFocus() = timeTo("focus-header") { compose.onNodeWithTag("deck-open-$book").performClick() }
            fun backToHome() {
                Espresso.pressBack() // the focused view, to the list
                compose.waitForIdle()
                Espresso.pressBack() // the list, to Home
                compose.waitUntil(20_000) { compose.onAllNodes(decksTab).fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
            }

            // The first openings' threads (B2.4e): CPU near the elapsed time means the work itself; a long wait for a CPU
            // means the device was busy elsewhere; RenderThread is the drawing of the frames. Read outside the timings.
            val cpu = ThreadCpu.ofThisProcess()
            cpu.start()
            val firstList = openList()
            val listThreads = cpu.summary()
            cpu.start()
            val firstFocus = openFocus()
            val focusThreads = cpu.summary()
            metric("Home → Decks list, first opening (target ≤ 300 ms)", fmt(firstList))
            metric("Decks list → focused view, first opening (target ≤ 300 ms)", fmt(firstFocus))
            metric("Home → Decks list, first opening, threads", listThreads)
            metric("Decks list → focused view, first opening, threads", focusThreads)
            val lists = ArrayList<Double>()
            val focuses = ArrayList<Double>()
            repeat(5) {
                backToHome()
                lists += openList()
                focuses += openFocus()
            }
            metric("Home → Decks list, median of 5 more (target ≤ 300 ms)", fmt(median(lists)))
            metric("Decks list → focused view, median of 5 more (target ≤ 300 ms)", fmt(median(focuses)))

            val results = mapOf("list, first" to firstList, "focus, first" to firstFocus, "list, median" to median(lists), "focus, median" to median(focuses))
            val failures = results.filterValues { it > 600.0 }.map { (k, v) -> "$k: ${fmt(v)} (target ≤ 300 ms)" }
            assertTrue(
                "in-app timings beyond twice the target:\n" + failures.joinToString("\n") + "\ndevice conditions now: ${DeviceConditions.describe()}",
                failures.isEmpty()
            )
        } finally {
            scenario.close()
        }
    }
}
