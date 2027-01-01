package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.domain.model.CardType
import com.rahmanilab.yamora.domain.transfer.TransferDeck
import com.rahmanilab.yamora.domain.transfer.TransferWorkspace

/*
 * B2.6 (M1): each file format as a [TransferSource] for the engine. Ids are the file's own. A record whose generated id
 * is 0 has no identity yet (BACKUP_IDENTITY_VALIDATION.md §2): it gets a placeholder id below every real one, so records
 * without an id never merge with each other; nothing can refer to them (references to 0 are refused first).
 */

/** The source workspace of content a file does not place in a described workspace: the destination's default. */
const val UNDESCRIBED_WORKSPACE = Long.MIN_VALUE

/** The deck a card goes to when the file names none (established behaviour; it is a deck name, not UI text). */
const val IMPORTED_DECK_NAME = "Imported"

private class Placeholders(start: Long) {
    private var next = start
    fun of(id: Long): Long = if (id == 0L) --next else id
}

/**
 * A full backup as a source. Its workspaces, decks (with their parents, any depth), cards with their schedules, review
 * history and tags, links between cards, and reading books with their chapters. A card whose deck is not in the file
 * goes to a top-level deck "Imported" of the default workspace, as before.
 */
fun BackupData.toTransferSource(): TransferSource {
    val lowest = minOf(0L, decks.minOfOrNull { it.id } ?: 0L, cards.minOfOrNull { it.id } ?: 0L, readingBooks.minOfOrNull { it.id } ?: 0L)
    val ids = Placeholders(lowest)
    val deckIds = decks.map { ids.of(it.id) }
    val sourceDecks = ArrayList<SourceDeck>(decks.size + 1)
    decks.forEachIndexed { i, d ->
        sourceDecks += SourceDeck(TransferDeck(deckIds[i], d.parentId, d.languagePairId, d.name), d.description, d.createdAt)
    }
    val known = deckIds.toHashSet()
    var importedDeck: Long? = null
    fun deckFor(card: CardEntity): Long = if (card.deckId in known) card.deckId else importedDeck ?: ids.of(0L).also { id ->
        importedDeck = id
        sourceDecks += SourceDeck(TransferDeck(id, null, UNDESCRIBED_WORKSPACE, IMPORTED_DECK_NAME), "", 0L)
    }
    val tagNames = tags.associate { it.id to it.name }
    val tagsByCard = cardTags.groupBy { it.cardId }.mapValues { (_, refs) -> refs.mapNotNull { tagNames[it.tagId] } }
    val scheduleByCard = schedules.associateBy { it.cardId }
    val logsByCard = reviewLogs.groupBy { it.cardId }
    val sourceCards = cards.map { c ->
        val id = ids.of(c.id)
        SourceCard(c.copy(id = id, deckId = deckFor(c)), tagsByCard[c.id].orEmpty(), scheduleByCard[c.id], logsByCard[c.id].orEmpty())
    }
    val chaptersByBook = readingChapters.groupBy { it.bookId }
    val books = readingBooks.map { b ->
        SourceBook(
            id = ids.of(b.id),
            workspaceId = b.workspaceId,
            title = b.title,
            description = b.description,
            deckId = b.deckId,
            chapters = chaptersByBook[b.id].orEmpty().map { SourceChapter(it.id, it.title, it.orderIndex, it.content, it.deckId) }
        )
    }
    return TransferSource(
        workspaces = languagePairs.map { TransferWorkspace(it.id, it.mode, it.sourceCode, it.targetCode, it.name) },
        decks = sourceDecks,
        cards = sourceCards,
        cardLinks = cardLinks,
        books = books
    )
}

/**
 * A selective export (or a full backup viewed as one) as a source, restricted to the ticked decks and books. Everything
 * goes to the default (active) workspace: a selective export describes no workspace. A ticked deck whose parent is not
 * ticked is top level. Progress comes along only when the file has it and [keepProgress]; a selective export carries no
 * review history.
 */
fun SelectiveBundle.toTransferSource(selection: ImportSelection): TransferSource {
    val keepProgress = shouldKeepProgress(this, selection.resetProgress)
    val chosen = decks.filter { it.id in selection.deckIds }
    val chosenIds = chosen.mapTo(HashSet()) { it.id }
    var nextCard = 0L
    val sourceDecks = chosen.map { d ->
        SourceDeck(TransferDeck(d.id, d.parentId?.takeIf { it in chosenIds }, UNDESCRIBED_WORKSPACE, d.name), d.description, 0L)
    }
    val cards = ArrayList<SourceCard>()
    for (d in chosen) for (c in d.cards) {
        val id = ++nextCard
        cards += SourceCard(
            CardEntity(
                id = id, deckId = d.id, cardType = c.cardType, word = c.word.trim(), partOfSpeech = c.partOfSpeech,
                phonetic = c.phonetic, pronunciationHint = c.pronunciationHint, meaning = c.meaning,
                englishDefinition = c.englishDefinition, examples = c.examples, synonyms = c.synonyms, antonyms = c.antonyms,
                collocations = c.collocations, wordForms = c.wordForms, notes = c.notes, source = c.source,
                languageCode = c.languageCode, createdAt = id, updatedAt = id
            ),
            c.tags,
            c.schedule?.takeIf { keepProgress }?.let {
                CardScheduleEntity(
                    cardId = id, state = it.state, dueAt = it.dueAt, repetitions = it.repetitions, lapses = it.lapses,
                    intervalDays = it.intervalDays, easeFactor = it.easeFactor, learningStepIndex = it.learningStepIndex,
                    lastReviewedAt = it.lastReviewedAt, difficulty = it.difficulty, stability = it.stability
                )
            },
            emptyList()
        )
    }
    val books = this.books.filter { it.id in selection.bookIds }.map { b ->
        SourceBook(
            id = b.id,
            workspaceId = UNDESCRIBED_WORKSPACE,
            title = b.title,
            description = b.description,
            deckId = b.deckId?.takeIf { it in chosenIds },
            chapters = b.chapters.mapIndexed { i, ch -> SourceChapter(i.toLong(), ch.title, ch.orderIndex, ch.content, ch.deckId?.takeIf { it in chosenIds }) }
        )
    }
    return TransferSource(emptyList(), sourceDecks, cards, emptyList(), books)
}

/**
 * Cards of a card file (JSON, CSV or Anki text) as a source for the default (active) workspace. A card's deck is its
 * [CardExportDto.deckPath] when the file has one (decks created at that path, parents first); otherwise its
 * [CardExportDto.deck] name, matched against a same-named deck at any depth (older files name only the deck); otherwise
 * "Imported". [defaultType] is the card type of rows that do not name one.
 */
fun cardFileSource(rows: List<CardExportDto>, defaultType: CardType): TransferSource {
    val decks = ArrayList<SourceDeck>()
    // (parent's source id, or 0 at the top; name) -> source id. Iterative, and linear in the file's path lengths: a
    // hostile path thousands of levels deep neither overflows the stack nor copies every prefix.
    val byParentAndName = HashMap<Pair<Long, String>, Long>()
    val byLegacyName = HashMap<String, Long>()
    var nextDeck = 0L
    fun pathDeck(path: List<String>): Long {
        var parent: Long? = null
        for (name in path) {
            val above = parent
            parent = byParentAndName.getOrPut((above ?: 0L) to name) {
                val id = ++nextDeck
                decks += SourceDeck(TransferDeck(id, above, UNDESCRIBED_WORKSPACE, name), "", 0L)
                id
            }
        }
        return checkNotNull(parent)
    }
    fun legacyDeck(name: String): Long = byLegacyName.getOrPut(name.trim().lowercase()) {
        val id = ++nextDeck
        decks += SourceDeck(TransferDeck(id, null, UNDESCRIBED_WORKSPACE, name.trim(), matchAnywhere = true), "", 0L)
        id
    }
    val cards = rows.mapIndexed { i, dto ->
        val path = dto.deckPath.map { it.trim() }.filter { it.isNotEmpty() }
        val deckId = when {
            path.isNotEmpty() -> pathDeck(path)
            dto.deck.isNotBlank() -> legacyDeck(dto.deck)
            else -> legacyDeck(IMPORTED_DECK_NAME)
        }
        val id = i + 1L
        SourceCard(dto.toCardEntity(id, deckId, defaultType), dto.tags, null, emptyList())
    }
    return TransferSource(emptyList(), decks, cards, emptyList(), emptyList())
}

private fun CardExportDto.toCardEntity(id: Long, deckId: Long, defaultType: CardType): CardEntity = CardEntity(
    id = id,
    deckId = deckId,
    cardType = CardType.entries.firstOrNull { it.name.equals(cardType.trim(), ignoreCase = true) }?.name ?: defaultType.name,
    word = word.trim(),
    partOfSpeech = partOfSpeech,
    phonetic = phonetic,
    pronunciationHint = pronunciationHint,
    meaning = meaning,
    englishDefinition = englishDefinition,
    examples = examples,
    synonyms = synonyms,
    antonyms = antonyms,
    collocations = collocations,
    wordForms = wordForms,
    notes = notes,
    source = source,
    imageUri = imageUri,
    languageCode = languageCode,
    createdAt = id,
    updatedAt = id
)
