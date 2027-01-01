package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.domain.hierarchy.DeckForest

/**
 * Pure helpers behind selective export/import: choosing subtrees, stripping progress, ordering
 * decks parents-first and re-mapping ids. No Room / Android types, so they are unit-tested directly.
 */

/**
 * [roots] plus every deck below them in [forest] — the engine's subtrees (B2.2), so an export holds exactly the decks
 * the hierarchy shows under the chosen ones: never a deck of another workspace, and a loop cut where the view cuts
 * it. Iterative at any depth (HD-14). Unknown ids are ignored. Each root's subtree in pre-order.
 */
fun descendantsOf(forest: DeckForest, roots: Set<Long>): Set<Long> {
    val result = LinkedHashSet<Long>()
    for (root in roots) if (root !in result) result.addAll(forest.subtreeOf(root))
    return result
}

/**
 * True when [bundle] names one deck id more than once. Such a file is refused as invalid (B2.2): the decks are
 * identified by these ids, so silently keeping one of the records would drop the others and their cards.
 */
fun hasRepeatedDeckIds(bundle: SelectiveBundle): Boolean {
    val seen = HashSet<Long>(bundle.decks.size * 2)
    return bundle.decks.any { !seen.add(it.id) }
}

/** The bundle without any SRS state: every imported card will start as New. */
fun SelectiveBundle.withoutProgress(): SelectiveBundle = copy(
    includeProgress = false,
    decks = decks.map { deck -> deck.copy(cards = deck.cards.map { it.copy(schedule = null) }) }
)

/**
 * Keeps only the chosen decks and books. A deck whose parent was left out becomes top-level; a
 * book/chapter link to a deck that is not in the result is cleared, so nothing points at a missing id.
 */
fun SelectiveBundle.restrictTo(deckIds: Set<Long>, bookIds: Set<Long>): SelectiveBundle {
    val keptDecks = decks.filter { it.id in deckIds }.map { deck ->
        if (deck.parentId != null && deck.parentId !in deckIds) deck.copy(parentId = null) else deck
    }
    val kept = keptDecks.map { it.id }.toSet()
    val keptBooks = books.filter { it.id in bookIds }.map { book ->
        book.copy(
            deckId = book.deckId?.takeIf { it in kept },
            chapters = book.chapters.map { ch -> ch.copy(deckId = ch.deckId?.takeIf { it in kept }) }
        )
    }
    return copy(decks = keptDecks, books = keptBooks)
}

/** Every deck a book links to: its own and its chapters'. */
fun BundleBook.linkedDeckIds(): Set<Long> =
    (listOfNotNull(deckId) + chapters.mapNotNull { it.deckId }).toSet()

/**
 * Decks to export for a quick single-book export: with [includeLinkedDecks] the book's decks and
 * everything under them (its chapter sub-decks), otherwise none.
 */
fun linkedDeckSubtrees(forest: DeckForest, linkedRoots: Set<Long>, includeLinkedDecks: Boolean): Set<Long> =
    if (includeLinkedDecks) descendantsOf(forest, linkedRoots) else emptySet()

/** True when progress should be applied: the file has it and the user did not ask to reset it. */
fun shouldKeepProgress(bundle: SelectiveBundle, resetProgress: Boolean): Boolean =
    bundle.includeProgress && !resetProgress

/** Key for matching an existing deck/book/chapter on re-import: trimmed, case-insensitive, single spaces. */
fun matchKey(name: String): String = name.trim().lowercase().replace(Regex("\\s+"), " ")

/** What the user ticked in the import preview. */
data class ImportSelection(
    val deckIds: Set<Long>,
    val bookIds: Set<Long>,
    val resetProgress: Boolean
)

/** Counts reported after an import. */
data class ImportReport(
    val decksCreated: Int = 0,
    val decksReused: Int = 0,
    val cardsImported: Int = 0,
    val cardsSkipped: Int = 0,
    val booksImported: Int = 0,
    val chaptersImported: Int = 0
)
