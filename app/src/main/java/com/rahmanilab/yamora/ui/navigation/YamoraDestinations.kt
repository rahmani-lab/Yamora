package com.rahmanilab.yamora.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Style
import androidx.compose.ui.graphics.vector.ImageVector
import com.rahmanilab.yamora.R

/** Central place for every navigation route and its arguments. */
object Routes {
    const val NO_ID = -1L

    const val ARG_DECK_ID = "deckId"
    const val ARG_CARD_ID = "cardId"
    const val ARG_BOOK_ID = "bookId"
    const val ARG_CHAPTER_ID = "chapterId"
    const val ARG_WORKSPACE_ID = "ws"
    const val ARG_EPOCH = "epoch"
    const val ARG_FROM_SEARCH = "fromSearch"

    /** A review's deck scope (M2, "Study this deck only"): [SCOPE_DIRECT], or absent for the deck and its sub-decks. */
    const val ARG_SCOPE = "scope"
    const val SCOPE_DIRECT = "direct"

    const val HOME = "home"
    const val DECKS = "decks"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val WORKSPACE = "workspace"
    const val HELP = "help"
    const val SELECTIVE_EXPORT = "selectiveexport"
    const val RECOVERY_BACKUPS = "recoverybackups"
    /** Settings › Backup & restore (B2.6). */
    const val BACKUP_RESTORE = "backuprestore"
    const val SMART_PRACTICE = "smartpractice"
    const val WRITING_PRACTICE = "writingpractice"
    const val READING = "reading"
    const val READING_BOOK = "readingbook/{bookId}"
    const val READING_EDIT = "readingedit/{bookId}?chapterId={chapterId}"
    const val READER = "reader/{chapterId}"
    const val BROWSE = "browse?deckId={deckId}"
    const val REVIEW = "review?deckId={deckId}&scope={scope}"
    const val EDIT_CARD = "editcard?cardId={cardId}&deckId={deckId}"

    /**
     * A deck's focused view (B2.4c), inside the Decks tab: the `decks` prefix makes the Decks tab own it (NAV-01). It
     * carries the workspace and the dataset epoch it was opened in, so a stale route is recognised (§6.3).
     */
    const val DECK_FOCUS = "decks/deck/{deckId}?ws={ws}&epoch={epoch}&fromSearch={fromSearch}"

    fun readingBook(bookId: Long) = "readingbook/$bookId"
    fun readingEdit(bookId: Long, chapterId: Long = NO_ID) = "readingedit/$bookId?chapterId=$chapterId"
    fun reader(chapterId: Long) = "reader/$chapterId"
    fun browse(deckId: Long = NO_ID) = "browse?deckId=$deckId"
    fun review(deckId: Long = NO_ID) = "review?deckId=$deckId"

    /** Studies [deckId]'s own cards only, without its sub-decks (M2). */
    fun reviewDeckOnly(deckId: Long) = "review?deckId=$deckId&scope=$SCOPE_DIRECT"
    fun deckFocus(deckId: Long, workspaceId: Long, epoch: Long, fromSearch: Boolean = false) =
        "decks/deck/$deckId?ws=$workspaceId&epoch=$epoch&fromSearch=$fromSearch"
    fun editCard(cardId: Long = NO_ID, deckId: Long = NO_ID) =
        "editcard?cardId=$cardId&deckId=$deckId"
}

/** The bottom-navigation entries. */
data class TopLevelDestination(
    val routePrefix: String,
    val navRoute: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
)

val topLevelDestinations = listOf(
    TopLevelDestination("home", Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    TopLevelDestination("decks", Routes.DECKS, R.string.nav_decks, Icons.Filled.Style),
    TopLevelDestination("browse", Routes.browse(), R.string.nav_browse, Icons.Filled.Search),
    TopLevelDestination("stats", Routes.STATS, R.string.nav_stats, Icons.Filled.BarChart),
    TopLevelDestination("settings", Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings)
)

/** The top-level destination whose route pattern matches [route], or null for full-screen routes. */
fun topLevelFor(route: String?): TopLevelDestination? =
    route?.let { r -> topLevelDestinations.firstOrNull { r.startsWith(it.routePrefix) } }
