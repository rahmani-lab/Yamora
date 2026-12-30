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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
 * less the navigation-bar inset), or of the keyboard. The measurements are logged as `YamoraTestMetrics`.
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

    private fun bottomInset(view: View, type: Int): Int {
        var px = 0
        onMain { px = ViewCompat.getRootWindowInsets(view)?.getInsets(type)?.bottom ?: 0 }
        return px
    }

    /** The top of the navigation bar on screen, in pixels (the screen's bottom when there is none). */
    private fun navigationBarTop(): Int = screenHeightPx() - bottomInset(activity.window.decorView, WindowInsetsCompat.Type.navigationBars())

    /**
     * The root view of the one window the test opened over the activity: the picker's dialog, or a deck field's
     * dropdown popup. ([type] documents which; any window other than the activity's matches, so the lookup does not
     * depend on how a library chooses its window type.)
     */
    @Suppress("UNUSED_PARAMETER")
    private fun rootOfWindowType(type: Int): View {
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
        }
        return DeckPickerUi(
            purpose, deckId, forest.record(deckId)!!.name, DeckSearchIndex.build(forest, 1), candidates.toLongArray(),
            allowTopLevel = purpose == PickerPurpose.MOVE && parent != null, currentParentId = parent.takeIf { purpose == PickerPurpose.MOVE }
        )
    }

    /** Scrolls the picker to its end and checks its last row against [limitTop] (a screen position, in pixels). */
    private fun assertLastPickerRowClears(p: DeckPickerUi, limitTop: Int, what: String): Long {
        val last = p.candidates.last()
        assertEquals("the last destination in hierarchy order", 999L, last)
        compose.onNodeWithTag("picker-list").performScrollToKey(last)
        compose.waitForIdle()
        val root = rootOfWindowType(WindowManager.LayoutParams.TYPE_APPLICATION)
        val top = screenTopOf(root)
        val row = node(hasTestTag("picker-deck-$last")).boundsInWindow
        val list = node(hasTestTag("picker-list")).boundsInWindow
        val rowBottom = top + row.bottom
        metric(
            "$what: picker window ${root.height} px tall at y $top of a ${screenHeightPx()} px screen; the window's own " +
                "navigation-bar inset ${dp(bottomInset(root, WindowInsetsCompat.Type.navigationBars()))} dp; list bottom " +
                "${dp(top + list.bottom)} dp, last row bottom ${dp(rowBottom)} dp, limit ${dp(limitTop)} dp"
        )
        assertTrue(
            "$what: the last row ends at ${dp(rowBottom)} dp, below ${dp(limitTop)} dp (navigation bar or keyboard)",
            rowBottom <= limitTop + 1f
        )
        assertTrue("$what: the list ends above the navigation bar", top + list.bottom <= navigationBarTop() + 1f)
        assertTrue("$what: the last row has a height", row.height > 0f)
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
        val root = rootOfWindowType(WindowManager.LayoutParams.TYPE_APPLICATION)
        var ime = 0
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            ime = bottomInset(root, WindowInsetsCompat.Type.ime())
            if (ime > 0) break
            Thread.sleep(100)
        }
        assumeTrue("a soft keyboard is shown on this device", ime > 0)
        compose.waitForIdle()
        metric("keyboard ${dp(ime)} dp")
        assertLastPickerRowClears(p, screenTopOf(root) + root.height - ime, "keyboard open")
    }

    @Test
    fun thePickerWindowsBarIconsFollowTheAppsLightAndDarkTheme() {
        assumeTrue("the window's bar appearance is readable from API 30", Build.VERSION.SDK_INT >= 30)
        val lightBars = 0x8 or 0x10 // WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | APPEARANCE_LIGHT_NAVIGATION_BARS
        for (dark in listOf(false, true)) {
            show(dark = dark) { DeckPickerDialog(picker(PickerPurpose.MOVE, 101), onPick = {}, onDismiss = {}) }
            val root = rootOfWindowType(WindowManager.LayoutParams.TYPE_APPLICATION)
            var appearance = 0
            onMain { if (Build.VERSION.SDK_INT >= 30) appearance = root.windowInsetsController?.systemBarsAppearance ?: 0 }
            assertEquals(
                "dark theme $dark: dark icons on the light picker, light icons on the dark one",
                if (dark) 0 else lightBars, appearance and lightBars
            )
        }
    }

    // ------------------------------------------------------------------------------------- the two deck fields

    @Test
    fun theCardEditorsDeckFieldShowsItsLastDeckAboveTheNavigationBar() {
        val decks = (1..60).map { DeckEntity(id = it.toLong(), name = "Deck %02d".format(it), createdAt = it.toLong(), languagePairId = 1) }
        var selected = -1L
        show { DeckSelector(decks = decks, selectedId = -1L, onSelect = { selected = it }) }
        compose.onNodeWithText("Select a deck").performClick()
        compose.onNodeWithText("Deck 60").performScrollTo()
        compose.waitForIdle()
        val root = rootOfWindowType(WindowManager.LayoutParams.TYPE_APPLICATION_PANEL)
        val bottom = screenTopOf(root) + node(hasText("Deck 60")).boundsInWindow.bottom
        metric("card editor deck field: last deck bottom ${dp(bottom)} dp, navigation bar top ${dp(navigationBarTop())} dp")
        assertTrue("the last deck ends at ${dp(bottom)} dp, below the navigation bar", bottom <= navigationBarTop() + 1f)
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
        show { GroupedDeckPicker(state, onSelect = { selected = it }) }
        compose.onNodeWithText("Workspace A › Deck 01").performClick()
        compose.onNodeWithText("Item 20").performScrollTo()
        compose.waitForIdle()
        val root = rootOfWindowType(WindowManager.LayoutParams.TYPE_APPLICATION_PANEL)
        val bottom = screenTopOf(root) + node(hasText("Item 20")).boundsInWindow.bottom
        metric("Quick Lookup deck field: last deck bottom ${dp(bottom)} dp, navigation bar top ${dp(navigationBarTop())} dp")
        assertTrue("the last deck ends at ${dp(bottom)} dp, below the navigation bar", bottom <= navigationBarTop() + 1f)
        compose.onNodeWithText("Item 20").performClick()
        assertEquals(60L, selected)
    }
}
