package com.rahmanilab.yamora.ui.decks

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.ui.decks.tree.DeckRowUi
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.4d: the Decks list's search mode ([DecksContent] with a search text) on a device — the field and its actions, the
 * status line (hint, count, no match; a polite live region), result rows (highlight, path, ordinal, figures), opening a
 * result, the full path, "Show more", the results' scroll position across saved-state restoration, 48 dp targets, RTL
 * and 200 %. States are built by the real index and presentation over fixed samples ([DecksSamples]).
 */
@RunWith(AndroidJUnit4::class)
class DeckSearchScreenUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val queries = ArrayList<String>()
    private val opened = ArrayList<DeckRowUi>()
    private var closed = 0
    private var more = 0
    private val acted = ArrayList<Pair<String, Long>>()

    private fun actions(c: DecksSamples.Collection) = DeckSearchActions(
        onOpenSearch = {},
        onQueryChange = { queries += it },
        onClose = { closed++ },
        onShowMore = { more++ },
        onOpenResult = { opened += it },
        fullPath = { c.fullPath(it) },
        // M2 (row 11): a result's More menu with the list's actions.
        rowActions = DeckRowActions(
            onToggle = {}, onOpenCards = { acted += "cards" to it }, onOpenFocus = {}, onStudy = {},
            onEdit = { acted += "edit" to it }, onAddSubDeck = { acted += "add" to it }, onExport = {},
            onDelete = { acted += "delete" to it }, onMove = { acted += "move" to it },
            onStudyOnly = { acted += "study-only" to it }, onReorganize = { acted += "reorganize" to it }
        )
    )

    @Composable
    private fun Content(c: DecksSamples.Collection, text: String, state: DecksUiState, fontScale: Float, rtl: Boolean) {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, fontScale),
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            YamoraTheme(themeMode = ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) {
                DecksContent(
                    state = state,
                    actions = DeckRowActions({}, {}, {}, {}, {}, {}, {}, {}),
                    onNewDeck = {}, onExpandAll = {}, onCollapseAll = {},
                    searchText = text,
                    search = actions(c),
                    resultsState = rememberLazyListState()
                )
            }
        }
    }

    private fun show(c: DecksSamples.Collection, text: String, pages: Int = 1, fontScale: Float = 1f, rtl: Boolean = false) {
        val state = c.searchState(text, pages, FontClass.of(fontScale))
        compose.setContent { Content(c, text, state, fontScale, rtl) }
        compose.waitForIdle()
    }

    private fun result(c: DecksSamples.Collection, text: String, name: String): DeckSearchRowUi =
        c.searchState(text).search!!.rows.first { it.row.name == name }

    @Test
    fun theFieldItsActionsAndTheCount() {
        val c = DecksSamples.searchable
        show(c, "vocab")
        compose.onNodeWithTag("search-field").assert(hasText("vocab"))
        compose.onNodeWithTag("search-status").assertTextEquals("5 decks found")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithTag("search-clear").assert(hasContentDescription("Clear search"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf(""), queries)
        compose.onNodeWithTag("search-close").assert(hasContentDescription("Close search"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun resultsShowPathsOrdinalsHighlightsAndFigures() {
        val c = DecksSamples.searchable
        show(c, "vocab")
        val eigen = result(c, "vocab", "Eigen vocabulary")
        compose.onNodeWithTag("search-path-${eigen.deckId}", useUnmergedTree = true)
            .assertTextEquals("University › … › Linear algebra › Spectral theory")
        // Identical names under different parents: different paths. Identical siblings: "1 of 2" and "2 of 2".
        val rows = c.searchState("vocab").search!!.rows.filter { it.row.name == "Vocabulary" }
        val paths = rows.map { r -> r.path }
        assertTrue(paths.contains(listOf("Go for it! B1", "Unit 1")) && paths.contains(listOf("Go for it! B1", "Unit 2")))
        compose.onNodeWithText("1 of 2", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("2 of 2", substring = true, useUnmergedTree = true).assertExists()
        // The match is emphasised on the original text.
        val text = compose.onNode(hasText("Eigen vocabulary"), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].first()
        assertTrue(text.spanStyles.any { it.start == 6 && it.end == 11 && it.item.fontWeight == FontWeight.Bold })
        // Figures as on the list, and the daily-review indicator.
        compose.onNodeWithText("Not in daily review", useUnmergedTree = true).assertExists()
    }

    @Test
    fun openingAResultFollowsTheB24cRuleAndALongPressShowsTheWholePath() {
        val c = DecksSamples.searchable
        show(c, "vocab")
        val eigen = result(c, "vocab", "Eigen vocabulary")
        compose.onNodeWithTag("search-result-${eigen.deckId}").assertHeightIsAtLeast(56.dp).assertHasClickAction().performClick()
        assertEquals(listOf(eigen.deckId), opened.map { it.deckId })
        assertTrue("a leaf: its card list", !opened.single().hasChildren)
        compose.onNodeWithTag("search-result-${eigen.deckId}").performTouchInput { longClick() }
        compose.onNodeWithTag("search-full-path")
            .assertTextEquals("University › Artificial intelligence › Mathematics › Linear algebra › Spectral theory › Eigen vocabulary")
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithTag("search-full-path").assertDoesNotExist()
    }

    @Test
    fun aParentResultOpensAsAParent() {
        val c = DecksSamples.searchable
        show(c, "unit")
        val unit2 = result(c, "unit", "Unit 2")
        compose.onNodeWithTag("search-result-${unit2.deckId}").performClick()
        assertTrue("a deck with sub-decks: its focused view", opened.single().hasChildren)
    }

    /** Until the results of the current dataset are ready (e.g. right after a restore), a loading bar and nothing to open. */
    @Test
    fun resultsNotReadyShowALoadingBarAndNothingToOpen() {
        val c = DecksSamples.searchable
        val state = c.searchState("vocab").copy(search = null)
        compose.setContent { Content(c, "vocab", state, 1f, false) }
        compose.waitForIdle()
        compose.onNodeWithTag("search-loading").assertIsDisplayed()
        compose.onNodeWithTag("search-status").assertTextEquals("")
        assertTrue(compose.onAllNodesWithText("Vocabulary", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(opened.isEmpty())
    }

    @Test
    fun noMatchAndBlankQueries() {
        show(DecksSamples.searchable, "zzz")
        compose.onNodeWithTag("search-status").assertTextEquals("No decks match “zzz”")
    }

    @Test
    fun aBlankQueryShowsTheHintAndNoRows() {
        show(DecksSamples.searchable, "")
        compose.onNodeWithTag("search-status").assertTextEquals("Type part of a deck name or its path")
        compose.onAllNodesWithText("Vocabulary").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun moreThan200MatchesOfferShowMore() {
        val c = DecksSamples.lessons
        show(c, "lesson")
        compose.onNodeWithTag("search-status").assertTextEquals("251 decks found")
        compose.onNodeWithTag("search-results").performScrollToKey("more")
        compose.onNodeWithTag("search-show-more").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, more)
    }

    @Test
    fun theResultsKeepTheirScrollPositionAcrossSavedStateRestoration() {
        val c = DecksSamples.lessons
        val state = c.searchState("lesson", pages = 2)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content(c, "lesson", state, 1f, false) }
        val target = c.id("Lesson 150")
        compose.onNodeWithTag("search-results").performScrollToKey(target)
        compose.onNodeWithTag("search-result-$target").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithTag("search-result-$target").assertIsDisplayed()
    }

    @Test
    fun rightToLeftWithPersianForms() {
        val c = DecksSamples.searchableFa
        show(c, "کتاب فارسی", rtl = true) // Arabic forms in the names, Persian in the query
        compose.onNodeWithTag("search-status").assertTextEquals("1 deck found")
        val close = compose.onNodeWithTag("search-close").getUnclippedBoundsInRoot()
        val field = compose.onNodeWithTag("search-field").getUnclippedBoundsInRoot()
        assertTrue("RTL: close on the right of the field", close.left > field.left)
    }

    @Test
    fun identicalPersianSiblingsAreNumbered() {
        val c = DecksSamples.searchableFa
        show(c, "واژگان", rtl = true)
        compose.onNodeWithTag("search-status").assertTextEquals("2 decks found")
        compose.onNodeWithText("1 of 2", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun at200PercentTheTargetsStayUsable() {
        val c = DecksSamples.searchable
        show(c, "vocab", fontScale = 2f)
        compose.onNodeWithTag("search-close").assertHeightIsAtLeast(48.dp)
        val eigen = result(c, "vocab", "Eigen vocabulary")
        compose.onNodeWithTag("search-results").performScrollToKey(eigen.deckId)
        compose.onNodeWithTag("search-result-${eigen.deckId}").assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(eigen.deckId, opened.single().deckId)
    }

    /**
     * M2 (row 11): every result has a More button (48 dp, "More options for …") with the list's actions: edit, add a
     * sub-deck, move, delete, merge or group, and (a mixed deck) study its own cards. Each goes to the screen, which
     * guards it like a tap on the result (DecksScreen: canOpenSearchResult).
     */
    @Test
    fun aResultsMoreMenuOffersTheListsActions() {
        val c = DecksSamples.searchable
        show(c, "vocab")
        val id = c.id("Eigen vocabulary")
        compose.onNodeWithTag("deck-more-$id")
            .assert(hasContentDescription("More options for Eigen vocabulary"))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .performClick()
        for (label in listOf("Edit", "Add sub-deck", "Move to…", "Merge or group…", "Delete")) {
            compose.onNodeWithText(label).assertExists()
        }
        compose.onNodeWithTag("deck-move-$id").performClick()
        compose.onNodeWithTag("deck-more-$id").performClick()
        compose.onNodeWithTag("deck-reorganize-$id").performClick()
        assertEquals(listOf("move" to id, "reorganize" to id), acted)
        assertTrue("the menu does not open the result", opened.isEmpty())
    }
}
