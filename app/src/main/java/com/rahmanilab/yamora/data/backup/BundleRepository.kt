package com.rahmanilab.yamora.data.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.forestOf
import com.rahmanilab.yamora.data.repository.toDeckRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Result of reading a file the user picked. */
sealed interface BundleParse {
    data class Success(val bundle: SelectiveBundle, val fromFullBackup: Boolean) : BundleParse
    data object Invalid : BundleParse
}

/**
 * Selective export / import of decks (with sub-decks and cards) and Reading books (with chapters and,
 * optionally, their vocabulary decks). Export writes a [SelectiveBundle]; import reads either that
 * or a full [BackupData] backup, so any Yamora (or legacy LingoDo) JSON file can be browsed and partially imported.
 *
 * Import only ever *adds* to the active workspace: every id from the file is re-mapped to a fresh
 * local id, existing decks/books are reused by name instead of duplicated, and cards already in a
 * deck (same word + part of speech) are skipped. Nothing existing is overwritten.
 */
class BundleRepository(
    private val db: YamoraDatabase,
    private val cardRepository: CardRepository,
    private val deckRepository: DeckRepository,
    private val settings: SettingsRepository
) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    // ------------------------------------------------------------------ export

    /**
     * Builds a bundle. [deckIds] are expanded to include all their sub-decks. For each book in
     * [bookIds], [includeLinkedDecks] also adds its deck and chapter sub-decks (and so their cards).
     * Without [includeProgress] no SRS state is written, so imported cards start as New.
     */
    suspend fun export(
        deckIds: Set<Long>,
        bookIds: Set<Long>,
        includeLinkedDecks: Boolean,
        includeProgress: Boolean
    ): SelectiveBundle {
        val readingDao = db.readingDao()
        val allDecks = db.deckDao().getAll()
        val forest = forestOf(allDecks) { it.toDeckRecord() }

        val books = bookIds.mapNotNull { readingDao.getBook(it) }
        val chaptersByBook = books.associate { it.id to readingDao.getChapters(it.id) }

        val linkedRoots = books.flatMap { b ->
            listOfNotNull(b.deckId) + chaptersByBook[b.id].orEmpty().mapNotNull { it.deckId }
        }.toSet()
        val wanted = descendantsOf(forest, deckIds) + linkedDeckSubtrees(forest, linkedRoots, includeLinkedDecks)

        val cardsByDeck = db.cardDao().getAllWithDetails().groupBy { it.card.deckId }
        val keptDecks = allDecks.filter { it.id in wanted }
        val bundleDecks = keptDecks.map { deck ->
            BundleDeck(
                id = deck.id,
                // The parent the hierarchy shows (B2.2): a malformed v9 link (self, missing, other workspace, the cut
                // link of a loop) is never written into a bundle, so the file holds the tree the user saw.
                parentId = forest.parentOf(deck.id)?.takeIf { it in wanted },
                name = deck.name,
                description = deck.description,
                cards = cardsByDeck[deck.id].orEmpty().map { it.toBundleCard(includeProgress) }
            )
        }
        val bundleBooks = books.map { book ->
            BundleBook(
                id = book.id,
                title = book.title,
                description = book.description,
                deckId = book.deckId?.takeIf { it in wanted },
                chapters = chaptersByBook[book.id].orEmpty().map { ch ->
                    BundleChapter(ch.title, ch.orderIndex, ch.content, ch.deckId?.takeIf { it in wanted })
                }
            )
        }
        return SelectiveBundle(
            exportedAt = System.currentTimeMillis(),
            includeProgress = includeProgress,
            decks = bundleDecks,
            books = bundleBooks
        )
    }

    /** Counts of what an export contained, for the confirmation message. */
    data class ExportSummary(val decks: Int, val books: Int)

    /** Builds a bundle and writes it to the file the user chose (Storage Access Framework [uri]). */
    suspend fun exportToUri(
        resolver: ContentResolver,
        uri: Uri,
        deckIds: Set<Long>,
        bookIds: Set<Long>,
        includeLinkedDecks: Boolean,
        includeProgress: Boolean
    ): Result<ExportSummary> = runCatching {
        val bundle = export(deckIds, bookIds, includeLinkedDecks, includeProgress)
        val text = encode(bundle)
        withContext(Dispatchers.IO) {
            resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ?: error("Could not open file for writing")
        }
        ExportSummary(bundle.decks.size, bundle.books.size)
    }

    /** Reads the file the user picked to import. */
    suspend fun readText(resolver: ContentResolver, uri: Uri): Result<String> = runCatching {
        withContext(Dispatchers.IO) {
            resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                ?: error("Could not open file for reading")
        }
    }

    fun encode(bundle: SelectiveBundle): String = json.encodeToString(SelectiveBundle.serializer(), bundle)

    // ------------------------------------------------------------------ parse

    /** Reads a selective bundle or a full backup; anything else is [BundleParse.Invalid]. */
    fun parse(text: String): BundleParse {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject
            ?: return BundleParse.Invalid
        if (root["format"]?.jsonPrimitive?.contentOrNull == SelectiveBundle.FORMAT) {
            val bundle = runCatching { json.decodeFromString(SelectiveBundle.serializer(), text) }.getOrNull()
                ?: return BundleParse.Invalid
            // A repeated deck id is refused, never silently resolved (B2.2): see hasRepeatedDeckIds.
            if (hasRepeatedDeckIds(bundle)) return BundleParse.Invalid
            return BundleParse.Success(bundle, fromFullBackup = false)
        }
        // Full backup written by "Back up everything": same data, flat tables.
        val backup = runCatching { json.decodeFromString(BackupData.serializer(), text) }.getOrNull()
            ?.takeIf { it.decks.isNotEmpty() || it.cards.isNotEmpty() || it.readingBooks.isNotEmpty() }
            ?: return BundleParse.Invalid
        // A full backup repeating any identity is refused here as by restore and merge (BackupIdentity.kt).
        if (backup.identityConflicts().isNotEmpty()) return BundleParse.Invalid
        val bundle = backup.toBundle()
        return BundleParse.Success(bundle, fromFullBackup = true)
    }

    // ------------------------------------------------------------------ import

    /** Imports the selection; refused ([DataOperationBusyException]) while another bulk data operation runs. */
    suspend fun import(bundle: SelectiveBundle, selection: ImportSelection): ImportReport =
        DataOperations.runExclusive(DataOperations.Kind.IMPORT, { throw DataOperationBusyException() }) { importNow(bundle, selection) }

    private suspend fun importNow(bundle: SelectiveBundle, selection: ImportSelection): ImportReport = db.withTransaction {
        // The workspace is read inside the transaction, so a restore cannot replace it between reading and writing.
        val workspaceId = settings.currentActivePairId()
        val keepProgress = shouldKeepProgress(bundle, selection.resetProgress)

        var decksCreated = 0
        var decksReused = 0
        var cardsImported = 0
        var cardsSkipped = 0

        // Decks of the active workspace, matched by (parent, name) so re-importing never duplicates.
        val workspaceDecks = db.deckDao().getAll().filter { it.languagePairId == workspaceId }.toMutableList()
        val idMap = HashMap<Long, Long>() // id in the file -> local id

        for (step in planDeckSteps(bundle, selection.deckIds)) {
            val parentLocal = remapId(step.parentBundleId, idMap)
            val existing = workspaceDecks.firstOrNull {
                it.parentId == parentLocal && matchKey(it.name) == matchKey(step.name)
            }
            val localId = if (existing != null) {
                decksReused++
                existing.id
            } else {
                decksCreated++
                deckRepository.createDeck(step.name, step.description, workspaceId, parentLocal).also { newId ->
                    deckRepository.getDeck(newId)?.let { workspaceDecks += it }
                }
            }
            idMap[step.bundleId] = localId

            for (card in step.cards) {
                val newId = cardRepository.addCardIfNew(card.toEntity(localId), card.tags)
                if (newId == null) {
                    cardsSkipped++
                    continue
                }
                cardsImported++
                // addCard gave the card a fresh New schedule; carry the file's progress over if wanted.
                card.schedule?.takeIf { keepProgress }?.let {
                    db.cardScheduleDao().upsert(it.toEntity(newId))
                }
            }
        }

        var booksImported = 0
        var chaptersImported = 0
        val readingDao = db.readingDao()
        val now = System.currentTimeMillis()
        val workspaceBooks = readingDao.getAllBooks().filter { it.workspaceId == workspaceId }.toMutableList()
        for (book in bundle.books.filter { it.id in selection.bookIds }) {
            val existing = workspaceBooks.firstOrNull { matchKey(it.title) == matchKey(book.title) }
            val bookId = existing?.id ?: readingDao.insertBook(
                ReadingBookEntity(
                    title = book.title.trim(),
                    description = book.description,
                    createdAt = now,
                    updatedAt = now,
                    deckId = remapId(book.deckId, idMap),
                    workspaceId = workspaceId
                )
            ).also { id ->
                booksImported++
                readingDao.getBook(id)?.let { workspaceBooks += it }
            }
            val knownTitles = readingDao.getChapters(bookId).map { matchKey(it.title) }.toMutableSet()
            var next = readingDao.maxOrderIndex(bookId) + 1
            for (chapter in book.chapters.sortedBy { it.orderIndex }) {
                if (!knownTitles.add(matchKey(chapter.title))) continue
                readingDao.insertChapter(
                    ReadingChapterEntity(
                        bookId = bookId,
                        title = chapter.title.trim(),
                        orderIndex = next++,
                        content = chapter.content,
                        createdAt = now,
                        updatedAt = now,
                        deckId = remapId(chapter.deckId, idMap)
                    )
                )
                chaptersImported++
            }
            readingDao.touchBook(bookId, now)
        }

        ImportReport(decksCreated, decksReused, cardsImported, cardsSkipped, booksImported, chaptersImported)
    }

    // ------------------------------------------------------------------ mapping

    private fun CardWithDetails.toBundleCard(includeProgress: Boolean) = BundleCard(
        cardType = card.cardType,
        word = card.word,
        partOfSpeech = card.partOfSpeech,
        phonetic = card.phonetic,
        pronunciationHint = card.pronunciationHint,
        meaning = card.meaning,
        englishDefinition = card.englishDefinition,
        examples = card.examples,
        synonyms = card.synonyms,
        antonyms = card.antonyms,
        collocations = card.collocations,
        wordForms = card.wordForms,
        notes = card.notes,
        source = card.source,
        languageCode = card.languageCode,
        tags = tags.map { it.name },
        schedule = schedule?.takeIf { includeProgress }?.let {
            BundleSchedule(
                state = it.state, dueAt = it.dueAt, repetitions = it.repetitions, lapses = it.lapses,
                intervalDays = it.intervalDays, easeFactor = it.easeFactor,
                learningStepIndex = it.learningStepIndex, lastReviewedAt = it.lastReviewedAt,
                difficulty = it.difficulty, stability = it.stability
            )
        }
    )

    // The card's own picture is a private device URI, so it is never exported.
    private fun BundleCard.toEntity(deckId: Long) = CardEntity(
        deckId = deckId,
        cardType = cardType,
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
        languageCode = languageCode,
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun BundleSchedule.toEntity(cardId: Long) = CardScheduleEntity(
        cardId = cardId, state = state, dueAt = dueAt, repetitions = repetitions, lapses = lapses,
        intervalDays = intervalDays, easeFactor = easeFactor, learningStepIndex = learningStepIndex,
        lastReviewedAt = lastReviewedAt, difficulty = difficulty, stability = stability
    )

    /** A full backup viewed as a bundle (with its progress), so it shares the preview/import path. */
    private fun BackupData.toBundle(): SelectiveBundle {
        val tagNames = tags.associate { it.id to it.name }
        val tagsByCard = cardTags.groupBy { it.cardId }.mapValues { (_, refs) -> refs.mapNotNull { tagNames[it.tagId] } }
        val scheduleByCard = schedules.associateBy { it.cardId }
        val cardsByDeck = cards.groupBy { it.deckId }
        return SelectiveBundle(
            exportedAt = exportedAt,
            includeProgress = schedules.isNotEmpty(),
            decks = decks.map { deck ->
                BundleDeck(
                    id = deck.id,
                    parentId = deck.parentId,
                    name = deck.name,
                    description = deck.description,
                    cards = cardsByDeck[deck.id].orEmpty().map { c ->
                        CardWithDetails(c, scheduleByCard[c.id], emptyList()).toBundleCard(includeProgress = true)
                            .copy(tags = tagsByCard[c.id].orEmpty())
                    }
                )
            },
            books = readingBooks.map { book ->
                BundleBook(
                    id = book.id,
                    title = book.title,
                    description = book.description,
                    deckId = book.deckId,
                    chapters = readingChapters.filter { it.bookId == book.id }.sortedBy { it.orderIndex }
                        .map { BundleChapter(it.title, it.orderIndex, it.content, it.deckId) }
                )
            }
        )
    }
}
