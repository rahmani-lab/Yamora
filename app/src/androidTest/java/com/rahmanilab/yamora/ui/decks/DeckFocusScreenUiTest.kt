package com.rahmanilab.yamora.ui.decks

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * B2.4c: a deck's focused view ([DeckFocusContent]) on a device — the breadcrumb (every level reachable, the middle
 * collapsed into "…"), one level up, the deck's own cards, its sub-decks' rows, the menus, 48 dp targets, RTL and large
 * fonts. The state comes from the real presentation model over fixed samples ([DecksSamples]).
 */
@RunWith(AndroidJUnit4::class)
class DeckFocusScreenUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val opened = ArrayList<Long>()
    private val focused = ArrayList<Long>()
    private val studied = ArrayList<Long>()
    private val subDeckAdded = ArrayList<Long>()
    private val moved = ArrayList<Long>()
    private var ups = 0
    private var toList = 0

    private fun show(c: DecksSamples.Collection, deck: String, fontScale: Float = 1f, rtl: Boolean = false, expanded: Set<String> = emptySet()) {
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
                        c.eligibleToday(20), 20, 20, focusDeckId = c.id(deck)
                    )
                    DeckFocusContent(
                        state = state,
                        actions = DeckRowActions(
                            onToggle = { id -> ids = if (id in ids) ids - id else ids + id },
                            onOpenCards = { opened += it },
                            onOpenFocus = { focused += it },
                            onStudy = { studied += it },
                            onEdit = {}, onAddSubDeck = { subDeckAdded += it }, onExport = {}, onDelete = {},
                            onMove = { moved += it }
                        ),
                        onUp = { ups++ },
                        onBackToList = { toList++ },
                        onExpandAll = {}, onCollapseAll = {}
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun aShortPathShowsEveryLevelAndEachOpensItsLevel() {
        val c = DecksSamples.nested
        show(c, "Unit 1")
        compose.onNodeWithTag("crumb-list").performScrollTo().assert(hasContentDescription("Back to all decks")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, toList)
        compose.onNodeWithTag("crumb-${c.id("Go for it! B1")}").performScrollTo()
            .assert(hasContentDescription("Go to Go for it! B1, level 1")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(c.id("Go for it! B1")), focused)
        compose.onNodeWithTag("crumb-hidden").assertDoesNotExist()
        // The deck itself is the last segment, not a link.
        compose.onNodeWithTag("crumb-${c.id("Unit 1")}").assertDoesNotExist()
    }

    @Test
    fun aDeepPathCollapsesItsMiddleAndTheMenuListsEveryHiddenLevelInOrder() {
        val c = DecksSamples.deep
        show(c, "Proofs") // University › Artificial intelligence › Mathematics › Linear algebra › Spectral theory › Eigenvalues › Proofs
        compose.onNodeWithTag("crumb-${c.id("University")}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("crumb-${c.id("Eigenvalues")}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("crumb-${c.id("Mathematics")}").assertDoesNotExist()
        compose.onNodeWithTag("crumb-hidden").performScrollTo().assert(hasContentDescription("Show 4 hidden levels"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        val hidden = listOf("Artificial intelligence", "Mathematics", "Linear algebra", "Spectral theory")
        val tops = hidden.map { compose.onNodeWithTag("crumb-${c.id(it)}").assertIsDisplayed().getUnclippedBoundsInRoot().top }
        assertEquals("hidden levels in path order", tops.sorted(), tops)
        compose.onNodeWithTag("crumb-${c.id("Linear algebra")}").performClick()
        assertEquals(listOf(c.id("Linear algebra")), focused)
    }

    @Test
    fun upGoesOneLevelAndTheHeaderStudiesTheWholeSubtree() {
        val c = DecksSamples.deep
        show(c, "Linear algebra")
        compose.onNodeWithTag("focus-up").assert(hasContentDescription("Up one level"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(1, ups)
        compose.onNodeWithTag("focus-header").assertIsDisplayed()
        compose.onNodeWithTag("deck-study-${c.id("Linear algebra")}").assertHasClickAction().performClick()
        assertEquals(listOf(c.id("Linear algebra")), studied)
    }

    @Test
    fun ownCardsOpenTheCardListAndSubDecksOpenTheirFocusedViewOrCards() {
        val c = DecksSamples.nested
        show(c, "Go for it! B1") // 12 cards of its own, three sub-decks
        compose.onNodeWithTag("focus-own-cards").assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(listOf(c.id("Go for it! B1")), opened)
        compose.onNodeWithTag("focus-list").performScrollToKey("sub-decks")
        compose.onNodeWithText("Sub-decks").assertIsDisplayed()
        compose.onNodeWithTag("focus-list").performScrollToKey(c.id("Unit 1"))
        compose.onNodeWithTag("deck-open-${c.id("Unit 1")}").performClick() // has sub-decks: its focused view
        assertEquals(listOf(c.id("Unit 1")), focused)
        compose.onNodeWithTag("focus-list").performScrollToKey(c.id("Unit 2"))
        compose.onNodeWithTag("deck-open-${c.id("Unit 2")}").performClick() // a leaf: its cards
        assertEquals(listOf(c.id("Go for it! B1"), c.id("Unit 2")), opened)
        // The chevron expands inline here too.
        compose.onNodeWithTag("deck-toggle-${c.id("Unit 1")}").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("focus-list").performScrollToKey(c.id("Vocabulary"))
        compose.onNodeWithText("Vocabulary").assertIsDisplayed()
    }

    @Test
    fun aDeckWithoutSubDecksSaysSo() {
        val c = DecksSamples.deep
        show(c, "Probability")
        compose.onNodeWithTag("focus-own-cards").assertIsDisplayed() // 30 cards of its own
        compose.onNodeWithTag("focus-list").performScrollToKey("no-sub-decks")
        compose.onNodeWithText("No sub-decks").assertIsDisplayed()
    }

    @Test
    fun aDeckWithoutCardsOfItsOwnHasNoCardsRow() {
        show(DecksSamples.nested, "Unit 1") // sub-decks only
        compose.onNodeWithTag("focus-own-cards").assertDoesNotExist()
    }

    @Test
    fun theMenusKeepCardsInThisDeckAndOfferAddSubDeckAndMoveOnEveryDeck() {
        val c = DecksSamples.nested
        show(c, "Go for it! B1")
        // The header of a top-level deck: Add sub-deck and Move to… are offered, as on the list.
        compose.onNodeWithTag("deck-more-${c.id("Go for it! B1")}").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Add sub-deck").performClick()
        assertEquals(listOf(c.id("Go for it! B1")), subDeckAdded)
        // A sub-deck's row: "Cards in this deck" (P-4), and since B2.5a "Add sub-deck" too (any depth, R1).
        compose.onNodeWithTag("focus-list").performScrollToKey(c.id("Unit 1"))
        compose.onNodeWithTag("deck-more-${c.id("Unit 1")}").performClick()
        // In the menu (the deck's own-cards row above carries the same words).
        val menuItem = compose.onNode(hasText("Cards in this deck") and hasAnyAncestor(isPopup()))
        menuItem.assertIsDisplayed()
        compose.onNodeWithTag("deck-add-sub-deck-${c.id("Unit 1")}").assertIsDisplayed()
        compose.onNodeWithTag("deck-move-${c.id("Unit 1")}").assertIsDisplayed()
        menuItem.performClick()
        assertEquals(listOf(c.id("Unit 1")), opened)
    }

    @Test
    fun aSubDecksHeaderOffersAddSubDeckAndMove() {
        val c = DecksSamples.nested
        show(c, "Unit 1")
        compose.onNodeWithTag("deck-more-${c.id("Unit 1")}").performClick()
        compose.onNodeWithText("Cards in this deck").assertIsDisplayed()
        compose.onNodeWithTag("deck-add-sub-deck-${c.id("Unit 1")}").assertIsDisplayed().performClick()
        assertEquals(listOf(c.id("Unit 1")), subDeckAdded)
        compose.onNodeWithTag("deck-more-${c.id("Unit 1")}").performClick()
        compose.onNodeWithTag("deck-move-${c.id("Unit 1")}").assert(hasText("Move to…")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(c.id("Unit 1")), moved)
    }

    @Test
    fun rightToLeftMirrorsTheBreadcrumbAndTheUpArrow() {
        val c = DecksSamples.nestedFa
        show(c, "واحد ۱", rtl = true)
        val list = compose.onNodeWithTag("crumb-list").getUnclippedBoundsInRoot()
        val parent = compose.onNodeWithTag("crumb-${c.id("Go for it! B1")}").getUnclippedBoundsInRoot()
        assertTrue("RTL: the list crumb is right of its child (${list.left} vs ${parent.left})", list.left > parent.left)
        val up = compose.onNodeWithTag("focus-up").getUnclippedBoundsInRoot()
        val header = compose.onNodeWithTag("focus-header").getUnclippedBoundsInRoot()
        assertTrue("RTL: Up is on the right", up.right > header.right - 64.dp)
    }

    @Test
    fun at200PercentEveryTargetStaysReachable() {
        val c = DecksSamples.deep
        show(c, "Proofs", fontScale = 2f)
        // The breadcrumb opens at its end: the deck itself is on screen even though the row is wider than the screen.
        compose.onNode(hasText("Proofs") and hasAnyAncestor(hasTestTag("focus-breadcrumb"))).assertIsDisplayed()
        compose.onNodeWithTag("focus-up").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("crumb-hidden").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription("Mathematics (3)").performClick()
        assertEquals(listOf(c.id("Mathematics")), focused)
        compose.onNodeWithTag("focus-list").performScrollToKey(c.id("Exercises"))
        compose.onNodeWithTag("deck-open-${c.id("Exercises")}").performClick()
        assertEquals(listOf(c.id("Exercises")), opened)
    }

    /**
     * M2 (R-8): inside a focused view, a deck below the indentation cap expands inline with its 48 dp chevron, and the
     * level it shows counts on from the focused deck's (the absolute level, as on the list and for TalkBack).
     */
    @Test
    fun aDeckBelowTheIndentationCapExpandsInlineInsideAFocusedView() {
        val c = DecksSamples.deep
        show(c, "Artificial intelligence", expanded = setOf("Mathematics", "Linear algebra", "Spectral theory"))
        val eigen = c.id("Eigenvalues")
        compose.onNodeWithTag("focus-list").performScrollToKey(eigen)
        compose.onNodeWithTag("deck-open-$eigen").assert(hasContentDescription("level 6", substring = true))
        compose.onNodeWithTag("deck-toggle-$eigen")
            .assert(hasContentDescription("Expand Eigenvalues"))
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .performClick()
        compose.onNodeWithTag("focus-list").performScrollToKey(c.id("Proofs"))
        compose.onNodeWithText("Proofs").assertExists()
        compose.onNodeWithTag("deck-depth-7", useUnmergedTree = true).assertExists()
        assertTrue("expanding opens nothing", focused.isEmpty() && opened.isEmpty())
        compose.onNodeWithTag("deck-drill-$eigen").assertDoesNotExist()
    }
}
