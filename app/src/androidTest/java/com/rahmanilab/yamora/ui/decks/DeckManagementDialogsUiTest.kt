package com.rahmanilab.yamora.ui.decks

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.data.repository.ChildDestination
import com.rahmanilab.yamora.data.repository.DeckDeletionPreview
import com.rahmanilab.yamora.data.repository.DeletedDeck
import com.rahmanilab.yamora.data.repository.DeletionKind
import com.rahmanilab.yamora.data.repository.DirectCards
import com.rahmanilab.yamora.data.repository.MovePreview
import com.rahmanilab.yamora.data.repository.Reparent
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex
import com.rahmanilab.yamora.domain.hierarchy.DeckDestinations
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.ui.theme.YamoraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B2.5b: the management dialogs on a device — the delete dialog's explicit choices (nothing preselected, Delete
 * unavailable until the precise preview exists, every option an accessible radio button of at least 48 dp), the
 * destination picker (search, paths, Top level, only valid destinations) and the move confirmation; in RTL and in the
 * dark theme too.
 */
@RunWith(AndroidJUnit4::class)
class DeckManagementDialogsUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun themed(rtl: Boolean = false, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                YamoraTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, palette = BrandPalette.INDIGO_MIST) { content() }
            }
        }
        compose.waitForIdle()
    }

    private val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private val base = DeletionChoices(
        deckId = 2, name = "Unit 1", parentName = "Book", subDeckCount = 3, subDeckCardCount = 12, childCount = 2,
        ownCardCount = 4, deleteAllAvailable = true, keepAvailable = true
    )

    private fun preview(children: ChildDestination?, kind: DeletionKind) = DeckDeletionPreview(
        kind = kind, deckId = 2, workspaceId = 1, directCards = DirectCards.Delete, childDestination = children, generation = 0,
        deletedDecks = listOf(DeletedDeck(2, 1, 1)), deletedCardIds = listOf(1, 2, 3, 4), movedCardIds = emptyList(),
        destinationDeckId = null, reparented = listOf(Reparent(3, 2, 1), Reparent(4, 2, 1)),
        directCardCount = 4, descendantDeckCount = 3, descendantCardCount = 12
    )

    @Test
    fun nothingIsPreselectedAndDeleteIsUnavailableUntilEveryChoiceHasItsPreview() {
        var choices by mutableStateOf(base)
        val picked = ArrayList<ChildChoice>()
        var confirmed: DeckDeletionPreview? = null
        themed {
            DeckDeletionChoicesDialog(
                choices = choices,
                onChildren = { picked += it; choices = choices.copy(children = it) },
                onPickChildDeck = {},
                onCards = { choices = choices.copy(cards = it) },
                onPickCardDeck = {},
                onConfirm = { confirmed = it },
                onDismiss = {}
            )
        }
        compose.onNodeWithTag("delete-contents").assert(hasText("“Unit 1” contains 3 sub-decks with 12 cards. It also has 4 cards of its own.", substring = false))
        for (tag in listOf("delete-choice-parent", "delete-choice-top", "delete-choice-deck", "delete-choice-all")) {
            compose.onNodeWithTag(tag).assert(radio).assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("delete-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("delete-cards-move").assertDoesNotExist()

        compose.onNodeWithTag("delete-choice-parent").performClick()
        assertEquals(listOf<ChildChoice>(ChildChoice.ToParent), picked)
        compose.onNodeWithTag("delete-choice-parent").assertIsSelected()
        compose.onNodeWithText("Move them to “Book”").assertIsDisplayed()
        // Keeping them asks about the own cards; still nothing to confirm.
        compose.onNodeWithTag("delete-cards-move").assert(radio).assertIsNotSelected()
        compose.onNodeWithTag("delete-cards-delete").assert(radio).assertIsNotSelected().performClick()
        compose.onNodeWithTag("delete-confirm").assertIsNotEnabled()

        // The preview arrives: its summary is shown and Delete carries out exactly it.
        val p = preview(ChildDestination.DeletedDecksParent, DeletionKind.KEEP_DESCENDANTS)
        choices = choices.copy(preview = p)
        compose.onNodeWithTag("delete-summary").assertIsDisplayed()
        compose.onNodeWithTag("delete-confirm").assertIsEnabled().performClick()
        assertEquals(p, confirmed)
    }

    @Test
    fun aProblemIsAnnouncedAndBlocksTheConfirmation() {
        themed {
            DeckDeletionChoicesDialog(
                choices = base.copy(
                    children = ChildChoice.ToDeck(9, listOf("Gone")), cards = CardChoice.Delete,
                    problem = ChoiceProblem.CHILD_DESTINATION
                ),
                onChildren = {}, onPickChildDeck = {}, onCards = {}, onPickCardDeck = {}, onConfirm = {}, onDismiss = {}
            )
        }
        compose.onNodeWithTag("delete-problem").assertIsDisplayed()
        compose.onNodeWithTag("delete-choice-deck").assertIsSelected().assert(hasText("Move them to Gone"))
        compose.onNodeWithTag("delete-confirm").assertIsNotEnabled()
    }

    @Test
    fun aTopLevelDeckIsNotOfferedItsParentAndDeletingEverythingSaysWhatGoes() {
        var choices by mutableStateOf(base.copy(parentName = null, children = ChildChoice.DeleteAll))
        themed(dark = true) {
            DeckDeletionChoicesDialog(choices, {}, {}, {}, {}, {}, {})
        }
        compose.onNodeWithTag("delete-choice-parent").assertDoesNotExist()
        compose.onNodeWithTag("delete-choice-all").assertIsSelected()
        compose.onNodeWithTag("delete-cards-move").assertDoesNotExist()
        choices = choices.copy(preview = preview(null, DeletionKind.SUBTREE).copy(deletedDecks = (2L..5L).map { DeletedDeck(it, 1, 1) }, deletedCardIds = (1L..16L).toList(), reparented = emptyList()))
        compose.onNodeWithTag("delete-summary").assert(hasText("Will be permanently deleted: 4 decks and 16 cards."))
    }

    // --------------------------------------------------------------------------------------------- the picker

    private fun record(id: Long, name: String, parent: Long? = null) = DeckRecord(id, parent, 1, name, 100 - id)

    private val forest = DeckForest.build(
        listOf(
            record(1, "Languages"), record(2, "Spanish", 1), record(3, "Verbs", 2), record(4, "Nouns", 2),
            record(5, "French", 1), record(6, "Verbs", 5), record(7, "Inbox")
        )
    )

    private fun movePicker(deckId: Long): DeckPickerUi {
        val parent = forest.parentOf(deckId)
        return DeckPickerUi(
            PickerPurpose.MOVE, deckId, forest.record(deckId)!!.name, DeckSearchIndex.build(forest, 1),
            DeckDestinations.outsideSubtree(forest, 1, deckId).filter { it != parent }.toLongArray(),
            allowTopLevel = parent != null, currentParentId = parent
        )
    }

    @Test
    fun thePickerListsValidDestinationsWithPathsAndSearchesThem() {
        val picks = ArrayList<DeckPick>()
        themed { DeckPickerDialog(movePicker(2), onPick = { picks += it }, onDismiss = {}) }
        compose.onNodeWithTag("picker-current").assert(hasText("Now in: Languages"))
        compose.onNodeWithTag("picker-top-level").assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag("picker-deck-2").assertDoesNotExist() // itself
        compose.onNodeWithTag("picker-deck-3").assertDoesNotExist() // its sub-deck
        compose.onNodeWithTag("picker-deck-1").assertDoesNotExist() // its current parent
        compose.onNodeWithTag("picker-deck-6").assertIsDisplayed()
        compose.onNodeWithTag("picker-search").performTextInput("verbs")
        // Searched after a short pause: Inbox, which does not match, leaves the list.
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("picker-deck-7")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("picker-deck-6").assert(hasText("Languages › French", substring = true))
        compose.onNodeWithTag("picker-top-level").assertDoesNotExist()
        compose.onNodeWithTag("picker-deck-6").performClick()
        assertEquals(listOf<DeckPick>(DeckPick.Deck(6)), picks)
    }

    @Test
    fun thePickerIsMirroredInRightToLeft() {
        themed(rtl = true) { DeckPickerDialog(movePicker(3), onPick = {}, onDismiss = {}) }
        val close = compose.onNodeWithTag("picker-close").getUnclippedBoundsInRoot()
        val search = compose.onNodeWithTag("picker-search").getUnclippedBoundsInRoot()
        assertTrue("RTL: the close button is at the right (${close.left} vs ${search.left})", close.left > search.left)
    }

    @Test
    fun theMoveConfirmationSaysWhereAndWhatMovesWithIt() {
        val m = DeckMoveUi(
            name = "Spanish",
            preview = MovePreview(2, 1, fromParentId = 1, toParentId = 7, subtreeDeckIds = listOf(2, 3, 4), cardCount = 30, generation = 0),
            destination = listOf("Inbox"),
            nameTaken = true
        )
        var confirmed = false
        themed { DeckMoveDialog(m, onConfirm = { confirmed = true }, onDismiss = {}) }
        compose.onNodeWithTag("move-destination").assert(hasText("“Spanish” will be moved into Inbox."))
        compose.onNodeWithTag("move-contents").assert(hasText("2 sub-decks", substring = true)).assert(hasText("30 cards", substring = true))
        compose.onNodeWithTag("move-name-taken").assertIsDisplayed()
        compose.onNodeWithTag("move-confirm").performClick()
        assertTrue(confirmed)
    }
}
