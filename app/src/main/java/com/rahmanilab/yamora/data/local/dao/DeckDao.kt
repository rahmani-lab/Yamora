package com.rahmanilab.yamora.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.projection.DeckStats
import kotlinx.coroutines.flow.Flow

@Dao
interface DeckDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(deck: DeckEntity): Long

    @Update
    suspend fun update(deck: DeckEntity)

    @Delete
    suspend fun delete(deck: DeckEntity)

    @Query("SELECT * FROM decks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DeckEntity>>

    @Query("SELECT * FROM decks WHERE languagePairId = :pairId ORDER BY createdAt DESC")
    fun observeByPair(pairId: Long): Flow<List<DeckEntity>>

    @Query("SELECT * FROM decks WHERE id = :id")
    fun observeById(id: Long): Flow<DeckEntity?>

    @Query("SELECT * FROM decks WHERE id = :id")
    suspend fun getById(id: Long): DeckEntity?

    @Query("SELECT COUNT(*) FROM decks")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM decks WHERE languagePairId = :pairId")
    suspend fun countByPair(pairId: Long): Int

    @Query("SELECT * FROM decks")
    suspend fun getAll(): List<DeckEntity>

    /** Direct children ("lessons") of a parent deck ("book"), newest first. */
    @Query("SELECT * FROM decks WHERE parentId = :parentId ORDER BY createdAt DESC")
    suspend fun getChildren(parentId: Long): List<DeckEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(decks: List<DeckEntity>)

    /**
     * [rootId] and every deck below it, by the recursive query [SUBTREE_CTE]: the same set as
     * `DeckForest.subtreeOf(rootId)` for the same rows, never crossing workspaces, ending on any data. Empty for an
     * unknown deck. In no particular order.
     */
    @Query(SUBTREE_CTE + "SELECT id FROM sub")
    suspend fun subtreeDeckIds(rootId: Long): List<Long>

    // ---- B2.2c: the building blocks of the previewed deck operations (DeckOperations); used inside its transactions.

    /** Deletes one deck row (its cards cascade with their schedules, history and links). Returns the rows deleted. */
    @Query("DELETE FROM decks WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** Re-attaches [fromParentId]'s stored children in [workspaceId] (never the deck itself) to [toParentId]. */
    @Query("UPDATE decks SET parentId = :toParentId WHERE parentId = :fromParentId AND id != :fromParentId AND languagePairId = :workspaceId")
    suspend fun reparentChildren(fromParentId: Long, toParentId: Long?, workspaceId: Long): Int

    /** Sets one deck's stored parent. Returns the rows changed. */
    @Query("UPDATE decks SET parentId = :parentId WHERE id = :id")
    suspend fun setParent(id: Long, parentId: Long?): Int

    /** Decks whose stored parent does not exist: a deck operation must never increase this number. */
    @Query("SELECT COUNT(*) FROM decks d WHERE d.parentId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM decks p WHERE p.id = d.parentId)")
    suspend fun countMissingParents(): Int

    /**
     * One grouped query returning per-deck counts. New cards, due cards (excluding new) and
     * graduated ("learned") cards are counted separately.
     */
    @Query(
        """
        SELECT
            d.id AS id,
            d.name AS name,
            d.description AS description,
            d.createdAt AS createdAt,
            d.languagePairId AS languagePairId,
            d.parentId AS parentId,
            COUNT(c.id) AS total,
            COALESCE(SUM(CASE WHEN s.state = 'NEW' THEN 1 ELSE 0 END), 0) AS newCount,
            COALESCE(SUM(CASE WHEN s.state != 'NEW' AND s.dueAt <= :now THEN 1 ELSE 0 END), 0) AS dueCount,
            COALESCE(SUM(CASE WHEN s.state = 'REVIEW' THEN 1 ELSE 0 END), 0) AS learnedCount
        FROM decks d
        LEFT JOIN cards c ON c.deckId = d.id
        LEFT JOIN card_schedule s ON s.cardId = c.id
        WHERE d.languagePairId = :pairId
        GROUP BY d.id
        ORDER BY d.createdAt DESC
        """
    )
    fun observeDeckStats(now: Long, pairId: Long): Flow<List<DeckStats>>
}
