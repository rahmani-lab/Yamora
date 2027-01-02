package com.rahmanilab.yamora.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.projection.CardInDeck
import com.rahmanilab.yamora.data.local.projection.CardKeyRow
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(card: CardEntity): Long

    @Update
    suspend fun update(card: CardEntity)

    @Delete
    suspend fun delete(card: CardEntity)

    @Query("DELETE FROM cards WHERE id = :cardId")
    suspend fun deleteById(cardId: Long)

    @Query("SELECT * FROM cards WHERE id = :cardId")
    suspend fun getById(cardId: Long): CardEntity?

    @Query("SELECT * FROM cards")
    suspend fun getAllCards(): List<CardEntity>

    @Transaction
    @Query("SELECT * FROM cards ORDER BY word COLLATE NOCASE ASC")
    suspend fun getAllWithDetails(): List<CardWithDetails>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(cards: List<CardEntity>)

    @Transaction
    @Query("SELECT * FROM cards WHERE id = :cardId")
    fun observeCardWithDetails(cardId: Long): Flow<CardWithDetails?>

    @Transaction
    @Query("SELECT * FROM cards WHERE id = :cardId")
    suspend fun getCardWithDetails(cardId: Long): CardWithDetails?

    @Transaction
    @Query("SELECT * FROM cards ORDER BY word COLLATE NOCASE ASC")
    fun observeAllWithDetails(): Flow<List<CardWithDetails>>

    @Transaction
    @Query("SELECT * FROM cards WHERE deckId = :deckId ORDER BY word COLLATE NOCASE ASC")
    fun observeCardsForDeck(deckId: Long): Flow<List<CardWithDetails>>

    /** Full text-ish search across the word, both definitions, notes and source. */
    @Transaction
    @Query(
        """
        SELECT * FROM cards
        WHERE word LIKE '%' || :query || '%'
           OR meaning LIKE '%' || :query || '%'
           OR englishDefinition LIKE '%' || :query || '%'
           OR notes LIKE '%' || :query || '%'
           OR source LIKE '%' || :query || '%'
        ORDER BY word COLLATE NOCASE ASC
        """
    )
    fun searchWithDetails(query: String): Flow<List<CardWithDetails>>

    /** Cards due for review now, optionally limited to a deck and/or the active language pair. */
    @Transaction
    @Query(
        """
        SELECT c.* FROM cards c
        INNER JOIN card_schedule s ON s.cardId = c.id
        INNER JOIN decks d ON d.id = c.deckId
        WHERE (:deckId IS NULL OR c.deckId = :deckId)
          AND (:pairId IS NULL OR d.languagePairId = :pairId)
          AND s.state != 'NEW'
          AND s.dueAt <= :now
        ORDER BY s.dueAt ASC
        """
    )
    suspend fun getDueCards(now: Long, deckId: Long?, pairId: Long?): List<CardWithDetails>

    /** Brand-new cards, oldest first, capped at [limit]. */
    @Transaction
    @Query(
        """
        SELECT c.* FROM cards c
        INNER JOIN card_schedule s ON s.cardId = c.id
        INNER JOIN decks d ON d.id = c.deckId
        WHERE (:deckId IS NULL OR c.deckId = :deckId)
          AND (:pairId IS NULL OR d.languagePairId = :pairId)
          AND s.state = 'NEW'
        ORDER BY c.createdAt ASC
        LIMIT :limit
        """
    )
    suspend fun getNewCards(deckId: Long?, limit: Int, pairId: Long?): List<CardWithDetails>

    /**
     * Due cards in [rootId]'s **subtree** — the deck and every deck below it, as the hierarchy shows it
     * ([SUBTREE_CTE], B2.2b). No deck-id list is bound, so any number of sub-decks works (HD-12). Each card once: a
     * card belongs to one deck and the subtree holds each deck once.
     */
    @Transaction
    @Query(
        SUBTREE_CTE + """
        SELECT c.* FROM cards c
        INNER JOIN card_schedule s ON s.cardId = c.id
        INNER JOIN decks d ON d.id = c.deckId
        WHERE c.deckId IN (SELECT id FROM sub)
          AND (:pairId IS NULL OR d.languagePairId = :pairId)
          AND s.state != 'NEW'
          AND s.dueAt <= :now
        ORDER BY s.dueAt ASC
        """
    )
    suspend fun getDueCardsInSubtree(now: Long, rootId: Long, pairId: Long?): List<CardWithDetails>

    /** Brand-new cards in [rootId]'s subtree (see [getDueCardsInSubtree]), oldest first, capped at [limit]. */
    @Transaction
    @Query(
        SUBTREE_CTE + """
        SELECT c.* FROM cards c
        INNER JOIN card_schedule s ON s.cardId = c.id
        INNER JOIN decks d ON d.id = c.deckId
        WHERE c.deckId IN (SELECT id FROM sub)
          AND (:pairId IS NULL OR d.languagePairId = :pairId)
          AND s.state = 'NEW'
        ORDER BY c.createdAt ASC
        LIMIT :limit
        """
    )
    suspend fun getNewCardsInSubtree(rootId: Long, limit: Int, pairId: Long?): List<CardWithDetails>

    /** Every card in [rootId]'s subtree with its deck ([SUBTREE_CTE]; no deck-id list) — for deletion previews (B2.2c). */
    @Query(SUBTREE_CTE + "SELECT c.id AS id, c.deckId AS deckId FROM cards c WHERE c.deckId IN (SELECT id FROM sub)")
    suspend fun cardsInSubtree(rootId: Long): List<CardInDeck>

    /** The ids of the cards directly in [deckId]. */
    @Query("SELECT id FROM cards WHERE deckId = :deckId")
    suspend fun cardIdsInDeck(deckId: Long): List<Long>

    /**
     * Moves every card of [fromDeckId] to [toDeckId]: only the deck changes — ids, schedules, review history, tags,
     * links and every other field stay as they are. Returns the cards moved.
     */
    @Query("UPDATE cards SET deckId = :toDeckId WHERE deckId = :fromDeckId")
    suspend fun moveAllCards(fromDeckId: Long, toDeckId: Long): Int

    /**
     * Moves the cards [ids] to [toDeckId] (Merge, M2): only the deck changes — ids, contents, schedules, review history,
     * tags, links and every other field stay as they are. Returns the cards moved. Callers chunk [ids] (a few hundred per
     * call, below SQLite's variable limit).
     */
    @Query("UPDATE cards SET deckId = :toDeckId WHERE id IN (:ids)")
    suspend fun moveCards(ids: List<Long>, toDeckId: Long): Int

    /** Every card of the workspace [pairId] with its deck (Merge previews, M2). */
    @Query("SELECT c.id AS id, c.deckId AS deckId FROM cards c JOIN decks d ON d.id = c.deckId WHERE d.languagePairId = :pairId")
    suspend fun cardsInWorkspace(pairId: Long): List<CardInDeck>

    /** The number of cards in the workspace [pairId] (the Merge and Group invariants, M2). */
    @Query("SELECT COUNT(*) FROM cards c JOIN decks d ON d.id = c.deckId WHERE d.languagePairId = :pairId")
    suspend fun countInWorkspace(pairId: Long): Int

    /** Every card in a language pair, for pickers such as the card-link chooser. */
    @Query(
        """
        SELECT c.* FROM cards c
        INNER JOIN decks d ON d.id = c.deckId
        WHERE d.languagePairId = :pairId
        ORDER BY c.word COLLATE NOCASE ASC
        """
    )
    suspend fun getCardsForPair(pairId: Long): List<CardEntity>

    /**
     * Due cards across every deck except those the user excluded from global review. The exclusions arrive as one
     * text parameter, [excludedDeckIdList] (see [deckIdList]), not one bound variable per deck: any number of excluded
     * decks works, also on API 26 where SQLite allows 999 variables (B2.2b).
     */
    @Transaction
    @Query("SELECT c.* $GLOBAL_REVIEW_FROM $GLOBAL_REVIEW_DUE ORDER BY s.dueAt ASC")
    suspend fun getDueCardsExcluding(
        now: Long,
        excludedDeckIdList: String,
        pairId: Long?
    ): List<CardWithDetails>

    /** New cards across every deck except those the user excluded from global review (see [getDueCardsExcluding]). */
    @Transaction
    @Query("SELECT c.* $GLOBAL_REVIEW_FROM $GLOBAL_REVIEW_NEW ORDER BY c.createdAt ASC LIMIT :limit")
    suspend fun getNewCardsExcluding(
        excludedDeckIdList: String,
        limit: Int,
        pairId: Long?
    ): List<CardWithDetails>

    /**
     * How many cards [getDueCardsExcluding] selects, observed (Home statistics correction): the same selection, so Home's
     * "Due" is what the global session offers. Re-runs when cards, schedules or decks change; [now] is the caller's clock.
     */
    @Query("SELECT COUNT(*) $GLOBAL_REVIEW_FROM $GLOBAL_REVIEW_DUE")
    fun observeGlobalDueCount(now: Long, excludedDeckIdList: String, pairId: Long?): Flow<Int>

    /** How many new cards [getNewCardsExcluding] could select before the daily cap, observed (see [observeGlobalDueCount]). */
    @Query("SELECT COUNT(*) $GLOBAL_REVIEW_FROM $GLOBAL_REVIEW_NEW")
    fun observeGlobalNewCount(excludedDeckIdList: String, pairId: Long?): Flow<Int>

    // --- Adaptive practice (troublesome / mastered words in the active pair) ---

    @Transaction
    @Query(
        """
        SELECT c.* FROM cards c
        INNER JOIN card_schedule s ON s.cardId = c.id
        INNER JOIN decks d ON d.id = c.deckId
        WHERE d.languagePairId = :pairId
          AND (s.lapses >= 2 OR s.easeFactor < 2.0 OR (s.stability IS NOT NULL AND s.stability < 3.0))
        ORDER BY s.lapses DESC, s.easeFactor ASC
        LIMIT :limit
        """
    )
    suspend fun getTroublesomeCards(pairId: Long, limit: Int): List<CardWithDetails>

    @Transaction
    @Query(
        """
        SELECT c.* FROM cards c
        INNER JOIN card_schedule s ON s.cardId = c.id
        INNER JOIN decks d ON d.id = c.deckId
        WHERE d.languagePairId = :pairId AND s.state = 'REVIEW' AND s.intervalDays >= :days
        ORDER BY s.intervalDays DESC
        LIMIT :limit
        """
    )
    suspend fun getMasteredCards(pairId: Long, days: Int, limit: Int): List<CardWithDetails>

    @Query(
        """
        SELECT c.id FROM cards c
        INNER JOIN decks d ON d.id = c.deckId
        WHERE d.languagePairId = :pairId AND c.word = :word COLLATE NOCASE
        LIMIT 1
        """
    )
    suspend fun findCardIdByWordInPair(pairId: Long, word: String): Long?

    // --- Duplicate detection ---

    @Query("SELECT COUNT(*) FROM cards WHERE word = :word COLLATE NOCASE")
    suspend fun countByWord(word: String): Int

    /** The cards directly in [deckId] (not its sub-decks). */
    @Query("SELECT COUNT(*) FROM cards WHERE deckId = :deckId")
    suspend fun countInDeck(deckId: Long): Int

    /**
     * Every card of [deckId] with the fields of its duplicate key. The key itself (`CardKey`: the word and the part of
     * speech, trimmed, spaces collapsed, lower-cased in any script) is compared in Kotlin: SQLite's `NOCASE` folds
     * ASCII letters only, so "Äpfel" and "äpfel" were not recognised as one card (B2.6).
     */
    @Query("SELECT id, word, partOfSpeech FROM cards WHERE deckId = :deckId")
    suspend fun cardKeysInDeck(deckId: Long): List<CardKeyRow>
}
