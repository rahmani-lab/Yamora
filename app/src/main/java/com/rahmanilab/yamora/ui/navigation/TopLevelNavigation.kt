package com.rahmanilab.yamora.ui.navigation

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.navigation.NavController
import androidx.navigation.NavGraph
import androidx.navigation.NavGraph.Companion.findStartDestination

/*
 * Bottom navigation (NAV-01). Shared by the app's bottom bar and its navigation tests, so both run the same calls.
 *
 * Two defects were fixed here:
 * * After a full restore or its undo, `clearBackStack` was called for Decks, Browse and Stats whether or not they had a
 *   saved back stack. For a tab without one (never visited, the one on screen, or left with Back) the call is not a
 *   no-op in Navigation 2.8.3. Afterwards a tap on Home could bring back an older tab instead of Home, while system
 *   Back still returned to Home. Now only stacks known to be saved are cleared ([SavedTabStacks]).
 * * The highlighted item followed the shown route's prefix, so a deck opened from Decks (a `browse?deckId=…` screen)
 *   highlighted Browse. It now follows the tab that owns the shown back stack ([shownTab]).
 */

/** The tab a back stack belongs to: its first screen above Home, or Home itself. Null for a non-tab screen above Home. */
fun tabOwning(routes: List<String>): TopLevelDestination? {
    val root = routes.getOrNull(1) ?: routes.firstOrNull() ?: return null
    val path = root.substringBefore('?')
    return topLevelDestinations.firstOrNull { it.navRoute.substringBefore('?') == path }
}

/** The routes of the current back stack, Home first (graph entries left out). */
fun NavController.backStackRoutes(): List<String> =
    currentBackStack.value.filter { it.destination !is NavGraph }.mapNotNull { it.destination.route }

/**
 * The item the bottom bar highlights for [routes]: the tab that owns the stack. Null hides the bar, as before, on
 * full-screen routes.
 */
fun shownTab(routes: List<String>): TopLevelDestination? =
    if (topLevelFor(routes.lastOrNull()) == null) null else tabOwning(routes) ?: topLevelFor(routes.lastOrNull())

/**
 * The tabs whose back stack the navigation library holds saved: left with a tab tap and not yet restored. A tab with no
 * saved stack must not be passed to `clearBackStack` (see the note above). Kept across process death with [Saver].
 */
class SavedTabStacks(initial: Collection<String> = emptyList()) {
    private val saved = LinkedHashSet(initial)

    /** The saved tabs' route prefixes. */
    val tabs: Set<String> get() = saved.toSet()

    internal fun left(tab: TopLevelDestination) { saved += tab.routePrefix }
    internal fun entered(tab: TopLevelDestination) { saved -= tab.routePrefix }
    internal fun take(prefixes: Collection<String>): List<String> = prefixes.filter { it in saved }.also { saved -= it.toSet() }

    companion object {
        val Saver: Saver<SavedTabStacks, Any> = listSaver(save = { it.saved.toList() }, restore = { SavedTabStacks(it) })
    }
}

/**
 * What a tap on a bottom-navigation item does: go to [destination]'s tab, keeping each tab's own back stack, and record
 * in [saved] which tab's stack the library now holds.
 */
fun NavController.navigateToTopLevel(destination: TopLevelDestination, saved: SavedTabStacks) {
    val leaving = tabOwning(backStackRoutes())
    navigate(destination.navRoute) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
    // Home is the start destination: it is never popped, so never saved. A reselected tab is saved and restored at once.
    if (leaving != null && leaving != destination && leaving.navRoute != Routes.HOME) saved.left(leaving)
    saved.entered(destination)
}

/** The tabs forgotten after a dataset replacement, by route prefix, with the route `clearBackStack` takes. */
private val replacedTabs = mapOf("decks" to Routes.DECKS, "browse" to Routes.BROWSE, "stats" to Routes.STATS)

/**
 * After a full restore (or its undo) the screens kept in the other tabs were loaded from the replaced data: forget their
 * saved back stacks, so they load afresh when visited (see `DatasetGeneration`). Only stacks that are saved are cleared.
 */
fun NavController.forgetTabsAfterDatasetReplacement(saved: SavedTabStacks) {
    saved.take(replacedTabs.keys).forEach { clearBackStack(replacedTabs.getValue(it)) }
}
