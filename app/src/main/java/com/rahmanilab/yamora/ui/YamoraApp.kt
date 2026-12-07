package com.rahmanilab.yamora.ui

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.backup.RecoveryBackupsScreen
import com.rahmanilab.yamora.ui.backup.SelectiveExportScreen
import com.rahmanilab.yamora.ui.browse.BrowseScreen
import com.rahmanilab.yamora.ui.decks.DecksScreen
import com.rahmanilab.yamora.ui.editcard.EditCardScreen
import com.rahmanilab.yamora.ui.help.HelpScreen
import com.rahmanilab.yamora.ui.home.HomeScreen
import com.rahmanilab.yamora.ui.navigation.Routes
import com.rahmanilab.yamora.ui.navigation.topLevelDestinations
import com.rahmanilab.yamora.ui.navigation.topLevelFor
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

    // After a full restore (or undo) the screens kept in the other tabs were loaded from the replaced data: forget them,
    // so they load afresh when visited (and their writes are no longer refused as stale; see DatasetGeneration).
    val generation by DatasetGeneration.value.collectAsStateWithLifecycle()
    var shownGeneration by remember { mutableLongStateOf(generation) }
    LaunchedEffect(generation) {
        if (generation != shownGeneration) {
            shownGeneration = generation
            listOf(Routes.DECKS, Routes.BROWSE, Routes.STATS).forEach { navController.clearBackStack(it) }
        }
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        DatasetGeneration.staleWritesRejected.collect {
            Toast.makeText(context, context.getString(R.string.stale_write_rejected), Toast.LENGTH_LONG).show()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTopLevel = topLevelFor(currentRoute)

    Scaffold(
        bottomBar = {
            if (currentTopLevel != null) {
                NavigationBar {
                    topLevelDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = currentTopLevel.routePrefix == destination.routePrefix,
                            onClick = {
                                navController.navigate(destination.navRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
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
                    onOpenDeck = { deckId -> navController.navigate(Routes.browse(deckId)) }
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
                    onOpenSelectiveExport = { navController.navigate(Routes.SELECTIVE_EXPORT) },
                    onOpenRecoveryBackups = { navController.navigate(Routes.RECOVERY_BACKUPS) }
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
