package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeStep
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeFlow
import com.rahmanilab.yamora.ui.decks.reorganize.ReorganizeActions
import com.rahmanilab.yamora.ui.decks.reorganize.DeckReorganizeDialog
import com.rahmanilab.yamora.domain.hierarchy.DeckScope
import com.rahmanilab.yamora.data.repository.ReorganizationPlan
import com.rahmanilab.yamora.data.repository.ReorganizationKind
import com.rahmanilab.yamora.data.repository.DeckReorganizationPlanner
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * **Screenshots of the recursive Decks screen (B2.4b) and its focused deck views (B2.4c)**, captured from the emulator's screen: the production
 * [DecksContent] with states built by the real presentation model from the fixed [DecksSamples] (the B2.4 mockup
 * scenarios), in light, dark, Persian RTL, 130 % and 200 % font and a 360 × 640 dp window; with B2.4c's focused views and
 * B2.4d's search mode. Written as `decks-*.png`
 * next to the other UI screenshots; the instrumented workflow uploads them. Asserts nothing about the pixels.
 */
@RunWith(AndroidJUnit4::class)
class DecksScreenshots {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Variant(
        val label: String,
        val theme: ThemeMode = ThemeMode.LIGHT,
        val locale: Locale? = null,
        val fontScale: Float = 1f,
        /** A window of this size (dp), cropped from the screen; null: the whole screen. */
        val window: Pair<Int, Int>? = null
    )

    private class Scene(
        val name: String,
        val state: (FontClass) -> DecksUiState,
        val mode: WorkspaceMode = WorkspaceMode.LANGUAGE,
        val open: (() -> Unit)? = null,
        val close: (() -> Unit)? = null,
        /** A deck's focused view (B2.4c) instead of the list. */
        val focused: Boolean = false,
        /** The list in search mode with this text (B2.4d); its results come from [state]. */
        val searchText: String? = null,
        /** The collection a search scene searches (for the full path). */
        val searched: DecksSamples.Collection? = null,
        /** M2: the Merge or Group flow shown over the list, at one of its steps. */
        val reorganize: ((FontClass) -> DecksViewModel.ReorganizeView)? = null
    )

    private val en = Variant("light")
    private val dark = Variant("dark", theme = ThemeMode.DARK)
    private val fa = Variant("fa-rtl", locale = Locale("fa"))
    private val font130 = Variant("font130", fontScale = 1.3f)
    private val font200 = Variant("font200", fontScale = 2f)
    private val narrow = Variant("360x640", window = 360 to 640)
    // M2 (R-8): both screens at 100 / 130 / 200 % in LTR and RTL.
    private val fa130 = Variant("fa-rtl-font130", locale = Locale("fa"), fontScale = 1.3f)
    private val fa200 = Variant("fa-rtl-font200", locale = Locale("fa"), fontScale = 2f)

    private val s = DecksSamples

    private fun nestedExpanded(f: FontClass) = s.nested.state(expanded = setOf("Go for it! B1", "Unit 1"), fontClass = f)
    private fun nestedFaExpanded(f: FontClass) =
        s.nestedFa.state(expanded = setOf("Go for it! B1", "واحد ۱"), fontClass = f, workspace = "فارسی → انگلیسی")

    private val scenes: List<Pair<Scene, List<Variant>>> = listOf(
        Scene("A-simple", { f -> s.simple.state(fontClass = f) }) to listOf(en),
        Scene("B1-nested-expanded", ::nestedExpanded) to listOf(en, dark, font130, font200, narrow),
        Scene("B2-nested-collapsed", { f -> s.nested.state(fontClass = f) }) to listOf(en),
        // M2 (row 16): every level inline; the indentation capped, deeper rows showing their level.
        Scene("C1-deep", { f -> s.deep.state(expandAll = true, fontClass = f) }) to listOf(en, font130, font200, narrow, fa, fa130, fa200),
        Scene("E-eligibility", { f -> s.eligibility.state(expanded = setOf("Cards and sub-decks", "Partly excluded"), fontClass = f) }) to listOf(en, dark, narrow),
        Scene("E2-limit-reached", { f -> s.eligibility.state(fontClass = f, remainingNew = 0) }) to listOf(en),
        Scene("G-general", { f -> s.simple.state(fontClass = f, workspace = "Linear algebra course", mode = WorkspaceMode.GENERAL) }, mode = WorkspaceMode.GENERAL) to listOf(en),
        Scene("G-empty", { f -> s.empty.state(fontClass = f) }) to listOf(en),
        Scene(
            "B3-row-menu", ::nestedExpanded,
            open = { compose.onNodeWithTag("deck-more-${s.nested.id("Go for it! B1")}").performClick() },
            // Closed by one of its own items (a no-op here), through Compose's test input, which reaches the popup.
            close = { compose.onNode(hasClickAction() and hasAnyAncestor(isPopup()) and hasText("Edit")).performClick() }
        ) to listOf(en),
        // B2.4c: focused deck views.
        Scene("F1-focus-mixed", { f -> s.nested.focusState("Go for it! B1", expanded = setOf("Unit 1"), fontClass = f) }, focused = true)
            to listOf(en, dark, font130, font200, narrow),
        Scene("F2-focus-deep-breadcrumb", { f -> s.deep.focusState("Proofs", fontClass = f) }, focused = true) to listOf(en, font200, narrow),
        Scene(
            "F3-focus-breadcrumb-menu", { f -> s.deep.focusState("Proofs", fontClass = f) }, focused = true,
            open = { compose.onNodeWithTag("crumb-hidden").performClick() },
            close = { compose.onNode(hasClickAction() and hasAnyAncestor(isPopup()) and hasText("Mathematics")).performClick() }
        ) to listOf(en),
        // M2 (R-8): the focused view expands every level inline too; the level shown counts on from the focused deck's.
        Scene("F4-focus-deep-inline", { f -> s.deep.focusState("Artificial intelligence", expandAll = true, fontClass = f) }, focused = true)
            to listOf(en, font130, font200, fa, fa130, fa200),
        Scene("F5-focus-no-sub-decks", { f -> s.deep.focusState("Probability", fontClass = f) }, focused = true) to listOf(en),
        // B2.4d: search mode.
        Scene("S1-search-results", { f -> s.searchable.searchState("vocab", fontClass = f) }, searchText = "vocab", searched = s.searchable)
            to listOf(en, dark, font130, font200, narrow),
        Scene("S2-search-path", { f -> s.searchable.searchState("unit 1 vocab", fontClass = f) }, searchText = "unit 1 vocab", searched = s.searchable) to listOf(en),
        Scene(
            "S3-search-show-more", { f -> s.lessons.searchState("lesson", fontClass = f) }, searchText = "lesson", searched = s.lessons,
            open = { compose.onNodeWithTag("search-results").performScrollToKey("more") }
        ) to listOf(en),
        Scene("S4-search-no-match", { f -> s.searchable.searchState("zzz", fontClass = f) }, searchText = "zzz", searched = s.searchable) to listOf(en),
        // M2 (row 11): a search result's More menu.
        Scene(
            "S6-search-result-menu", { f -> s.searchable.searchState("vocab", fontClass = f) }, searchText = "vocab", searched = s.searchable,
            open = { compose.onNodeWithTag("deck-more-${s.searchable.id("Eigen vocabulary")}").performClick() },
            close = { compose.onNode(hasClickAction() and hasAnyAncestor(isPopup()) and hasText("Edit")).performClick() }
        ) to listOf(en),
        // M2 (row 10): Study this deck only, in a mixed deck's menu.
        Scene(
            "B4-row-menu-study-only", ::nestedExpanded,
            open = { compose.onNodeWithTag("deck-more-${s.nested.id("Go for it! B1")}").performClick() },
            close = { compose.onNode(hasClickAction() and hasAnyAncestor(isPopup()) and hasText("Edit")).performClick() }
        ) to listOf(en, fa),
        // M2 (row 13): Merge or group decks, its four steps.
        Scene("R1-operation", ::nestedExpanded, reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.OPERATION, ReorganizationKind.MERGE) })
            to listOf(en, dark, font200, fa),
        Scene("R2-select-merge-mixed", ::nestedExpanded, reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.SELECT, ReorganizationKind.MERGE, pick = listOf("Go for it! B1")) })
            to listOf(en, dark, font130, font200, fa, fa200),
        Scene(
            "R3-select-merge-covered", ::nestedExpanded,
            reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.SELECT, ReorganizationKind.MERGE, pick = listOf("Vocabulary", "Go for it! B1"), subtree = listOf("Go for it! B1")) }
        ) to listOf(en, fa),
        Scene("R4-select-group", ::nestedExpanded, reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.SELECT, ReorganizationKind.GROUP, pick = listOf("Unit 1", "IELTS Writing")) })
            to listOf(en, fa),
        Scene("R5-form-merge", ::nestedExpanded, reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.FORM, ReorganizationKind.MERGE, pick = listOf("Go for it! B1"), subtree = listOf("Go for it! B1")) })
            to listOf(en, dark, font200, fa),
        Scene("R6-preview-merge", ::nestedExpanded, reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.PREVIEW, ReorganizationKind.MERGE, pick = listOf("Go for it! B1", "Phrasal verbs"), subtree = listOf("Go for it! B1")) })
            to listOf(en, dark, font130, font200, fa, fa200),
        Scene("R7-preview-group", ::nestedExpanded, reorganize = { f -> reorganizeView(s.nested, f, ReorganizeStep.PREVIEW, ReorganizationKind.GROUP, pick = listOf("Unit 2", "IELTS Writing")) })
            to listOf(en, font200, fa),
        Scene(
            "S5-search-full-path", { f -> s.searchable.searchState("eigen", fontClass = f) }, searchText = "eigen", searched = s.searchable,
            open = { compose.onNodeWithTag("search-result-${s.searchable.id("Eigen vocabulary")}").performTouchInput { longClick() } },
            close = { compose.onNode(hasClickAction() and hasText("Close")).performClick() }
        ) to listOf(en)
    )

    private val faScenes: List<Scene> = listOf(
        Scene("B1-nested-expanded", ::nestedFaExpanded),
        Scene("C1-deep", { f -> s.deep.state(expandAll = true, fontClass = f, workspace = "فارسی → انگلیسی") }),
        Scene("E-eligibility", { f -> s.eligibility.state(expanded = setOf("Cards and sub-decks", "Partly excluded"), fontClass = f, workspace = "فارسی → انگلیسی") }),
        Scene("G-empty", { f -> s.empty.state(fontClass = f) }),
        Scene("F1-focus-mixed", { f -> s.nestedFa.focusState("Go for it! B1", expanded = setOf("واحد ۱"), fontClass = f) }, focused = true),
        Scene("F2-focus-deep-breadcrumb", { f -> s.deep.focusState("Proofs", fontClass = f) }, focused = true),
        Scene("S1-search-results", { f -> s.searchableFa.searchState("واژ", fontClass = f, workspace = "فارسی → انگلیسی") }, searchText = "واژ", searched = s.searchableFa)
    )

    @Test
    fun captureEveryScene() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val out = File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots").apply {
            mkdirs()
            listFiles()?.filter { it.name.startsWith("decks-") }?.forEach { it.delete() }
        }
        val shots = scenes.flatMap { (scene, variants) -> variants.map { it to scene } } + faScenes.map { fa to it }
        var current by mutableStateOf(shots.first())
        val defaultLocale = Locale.getDefault()
        compose.setContent {
            val (variant, scene) = current
            Localized(variant.locale) {
                val density = LocalDensity.current
                val fontScale = density.fontScale * variant.fontScale
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalWorkspaceMode provides scene.mode
                ) {
                    YamoraTheme(themeMode = variant.theme, palette = BrandPalette.INDIGO_MIST) {
                        // As in the app, whose shell pads the system bars (the test activity is edge-to-edge).
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.systemBars)) {
                        Window(variant.window) {
                            val actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {}, onReorganize = {})
                            if (scene.focused) {
                                DeckFocusContent(
                                    state = scene.state(FontClass.of(fontScale)), actions = actions,
                                    onUp = {}, onBackToList = {}, onExpandAll = {}, onCollapseAll = {}
                                )
                            } else {
                                val searched = scene.searched
                                DecksContent(
                                    state = scene.state(FontClass.of(fontScale)), actions = actions,
                                    onNewDeck = {}, onExpandAll = {}, onCollapseAll = {},
                                    searchText = scene.searchText,
                                    // The list shows its search action (B2.4d); a search scene its results, with their More (M2).
                                    search = DeckSearchActions({}, {}, {}, {}, {}, { id -> searched?.fullPath(id).orEmpty() }, rowActions = actions),
                                    onReorganize = {}
                                )
                                scene.reorganize?.let { DeckReorganizeDialog(it(FontClass.of(fontScale)), noReorganizeActions) }
                            }
                        }
                        }
                    }
                }
            }
        }
        val dpi = compose.activity.resources.displayMetrics.density
        try {
            for ((i, shot) in shots.withIndex()) {
                val (variant, scene) = shot
                Locale.setDefault(variant.locale ?: defaultLocale)
                compose.runOnIdle { current = shot }
                compose.waitForIdle()
                scene.open?.invoke()
                compose.waitForIdle()
                Thread.sleep(if (i == 0) 2_000 else 400)
                if (dismissSystemUiNotRespondingDialog()) {
                    Log.i("YamoraTestMetrics", "decks UI screenshots: dismissed \"System UI isn't responding\" (the emulator's System UI, not Yamora) before ${variant.label}-${scene.name}")
                    Thread.sleep(800)
                }
                var bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
                variant.window?.let { (w, h) ->
                    // The window's own position on screen: its bounds in the compose root plus the root's position.
                    val bounds = compose.onNodeWithTag("shot-window").getUnclippedBoundsInRoot()
                    val loc = IntArray(2).also { compose.activity.findViewById<android.view.View>(android.R.id.content).getLocationOnScreen(it) }
                    loc[0] += (bounds.left.value * dpi).toInt()
                    loc[1] += (bounds.top.value * dpi).toInt()
                    val pw = (w * dpi).toInt().coerceAtMost(bitmap.width - loc[0])
                    val ph = (h * dpi).toInt().coerceAtMost(bitmap.height - loc[1])
                    bitmap = Bitmap.createBitmap(bitmap, loc[0], loc[1], pw, ph)
                }
                File(out, "decks-${variant.label}-${scene.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                scene.close?.invoke()
                compose.waitForIdle()
            }
        } finally {
            Locale.setDefault(defaultLocale)
        }
        Log.i("YamoraTestMetrics", "decks UI screenshots: ${out.list()?.count { it.startsWith("decks-") }} files in ${out.absolutePath}")
    }

    /**
     * The CI emulator's own System UI sometimes stalls, and Android then shows "System UI isn't responding" over every
     * window, which would hide the screen being captured. This chooses "Wait" on **that one dialog only**, identified by
     * its exact title, through the framework's UiAutomation (no extra test dependency), and returns whether it did.
     *
     * It never dismisses anything else: any other "isn't responding", "keeps stopping" or "has stopped" dialog — Yamora's
     * own ANR or crash dialog included — **fails the test** with the dialog's text. (A crash of Yamora's process also
     * ends the instrumentation run by itself.) No other test uses this function.
     */
    private fun dismissSystemUiNotRespondingDialog(): Boolean {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        for (window in automation.windows) {
            val root = window.root ?: continue
            val texts = ArrayList<String>()
            val stack = ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>().apply { add(root) }
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                n.text?.toString()?.let { texts += it.trim() }
                for (k in 0 until n.childCount) n.getChild(k)?.let { stack.add(it) }
            }
            val alarm = texts.firstOrNull { t -> ALARMS.any { t.contains(it, ignoreCase = true) } } ?: continue
            if (alarm != SYSTEM_UI_NOT_RESPONDING) {
                throw AssertionError("A system dialog is showing and is not dismissed by this test: \"$alarm\" (${texts.joinToString(" | ")})")
            }
            val wait = root.findAccessibilityNodeInfosByText("Wait").firstOrNull { it.text?.toString()?.trim() == "Wait" }
                ?: throw AssertionError("\"$SYSTEM_UI_NOT_RESPONDING\" without a Wait button: ${texts.joinToString(" | ")}")
            var target: android.view.accessibility.AccessibilityNodeInfo? = wait
            while (target != null && !target.isClickable) target = target.parent
            (target ?: wait).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            return true
        }
        return false
    }

    private companion object {
        const val SYSTEM_UI_NOT_RESPONDING = "System UI isn't responding"
        /** Titles of Android's ANR and crash dialogs (English emulator). */
        val ALARMS = listOf("isn't responding", "keeps stopping", "has stopped", "isn’t responding")
    }

    /** A fixed-size window (for 360 × 640 dp), with the configuration's width the layout reads; else the full screen. */
    private val noReorganizeActions = ReorganizeActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {})

    /**
     * The Merge or Group flow of [c] at [step], with the decks named in [pick] selected ([subtree]: with their sub-decks,
     * else the scope that applies, none for a mixed deck in Merge mode). The preview comes from the real planner over the
     * sample's decks, with one card id per card.
     */
    private fun reorganizeView(
        c: DecksSamples.Collection, font: FontClass, step: ReorganizeStep, kind: ReorganizationKind,
        pick: List<String> = emptyList(), subtree: List<String> = emptyList()
    ): DecksViewModel.ReorganizeView {
        val m = c.model
        var ui = ReorganizeFlow.chooseKind(ReorganizeFlow.open(DecksSamples.WS, 0, null), kind, m)
        for (name in pick) ui = ReorganizeFlow.toggle(ui, c.id(name), m)
        for (name in subtree) ui = ReorganizeFlow.setScope(ui, c.id(name), DeckScope.SUBTREE, m)
        ui = ui.copy(step = step, expanded = m.parentIds().toSet())
        if (step >= ReorganizeStep.FORM) {
            ui = ui.copy(name = if (kind == ReorganizationKind.MERGE) "Vocabulary (all)" else "Languages", deleteEmptied = if (kind == ReorganizationKind.MERGE) true else null)
        }
        if (step == ReorganizeStep.PREVIEW) {
            val forest = m.forest()
            val records = forest.preOrder(DecksSamples.WS).map { forest.record(it)!! }
            var next = 1L
            val cards = records.associate { r -> r.id to List(m.header(r.id)!!.direct.total) { next++ } }
            val plan = DeckReorganizationPlanner.plan(records, cards, emptySet(), ReorganizeFlow.request(ui), 0)
            ui = ui.copy(preview = (plan as ReorganizationPlan.Ready).preview)
        }
        return DecksViewModel.ReorganizeView(ui, ReorganizeFlow.rows(ui, m, font, null), ReorganizeFlow.summary(ui, m))
    }

    @Composable
    private fun Window(size: Pair<Int, Int>?, content: @Composable () -> Unit) {
        if (size == null) return Box(Modifier.fillMaxSize()) { content() }
        val base = LocalConfiguration.current
        val configuration = remember(base, size) {
            Configuration(base).apply { screenWidthDp = size.first; screenHeightDp = size.second }
        }
        CompositionLocalProvider(LocalConfiguration provides configuration) {
            Box(Modifier.size(size.first.dp, size.second.dp).testTag("shot-window")) { content() }
        }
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
