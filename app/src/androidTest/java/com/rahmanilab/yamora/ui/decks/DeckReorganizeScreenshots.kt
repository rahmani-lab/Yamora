package com.rahmanilab.yamora.ui.decks

import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.ui.decks.reorganize.DeckReorganizeDialog
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeStep
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * **Screenshots of the Merge or Group flow (M2)**, and of a row's menu in Persian, captured from the emulator's screen.
 *
 * A dialog and a popup have windows of their own, which take their strings and their font size from the **view** they
 * are shown from, not from composition overrides. So, as in `DestinationPickerInsetsTest` (B2.5-UX-01), each variant
 * hosts its content in a view whose resources carry the variant's locale and font scale: the flow then shows in Persian,
 * right to left, and at 130 % and 200 %, as it does in the app (whose language and font size are the platform's).
 *
 * Written as `decks-flow-*.png` next to the other Decks screenshots (the instrumented workflow prints them). Asserts
 * nothing about the pixels.
 */
@RunWith(AndroidJUnit4::class)
class DeckReorganizeScreenshots {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Variant(val label: String, val theme: ThemeMode = ThemeMode.LIGHT, val locale: Locale? = null, val fontScale: Float = 1f)

    private val en = Variant("light")
    private val dark = Variant("dark", theme = ThemeMode.DARK)
    private val font130 = Variant("font130", fontScale = 1.3f)
    private val font200 = Variant("font200", fontScale = 2f)
    private val fa = Variant("fa-rtl", locale = Locale("fa"))
    private val fa200 = Variant("fa-rtl-font200", locale = Locale("fa"), fontScale = 2f)

    private class Scene(val name: String, val content: @Composable (FontClass) -> Unit, val open: (() -> Unit)? = null, val close: (() -> Unit)? = null)

    private val s = DecksSamples

    private fun flow(name: String, step: ReorganizeStep, kind: ReorganizationKind, pick: List<String> = emptyList(), subtree: List<String> = emptyList()) =
        Scene(name, { f -> DeckReorganizeDialog(ReorganizeSamples.view(s.nested, f, step, kind, pick, subtree), ReorganizeSamples.noActions) })

    private val scenes: List<Pair<Scene, List<Variant>>> = listOf(
        flow("R1-operation", ReorganizeStep.OPERATION, ReorganizationKind.MERGE) to listOf(en, dark, font200, fa),
        flow("R2-select-merge-mixed", ReorganizeStep.SELECT, ReorganizationKind.MERGE, pick = listOf("Go for it! B1"))
            to listOf(en, dark, font130, font200, fa, fa200),
        flow("R3-select-merge-covered", ReorganizeStep.SELECT, ReorganizationKind.MERGE, pick = listOf("Vocabulary", "Go for it! B1"), subtree = listOf("Go for it! B1"))
            to listOf(en, fa),
        flow("R4-select-group", ReorganizeStep.SELECT, ReorganizationKind.GROUP, pick = listOf("Unit 1", "IELTS Writing")) to listOf(en, fa),
        flow("R5-form-merge", ReorganizeStep.FORM, ReorganizationKind.MERGE, pick = listOf("Go for it! B1"), subtree = listOf("Go for it! B1"))
            to listOf(en, dark, font200, fa),
        flow("R6-preview-merge", ReorganizeStep.PREVIEW, ReorganizationKind.MERGE, pick = listOf("Go for it! B1", "Phrasal verbs"), subtree = listOf("Go for it! B1"))
            to listOf(en, dark, font130, font200, fa, fa200),
        flow("R7-preview-group", ReorganizeStep.PREVIEW, ReorganizationKind.GROUP, pick = listOf("Unit 2", "IELTS Writing")) to listOf(en, font200, fa),
        // A mixed deck's menu (Study this deck only, Merge or group…), in Persian: the popup has its own window too.
        Scene(
            "B4-row-menu-study-only",
            { f ->
                DecksContent(
                    state = s.nestedFa.state(expanded = setOf("Go for it! B1"), fontClass = f, workspace = "فارسی → انگلیسی"),
                    actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {}, onReorganize = {}),
                    onNewDeck = {}, onExpandAll = {}, onCollapseAll = {}, onReorganize = {}
                )
            },
            open = { compose.onNodeWithTag("deck-more-${s.nestedFa.id("Go for it! B1")}").performClick() },
            close = { compose.onNode(hasClickAction() and hasAnyAncestor(isPopup()) and androidx.compose.ui.test.hasTestTag("deck-move-${s.nestedFa.id("Go for it! B1")}")).performClick() }
        ) to listOf(fa, fa200)
    )

    /** Shows [content] in a view whose resources carry [v]'s locale and font scale (dialogs and popups inherit them). */
    private fun show(v: Variant, content: @Composable (FontClass) -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = compose.activity
            val config = Configuration(activity.resources.configuration).apply {
                fontScale = v.fontScale
                v.locale?.let { setLocale(it); setLayoutDirection(it) }
            }
            val res = activity.createConfigurationContext(config).resources
            val context = object : ContextWrapper(activity) {
                override fun getResources(): Resources = res
            }
            activity.setContentView(ComposeView(context).apply {
                setContent {
                    CompositionLocalProvider(LocalLayoutDirection provides if (v.locale != null) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        YamoraTheme(themeMode = v.theme, palette = BrandPalette.INDIGO_MIST) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.systemBars)) {
                                content(FontClass.of(v.fontScale))
                            }
                        }
                    }
                }
            })
        }
        compose.waitForIdle()
    }

    @Test
    fun captureEveryScene() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val out = File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots").apply {
            mkdirs()
            listFiles()?.filter { it.name.startsWith("decks-flow-") }?.forEach { it.delete() }
        }
        val defaultLocale = Locale.getDefault()
        var n = 0
        try {
            for ((scene, variants) in scenes) for (v in variants) {
                Locale.setDefault(v.locale ?: defaultLocale)
                show(v, scene.content)
                scene.open?.invoke()
                compose.waitForIdle()
                Thread.sleep(if (n == 0) 2_000 else 500)
                val bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
                File(out, "decks-flow-${v.label}-${scene.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                n++
                scene.close?.invoke()
                compose.waitForIdle()
            }
        } finally {
            Locale.setDefault(defaultLocale)
        }
        Log.i("YamoraTestMetrics", "Merge or group UI screenshots: $n files in ${out.absolutePath}")
    }
}
