package com.rahmanilab.yamora.data.repository

import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.projection.ReadingBookSummary
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest

/** The Reading library: books and their chapters. */
class ReadingRepository(
    private val db: YamoraDatabase,
    private val deckRepository: DeckRepository,
    private val settingsRepository: SettingsRepository
) {

    private val dao get() = db.readingDao()

    /** Ids of the decks auto-created for books and chapters. */
    fun observeLinkedDeckIds(): Flow<List<Long>> = dao.observeLinkedDeckIds()

    // --- books ---

    /** The Reading library of the *active* workspace; it switches when the workspace does. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBooks(): Flow<List<ReadingBookSummary>> =
        settingsRepository.activePairId.flatMapLatest { dao.observeBookSummaries(it) }

    fun observeBook(id: Long): Flow<ReadingBookEntity?> = dao.observeBook(id)

    suspend fun getBook(id: Long): ReadingBookEntity? = dao.getBook(id)

    /**
     * Creates the book **and** a parent deck with the same title in the active workspace, so the
     * words saved while reading it have a home. The two are linked through [ReadingBookEntity.deckId].
     */
    suspend fun createBook(title: String, description: String): Long = db.withTransaction {
        DatasetGeneration.checkCaller()
        val now = System.currentTimeMillis()
        val workspaceId = settingsRepository.currentActivePairId()
        val deckId = deckRepository.createDeck(
            name = title,
            description = description,
            languagePairId = workspaceId
        )
        dao.insertBook(
            ReadingBookEntity(
                title = title.trim(), description = description.trim(),
                createdAt = now, updatedAt = now, deckId = deckId, workspaceId = workspaceId
            )
        )
    }

    suspend fun updateBook(book: ReadingBookEntity, title: String, description: String) = db.withTransaction {
        DatasetGeneration.checkCaller()
        dao.updateBook(
            book.copy(title = title.trim(), description = description.trim(), updatedAt = System.currentTimeMillis())
        )
        // Keep the linked deck's name in step (if the user has not deleted it).
        book.deckId?.let { id -> deckRepository.getDeck(id)?.let { deckRepository.updateDeck(it.copy(name = title.trim())) } }
    }

    /** Deletes the book and, through the foreign-key cascade, all of its chapters. */
    suspend fun deleteBook(id: Long) = db.withTransaction {
        DatasetGeneration.checkCaller()
        dao.deleteBook(id)
    }

    // --- chapters ---

    fun observeChapters(bookId: Long): Flow<List<ReadingChapterEntity>> = dao.observeChapters(bookId)

    suspend fun getChapter(id: Long): ReadingChapterEntity? = dao.getChapter(id)

    /**
     * Adds a chapter at the end of the book and creates a matching **sub-deck** under the book's
     * deck. A book without a (still existing) deck — an older book, or one whose deck the user
     * deleted — gets a fresh parent deck first.
     */
    suspend fun addChapter(bookId: Long, title: String, content: String): Long = db.withTransaction {
        DatasetGeneration.checkCaller()
        val now = System.currentTimeMillis()
        val book = dao.getBook(bookId)
        val bookDeck = book?.let { ensureBookDeck(it) }
        val chapterDeckId = bookDeck?.let {
            deckRepository.createDeck(name = title, languagePairId = it.languagePairId, parentId = it.id)
        }
        val id = dao.insertChapter(
            ReadingChapterEntity(
                bookId = bookId,
                title = title.trim(),
                orderIndex = dao.maxOrderIndex(bookId) + 1,
                content = content.trim(),
                createdAt = now,
                updatedAt = now,
                deckId = chapterDeckId
            )
        )
        dao.touchBook(bookId, now)
        id
    }

    /** The book's deck, re-created (and re-linked) when it is missing or was deleted. */
    private suspend fun ensureBookDeck(book: ReadingBookEntity): DeckEntity {
        book.deckId?.let { id -> deckRepository.getDeck(id)?.let { return it } }
        val newId = deckRepository.createDeck(
            name = book.title,
            description = book.description,
            languagePairId = book.workspaceId // the book's own workspace, not whichever is active now
        )
        dao.updateBook(book.copy(deckId = newId))
        return deckRepository.getDeck(newId)!!
    }

    suspend fun updateChapter(chapter: ReadingChapterEntity, title: String, content: String) =
        db.withTransaction {
            DatasetGeneration.checkCaller()
            val now = System.currentTimeMillis()
            dao.updateChapter(chapter.copy(title = title.trim(), content = content.trim(), updatedAt = now))
            dao.touchBook(chapter.bookId, now)
            chapter.deckId?.let { id -> deckRepository.getDeck(id)?.let { deckRepository.updateDeck(it.copy(name = title.trim())) } }
        }

    suspend fun deleteChapter(chapter: ReadingChapterEntity) = db.withTransaction {
        DatasetGeneration.checkCaller()
        dao.deleteChapter(chapter.id)
        dao.touchBook(chapter.bookId, System.currentTimeMillis())
    }
}
