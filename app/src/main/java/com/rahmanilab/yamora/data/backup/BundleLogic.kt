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

/** One deck to create (or reuse) on import. */
data class DeckStep(
    val bundleId: Long,
    val name: String,
    val description: String,
    /** The parent's bundle id — only when the parent is part of the import, else null (top-level). */
    val parentBundleId: Long?,
    val cards: List<BundleCard>
)

/**
 * The selected decks in creation order: every parent comes before its children, so the parent's new
 * id is always known when a child is created. A selected child whose parent is not selected is
 * imported top-level; parent cycles in bad data are broken instead of looping.
 */
fun planDeckSteps(bundle: SelectiveBundle, selectedDeckIds: Set<Long>): List<DeckStep> {
    val selected = bundle.decks.filter { it.id in selectedDeckIds }
    val byId = selected.associateBy { it.id }
    val ordered = ArrayList<DeckStep>()
    val done = HashSet<Long>()
    val visiting = HashSet<Long>()

    fun add(deck: BundleDeck) {
        if (deck.id in done) return
        if (!visiting.add(deck.id)) return // cycle: stop, the deck is emitted by the outer call
        val parent = deck.parentId?.let { byId[it] }
        if (parent != null) add(parent)
        visiting.remove(deck.id)
        if (done.add(deck.id)) {
            ordered += DeckStep(
                bundleId = deck.id,
                name = deck.name,
                description = deck.description,
                parentBundleId = parent?.id?.takeIf { it in done },
                cards = deck.cards
            )
        }
    }
    selected.forEach { add(it) }
    return ordered
}

/** Translates an id from the file into the new local id, or null when it was not imported. */
fun remapId(old: Long?, mapping: Map<Long, Long>): Long? = old?.let { mapping[it] }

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
