package com.rahmanilab.yamora.ui.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/**
 * What a tap on a bottom-navigation item does: go to [destination]'s tab, keeping each tab's own back stack (NAV-01).
 * Shared by the app's bottom bar and its navigation tests, so both run the same calls.
 */
fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.navRoute) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * After a full restore (or its undo) the screens kept in the other tabs were loaded from the replaced data: forget their
 * saved back stacks, so they load afresh when visited (see `DatasetGeneration`).
 */
fun NavController.forgetTabsAfterDatasetReplacement() {
    listOf(Routes.DECKS, Routes.BROWSE, Routes.STATS).forEach { clearBackStack(it) }
}
