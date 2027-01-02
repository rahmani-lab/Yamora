package com.rahmanilab.yamora.baselineprofile

import android.os.Process
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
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
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * B2.4e: the user journeys Yamora's Baseline Profile (`app/src/main/baseline-prof.txt`) is generated from: the app's
 * start to Home, then the Decks list (expand, collapse, scroll), a focused view, search, Merge or group (M2), Study and
 * every other tab. Not a
 * test of behaviour: it only exercises the app, so ART records the code these journeys run; CI then dumps that profile
 * (`pm dump-profiles`, Android 13+), as AndroidX's Baseline Profile tooling does. See
 * docs/engineering/B2.4_COMPLETION_REPORT.md, "Baseline Profile".
 *
 * Runs only in the benchmark build (its data belongs to no user), and only when asked for by class name: it is skipped
 * unless the `yamora.generateBaselineProfile` instrumentation argument is "true".
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileJourneys {

    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(AwakeDeviceRule()).around(compose)

    @Test
    fun startupAndNavigation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        assumeTrue("the Baseline Profile journeys run only in the benchmark build", target.packageName == BenchmarkDecks.BENCHMARK_PACKAGE)
        assumeTrue(
            "the Baseline Profile journeys run only when generating the profile",
            InstrumentationRegistry.getArguments().getString("yamora.generateBaselineProfile") == "true"
        )
        val container = (target.applicationContext as YamoraApplication).container
        val book = runBlocking { BenchmarkDecks.seed(container) }

        fun tab(label: Int) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(target.getString(label))
        fun waitFor(tag: String) {
            compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
        }
        fun waitForTab(label: Int) {
            compose.waitUntil(20_000) { compose.onAllNodes(tab(label)).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
        }
        fun present(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        // Back until [tag] is shown (a first Back may only close the keyboard); never past it.
        fun backTo(tag: String) {
            repeat(3) {
                compose.waitForIdle()
                if (present(tag)) return
                Espresso.pressBackUnconditionally()
            }
            waitFor(tag)
        }

        repeat(3) {
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                scenario.onActivity { DeviceConditions.keepScreenOn(it) }
                waitForTab(R.string.nav_decks) // Home has rendered

                // The Decks list: open, expand and collapse a book, scroll.
                compose.onNode(tab(R.string.nav_decks)).performClick()
                waitFor("decks-overview")
                compose.onNodeWithTag("deck-toggle-$book").performClick(); compose.waitForIdle()
                compose.onNodeWithTag("decks-list").performScrollToIndex(40); compose.waitForIdle()
                compose.onNodeWithTag("decks-list").performScrollToIndex(0); compose.waitForIdle()
                compose.onNodeWithTag("deck-toggle-$book").performClick(); compose.waitForIdle()

                // A focused view, then back to the list.
                compose.onNodeWithTag("deck-open-$book").performClick()
                waitFor("focus-header")
                backTo("decks-overview")

                // Search, then back to the list.
                compose.onNodeWithTag("decks-search").performClick()
                waitFor("search-field")
                compose.onNodeWithTag("search-field").performTextInput("Unit 1")
                waitFor("search-results")
                Espresso.closeSoftKeyboard()
                compose.onNodeWithTag("search-close").performClick()
                waitFor("decks-overview")

                // M2: Merge or group decks, to its selection step (every level inline), then closed; nothing changes.
                compose.onNodeWithTag("decks-more").performClick(); compose.waitForIdle()
                compose.onNodeWithTag("decks-reorganize").performClick()
                waitFor("reorganize-kind-merge")
                compose.onNodeWithTag("reorganize-kind-merge").performClick(); compose.waitForIdle()
                compose.onNodeWithTag("reorganize-next").performClick()
                waitFor("reorganize-list")
                compose.onNodeWithTag("reorganize-toggle-$book").performClick(); compose.waitForIdle()
                compose.onNodeWithTag("reorganize-check-$book").performClick(); compose.waitForIdle()
                compose.onNodeWithTag("reorganize-close").performClick()
                waitFor("decks-overview")

                // Study a deck, then back.
                compose.onNodeWithTag("deck-study-$book").performClick(); compose.waitForIdle()
                backTo("decks-overview")

                // The other tabs, then Home.
                for (label in listOf(R.string.nav_browse, R.string.nav_stats, R.string.nav_settings, R.string.nav_home)) {
                    compose.onNode(tab(label)).performClick(); compose.waitForIdle()
                }
            } finally {
                scenario.close()
            }
        }
        // Ask ART to write this process's profile now (SIGUSR1: what AndroidX's Baseline Profile tooling sends), then
        // give it time to finish before the instrumentation ends the process.
        Process.sendSignal(Process.myPid(), Process.SIGNAL_USR1)
        Thread.sleep(5_000)
    }
}
