package com.rahmanilab.yamora.ui.navigation

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * NAV-01: the bottom bar's navigation calls ([navigateToTopLevel], [forgetTabsAfterDatasetReplacement]) run against the
 * real Navigation library on a graph with the app's routes and the app's nested navigations (opening a deck from Decks,
 * studying, the workspace and recovery screens, editing a card). Each screen is empty, so no app data or database is
 * involved. After every tab tap the test checks:
 * * the tab that owns the shown back stack is the tapped tab;
 * * the item the bar highlights ([shownTab], as in `YamoraApp`) is the tapped tab;
 * * the back stack holds each tab once and stays bounded.
 */
@RunWith(AndroidJUnit4::class)
class TopLevelNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController
    private var generation by mutableIntStateOf(0)
    private var saved = SavedTabStacks()

    private fun start() {
        compose.setContent {
            key(generation) {
                val controller = rememberNavController()
                nav = controller
                NavHost(controller, startDestination = Routes.HOME) {
                    val deckArg = navArgument(Routes.ARG_DECK_ID) { type = NavType.LongType; defaultValue = Routes.NO_ID }
                    val cardArg = navArgument(Routes.ARG_CARD_ID) { type = NavType.LongType; defaultValue = Routes.NO_ID }
                    composable(Routes.HOME) {}
                    composable(Routes.DECKS) {}
                    composable(Routes.BROWSE, arguments = listOf(deckArg)) {}
                    composable(Routes.STATS) {}
                    composable(Routes.SETTINGS) {}
                    composable(Routes.WORKSPACE) {}
                    composable(Routes.RECOVERY_BACKUPS) {}
                    composable(Routes.REVIEW, arguments = listOf(deckArg)) {}
                    composable(Routes.EDIT_CARD, arguments = listOf(cardArg, deckArg)) {}
                }
            }
        }
        compose.waitForIdle()
    }

    private fun restart() {
        compose.runOnIdle { generation++; saved = SavedTabStacks() }
        compose.waitForIdle()
    }

    private fun stack(): List<String> = compose.runOnIdle {
        nav.currentBackStack.value.filter { it.destination !is NavGraph }.map { it.destination.route.orEmpty() }
    }

    private fun current() = stack().last()

    private fun tabName(route: String?) = topLevelFor(route)?.routePrefix ?: "none"

    // ---------------------------------------------------------------- actions (what a user can do on the shown screen)

    private sealed class Action(val label: String) {
        class Tab(val d: TopLevelDestination) : Action("tap ${d.routePrefix}")
        class Go(label: String, val from: String, val to: String) : Action(label)
        data object Back : Action("back")
        data object Replace : Action("dataset replaced")
    }

    private val nested = listOf(
        Action.Go("open a deck", Routes.DECKS, Routes.browse(5)),
        Action.Go("study a deck", Routes.DECKS, Routes.review(5)),
        Action.Go("start review", Routes.HOME, Routes.review()),
        Action.Go("open workspace from Home", Routes.HOME, Routes.WORKSPACE),
        Action.Go("open workspace from Settings", Routes.SETTINGS, Routes.WORKSPACE),
        Action.Go("open recovery backups", Routes.SETTINGS, Routes.RECOVERY_BACKUPS),
        Action.Go("edit a card", Routes.BROWSE, Routes.editCard(7)),
    )

    private fun available(): List<Action> {
        val shown = current()
        val list = ArrayList<Action>()
        if (topLevelFor(shown) != null) topLevelDestinations.forEach { list += Action.Tab(it) }
        nested.filter { (it as Action.Go).from == shown }.forEach { list += it }
        if (stack().size > 1) list += Action.Back
        list += Action.Replace
        return list
    }

    /** Performs [a]; after a tab tap returns what was wrong, or null. */
    private fun perform(a: Action): String? {
        compose.runOnIdle {
            when (a) {
                is Action.Tab -> nav.navigateToTopLevel(a.d, saved)
                is Action.Go -> nav.navigate(a.to)
                Action.Back -> nav.popBackStack()
                Action.Replace -> nav.forgetTabsAfterDatasetReplacement(saved)
            }
        }
        compose.waitForIdle()
        if (a !is Action.Tab) return null
        val s = stack()
        val owner = if (s.size == 1) tabName(s[0]) else tabName(s[1])
        val selected = compose.runOnIdle { nav.shownTab() }?.routePrefix ?: "none"
        val roots = s.filter { r -> topLevelDestinations.any { it.navRoute.substringBefore('?') == r.substringBefore('?') } }
        val problems = buildList {
            if (owner != a.d.routePrefix) add("shows the $owner tab")
            if (selected != a.d.routePrefix) add("highlights $selected")
            if (roots.size != roots.toSet().size) add("repeats a tab")
            if (s.size > 4) add("stack of ${s.size}")
        }
        return if (problems.isEmpty()) null else "${a.label} → ${problems.joinToString()} (stack ${s.joinToString(" › ")})"
    }

    private fun run(steps: List<Action>): List<String> {
        val history = ArrayList<String>()
        val failures = ArrayList<String>()
        for (a in steps) {
            perform(a)?.let { failures += "${history.joinToString(", ")} ⇒ $it" }
            history += a.label
        }
        return failures
    }

    private fun tab(prefix: String) = Action.Tab(topLevelDestinations.first { it.routePrefix == prefix })
    private val deck = nested[0]

    // ---------------------------------------------------------------- tests

    @Test
    fun theReportedSequencesAndOpeningADeck() {
        start()
        val failures = ArrayList<String>()
        failures += run(listOf(tab("settings"), tab("home")))
        restart()
        failures += run(listOf(tab("decks"), tab("home"), tab("decks")))
        restart()
        failures += run(listOf(tab("decks"), deck, tab("home"), tab("decks")))
        restart()
        failures += run(listOf(tab("decks"), deck, tab("browse")))
        restart()
        failures += run(listOf(tab("decks"), deck, tab("settings"), tab("home")))
        // The shortest failing walks found before the fix (CI, 2026-12-12), one per kind of failure.
        val replaced = Action.Replace
        val recovery = nested[5]
        restart()
        failures += run(listOf(replaced, tab("settings"), recovery, replaced, Action.Back, tab("stats"), Action.Back, tab("decks"), tab("home")))
        restart()
        failures += run(listOf(tab("browse"), tab("stats"), tab("stats"), replaced, tab("decks"), tab("home")))
        restart()
        failures += run(listOf(tab("decks"), replaced, deck, tab("home")))
        restart()
        failures += run(listOf(tab("decks"), deck, replaced, tab("decks")))
        restart()
        failures += run(listOf(tab("decks"), replaced, replaced, tab("home")))
        restart()
        failures += run(listOf(tab("browse"), tab("home"), tab("home"), tab("stats"), tab("browse"), replaced, tab("browse"), tab("browse"), replaced, tab("home")))
        // A replacement forgets the saved Decks stack: Decks opens at its root again.
        restart()
        failures += run(listOf(tab("decks"), deck, tab("settings"), replaced, tab("decks")))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "a replaced Decks stack was restored: ${stack()}"
        // Without a replacement, each tab keeps its own stack.
        restart()
        failures += run(listOf(tab("decks"), deck, tab("settings"), tab("decks")))
        if (stack() != listOf(Routes.HOME, Routes.DECKS, Routes.BROWSE)) failures += "the Decks stack was not kept: ${stack()}"
        failures.forEach { Log.i("YamoraNav", it) }
        assertEquals("navigation failures: " + failures.joinToString(" || "), emptyList<String>(), failures)
    }

    /** Seeded random walks over everything the user can do; reports each distinct kind of failure with its shortest walk. */
    @Test
    fun randomWalksOverTabsNestedScreensBackAndDatasetReplacement() {
        start()
        val random = Random(20261212)
        val byKind = LinkedHashMap<String, Pair<Int, String>>()
        repeat(250) {
            restart()
            val history = ArrayList<String>()
            repeat(16) {
                val options = available()
                val a = options[random.nextInt(options.size)]
                perform(a)?.let { problem ->
                    val kind = problem.substringBefore(" (stack")
                    val example = "${history.joinToString(", ")} ⇒ $problem"
                    val old = byKind[kind]
                    byKind[kind] = (old?.first ?: 0) + 1 to (if (old == null || example.length < old.second.length) example else old.second)
                }
                history += a.label
            }
        }
        val report = byKind.map { (k, v) -> "${v.first}× $k; shortest: ${v.second}" }
        report.forEach { Log.i("YamoraNav", it) }
        assertEquals("navigation failures by kind: " + report.joinToString(" || "), emptyList<String>(), report)
    }
}
