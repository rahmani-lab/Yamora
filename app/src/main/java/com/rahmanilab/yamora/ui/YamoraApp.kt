package com.rahmanilab.yamora.ui

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.backup.BackupRestoreScreen
import com.rahmanilab.yamora.ui.backup.RecoveryBackupsScreen
import com.rahmanilab.yamora.ui.backup.SelectiveExportScreen
import com.rahmanilab.yamora.ui.browse.BrowseScreen
import com.rahmanilab.yamora.ui.decks.DecksScreen
import com.rahmanilab.yamora.ui.editcard.EditCardScreen
import com.rahmanilab.yamora.ui.help.HelpScreen
import com.rahmanilab.yamora.ui.home.HomeScreen
import com.rahmanilab.yamora.ui.navigation.Routes
import com.rahmanilab.yamora.ui.navigation.SavedTabStacks
import com.rahmanilab.yamora.ui.navigation.shownTab
import com.rahmanilab.yamora.ui.navigation.forgetTabsAfterDatasetReplacement
import androidx.compose.runtime.mutableStateOf
import com.rahmanilab.yamora.ui.navigation.forgetDecksTabAfterWorkspaceSwitch
import com.rahmanilab.yamora.ui.navigation.backToDeckList
import com.rahmanilab.yamora.ui.navigation.deckFocusUp
import com.rahmanilab.yamora.ui.navigation.openDeckCards
import com.rahmanilab.yamora.ui.navigation.openDeckFocus
import com.rahmanilab.yamora.ui.navigation.navigateToTopLevel
import com.rahmanilab.yamora.ui.navigation.topLevelDestinations
import com.rahmanilab.yamora.ui.practice.SmartPracticeScreen
import com.rahmanilab.yamora.ui.practice.WritingPracticeScreen
import com.rahmanilab.yamora.ui.reading.ChapterEditorScreen
import com.rahmanilab.yamora.ui.reading.ReaderScreen
import com.rahmanilab.yamora.ui.reading.ReadingBookScreen
import com.rahmanilab.yamora.ui.reading.ReadingLibraryScreen
import com.rahmanilab.yamora.ui.review.ReviewScreen
import com.rahmanilab.yamora.ui.settings.SettingsScreen
import com.rahmanilab.yamora.ui.statistics.StatisticsScreen
import com.rahmanilab.yamora.ui.workspace.WorkspaceScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun YamoraApp() {
    val container = rememberAppContainer()
    val workspaceMode by container.languagePairRepository.activeMode
        .collectAsStateWithLifecycle(initialValue = WorkspaceMode.LANGUAGE)
    CompositionLocalProvider(LocalWorkspaceMode provides workspaceMode) {
        YamoraAppContent()
    }
}

@Composable
private fun YamoraAppContent() {
    val navController = rememberNavController()
    val savedTabs = rememberSaveable(saver = SavedTabStacks.Saver) { SavedTabStacks() }

    // After a full restore (or undo) the screens kept in the other tabs were loaded from the replaced data: forget them,
    // so they load afresh when visited (and their writes are no longer refused as stale; see DatasetGeneration).
    val generation by DatasetGeneration.value.collectAsStateWithLifecycle()
    var shownGeneration by remember { mutableLongStateOf(generation) }
    LaunchedEffect(generation) {
        if (generation != shownGeneration) {
            shownGeneration = generation
            navController.forgetTabsAfterDatasetReplacement(savedTabs)
        }
    }
    // After a workspace switch, the Decks tab's saved screens (a focused view or card list) belonged to the previous
    // workspace: forget them, so the tab opens on the new workspace's list (B2.4c, §5.2).
    val container = rememberAppContainer()
    val activeWorkspace by container.settingsRepository.activePairId.collectAsStateWithLifecycle(initialValue = null)
    var shownWorkspace by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(activeWorkspace) {
        val ws = activeWorkspace ?: return@LaunchedEffect
        if (shownWorkspace != null && ws != shownWorkspace) navController.forgetDecksTabAfterWorkspaceSwitch(savedTabs)
        shownWorkspace = ws
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        DatasetGeneration.staleWritesRejected.collect {
            Toast.makeText(context, context.getString(R.string.stale_write_rejected), Toast.LENGTH_LONG).show()
        }
    }

    // After an update whose migration repaired deck links: tell the user once (roadmap §8.5, B2.6). The details stay in
    // Settings › Backup & restore until dismissed there.
    var repairNotice by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repairNotice = withContext(Dispatchers.IO) { container.migrationRepairStore.current()?.noticeShown == false }
    }
    if (repairNotice) {
        val close = {
            repairNotice = false
            container.applicationScope.launch(Dispatchers.IO) { runCatching { container.migrationRepairStore.markNoticeShown() } }
            Unit
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.backup_repair_notice_title)) },
            text = { Text(stringResource(R.string.backup_repair_notice_text)) },
            confirmButton = {
                TextButton(onClick = { close(); navController.navigate(Routes.BACKUP_RESTORE) }) { Text(stringResource(R.string.backup_repair_view)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.action_close)) } }
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    // Read on every change of the shown entry; the highlighted item is the tab that owns the stack (NAV-01).
    val currentTopLevel = backStackEntry?.let { navController.shownTab() }

    Scaffold(
        bottomBar = {
            if (currentTopLevel != null) {
                NavigationBar {
                    topLevelDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = currentTopLevel.routePrefix == destination.routePrefix,
                            onClick = { navController.navigateToTopLevel(destination, savedTabs) },
                            icon = {
                                Icon(destination.icon, contentDescription = stringResource(destination.labelRes))
                            },
                            // One line, never broken mid-word: compact label, ellipsis as a last resort.
                            label = {
                                Text(
                                    text = stringResource(destination.labelRes),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            alwaysShowLabel = true
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onStartReview = { navController.navigate(Routes.review()) },
                    onAddCard = { navController.navigate(Routes.editCard()) },
                    onOpenWorkspace = { navController.navigate(Routes.WORKSPACE) },
                    onOpenPractice = { navController.navigate(Routes.SMART_PRACTICE) },
                    onOpenReading = { navController.navigate(Routes.READING) }
                )
            }

            composable(Routes.DECKS) {
                DecksScreen(
                    onStudyDeck = { deckId -> navController.navigate(Routes.review(deckId)) },
                    onStudyDeckOnly = { deckId -> navController.navigate(Routes.reviewDeckOnly(deckId)) },
                    onOpenDeck = { deckId -> navController.openDeckCards(deckId) },
                    onOpenFocus = { deckId, ws, epoch -> navController.openDeckFocus(deckId, ws, epoch) },
                    onOpenFocusFromSearch = { deckId, ws, epoch -> navController.openDeckFocus(deckId, ws, epoch, fromSearch = true) }
                )
            }

            // A deck's focused view (B2.4c): inside the Decks tab; Back goes one level up (DeckNavigation.kt).
            composable(
                route = Routes.DECK_FOCUS,
                arguments = listOf(
                    navArgument(Routes.ARG_DECK_ID) { type = NavType.LongType },
                    navArgument(Routes.ARG_WORKSPACE_ID) { type = NavType.LongType; defaultValue = Routes.NO_ID },
                    navArgument(Routes.ARG_EPOCH) { type = NavType.LongType; defaultValue = Routes.NO_ID },
                    navArgument(Routes.ARG_FROM_SEARCH) { type = NavType.BoolType; defaultValue = false }
                )
            ) { entry ->
                DecksScreen(
                    onStudyDeck = { deckId -> navController.navigate(Routes.review(deckId)) },
                    onStudyDeckOnly = { deckId -> navController.navigate(Routes.reviewDeckOnly(deckId)) },
                    onOpenDeck = { deckId -> navController.openDeckCards(deckId) },
                    onOpenFocus = { deckId, ws, epoch -> navController.openDeckFocus(deckId, ws, epoch) },
                    focused = true,
                    onFocusUp = { parentId, ws, epoch -> navController.deckFocusUp(parentId, ws, epoch) },
                    onBackToList = { navController.backToDeckList() },
                    // B2.4d (S-2): opened from a search result, Back returns to the results; Up keeps the hierarchy.
                    backToResults = entry.arguments?.getBoolean(Routes.ARG_FROM_SEARCH) == true
                )
            }

            composable(
                route = Routes.BROWSE,
                arguments = listOf(
                    navArgument(Routes.ARG_DECK_ID) {
                        type = NavType.LongType
                        defaultValue = Routes.NO_ID
                    }
                )
            ) {
                BrowseScreen(
                    onEditCard = { cardId -> navController.navigate(Routes.editCard(cardId = cardId)) },
                    onAddCard = { navController.navigate(Routes.editCard()) }
                )
            }

            composable(Routes.STATS) { StatisticsScreen() }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenWorkspace = { navController.navigate(Routes.WORKSPACE) },
                    onOpenHelp = { navController.navigate(Routes.HELP) },
                    onOpenBackupRestore = { navController.navigate(Routes.BACKUP_RESTORE) }
                )
            }

            composable(Routes.BACKUP_RESTORE) {
                BackupRestoreScreen(
                    onBack = { navController.popBackStack() },
                    onOpenRecoveryBackups = { navController.navigate(Routes.RECOVERY_BACKUPS) },
                    onOpenSelectiveExport = { navController.navigate(Routes.SELECTIVE_EXPORT) }
                )
            }

            composable(Routes.RECOVERY_BACKUPS) {
                RecoveryBackupsScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SELECTIVE_EXPORT) {
                SelectiveExportScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.WORKSPACE) {
                WorkspaceScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.HELP) {
                HelpScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SMART_PRACTICE) {
                SmartPracticeScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWriting = { navController.navigate(Routes.WRITING_PRACTICE) }
                )
            }

            composable(Routes.READING) {
                ReadingLibraryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenBook = { navController.navigate(Routes.readingBook(it)) }
                )
            }

            composable(
                route = Routes.READING_BOOK,
                arguments = listOf(navArgument(Routes.ARG_BOOK_ID) { type = NavType.LongType })
            ) {
                ReadingBookScreen(
                    onBack = { navController.popBackStack() },
                    onAddChapter = { navController.navigate(Routes.readingEdit(it)) },
                    onEditChapter = { bookId, chapterId -> navController.navigate(Routes.readingEdit(bookId, chapterId)) },
                    onReadChapter = { navController.navigate(Routes.reader(it)) }
                )
            }

            composable(
                route = Routes.READING_EDIT,
                arguments = listOf(
                    navArgument(Routes.ARG_BOOK_ID) { type = NavType.LongType },
                    navArgument(Routes.ARG_CHAPTER_ID) {
                        type = NavType.LongType
                        defaultValue = Routes.NO_ID
                    }
                )
            ) {
                ChapterEditorScreen(onDone = { navController.popBackStack() })
            }

            composable(
                route = Routes.READER,
                arguments = listOf(navArgument(Routes.ARG_CHAPTER_ID) { type = NavType.LongType })
            ) {
                ReaderScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.WRITING_PRACTICE) {
                WritingPracticeScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.REVIEW,
                arguments = listOf(
                    navArgument(Routes.ARG_DECK_ID) {
                        type = NavType.LongType
                        defaultValue = Routes.NO_ID
                    },
                    navArgument(Routes.ARG_SCOPE) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                ReviewScreen(onExit = { navController.popBackStack() })
            }

            composable(
                route = Routes.EDIT_CARD,
                arguments = listOf(
                    navArgument(Routes.ARG_CARD_ID) {
                        type = NavType.LongType
                        defaultValue = Routes.NO_ID
                    },
                    navArgument(Routes.ARG_DECK_ID) {
                        type = NavType.LongType
                        defaultValue = Routes.NO_ID
                    }
                )
            ) {
                EditCardScreen(onDone = { navController.popBackStack() })
            }
        }
    }
}
