package com.rahmanilab.yamora.ui.navigation

import androidx.navigation.NavController

/*
 * Navigation inside the Decks tab (B2.4c, `B2.4_RECURSIVE_DECKS_PROPOSAL.md` §5.2). Shared by the app and its
 * navigation tests, so both run the same calls.
 *
 * * A focused view replaces any focused view (popUpTo the Decks root): the back stack holds at most one focus entry,
 *   so it is never longer than Home › Decks › focus › card list › card editor (5), **whatever the depth of the
 *   hierarchy**. Depth is walked by replacing the focus entry, not by stacking it.
 * * A leaf deck's card list is pushed above the current entry (list or focus), as before.
 * * Back from a focused view goes **one level up**: the parent's focused view, or the list for a top-level deck. With
 *   the breadcrumb, every level stays reachable in both directions.
 * * B2.4d (S-2): a focused view opened **from a search result** carries `fromSearch=true`; its Back returns to the list,
 *   still in search mode with its query, results and scroll position. Up, the breadcrumb and opening a sub-deck open
 *   routes without the flag, so from there the hierarchy rule above applies again.
 */

/**
 * Opens [deckId]'s focused view, replacing any focused view above the Decks root. Always a **new** back-stack entry (no
 * `launchSingleTop`, which would reuse the entry and so the previous deck's ViewModel for the new route).
 */
fun NavController.openDeckFocus(deckId: Long, workspaceId: Long, epoch: Long, fromSearch: Boolean = false) {
    navigate(Routes.deckFocus(deckId, workspaceId, epoch, fromSearch)) {
        popUpTo(Routes.DECKS)
    }
}

/** Opens [deckId]'s own cards (a leaf deck, or "Cards in this deck"), above the current entry. */
fun NavController.openDeckCards(deckId: Long) {
    navigate(Routes.browse(deckId))
}

/** One level up from a focused view: [parentId]'s focused view, or the Decks list when the deck is top-level. */
fun NavController.deckFocusUp(parentId: Long?, workspaceId: Long, epoch: Long) {
    if (parentId != null) openDeckFocus(parentId, workspaceId, epoch) else backToDeckList()
}

/** Back to the Decks list (also when a focused view's route is rejected). */
fun NavController.backToDeckList() {
    if (!popBackStack(Routes.DECKS, inclusive = false)) navigate(Routes.DECKS)
}

/**
 * After the active workspace changes, the Decks tab's saved back stack (a focused view or card list of the previous
 * workspace) is forgotten, so the tab opens on the new workspace's list (§5.2). Only a stack known to be saved is
 * cleared, as NAV-01 requires; a focused view on screen rejects its own route instead.
 */
fun NavController.forgetDecksTabAfterWorkspaceSwitch(saved: SavedTabStacks) {
    if (saved.take(listOf("decks")).isNotEmpty()) clearBackStack(Routes.DECKS)
}
