package com.rahmanilab.yamora.data.repository

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.dao.DeckDao
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.projection.DeckStats
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.SiblingOrder
import kotlinx.coroutines.flow.Flow

class DeckRepository(
    private val deckDao: DeckDao,
    /** Gives every write its own transaction with the dataset check (see [DatasetGeneration]); tests may omit it. */
    private val db: RoomDatabase? = null
) {

    /** A write in one transaction, refused when its caller loaded its data from a dataset a restore has replaced. */
    private suspend fun <T> fenced(block: suspend () -> T): T =
        db?.withTransaction { DatasetGeneration.checkCaller(); block() } ?: run { DatasetGeneration.checkCaller(); block() }

    fun observeDecks(): Flow<List<DeckEntity>> = deckDao.observeAll()

    fun observeDecksForPair(pairId: Long): Flow<List<DeckEntity>> = deckDao.observeByPair(pairId)

    fun observeDeckStats(pairId: Long, now: Long = System.currentTimeMillis()): Flow<List<DeckStats>> =
        deckDao.observeDeckStats(now, pairId)

    fun observeDeck(id: Long): Flow<DeckEntity?> = deckDao.observeById(id)

    suspend fun getDeck(id: Long): DeckEntity? = deckDao.getById(id)

    suspend fun deckCount(): Int = deckDao.count()

    /** A parent deck's direct lessons (sub-decks). */
    suspend fun getChildren(parentId: Long): List<DeckEntity> = deckDao.getChildren(parentId)

    /**
     * Every workspace's deck hierarchy as one snapshot: one read, built off the main thread. Malformed v9 links are
     * reported in [DeckForest.issues] and shown as the engine's view, never repaired here.
     */
    suspend fun hierarchy(order: SiblingOrder = SiblingOrder.NEWEST_FIRST): DeckForest =
        forestOf(deckDao.getAll(), order) { it.toDeckRecord() }

    /** [rootId] and every deck below it, by the recursive query: the same set as `hierarchy().subtreeOf(rootId)`. */
    suspend fun subtreeDeckIds(rootId: Long): List<Long> = deckDao.subtreeDeckIds(rootId)

    /**
     * Creates a deck — top-level, or below [parentId], which must exist **in the same workspace** (B2.2c, HD-07),
     * checked inside the write transaction. A missing or other-workspace parent throws [InvalidDeckParentException]
     * and nothing is written. (The current UI only creates top-level decks and lessons of top-level decks.)
     */
    suspend fun createDeck(
        name: String,
        description: String = "",
        languagePairId: Long = DeckEntity.DEFAULT_PAIR_ID,
        parentId: Long? = null
    ): Long = fenced {
        if (parentId != null) {
            val parent = deckDao.getById(parentId) ?: throw InvalidDeckParentException("The parent deck no longer exists.")
            if (parent.languagePairId != languagePairId) throw InvalidDeckParentException("The parent deck is in another workspace.")
        }
        deckDao.insert(
            DeckEntity(
                name = name.trim(),
                description = description.trim(),
                createdAt = System.currentTimeMillis(),
                languagePairId = languagePairId,
                parentId = parentId
            )
        )
    }

    /**
     * Updates a deck's name and description. Its place in the hierarchy and its workspace are **kept as stored** (read
     * inside the transaction): a deck moves only through the validated `DeckOperations.moveDeck`, and a rename prepared
     * from an earlier read can never undo a move made meanwhile. A deck that no longer exists is left alone.
     */
    suspend fun updateDeck(deck: DeckEntity) = fenced {
        val stored = deckDao.getById(deck.id) ?: return@fenced
        deckDao.update(deck.copy(parentId = stored.parentId, languagePairId = stored.languagePairId))
    }

    // Deleting decks: see DeckOperations (B2.2c). The former single-row, direct-children and promote-to-root deletions
    // could orphan descendants (HD-04, HD-05) or drop a deck's own cards unannounced; they were removed.
}

/** A new deck's parent is missing or in another workspace; nothing was created. */
class InvalidDeckParentException(message: String) : IllegalArgumentException(message)
