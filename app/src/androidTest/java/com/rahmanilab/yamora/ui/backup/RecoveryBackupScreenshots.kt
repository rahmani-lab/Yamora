package com.rahmanilab.yamora.ui.backup

import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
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
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.backup.ImportExportRepository.Phase
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.backup.RecoveryOperation
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * **Screenshots of the Recovery backups UI (B2.0.2b)** in light mode, dark mode and Persian (RTL): the real
 * [RecoveryBackupsContent] and [DataOperationDialogs] composables, with fixed sample data, captured from the device
 * screen (dialogs included, over their dimmed screen), plus 200 % font size. Written to the app's external files folder; the instrumented
 * workflow uploads them as an artifact for review. Asserts nothing about the pixels.
 */
@RunWith(AndroidJUnit4::class)
class RecoveryBackupScreenshots {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private enum class Variant(val label: String, val theme: ThemeMode, val locale: Locale?, val fontScale: Float = 1f) {
        LIGHT("light", ThemeMode.LIGHT, null),
        DARK("dark", ThemeMode.DARK, null),
        PERSIAN("fa-rtl", ThemeMode.LIGHT, Locale("fa")),
        LARGE_FONT("large-font", ThemeMode.LIGHT, null, fontScale = 2f)
    }

    private val mb = 1024L * 1024

    private fun sample(n: Int, op: RecoveryOperation, at: Long, size: Long, decks: Int, cards: Int, logs: Int) = RecoveryBackup(
        file = File("yamora-recovery-$n.json"),
        createdAt = at,
        operation = op,
        sizeBytes = size,
        sha256 = "0",
        summary = RecoveryBackupSummary(workspaces = 2, decks = decks, cards = cards, schedules = cards, reviewLogs = logs)
    )

    private val backups = listOf(
        sample(3, RecoveryOperation.RECOVERY, 1_796_550_060_000L, 13 * mb + 300_000, 41, 3_918, 52_400),
        sample(2, RecoveryOperation.RESTORE, 1_796_159_220_000L, 13 * mb + 120_000, 40, 3_902, 51_980),
        sample(1, RecoveryOperation.MERGE, 1_794_989_700_000L, 11 * mb + 800_000, 36, 3_410, 47_015)
    )

    /** The overflow menu's item: the one clickable node inside a popup ([onNode] fails if there is not exactly one). */
    private val menuItem = hasClickAction() and hasAnyAncestor(isPopup())

    /** [open] runs after the scene is shown (e.g. opens a menu), [close] after the screenshot. */
    private class Scene(
        val name: String,
        val state: RecoveryBackupsViewModel.State,
        val dialog: DataOperationUi = DataOperationUi.None,
        val open: (() -> Unit)? = null,
        val close: (() -> Unit)? = null
    )

    private val list = RecoveryBackupsViewModel.State(false, backups, RecoveryBackupRepository.Storage(3, backups.sumOf { it.sizeBytes }, 48_000 * mb))

    private val scenes = listOf(
        Scene("01-list", list),
        Scene(
            "02-list-storage-warning",
            list.copy(storage = RecoveryBackupRepository.Storage(18, 236 * mb, 410 * mb))
        ),
        Scene("03-empty", RecoveryBackupsViewModel.State(false, emptyList(), RecoveryBackupRepository.Storage(0, 0, 48_000 * mb))),
        Scene(
            "04-confirm-file",
            list,
            DataOperationUi.ConfirmFile(PickedFile("yamora-backup.json", 9 * mb, { error("not read") }), RecoveryBackupSummary(decks = 38, cards = 3_640, reviewLogs = 48_220))
        ),
        Scene(
            "05-confirm-file-safety-off",
            list,
            DataOperationUi.ConfirmFile(PickedFile("yamora-backup.json", 9 * mb, { error("not read") }), RecoveryBackupSummary(decks = 38, cards = 3_640, reviewLogs = 48_220), safetyBackup = false)
        ),
        Scene("06-undo", list, DataOperationUi.ConfirmRecovery(backups[1], undo = true, reviewsSince = 12)),
        Scene("07-restore-from-list", list, DataOperationUi.ConfirmRecovery(backups[2], undo = false, reviewsSince = 0)),
        Scene("08-running-saving", list, DataOperationUi.Running(Phase.SAVING_RECOVERY_BACKUP)),
        Scene("09-running-replacing", list, DataOperationUi.Running(Phase.REPLACING)),
        Scene("10-delete", list, DataOperationUi.ConfirmDelete(backups[2])),
        Scene(
            "11-overflow-menu", list,
            open = {
                // At large font sizes the card is below the fold: bring it into view first.
                compose.onNodeWithTag("recovery-list").performScrollToKey(backups[0].fileName)
                compose.waitForIdle()
                compose.onNodeWithTag("recovery-more-" + backups[0].fileName).performClick()
                compose.waitForIdle()
                // The menu is open, with its one item, before the screenshot is taken.
                compose.onNode(menuItem).assertIsDisplayed()
            },
            close = {
                // Closed by the menu's own item, through Compose's test input, which reaches the menu's popup directly
                // (the harness's onDelete does nothing). Espresso's pressBack() first waits up to 10 s for the topmost
                // window to have focus, and on API 36 the menu's popup window sometimes never got it
                // (RootViewWithoutFocusException).
                compose.onNode(menuItem).performClick()
                compose.waitForIdle()
                compose.onNode(isPopup()).assertDoesNotExist()
                compose.onNodeWithTag("recovery-list").performScrollToIndex(0)
            }
        ),
        Scene(
            "12-coverage-details", list,
            open = {
                compose.onNodeWithTag("recovery-list").performScrollToKey("coverage")
                compose.waitForIdle()
                compose.onNodeWithTag("recovery-coverage").performClick()
            },
            close = {
                compose.onNodeWithTag("recovery-coverage").performClick()
                compose.waitForIdle()
                compose.onNodeWithTag("recovery-list").performScrollToIndex(0)
            }
        )
    )

    @Test
    fun captureEveryScene() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // Shared with other screenshot tests (e.g. decks-*.png): only this test's own earlier files are removed.
        val out = File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots").apply {
            mkdirs()
            listFiles()?.filterNot { it.name.startsWith("decks-") || it.name.startsWith("backup-") }?.forEach { it.deleteRecursively() }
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
                        RecoveryBackupsContent(
                            state = scene.state,
                            snackbar = remember { SnackbarHostState() },
                            onBack = {}, onRestore = {}, onSaveCopy = {}, onDelete = {}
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
                // Dates are formatted with the default locale, as on a device set to that language.
                Locale.setDefault(variant.locale ?: defaultLocale)
                // Dialogs have their own window, whose context is the activity: give it the variant's language and
                // font size too.
                applyToActivity(variant.locale ?: activityLocale, activityFontScale * variant.fontScale)
                for (scene in scenes) {
                    compose.runOnIdle { current = variant to scene }
                    compose.waitForIdle()
                    scene.open?.invoke()
                    compose.waitForIdle()
                    // Let the dialog or menu window settle (and, the very first time, the activity draw its first frame).
                    Thread.sleep(if (variant == Variant.values().first() && scene === scenes.first()) 2_000 else 300)
                    val shot: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
                    File(out, "${variant.label}-${scene.name}.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    scene.close?.invoke()
                    compose.waitForIdle()
                }
            }
        } finally {
            Locale.setDefault(defaultLocale)
            applyToActivity(activityLocale, activityFontScale)
        }
        Log.i("YamoraTestMetrics", "recovery UI screenshots: ${out.list()?.size} files in ${out.absolutePath}")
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
