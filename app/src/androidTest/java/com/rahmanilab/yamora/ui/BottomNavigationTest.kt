package com.rahmanilab.yamora.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.MainActivity
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DatasetGeneration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **Bottom navigation (defect NAV-01, found during the B2.3 device acceptance).** Drives the real app ([MainActivity])
 * and checks, after every tap, what is actually on screen — the visible screen's own title or content, and which bar
 * item is selected — not merely the requested route.
 *
 * Covered: all 20 directed transitions between the five tabs; the two reported scenarios; repeated switching between
 * two tabs; reselecting the current tab; a nested Settings destination; the system Back button (bounded back stack:
 * from any tab Back reaches Home, and from Home it leaves the app); a dataset replacement (what a full restore or an
 * Undo signals, [DatasetGeneration]); and an activity re-creation (process restart of the UI).
 *
 * Like `MainActivitySmokeTest`, launching the app opens the app's own local database: run it on an emulator or a test
 * device, not on a device with personal learning data. The test itself writes nothing.
 */
@RunWith(AndroidJUnit4::class)
class BottomNavigationTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private enum class Tab(val label: Int) {
        HOME(R.string.nav_home), DECKS(R.string.nav_decks), BROWSE(R.string.nav_browse), STATS(R.string.nav_stats), SETTINGS(R.string.nav_settings)
    }

    private fun s(id: Int) = compose.activity.getString(id)

    private fun item(t: Tab) = compose.onNode(isSelectable() and hasText(s(t.label)))

    /** Something only that tab's screen shows (its title, or for Home a card of its own). */
    private fun screen(t: Tab): SemanticsMatcher = when (t) {
        Tab.HOME -> hasText(s(R.string.home_reading_desc))
        Tab.DECKS -> hasText(s(R.string.nav_decks)) and !isSelectable()
        Tab.BROWSE -> hasText(s(R.string.nav_browse)) and !isSelectable()
        Tab.STATS -> hasText(s(R.string.stats_title))
        Tab.SETTINGS -> hasText(s(R.string.nav_settings)) and !isSelectable()
    }

    private fun shown(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()

    /** What is on screen now: the tab whose screen is visible and whose bar item is selected, or a description of the mismatch. */
    private fun visible(): String {
        compose.waitForIdle()
        val screens = Tab.entries.filter { shown(screen(it)) }
        val selected = Tab.entries.filter { shown(isSelectable() and hasText(s(it.label)) and isSelected()) }
        return if (screens.size == 1 && selected == screens) screens.single().name else "screen=$screens selected=$selected"
    }

    private fun tap(t: Tab) {
        item(t).performClick()
        compose.waitForIdle()
    }

    /** Taps [to] and records a failure unless exactly [to] is then shown and selected. */
    private fun MutableList<String>.go(to: Tab, context: String) {
        val from = visible()
        tap(to)
        // Allow the crossfade to finish.
        runCatching { compose.waitUntil(3_000) { visible() == to.name } }
        val now = visible()
        if (now != to.name) add("$context: $from → $to showed $now")
    }

    private fun List<String>.assertNone() = assertEquals("navigation failures:\n" + joinToString("\n"), emptyList<String>(), this)

    @Test
    fun theTwoReportedScenarios() {
        val failures = ArrayList<String>()
        failures.go(Tab.SETTINGS, "A1")
        failures.go(Tab.HOME, "A2 (Home after Settings)")
        failures.go(Tab.DECKS, "B1")
        failures.go(Tab.HOME, "B2")
        failures.go(Tab.DECKS, "B3 (Decks after Home)")
        failures.assertNone()
    }

    @Test
    fun allTwentyDirectedTransitionsShowTheTappedTab() {
        val failures = ArrayList<String>()
        for (a in Tab.entries) for (b in Tab.entries) {
            if (a == b) continue
            failures.go(a, "to the start of $a → $b")
            failures.go(b, "$a → $b")
        }
        failures.assertNone()
    }

    @Test
    fun repeatedSwitchingReselectionAndBackStayBounded() {
        val failures = ArrayList<String>()
        repeat(10) { i ->
            failures.go(Tab.SETTINGS, "round $i")
            failures.go(Tab.HOME, "round $i")
            failures.go(Tab.DECKS, "round $i")
        }
        tap(Tab.DECKS) // reselect the current tab
        if (visible() != Tab.DECKS.name) failures += "reselecting Decks showed ${visible()}"
        failures.go(Tab.STATS, "after reselection")
        // Back from any tab reaches Home; from Home it leaves the app: no tab history piles up.
        Espresso.pressBack()
        if (visible() != Tab.HOME.name) failures += "Back from Stats showed ${visible()}"
        failures.assertNone()
        Espresso.pressBackUnconditionally()
        compose.waitForIdle()
        assertEquals("Back from Home leaves the app", Lifecycle.State.DESTROYED, compose.activityRule.scenario.state)
    }

    @Test
    fun aNestedSettingsDestinationReturnsToSettings() {
        val failures = ArrayList<String>()
        failures.go(Tab.SETTINGS, "open Settings")
        compose.onNode(hasText(s(R.string.workspace_title)) and !isSelectable()).performClick()
        compose.waitForIdle()
        Espresso.pressBack()
        if (visible() != Tab.SETTINGS.name) failures += "Back from Workspace showed ${visible()}"
        failures.go(Tab.HOME, "after the nested destination")
        failures.go(Tab.SETTINGS, "Settings again")
        failures.assertNone()
    }

    /** What a committed full restore or Undo signals: the screens kept for other tabs are forgotten. */
    @Test
    fun everyTransitionWorksAfterADatasetReplacement() {
        val failures = ArrayList<String>()
        for (t in Tab.entries) failures.go(t, "visit before the replacement")
        failures.go(Tab.SETTINGS, "where a restore is started")
        compose.runOnIdle { DatasetGeneration.publish(DatasetGeneration.advance()) }
        compose.waitForIdle()
        if (visible() != Tab.SETTINGS.name) failures += "after the replacement: ${visible()}"
        for (a in Tab.entries) for (b in Tab.entries) {
            if (a == b) continue
            failures.go(a, "after replacement, to the start of $a → $b")
            failures.go(b, "after replacement, $a → $b")
        }
        failures.assertNone()
    }

    @Test
    fun everyTransitionWorksAfterTheActivityIsRecreated() {
        val failures = ArrayList<String>()
        for (t in Tab.entries) failures.go(t, "visit before re-creation")
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        if (visible() != Tab.SETTINGS.name) failures += "after re-creation: ${visible()}"
        for (a in Tab.entries) for (b in Tab.entries) {
            if (a == b) continue
            failures.go(a, "after re-creation, to the start of $a → $b")
            failures.go(b, "after re-creation, $a → $b")
        }
        failures.assertNone()
    }
}
