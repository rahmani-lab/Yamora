package com.rahmanilab.yamora.ui.backup

import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.CURRENT_FULL_BACKUP_VERSION
import com.rahmanilab.yamora.data.backup.CompletedTransfer
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.MigrationRepair
import com.rahmanilab.yamora.data.backup.TransferCounts
import com.rahmanilab.yamora.data.backup.TransferOperation
import com.rahmanilab.yamora.data.backup.TransferPreview
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.domain.transfer.DeckChoice
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.testsupport.mergePreviewOf
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * **The Backup & Restore screen and the merge preview (B2.6, M1).** With a real preview (an in-memory database, a backup
 * whose workspace matches nothing and whose top deck has two possible destinations): the merge cannot be confirmed
 * until every question is answered, and the answers lead to a preview that can. Then screenshots of the screen and the
 * preview in light, dark, Persian (RTL) and 200 % font size, written next to the other UI screenshots for review.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val backup = FullBackupJson.encodeToString(
        BackupData.serializer(),
        BackupData(
            version = CURRENT_FULL_BACKUP_VERSION,
            languagePairs = listOf(
                LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main"),
                LanguagePairEntity(id = 5, sourceCode = "de", targetCode = "en", createdAt = 1, name = "German")
            ),
            decks = listOf(
                DeckEntity(id = 10, name = "Book", createdAt = 1, languagePairId = 1),
                DeckEntity(id = 11, name = "Unit 1", createdAt = 2, languagePairId = 1, parentId = 10),
                DeckEntity(id = 20, name = "Verbs", createdAt = 3, languagePairId = 5)
            ),
            cards = listOf(
                CardEntity(id = 1, deckId = 11, word = "beta", meaning = "b", createdAt = 1, updatedAt = 1),
                CardEntity(id = 2, deckId = 20, word = "sein", meaning = "to be", createdAt = 2, updatedAt = 2)
            )
        )
    )

    /** Runs [block] with a repository over an in-memory database holding two top-level decks named "Book" (different content). */
    private fun <T> withRepository(block: (ImportExportRepository) -> T): T {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        return IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                runBlocking {
                    env.db.languagePairDao().insert(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "Main"))
                    env.db.deckDao().insert(DeckEntity(id = 100, name = "Book", createdAt = 1, languagePairId = 1))
                    env.db.deckDao().insert(DeckEntity(id = 101, name = "Book", createdAt = 2, languagePairId = 1))
                    // The two are told apart by their content: the first has a sub-deck and a card.
                    env.db.deckDao().insert(DeckEntity(id = 102, name = "Unit 1", createdAt = 3, languagePairId = 1, parentId = 100))
                    env.db.cardDao().insert(CardEntity(id = 1000, deckId = 100, word = "alpha", meaning = "a", createdAt = 1, updatedAt = 1))
                    env.settings.setActivePairId(1L)
                }
                block(ImportExportRepository(env.db, env.decks, env.cards, env.settings))
            }
        }
    }

    private val answered = TransferChoices(workspaces = mapOf(5L to WorkspaceTarget.New), decks = mapOf(10L to DeckChoice.Into(100)))

    @Test
    fun theMergeIsConfirmedOnlyOnceEveryQuestionIsAnswered() {
        val (open, resolved) = withRepository { repo ->
            runBlocking { repo.mergePreviewOf(backup) to repo.mergePreviewOf(backup, answered) }
        }
        var state by mutableStateOf<DataOperationUi>(DataOperationUi.Preview(open))
        var committed = 0
        compose.setContent {
            YamoraTheme(themeMode = ThemeMode.LIGHT) {
                DataOperationDialogs(
                    state = state,
                    onSafetyChange = {}, onMerge = {}, onReplace = {}, onConfirmRecovery = {}, onConfirmDelete = {},
                    onCancelRunning = {}, onDismiss = {},
                    onAnswerWorkspace = { ws, target ->
                        val s = state as DataOperationUi.Preview
                        state = s.copy(answers = s.answers.copy(workspaces = s.answers.workspaces + (ws to target)))
                    },
                    onAnswerDeck = { deck, choice ->
                        val s = state as DataOperationUi.Preview
                        state = s.copy(answers = s.answers.copy(decks = s.answers.decks + (deck to choice)))
                    },
                    onApplyAnswers = {
                        val s = state as DataOperationUi.Preview
                        assertEquals(answered, s.answers)
                        state = DataOperationUi.Preview(resolved, answers = s.answers)
                    },
                    onCommitPreview = { committed++ }
                )
            }
        }
        compose.onNodeWithTag("transfer-preview").assertIsDisplayed()
        compose.onNodeWithTag("transfer-commit").assertDoesNotExist()
        compose.onNodeWithTag("transfer-continue").assertIsNotEnabled()
        compose.onNodeWithTag("q-ws-5-new").performScrollTo().performClick()
        compose.onNodeWithTag("transfer-continue").assertIsNotEnabled()
        compose.onNodeWithTag("q-deck-10-100").performScrollTo().performClick()
        compose.onNodeWithTag("transfer-continue").assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("transfer-continue").assertDoesNotExist()
        compose.onNodeWithTag("transfer-counts").assertExists()
        compose.onNodeWithTag("transfer-commit").performClick()
        compose.runOnIdle { assertEquals(1, committed) }
    }

    // ---------------------------------------------------------------- screenshots

    private enum class Variant(val label: String, val theme: ThemeMode, val locale: Locale?, val fontScale: Float = 1f) {
        LIGHT("light", ThemeMode.LIGHT, null),
        DARK("dark", ThemeMode.DARK, null),
        PERSIAN("fa-rtl", ThemeMode.LIGHT, Locale("fa")),
        LARGE_FONT("large-font", ThemeMode.LIGHT, null, fontScale = 2f)
    }

    private class Scene(val name: String, val last: LastOperationUi?, val repair: RepairUi?, val dialog: DataOperationUi)

    @Test
    fun captureTheBackupRestoreScenes() {
        val (open, resolved) = withRepository { repo ->
            runBlocking { repo.mergePreviewOf(backup) to repo.mergePreviewOf(backup, answered) }
        }
        val last = LastOperationUi(
            CompletedTransfer(
                TransferOperation.MERGE, finishedAt = 1_796_550_060_000L,
                added = TransferCounts(workspacesCreated = 1, decksCreated = 12, decksMerged = 3, cardsAdded = 240, cardsAlreadyThere = 18, reviewRecords = 1_920, books = 1, chapters = 4)
            ),
            undo = null
        )
        val repair = RepairUi(MigrationRepair(9, 10, 1_796_550_060_000L, mapOf("MISSING_PARENT" to 2, "CYCLE" to 1), listOf(20, 21, 22)), listOf("Lesson 4", "Old unit"))
        val scenes = listOf(
            Scene("01-screen", null, null, DataOperationUi.None),
            Scene("02-summaries", last, repair, DataOperationUi.None),
            Scene("03-preview-questions", null, null, DataOperationUi.Preview(open, answers = TransferChoices(workspaces = mapOf(5L to WorkspaceTarget.New)))),
            Scene("04-preview-ready", null, null, DataOperationUi.Preview(resolved, answers = answered))
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val out = File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots").apply {
            mkdirs()
            listFiles()?.filter { it.name.startsWith("backup-") }?.forEach { it.delete() }
        }
        var current by mutableStateOf(Variant.LIGHT to scenes.first())
        val defaultLocale = Locale.getDefault()
        compose.setContent {
            val (variant, scene) = current
            Localized(variant.locale) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * variant.fontScale)) {
                    YamoraTheme(themeMode = variant.theme) {
                        Box(Modifier.fillMaxSize()) {
                            BackupRestoreContent(
                                last = scene.last, repair = scene.repair, snackbar = remember { SnackbarHostState() },
                                onBack = {}, onUndoLast = {}, onDismissLast = {}, onDismissRepair = {}, onBackUpEverything = {},
                                onRestoreOrMerge = {}, onOpenRecoveryBackups = {}, onExportJson = {}, onExportCsv = {},
                                onImportCards = {}, onImportAnki = {}, onSelectiveExport = {}, onImportSelection = {}
                            )
                            DataOperationDialogs(
                                state = scene.dialog,
                                onSafetyChange = {}, onMerge = {}, onReplace = {}, onConfirmRecovery = {}, onConfirmDelete = {},
                                onCancelRunning = {}, onDismiss = {}
                            )
                        }
                    }
                }
            }
        }
        val activityLocale = compose.activity.resources.configuration.locales[0]
        val activityFontScale = compose.activity.resources.configuration.fontScale
        try {
            for (variant in Variant.values()) {
                Locale.setDefault(variant.locale ?: defaultLocale)
                applyToActivity(variant.locale ?: activityLocale, activityFontScale * variant.fontScale)
                for (scene in scenes) {
                    compose.runOnIdle { current = variant to scene }
                    compose.waitForIdle()
                    Thread.sleep(if (variant == Variant.values().first() && scene === scenes.first()) 2_000 else 300)
                    val shot: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
                    File(out, "backup-${variant.label}-${scene.name}.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        } finally {
            Locale.setDefault(defaultLocale)
            applyToActivity(activityLocale, activityFontScale)
        }
        Log.i("YamoraTestMetrics", "backup & restore screenshots: ${out.list()?.count { it.startsWith("backup-") }} files in ${out.absolutePath}")
    }

    private fun applyToActivity(locale: Locale, fontScale: Float) = compose.runOnUiThread {
        val resources = compose.activity.resources
        val configuration = Configuration(resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
            this.fontScale = fontScale
        }
        @Suppress("DEPRECATION")
        resources.updateConfiguration(configuration, resources.displayMetrics)
    }

    /** Renders [content] with the app's strings, numbers and layout direction of [locale] (null: the device's). */
    @Composable
    private fun Localized(locale: Locale?, content: @Composable () -> Unit) {
        if (locale == null) return content()
        val base = LocalContext.current
        val configuration = remember(locale) {
            Configuration(base.resources.configuration).apply {
                setLocale(locale)
                setLayoutDirection(locale)
            }
        }
        val context = remember(configuration) { base.createConfigurationContext(configuration) }
        CompositionLocalProvider(
            LocalContext provides context,
            LocalConfiguration provides configuration,
            LocalLayoutDirection provides LayoutDirection.Rtl
        ) { content() }
    }
}
