package com.rahmanilab.yamora.ui.decks

import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Root
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.domain.hierarchy.DeckDestinations
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.ui.editcard.DeckSelector
import com.rahmanilab.yamora.ui.reading.DeckGroup as LookupDeckGroup
import com.rahmanilab.yamora.ui.reading.DeckOption
import com.rahmanilab.yamora.ui.reading.GroupedDeckPicker
import com.rahmanilab.yamora.ui.reading.WordLookupUiState
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

/**
 * **B2.5-UX-01**, on a device: the last destination of every deck picker is fully visible above the system navigation
 * bar (and above the keyboard), reachable by scrolling, and selectable.
 * * Move to… and the delete dialog's destinations: the shared full-screen picker ([DeckPickerDialog]), at the normal
 *   font in left-to-right and at 200 % in right-to-left;
 * * the card editor's and Quick Lookup's deck fields (Material dropdown menus).
 *
 * Positions are compared **on screen**: the row's bottom against the top of the navigation bar (the screen height
 * less the navigation-bar inset), or of the keyboard; and the picker against the area the activity window's system bars
 * leave free, which it must fill exactly (not reaching behind or below the bars, as it did on Android 15+, nor sitting
 * 12 dp low, as on Android 8). The measurements are logged as `YamoraTestMetrics`.
 */
@RunWith(AndroidJUnit4::class)
class DestinationPickerInsetsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val activity: ComponentActivity get() = compose.activity

    // ------------------------------------------------------------------------------------------------ geometry

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun screenHeightPx(): Int {
        val dm = DisplayMetrics()
        onMain {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay.getRealMetrics(dm)
        }
        return dm.heightPixels
    }

    private fun insets(view: View, types: Int): Insets {
        var insets = Insets.NONE
        onMain { insets = ViewCompat.getRootWindowInsets(view)?.getInsets(types) ?: Insets.NONE }
        return insets
    }

    /** The top of the navigation bar on screen, in pixels (the screen's bottom when there is none). */
    private fun navigationBarTop(): Int = screenHeightPx() - insets(activity.window.decorView, WindowInsetsCompat.Type.navigationBars()).bottom

    /** The activity window's screen area that its system bars and display cutout leave free: where the picker belongs. */
    private fun areaFreeOfSystemBars(): Rect {
        val decor = activity.window.decorView
        val bars = insets(decor, WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val at = IntArray(2)
        val size = IntArray(2)
        onMain {
            decor.getLocationOnScreen(at)
            size[0] = decor.width
            size[1] = decor.height
        }
        return Rect(
            (at[0] + bars.left).toFloat(), (at[1] + bars.top).toFloat(),
            (at[0] + size[0] - bars.right).toFloat(), (at[1] + size[1] - bars.bottom).toFloat()
        )
    }

    /**
     * The root view of the one window the test opened over the activity: the picker's dialog. (Any window other than
     * the activity's matches, so the lookup does not depend on how a library chooses its window type.) Espresso waits
     * for the main thread to be idle first, so a window move the picker asked for has been applied.
     */
    private fun pickerWindowRoot(): View {
        val found = AtomicReference<View>()
        onView(isRoot()).inRoot(object : TypeSafeMatcher<Root>() {
            override fun describeTo(description: Description) {
                description.appendText("a window other than the activity's")
            }

            override fun matchesSafely(root: Root): Boolean =
                root.windowLayoutParams.get().type != WindowManager.LayoutParams.TYPE_BASE_APPLICATION
        }).check { view, _ -> found.set(view) }
        return found.get()
    }

    private fun screenTopOf(root: View): Int {
        val loc = IntArray(2)
        onMain { root.getLocationOnScreen(loc) }
        return loc[1]
    }

    private fun node(matcher: SemanticsMatcher): SemanticsNode = compose.onNode(matcher).fetchSemanticsNode()

    /** Where [node] is on screen, unclipped, in pixels. */
    private fun onScreen(node: SemanticsNode): Rect {
        assertTrue("the node is laid out", node.layoutInfo.isAttached)
        val at = node.positionOnScreen
        return Rect(at.x, at.y, at.x + node.size.width, at.y + node.size.height)
    }

    /** Whether all of [node] is shown: none of it is clipped by a scrolling list or the edge of its window. */
    private fun fullyShown(node: SemanticsNode): Boolean = node.boundsInRoot.height >= node.size.height - 1f

    private fun dp(px: Number): String = "%.1f".format(px.toFloat() / activity.resources.displayMetrics.density)

    private fun metric(line: String) = Log.i("YamoraTestMetrics", "B2.5-UX-01 (API ${Build.VERSION.SDK_INT}): $line")

    // ------------------------------------------------------------------------------------------------ content

    /**
     * Shows [content] in a view whose resources carry [fontScale]: a dialog takes its density from the view it is shown
     * from, so this is how a font size reaches it. Returns the font scale the content actually saw.
     */
    private fun show(fontScale: Float = 1f, rtl: Boolean = false, dark: Boolean = false, content: @Composable () -> Unit): Float {
        var seen = 0f
        onMain {
            val config = Configuration(activity.resources.configuration).apply { this.fontScale = fontScale }
            val scaled = activity.createConfigurationContext(config).resources
            val context = object : ContextWrapper(activity) {
                override fun getResources(): Resources = scaled
            }
            activity.setContentView(ComposeView(context).apply {
                setContent {
                    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        seen = LocalDensity.current.fontScale
                        YamoraTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) { content() }
                    }
                }
            })
        }
        compose.waitForIdle()
        return seen
    }

    private fun record(id: Long, name: String, parent: Long? = null) = DeckRecord(id, parent, 1, name, 10_000 - id)

    /** 40 decks: 5 top-level decks with 7 sub-decks each; the last one in hierarchy order is "Empty" (top-level, oldest). */
    private val forest: DeckForest = DeckForest.build(
        buildList {
            for (t in 0 until 5) {
                val top = 100L + t * 10
                add(record(top, "Book ${t + 1}"))
                for (c in 1..7) add(record(top + c, "Unit ${t + 1}.$c", top))
            }
            add(record(999, "Empty"))
        }
    )

    private fun picker(purpose: PickerPurpose, deckId: Long): DeckPickerUi {
        val parent = forest.parentOf(deckId)
        val candidates = when (purpose) {
            PickerPurpose.MOVE -> DeckDestinations.outsideSubtree(forest, 1, deckId).filter { it != parent }
            PickerPurpose.CHILDREN -> DeckDestinations.outsideSubtree(forest, 1, deckId)
            PickerPurpose.CARDS -> DeckDestinations.allExcept(forest, 1, deckId)
            PickerPurpose.PLACE -> forest.preOrder(1) // M2: where a merged or grouped deck goes
        }
        return DeckPickerUi(
            purpose, deckId, forest.record(deckId)!!.name, DeckSearchIndex.build(forest, 1), candidates.toLongArray(),
            allowTopLevel = purpose == PickerPurpose.MOVE && parent != null, currentParentId = parent.takeIf { purpose == PickerPurpose.MOVE }
        )
    }

    /**
     * Scrolls the picker to its end and checks its last row against [limitTop] (a screen position, in pixels), and, with
     * [fillsArea], that the picker occupies exactly the area between the system bars: no part of it behind or below
     * them, and no gap.
     */
    private fun assertLastPickerRowClears(p: DeckPickerUi, limitTop: Int, what: String, fillsArea: Boolean = true): Long {
        val last = p.candidates.last()
        assertEquals("the last destination in hierarchy order", 999L, last)
        compose.onNodeWithTag("picker-list").performScrollToKey(last)
        compose.waitForIdle()
        val window = pickerWindowRoot()
        val area = areaFreeOfSystemBars()
        val picker = onScreen(node(hasTestTag("deck-picker")))
        val list = onScreen(node(hasTestTag("picker-list")))
        val rowNode = node(hasTestTag("picker-deck-$last"))
        val row = onScreen(rowNode)
        metric(
            "$what: screen ${screenHeightPx()} px; area between the bars ${area.top.toInt()}–${area.bottom.toInt()} px; " +
                "picker window ${window.height} px tall at y ${screenTopOf(window)}; picker ${picker.top.toInt()}–" +
                "${picker.bottom.toInt()} px; list bottom ${dp(list.bottom)} dp, last row ${dp(row.top)}–${dp(row.bottom)} dp " +
                "(${dp(rowNode.boundsInRoot.height)} of ${dp(row.height)} dp shown), limit ${dp(limitTop)} dp"
        )
        assertTrue("$what: the last row is shown whole", fullyShown(rowNode))
        assertTrue(
            "$what: the last row ends at ${dp(row.bottom)} dp, below ${dp(limitTop)} dp (navigation bar or keyboard)",
            row.bottom <= limitTop + 1f
        )
        assertTrue("$what: the list ends at ${dp(list.bottom)} dp, below the navigation bar", list.bottom <= navigationBarTop() + 1f)
        assertTrue("$what: the picker starts at ${dp(picker.top)} dp, under the status bar", picker.top >= area.top - 1f)
        if (fillsArea) {
            assertEquals("$what: the picker's top is the status bar's bottom", area.top, picker.top, 2f)
            assertEquals("$what: the picker's bottom is the navigation bar's top", area.bottom, picker.bottom, 2f)
        }
        return last
    }

    // ------------------------------------------------------------------------------------------- the shared picker

    @Test
    fun moveToTheLastDestinationIsFullyVisibleAboveTheNavigationBarAndSelectable() {
        val picks = ArrayList<DeckPick>()
        val p = picker(PickerPurpose.MOVE, 101) // Unit 1.1: every deck but itself and Book 1 is offered
        show { DeckPickerDialog(p, onPick = { picks += it }, onDismiss = {}) }
        metric("navigation bar ${dp(screenHeightPx() - navigationBarTop())} dp")
        val last = assertLastPickerRowClears(p, navigationBarTop(), "Move to…, normal font")
        compose.onNodeWithTag("picker-deck-$last").performClick()
        assertEquals(listOf<DeckPick>(DeckPick.Deck(last)), picks)
    }

    @Test
    fun theDeleteDestinationsAtLargeFontInRightToLeftReachTheirLastRowToo() {
        val picks = ArrayList<DeckPick>()
        val p = picker(PickerPurpose.CHILDREN, 100) // deleting Book 1: its subtree is not offered
        val scale = show(fontScale = 2f, rtl = true) { DeckPickerDialog(p, onPick = { picks += it }, onDismiss = {}) }
        assertEquals("the picker is shown at 200 %", 2f, scale)
        val last = assertLastPickerRowClears(p, navigationBarTop(), "delete destinations, 200 %, RTL")
        compose.onNodeWithTag("picker-deck-$last").performClick()
        assertEquals(listOf<DeckPick>(DeckPick.Deck(last)), picks)
    }

    @Test
    fun withTheKeyboardOpenTheLastDestinationIsAboveTheKeyboard() {
        // From Android 15 (API 35) the picker's window receives the keyboard inset itself, and the picker pads for it.
        // Before, the platform resizes or pans the window as it always has; this change does not alter that.
        assumeTrue("the picker handles the keyboard inset itself from API 35", Build.VERSION.SDK_INT >= 35)
        val p = picker(PickerPurpose.CARDS, 100)
        show { DeckPickerDialog(p, onPick = {}, onDismiss = {}) }
        compose.onNodeWithTag("picker-search").performClick()
        val root = pickerWindowRoot()
        var ime = 0
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            ime = insets(root, WindowInsetsCompat.Type.ime()).bottom
            if (ime > 0) break
            Thread.sleep(100)
        }
        assumeTrue("a soft keyboard is shown on this device", ime > 0)
        compose.waitForIdle()
        metric("keyboard ${dp(ime)} dp")
        // The keyboard's inset is measured from the picker window's bottom: its top on screen is that much higher.
        assertLastPickerRowClears(p, screenTopOf(root) + root.height - ime, "keyboard open", fillsArea = false)
    }

    @Test
    fun thePickerWindowsBarIconsFollowTheAppsLightAndDarkTheme() {
        assumeTrue("the window's bar appearance is readable from API 30", Build.VERSION.SDK_INT >= 30)
        val lightBars = 0x8 or 0x10 // WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | APPEARANCE_LIGHT_NAVIGATION_BARS
        for (dark in listOf(false, true)) {
            show(dark = dark) { DeckPickerDialog(picker(PickerPurpose.MOVE, 101), onPick = {}, onDismiss = {}) }
            val root = pickerWindowRoot()
            var appearance = 0
            onMain { if (Build.VERSION.SDK_INT >= 30) appearance = root.windowInsetsController?.systemBarsAppearance ?: 0 }
            assertEquals(
                "dark theme $dark: dark icons on the light picker, light icons on the dark one",
                if (dark) 0 else lightBars, appearance and lightBars
            )
        }
    }

    // ------------------------------------------------------------------------------------- the two deck fields

    /**
     * A deck field as a screen shows it: the test rule's own content, inside the safe area (as the app's screens pad
     * for the system bars). The fields are Material dropdown menus, in their own popup window.
     */
    private fun showField(content: @Composable () -> Unit) {
        compose.setContent {
            YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) { content() }
            }
        }
        compose.waitForIdle()
    }

    private fun describe(what: String, node: SemanticsNode): String {
        val box = onScreen(node)
        return "$what ${dp(box.top)}–${dp(box.bottom)} dp on screen, ${dp(node.boundsInRoot.height)} of ${dp(box.height)} dp shown"
    }

    /**
     * Opens a deck field's menu with [open], scrolls it to [lastLabel] and checks that item: displayed, shown whole, and
     * above the navigation bar on screen. Logs the field, the menu and its first item, so a menu that did not open to a
     * usable size is visible as such.
     */
    private fun assertLastMenuItemClears(open: String, firstLabel: String, lastLabel: String, what: String) {
        val field = node(hasText(open))
        compose.onNodeWithText(open).performClick()
        compose.waitForIdle()
        val menu = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(lastLabel))).fetchSemanticsNode()
        metric("$what, opened: ${describe("field", field)}; ${describe("menu", menu)}; ${describe("first item", node(hasText(firstLabel)))}")
        compose.onNodeWithText(lastLabel).performScrollTo()
        compose.waitForIdle()
        val item = node(hasText(lastLabel))
        val box = onScreen(item)
        metric(
            "$what, scrolled to the end: ${describe("menu", compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(lastLabel))).fetchSemanticsNode())}; " +
                "${describe("last item", item)}; navigation bar top ${dp(navigationBarTop())} dp"
        )
        compose.onNodeWithText(lastLabel).assertIsDisplayed()
        assertTrue("$what: the last deck is shown whole", fullyShown(item))
        assertTrue("$what: the last deck ends at ${dp(box.bottom)} dp, below the navigation bar", box.bottom <= navigationBarTop() + 1f)
    }

    @Test
    fun theCardEditorsDeckFieldShowsItsLastDeckAboveTheNavigationBar() {
        val decks = (1..60).map { DeckEntity(id = it.toLong(), name = "Deck %02d".format(it), createdAt = it.toLong(), languagePairId = 1) }
        var selected = -1L
        showField { DeckSelector(decks = decks, selectedId = -1L, onSelect = { selected = it }) }
        assertLastMenuItemClears(open = "Select a deck", firstLabel = "Deck 01", lastLabel = "Deck 60", what = "card editor deck field")
        compose.onNodeWithText("Deck 60").performClick()
        assertEquals(60L, selected)
    }

    @Test
    fun quickLookupsDeckFieldShowsItsLastDeckAboveTheNavigationBar() {
        val state = WordLookupUiState(
            groups = listOf(
                LookupDeckGroup(1, "Workspace A", WorkspaceMode.LANGUAGE, (1..40).map { DeckOption(it.toLong(), "Deck %02d".format(it)) }),
                LookupDeckGroup(2, "Workspace B", WorkspaceMode.GENERAL, (41..60).map { DeckOption(it.toLong(), "Item %02d".format(it - 40)) })
            ),
            selectedDeckId = 1L
        )
        var selected = -1L
        showField { GroupedDeckPicker(state, onSelect = { selected = it }) }
        assertLastMenuItemClears(open = "Workspace A › Deck 01", firstLabel = "Deck 02", lastLabel = "Item 20", what = "Quick Lookup deck field")
        compose.onNodeWithText("Item 20").performClick()
        assertEquals(60L, selected)
    }
}
