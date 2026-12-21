package com.rahmanilab.yamora.ui.navigation

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.junit4.StateRestorationTester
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
 *
 * B2.4c adds the Decks tab's own navigation (`DeckNavigation.kt`, the same calls the app makes): a deck's focused view,
 * a deeper or shallower one, one level up (the top bar's arrow and Back), a deck's cards from the list or a focused
 * view, studying from a focused view, a rejected route (back to the list) and a workspace switch. After **every** action
 * the stack is at most Home › Decks › focus › card list › card editor (5; 4 without a focused view, as before), with at
 * most one focused view, **whatever the depth** walked; Decks is highlighted whenever its list is in the stack.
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
            key(generation) { Graph() }
        }
        compose.waitForIdle()
    }

    /** The app's routes, each screen empty. */
    @Composable
    private fun Graph() {
        val controller = rememberNavController()
        nav = controller
        NavHost(controller, startDestination = Routes.HOME) {
            val deckArg = navArgument(Routes.ARG_DECK_ID) { type = NavType.LongType; defaultValue = Routes.NO_ID }
            val cardArg = navArgument(Routes.ARG_CARD_ID) { type = NavType.LongType; defaultValue = Routes.NO_ID }
            composable(Routes.HOME) {}
            composable(Routes.DECKS) {}
            composable(
                Routes.DECK_FOCUS,
                arguments = listOf(
                    navArgument(Routes.ARG_DECK_ID) { type = NavType.LongType },
                    navArgument(Routes.ARG_WORKSPACE_ID) { type = NavType.LongType; defaultValue = Routes.NO_ID },
                    navArgument(Routes.ARG_EPOCH) { type = NavType.LongType; defaultValue = Routes.NO_ID },
                    navArgument(Routes.ARG_FROM_SEARCH) { type = NavType.BoolType; defaultValue = false }
                )
            ) {}
            composable(Routes.BROWSE, arguments = listOf(deckArg)) {}
            composable(Routes.STATS) {}
            composable(Routes.SETTINGS) {}
            composable(Routes.WORKSPACE) {}
            composable(Routes.RECOVERY_BACKUPS) {}
            composable(Routes.REVIEW, arguments = listOf(deckArg)) {}
            composable(Routes.EDIT_CARD, arguments = listOf(cardArg, deckArg)) {}
        }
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
        class Focus(label: String, val from: String, val fromSearch: Boolean = false, val deck: (Long) -> Long?) : Action(label)
        data object Up : Action("up one level")
        data object FocusCards : Action("cards from a focused view")
        data object FocusStudy : Action("study from a focused view")
        data object Rejected : Action("route rejected")
        data object SwitchWorkspace : Action("workspace switched")
    }

    /** The deck id of the shown focused view (its depth: deck n's parent is n - 1, deck 1 is top-level). */
    private fun focusedDeck(): Long = compose.runOnIdle { nav.currentBackStackEntry!!.arguments!!.getLong(Routes.ARG_DECK_ID) }

    /** Whether the shown focused view was opened from a search result (B2.4d, S-2). */
    private fun openedFromSearch(): Boolean = compose.runOnIdle { nav.currentBackStackEntry!!.arguments!!.getBoolean(Routes.ARG_FROM_SEARCH) }

    private val focusActions = listOf(
        Action.Focus("open a parent deck", Routes.DECKS) { 1L },
        Action.Focus("open a deep deck from the list", Routes.DECKS) { 3L },
        Action.Focus("open a search result's focused view", Routes.DECKS, fromSearch = true) { 6L },
        Action.Focus("open a sub-deck", Routes.DECK_FOCUS) { it + 1 },
        Action.Focus("open a deeper sub-deck (drill-in)", Routes.DECK_FOCUS) { it + 4 },
        Action.Focus("breadcrumb to an ancestor", Routes.DECK_FOCUS) { if (it > 1) (it / 2).coerceAtLeast(1) else null },
    )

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
        focusActions.filter { it.from == shown && (shown != Routes.DECK_FOCUS || it.deck(focusedDeck()) != null) }.forEach { list += it }
        if (shown == Routes.DECK_FOCUS) list += listOf(Action.Up, Action.FocusCards, Action.FocusStudy, Action.Rejected)
        if (stack().size > 1) list += Action.Back
        list += Action.Replace
        list += Action.SwitchWorkspace
        return list
    }

    private fun up(deck: Long) = nav.deckFocusUp(if (deck > 1) deck - 1 else null, WS, EPOCH)

    /** Performs [a]; returns what was wrong, or null. */
    private fun perform(a: Action): String? {
        val shownFocus = current() == Routes.DECK_FOCUS
        val deck = if (shownFocus) focusedDeck() else 0L
        val fromSearch = shownFocus && openedFromSearch()
        compose.runOnIdle {
            when (a) {
                is Action.Tab -> nav.navigateToTopLevel(a.d, saved)
                is Action.Go -> nav.navigate(a.to)
                // On a focused view, Back goes one level up, as its BackHandler does in the app.
                // A focused view opened from a search result goes back to the results (B2.4d, S-2), as in the app.
                Action.Back -> if (fromSearch) nav.backToDeckList() else if (shownFocus) up(deck) else nav.popBackStack()
                // A shown focused view rejects its route (its dataset was replaced) and returns to the list.
                Action.Replace -> { nav.forgetTabsAfterDatasetReplacement(saved); if (shownFocus) nav.backToDeckList() }
                is Action.Focus -> nav.openDeckFocus(a.deck(deck)!!, WS, EPOCH, a.fromSearch)
                Action.Up -> up(deck)
                Action.FocusCards -> nav.openDeckCards(deck)
                Action.FocusStudy -> nav.navigate(Routes.review(deck))
                Action.Rejected -> nav.backToDeckList()
                Action.SwitchWorkspace -> { nav.forgetDecksTabAfterWorkspaceSwitch(saved); if (shownFocus) nav.backToDeckList() }
            }
        }
        compose.waitForIdle()
        if (a !is Action.Tab) return deckTabProblems(a)
        val s = stack()
        val owner = if (s.size == 1) tabName(s[0]) else tabName(s[1])
        val selected = compose.runOnIdle { nav.shownTab() }?.routePrefix ?: "none"
        val roots = s.filter { r -> topLevelDestinations.any { it.navRoute.substringBefore('?') == r.substringBefore('?') } }
        val problems = buildList {
            if (owner != a.d.routePrefix) add("shows the $owner tab")
            if (selected != a.d.routePrefix) add("highlights $selected")
            if (roots.size != roots.toSet().size) add("repeats a tab")
            if (tooLong(s)) add("stack of ${s.size}")
        }
        return if (problems.isEmpty()) null else "${a.label} → ${problems.joinToString()} (stack ${s.joinToString(" › ")})"
    }

    /**
     * The longest stack the app can build: Home › Decks › a focused view › a card list › the card editor (5). Without a
     * focused view the limit stays 4, as in NAV-01. Neither depends on the hierarchy's depth (one focused view at most).
     */
    private val longest = listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS, Routes.BROWSE, Routes.EDIT_CARD)

    private fun tooLong(s: List<String>) = s.size > 5 || (s.size == 5 && s != longest)

    /** After any action: the bounded stack (see [longest], at most one focused view), and Decks highlighted. */
    private fun deckTabProblems(a: Action): String? {
        val s = stack()
        val problems = buildList {
            if (tooLong(s)) add("stack of ${s.size}")
            if (s.count { it == Routes.DECK_FOCUS } > 1) add("${s.count { it == Routes.DECK_FOCUS }} focused views")
            // Decks stays highlighted on its list, a focused view and a card list opened from either.
            val selected = compose.runOnIdle { nav.shownTab() }?.routePrefix ?: "none"
            if (Routes.DECKS in s && topLevelFor(s.last()) != null && selected != "decks") add("${s.last()} highlights $selected")
            if (s.last() == Routes.DECK_FOCUS) {
                if (s.getOrNull(s.size - 2) != Routes.DECKS) add("a focused view not above the Decks list")
            }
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

    private companion object {
        const val WS = 1L
        const val EPOCH = 0L
    }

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

    /**
     * B2.4c: walking down a 300-level hierarchy one focused view at a time keeps the stack at Home › Decks › focus, and
     * walking up one level at a time reaches every level and then the list. The stack bound does not bound the depth.
     */
    @Test
    fun aDeepWalkDownAndUpKeepsTheStackBoundedAndReachesEveryLevel() {
        start()
        val failures = ArrayList<String>()
        failures += run(listOf(tab("decks")))
        val depth = 300L
        val entries = HashSet<String>()
        for (d in 1..depth) {
            compose.runOnIdle { nav.openDeckFocus(d, WS, EPOCH) }
            compose.waitForIdle()
            if (focusedDeck() != d) failures += "down to $d shows ${focusedDeck()}"
            // Each focused view is a new entry (its own ViewModel), never the previous deck's reused.
            if (!entries.add(compose.runOnIdle { nav.currentBackStackEntry!!.id })) failures += "down to $d reused an entry"
            if (stack() != listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS)) failures += "down to $d: stack ${stack()}"
        }
        // A deck's cards from the deepest focused view, and back.
        compose.runOnIdle { nav.openDeckCards(depth) }
        compose.waitForIdle()
        if (stack() != listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS, Routes.BROWSE)) failures += "cards: stack ${stack()}"
        compose.runOnIdle { nav.popBackStack() }
        compose.waitForIdle()
        for (d in depth downTo 1) {
            if (focusedDeck() != d) failures += "up at $d shows ${focusedDeck()}"
            compose.runOnIdle { up(d) }
            compose.waitForIdle()
        }
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "after walking up: stack ${stack()}"
        // The breadcrumb jumps straight to any level, and the list entry above the focus (crumb "Decks") leads back.
        compose.runOnIdle { nav.openDeckFocus(250, WS, EPOCH); nav.openDeckFocus(17, WS, EPOCH) }
        compose.waitForIdle()
        if (focusedDeck() != 17L || stack().size != 3) failures += "breadcrumb jump: ${stack()}"
        compose.runOnIdle { nav.backToDeckList() }
        compose.waitForIdle()
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "back to the list: stack ${stack()}"
        assertEquals("deep walk failures: " + failures.joinToString(" || "), emptyList<String>(), failures)
    }

    /** B2.4c: a workspace switch forgets a saved focused view; a rejected route returns to the list. */
    @Test
    fun aWorkspaceSwitchOrARejectedRouteLeavesNoStaleFocusedView() {
        start()
        val failures = ArrayList<String>()
        val openParent = focusActions[0]
        failures += run(listOf(tab("decks"), openParent, tab("settings"), Action.SwitchWorkspace, tab("decks")))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "a switched workspace's focused view was restored: ${stack()}"
        restart()
        failures += run(listOf(tab("decks"), openParent, tab("settings"), tab("decks")))
        if (stack() != listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS)) failures += "the Decks stack was not kept: ${stack()}"
        restart()
        failures += run(listOf(tab("decks"), openParent, Action.Rejected))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "rejected: stack ${stack()}"
        restart()
        failures += run(listOf(tab("decks"), openParent, tab("settings"), Action.Replace, tab("decks")))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "a replaced dataset's focused view was restored: ${stack()}"
        restart()
        failures += run(listOf(tab("decks"), openParent, Action.SwitchWorkspace))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "switched on a focused view: stack ${stack()}"
        assertEquals("navigation failures: " + failures.joinToString(" || "), emptyList<String>(), failures)
    }

    /**
     * B2.4c: process death (saved-state restoration, as Android does it after the process was killed). A focused view deep
     * in the hierarchy — on screen, or kept in the saved Decks tab — comes back with its deck, and Up and the bounded
     * stack still hold. (Its route is then validated against the data: `DeckFocusRouteTest`.)
     */
    @Test
    fun aFocusedViewSurvivesProcessDeathOnScreenAndInTheSavedDecksTab() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            saved = rememberSaveable(saver = SavedTabStacks.Saver) { SavedTabStacks() }
            Graph()
        }
        compose.waitForIdle()
        val failures = ArrayList<String>()
        failures += run(listOf(tab("decks")))
        compose.runOnIdle { nav.openDeckFocus(42, WS, EPOCH) }
        compose.waitForIdle()

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        if (stack() != listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS) || focusedDeck() != 42L) failures += "on screen: ${stack()}"

        failures += run(listOf(tab("settings")))
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        failures += run(listOf(tab("decks")))
        if (stack() != listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS) || focusedDeck() != 42L) failures += "saved tab: ${stack()}"
        failures += run(listOf(Action.Up, Action.Back))
        if (focusedDeck() != 40L || stack().size != 3) failures += "up after restoration: ${stack()}"
        assertEquals("process-death failures: " + failures.joinToString(" || "), emptyList<String>(), failures)
    }

    /**
     * B2.4d (S-2): a focused view opened from a search result returns to the Decks list (where the search mode, its query
     * and scroll position live) on Back, in one step; Up and the breadcrumb follow the hierarchy, and from there Back is
     * one level up again. The stack bound is unchanged.
     */
    @Test
    fun aFocusedViewOpenedFromSearchGoesBackToTheResults() {
        start()
        val failures = ArrayList<String>()
        failures += run(listOf(tab("decks")))
        compose.runOnIdle { nav.openDeckFocus(6, WS, EPOCH, fromSearch = true) }
        compose.waitForIdle()
        if (!openedFromSearch() || stack() != listOf(Routes.HOME, Routes.DECKS, Routes.DECK_FOCUS)) failures += "result: ${stack()}"
        failures += run(listOf(Action.Back))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "Back from a result: ${stack()}"
        // Up from a result follows the hierarchy, and drops the flag: Back is one level up from there.
        compose.runOnIdle { nav.openDeckFocus(6, WS, EPOCH, fromSearch = true) }
        compose.waitForIdle()
        failures += run(listOf(Action.Up))
        if (focusedDeck() != 5L || openedFromSearch()) failures += "Up from a result: deck ${focusedDeck()}, fromSearch ${openedFromSearch()}"
        failures += run(listOf(Action.Back))
        if (focusedDeck() != 4L) failures += "Back after Up: deck ${focusedDeck()}"
        // A sub-deck opened from a result's focused view: hierarchy rule as well.
        compose.runOnIdle { nav.backToDeckList(); nav.openDeckFocus(6, WS, EPOCH, fromSearch = true); nav.openDeckFocus(7, WS, EPOCH) }
        compose.waitForIdle()
        failures += run(listOf(Action.Back))
        if (focusedDeck() != 6L) failures += "Back from a sub-deck of a result: deck ${focusedDeck()}"
        // A leaf result's card list, then Back: the list (the results).
        compose.runOnIdle { nav.backToDeckList(); nav.openDeckCards(9) }
        compose.waitForIdle()
        failures += run(listOf(Action.Back))
        if (stack() != listOf(Routes.HOME, Routes.DECKS)) failures += "Back from a leaf result: ${stack()}"
        assertEquals("search navigation failures: " + failures.joinToString(" || "), emptyList<String>(), failures)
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
            repeat(20) {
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
