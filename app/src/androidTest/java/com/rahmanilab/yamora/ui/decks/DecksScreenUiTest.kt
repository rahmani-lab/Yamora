package com.rahmanilab.yamora.ui.decks

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4b: the recursive Decks list ([DecksContent]) on a device — interactions, semantics, touch targets, RTL and large
 * fonts. The state comes from the real presentation model over fixed samples ([DecksSamples]); expanding is wired the
 * way [DecksViewModel] wires it (a toggle recomputes the rows).
 */
@RunWith(AndroidJUnit4::class)
class DecksScreenUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val opened = ArrayList<Long>()
    private val studied = ArrayList<Long>()
    private val focused = ArrayList<Long>()

    /** Shows [c] with the given expansion, font scale and direction; toggles update the expansion. */
    private fun show(
        c: DecksSamples.Collection,
        expanded: Set<String> = emptySet(),
        fontScale: Float = 1f,
        rtl: Boolean = false,
        remainingNew: Int? = 20
    ) {
        var ids by mutableStateOf(expanded.map { c.id(it) }.toSet())
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                    val state = decksReadyState(
                        c.model, 0, ids, FontClass.of(fontScale), "Persian → English", com.rahmanilab.yamora.domain.model.WorkspaceMode.LANGUAGE,
                        c.eligibleToday(remainingNew), 20, remainingNew
                    )
                    DecksContent(
                        state = state,
                        actions = DeckRowActions(
                            onToggle = { id -> ids = if (id in ids) ids - id else ids + id },
                            onOpenCards = { opened += it },
                            onOpenFocus = { focused += it },
                            onStudy = { studied += it },
                            onEdit = {}, onAddSubDeck = {}, onExport = {}, onDelete = {}
                        ),
                        onNewDeck = {}, onExpandAll = {}, onCollapseAll = {}
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun row(c: DecksSamples.Collection, name: String) = compose.onNodeWithTag("deck-open-${c.id(name)}")

    private fun toggle(c: DecksSamples.Collection, name: String) = compose.onNodeWithTag("deck-toggle-${c.id(name)}")

    /**
     * B2.4c (decision P-1): the chevron expands and collapses in place; the name of a deck with sub-decks opens its
     * focused view; a leaf still opens its card list (D3).
     */
    @Test
    fun theChevronExpandsTheNameOpensTheFocusedViewAndALeafOpensItsCards() {
        val c = DecksSamples.nested
        show(c)
        compose.onNodeWithText("Unit 1").assertDoesNotExist()

        toggle(c, "Go for it! B1").assert(hasStateDescription("Collapsed"))
            .assert(hasContentDescription("Expand Go for it! B1"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .performClick()
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Unit 1"))
        toggle(c, "Go for it! B1").assert(hasStateDescription("Expanded")).assert(hasContentDescription("Collapse Go for it! B1"))
        toggle(c, "Unit 1").performClick() // a sub-deck with sub-decks: its chevron expands it too
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Vocabulary"))
        row(c, "Vocabulary").performClick() // a leaf: opens its card list (D3)
        assertEquals(listOf(c.id("Vocabulary")), opened)
        assertTrue("expanding opened nothing", focused.isEmpty())

        // The name of a deck with sub-decks opens its focused view, at any level, and expands nothing.
        row(c, "Unit 1").assert(clickLabel("Open deck")).performClick()
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Go for it! B1"))
        row(c, "Go for it! B1").performClick()
        assertEquals(listOf(c.id("Unit 1"), c.id("Go for it! B1")), focused)
        row(c, "Vocabulary").assert(clickLabel("Open cards"))

        // Collapsing hides the whole subtree again.
        toggle(c, "Go for it! B1").performClick()
        compose.onNodeWithText("Vocabulary").assertDoesNotExist()
        assertEquals(1, opened.size)
    }

    private fun clickLabel(label: String) = androidx.compose.ui.test.SemanticsMatcher("click label is $label") {
        androidx.compose.ui.semantics.SemanticsActions.OnClick in it.config &&
            it.config[androidx.compose.ui.semantics.SemanticsActions.OnClick].label == label
    }

    @Test
    fun studyIsASeparateLabelledTargetAndIsDisabledOnlyWhenTheQueueWouldBeEmpty() {
        val c = DecksSamples.eligibility
        show(c, expanded = setOf("Cards and sub-decks"))
        val parent = c.id("Cards and sub-decks")
        compose.onNodeWithTag("decks-list").performScrollToKey(parent)
        compose.onNodeWithTag("deck-study-$parent")
            .assert(hasContentDescription("Study Cards and sub-decks and its 2 sub-decks"))
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(parent), studied)
        assertTrue(opened.isEmpty())

        compose.onNodeWithTag("deck-more-$parent").assertHeightIsAtLeast(48.dp).assertHasClickAction()
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Part A"))
        row(c, "Part A").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Empty deck"))
        compose.onNodeWithTag("deck-study-${c.id("Empty deck")}").assertIsNotEnabled()
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Fully learned"))
        compose.onNodeWithTag("deck-study-${c.id("Fully learned")}").assertIsNotEnabled()
    }

    @Test
    fun withTheDailyAllowanceUsedUpOnlyNewCardsAreNotStudiable() {
        val c = DecksSamples.simple
        show(c, remainingNew = 0)
        compose.onNodeWithTag("deck-study-${c.id("Numbers and time")}").assertIsNotEnabled() // new cards only
        compose.onNodeWithTag("deck-study-${c.id("Verbs")}").assertIsEnabled() // due cards
    }

    @Test
    fun rowsSpellOutMarkersCountsAndIndicators() {
        val c = DecksSamples.eligibility
        show(c, expanded = setOf("Partly excluded"))
        // Rows below the fold are composed only once scrolled to.
        fun scrollTo(name: String) = compose.onNodeWithTag("decks-list").performScrollToKey(c.id(name))
        scrollTo("Cards and sub-decks")
        row(c, "Cards and sub-decks").assert(
            hasContentDescription("Cards and sub-decks; level 1; 14 cards in this deck, 2 sub-decks; 50 cards in total", substring = true)
        )
        scrollTo("Out of daily review")
        row(c, "Out of daily review").assert(hasContentDescription("Not in daily review", substring = true))
        scrollTo("Partly excluded")
        row(c, "Partly excluded").assert(hasContentDescription("Partly in daily review", substring = true))
        scrollTo("Included part")
        row(c, "Included part").assert(hasContentDescription("level 2", substring = true))
        scrollTo("Excluded part")
        compose.onNodeWithTag("deck-open-${c.id("Excluded part")}").assert(hasContentDescription("Not in daily review", substring = true))
    }

    @Test
    fun noFloatingActionButtonAndNewDeckIsInTheTopBar() {
        show(DecksSamples.simple)
        compose.onNodeWithTag("decks-new").assertHasClickAction()
        compose.onAllNodesWithText("New deck", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun anEmptyWorkspaceHasOneNewDeckAction() {
        show(DecksSamples.empty)
        compose.onNodeWithTag("decks-new").assertDoesNotExist()
        compose.onAllNodesWithText("New deck", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun theOverviewShowsTodaysFiguresFromTheSession() {
        val c = DecksSamples.eligibility
        show(c)
        val today = c.eligibleToday(20)!!
        compose.onNodeWithTag("decks-today", useUnmergedTree = false)
            .assert(androidx.compose.ui.test.hasText("${today.due} due", substring = true))
        compose.onNodeWithText("2 decks not in daily review", substring = true).assertExists()
    }

    @Test
    fun atTwoHundredPercentEveryActionStaysReachableAndSubDeckStudyIsIconOnly() {
        val c = DecksSamples.nested
        show(c, expanded = setOf("Go for it! B1"), fontScale = 2f)
        compose.onNodeWithTag("decks-new").assertHasClickAction()
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Unit 2"))
        compose.onNodeWithTag("deck-study-${c.id("Unit 2")}").assertHeightIsAtLeast(48.dp)
        // One inline level at ≥ 130 %: Unit 1 (level 1, with sub-decks) carries the drill-in chevron, and its name
        // opens its focused view (B2.4c), where its sub-decks are reachable.
        row(c, "Unit 1").assert(hasStateDescription("Has deeper sub-decks")).assert(clickLabel("Open deck")).performClick()
        assertEquals(listOf(c.id("Unit 1")), focused)
        // No "Study" label anywhere at this size: every Study button is the icon in its 48 dp target.
        compose.onAllNodesWithText("Study", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun inRtlTheRowIsMirrored() {
        val c = DecksSamples.nestedFa
        show(c, rtl = true)
        val id = c.id("Go for it! B1")
        val open = compose.onNodeWithTag("deck-open-$id").getUnclippedBoundsInRoot()
        val study = compose.onNodeWithTag("deck-study-$id").getUnclippedBoundsInRoot()
        // Name and lead slot on the right, Study and More on the left.
        assertTrue("study ${study.left} should be left of the name ${open.left}", study.right <= open.left)
    }

    /**
     * B2.4c-UX-01 (device acceptance): on the list, the blue drill-in mark is a 48 dp target that opens the deck's focused
     * view, as its name does, at normal and large font; it does not expand the deck inline (the limit holds).
     */
    @Test
    fun theDrillInMarkOpensTheFocusedViewOnTheList() {
        val c = DecksSamples.deep
        show(c, expanded = setOf("University", "Artificial intelligence", "Mathematics"))
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Linear algebra"))
        compose.onNodeWithTag("deck-drill-${c.id("Linear algebra")}")
            .assert(hasContentDescription("Open Linear algebra"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(c.id("Linear algebra")), focused)
        assertTrue("the mark opens no card list", opened.isEmpty())
        compose.onNodeWithText("Spectral theory").assertDoesNotExist()
    }

    @Test
    fun theDrillInMarkOpensTheFocusedViewAtLargeFont() {
        val c = DecksSamples.deep
        show(c, expanded = setOf("University"), fontScale = 1.3f) // one inline level: Artificial intelligence is drill-in
        compose.onNodeWithTag("decks-list").performScrollToKey(c.id("Artificial intelligence"))
        compose.onNodeWithTag("deck-drill-${c.id("Artificial intelligence")}").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(c.id("Artificial intelligence")), focused)
        compose.onNodeWithText("Mathematics").assertDoesNotExist()
    }
}
