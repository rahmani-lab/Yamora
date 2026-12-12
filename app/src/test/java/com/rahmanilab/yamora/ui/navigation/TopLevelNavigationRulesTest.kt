package com.rahmanilab.yamora.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** NAV-01: which tab a back stack belongs to and which item the bar highlights. */
class TopLevelNavigationRulesTest {

    private fun shownTab(stack: List<String>) = shownTab(stack.last()) { it in stack }

    private fun tab(prefix: String) = topLevelDestinations.first { it.routePrefix == prefix }

    @Test
    fun aDeckOpenedFromDecksStaysInTheDecksTab() {
        assertEquals(tab("decks"), shownTab(listOf(Routes.HOME, Routes.DECKS, Routes.BROWSE)))
        assertEquals(tab("browse"), shownTab(listOf(Routes.HOME, Routes.BROWSE)))
    }

    @Test
    fun eachTabRootIsItsOwnTab() {
        assertEquals(tab("home"), shownTab(listOf(Routes.HOME)))
        for (prefix in listOf("decks", "stats", "settings")) assertEquals(tab(prefix), shownTab(listOf(Routes.HOME, prefix)))
    }

    @Test
    fun fullScreenRoutesHideTheBar() {
        assertNull(shownTab(listOf(Routes.HOME, Routes.REVIEW)))
        assertNull(shownTab(listOf(Routes.HOME, Routes.SETTINGS, Routes.WORKSPACE)))
        assertNull(shownTab(listOf(Routes.HOME, Routes.DECKS, Routes.REVIEW)))
    }

    @Test
    fun onlySavedTabsAreTakenForClearing() {
        val saved = SavedTabStacks(listOf("decks", "settings"))
        assertEquals(listOf("decks"), saved.take(listOf("decks", "browse", "stats")))
        assertEquals(setOf("settings"), saved.tabs)
        assertEquals(emptyList<String>(), saved.take(listOf("decks", "browse", "stats")))
    }
}
