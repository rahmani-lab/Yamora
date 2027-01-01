package com.rahmanilab.yamora.data.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DataOperationBusyException
import com.rahmanilab.yamora.data.DataOperations
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.StaleDatasetException
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.forestOf
import com.rahmanilab.yamora.data.repository.toDeckRecord
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import kotlinx.coroutines.CancellationException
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
 * deck (same word + part of speech) are skipped. Nothing existing is overwritten. Since B2.6 it is
 * previewed and committed through [TransferEngine], like the full-backup merge: a deck with more than
 * one same-named match is a choice, never a guess, and the commit writes exactly the preview.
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

    private val engine = TransferEngine(db)

    /**
     * Previews importing [selection] of [bundle] into the active workspace (B2.6): the ticked decks at their places
     * (a top-level deck into the one same-named top-level deck, otherwise new; below a reused deck, the same), cards
     * already in their deck kept as they are. Nothing is written. Refused ([DataOperationBusyException]) while another
     * bulk data operation runs, which it would otherwise wait for.
     */
    suspend fun preview(bundle: SelectiveBundle, selection: ImportSelection, choices: TransferChoices = TransferChoices()): TransferPreview {
        if (DataOperations.running.value != null) throw DataOperationBusyException()
        return previewNow(bundle.toTransferSource(selection), choices)
    }

    /** The same selection with other [choices]. */
    suspend fun previewAgain(preview: TransferPreview, choices: TransferChoices): TransferPreview {
        if (DataOperations.running.value != null) throw DataOperationBusyException()
        return previewNow(checkNotNull(preview.retained), choices)
    }

    private suspend fun previewNow(source: TransferSource, choices: TransferChoices): TransferPreview = db.withTransaction {
        // The workspace is read inside the transaction, so a restore cannot replace it between reading and planning.
        val workspace = settings.currentActivePairId()
        val computation = engine.compute(source, choices, workspace)
        TransferPreview(TransferOperation.IMPORT_SELECTION, choices, computation, engine.overview(source, computation, workspace), source, null, null)
    }

    /** Imports what [preview] showed, atomically; refused ([TransferOutcome.Stale]) if the data changed since. */
    suspend fun commit(preview: TransferPreview): ImportResult =
        DataOperations.runExclusive(DataOperations.Kind.IMPORT, { ImportResult(TransferOperation.IMPORT_SELECTION, TransferOutcome.Busy) }) { commitNow(preview) }

    private suspend fun commitNow(preview: TransferPreview): ImportResult {
        val source = checkNotNull(preview.retained)
        val counts = try {
            db.withTransaction {
                DatasetGeneration.checkCaller()
                val fresh = engine.compute(source, preview.choices, settings.currentActivePairId())
                if (!fresh.isResolved || fresh != preview.computation) return@withTransaction null
                engine.execute(source, fresh) {}
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val outcome = if (e is StaleDatasetException) TransferOutcome.Stale else TransferOutcome.Failed(e::class.java.simpleName)
            return ImportResult(TransferOperation.IMPORT_SELECTION, outcome)
        } ?: return ImportResult(TransferOperation.IMPORT_SELECTION, TransferOutcome.Stale)
        return ImportResult(TransferOperation.IMPORT_SELECTION, TransferOutcome.Added(counts))
    }

    /**
     * Previews and imports [selection] with the default choices (tests and simple callers). Refused
     * ([DataOperationBusyException]) while another bulk data operation runs; a stale dataset throws
     * [StaleDatasetException]; a selection that needs choices (an ambiguous deck) is refused with [IllegalStateException].
     */
    suspend fun import(bundle: SelectiveBundle, selection: ImportSelection): ImportReport =
        DataOperations.runExclusive(DataOperations.Kind.IMPORT, { throw DataOperationBusyException() }) {
            val preview = previewNow(bundle.toTransferSource(selection), TransferChoices())
            check(preview.isResolved) { "the selection needs choices before it can be imported" }
            when (val outcome = commitNow(preview).outcome) {
                is TransferOutcome.Added -> outcome.counts.toReport()
                TransferOutcome.Stale -> throw StaleDatasetException()
                else -> error("the import failed: $outcome")
            }
        }

    private fun TransferCounts.toReport() = ImportReport(
        decksCreated = decksCreated,
        decksReused = decksMerged,
        cardsImported = cardsAdded,
        cardsSkipped = cardsAlreadyThere + cardsRepeated + blankCards,
        booksImported = books,
        chaptersImported = chapters
    )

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
