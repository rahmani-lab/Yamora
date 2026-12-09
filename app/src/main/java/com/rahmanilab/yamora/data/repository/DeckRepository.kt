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

    suspend fun createDeck(
        name: String,
        description: String = "",
        languagePairId: Long = DeckEntity.DEFAULT_PAIR_ID,
        parentId: Long? = null
    ): Long = fenced {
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

    suspend fun updateDeck(deck: DeckEntity) = fenced { deckDao.update(deck) }

    /** Delete a single deck; its cards cascade via the foreign key. */
    suspend fun deleteDeck(deck: DeckEntity) = fenced { deckDao.delete(deck) }

    /** Delete a book together with all its lessons (and, by cascade, every card in them). */
    suspend fun deleteDeckAndChildren(deck: DeckEntity) = fenced {
        deckDao.getChildren(deck.id).forEach { deckDao.delete(it) }
        deckDao.delete(deck)
    }

    /** Delete a book but keep its lessons, promoting them to top-level decks. */
    suspend fun deleteDeckPromotingChildren(deck: DeckEntity) = fenced {
        deckDao.getChildren(deck.id).forEach { deckDao.update(it.copy(parentId = null)) }
        deckDao.delete(deck)
    }
}
