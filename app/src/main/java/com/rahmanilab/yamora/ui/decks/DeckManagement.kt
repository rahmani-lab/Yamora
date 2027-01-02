package com.rahmanilab.yamora.ui.decks

import com.rahmanilab.yamora.data.repository.DeckDeletionPreview
import com.rahmanilab.yamora.data.repository.MovePreview
import com.rahmanilab.yamora.domain.decks.DeckSearchIndex

/*
 * The Decks screen's management state (B2.5b): the destination picker, the move preview and the delete dialog's
 * choices. Built by DecksViewModel from the snapshot on screen; every operation is planned again, and confirmed, in
 * the repository (DeckOperations), which alone decides what may happen.
 */

/** What a destination picker is for. */
enum class PickerPurpose {
    /** Move to…: the new parent of a deck and its subtree. */
    MOVE,

    /** The delete dialog: where the deleted deck's sub-decks go. */
    CHILDREN,

    /** The delete dialog: where the deleted deck's own cards go. */
    CARDS,

    /** Merge or Group (M2): where the new deck goes. */
    PLACE
}

/** A destination picked: the top level, or a deck. */
sealed interface DeckPick {
    data object TopLevel : DeckPick

    data class Deck(val deckId: Long) : DeckPick
}

/**
 * A searchable, path-labelled destination picker (B2.5b, R2 and R3). [candidates] are the valid destinations in
 * pre-order (from `DeckDestinations`); [index] (the workspace's search index) gives their names, paths and the search.
 * [currentParentId] is shown but not offered (moving there would change nothing).
 */
class DeckPickerUi(
    val purpose: PickerPurpose,
    /** The deck being moved or deleted. */
    val deckId: Long,
    val deckName: String,
    val index: DeckSearchIndex,
    val candidates: LongArray,
    /** Whether "Top level" is offered. */
    val allowTopLevel: Boolean,
    val currentParentId: Long?
) {
    private val allowed: Set<Long> = candidates.toHashSet()

    /** The destinations to list for [query]: every candidate for a blank query, else the matching ones, in pre-order. */
    fun shown(query: String): List<Long> =
        if (query.isBlank()) candidates.asList() else index.search(query).ids().filter { it in allowed }
}

/** The move preview to confirm (B2.5b, R2): "Move X, with its sub-decks and cards, to …". */
data class DeckMoveUi(
    val name: String,
    val preview: MovePreview,
    /** The new parent's full path, or null for the top level. */
    val destination: List<String>?,
    /** A deck with the same name is already there (both are kept; decision 1.7). */
    val nameTaken: Boolean
)

/** What happens to the sub-decks of a deck being deleted (B2.5b, R3). Never preselected. */
sealed interface ChildChoice {
    /** Delete them too, with all their cards. */
    data object DeleteAll : ChildChoice

    /** Under the deleted deck's parent. */
    data object ToParent : ChildChoice

    /** As independent top-level decks. */
    data object ToTopLevel : ChildChoice

    /** Under [deckId], whose full path is [path]. */
    data class ToDeck(val deckId: Long, val path: List<String>) : ChildChoice
}

/** What happens to the own cards of a deck being deleted while its sub-decks are kept (decision 1.3). Never preselected. */
sealed interface CardChoice {
    /** Moved to [deckId] (full path [path]), with their ids, schedules and history. */
    data class MoveTo(val deckId: Long, val path: List<String>) : CardChoice

    /** Deleted, with their learning history. */
    data object Delete : CardChoice
}

/** Why the choices made cannot be carried out as they stand. */
enum class ChoiceProblem {
    /** The destination chosen for the sub-decks is no longer valid (deleted, moved inside, or changed meanwhile). */
    CHILD_DESTINATION,

    /** The destination chosen for the own cards is no longer valid. */
    CARD_DESTINATION,

    /** Something else changed: the dialog cannot describe the deletion any more. */
    CHANGED
}

/**
 * The delete dialog for a deck **with sub-decks** (B2.5b, R3): its contents, the choices made so far and, once every
 * required choice is made, the precise preview that "Delete" carries out. Nothing is chosen in advance, and "Delete"
 * stays unavailable until [preview] is present.
 */
data class DeletionChoices(
    val deckId: Long,
    val name: String,
    /** The deleted deck's parent's name, or null for a top-level deck ("move them to its parent" is then not offered). */
    val parentName: String?,
    /** Every deck below the deleted one, and their cards. */
    val subDeckCount: Int,
    val subDeckCardCount: Int,
    /** The deleted deck's direct children (the subtrees that are kept, each whole). */
    val childCount: Int,
    /** The deleted deck's own cards. */
    val ownCardCount: Int,
    /** Whether deleting everything is possible (older data may refuse it). */
    val deleteAllAvailable: Boolean,
    /** Whether keeping the sub-decks is possible (older data may refuse it). */
    val keepAvailable: Boolean,
    val children: ChildChoice? = null,
    val cards: CardChoice? = null,
    val preview: DeckDeletionPreview? = null,
    val problem: ChoiceProblem? = null,
    /** Names of kept sub-decks that their new siblings already use (both are kept). */
    val nameConflicts: List<String> = emptyList()
) {
    /** Every required choice is made. */
    val complete: Boolean
        get() = when (children) {
            null -> false
            ChildChoice.DeleteAll -> true
            else -> ownCardCount == 0 || cards != null
        }

    /** Whether the own-cards question is asked (sub-decks are kept and the deck has cards of its own). */
    val asksForCards: Boolean get() = ownCardCount > 0 && children != null && children != ChildChoice.DeleteAll
}
