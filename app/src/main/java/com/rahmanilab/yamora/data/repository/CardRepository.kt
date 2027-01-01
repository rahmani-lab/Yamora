package com.rahmanilab.yamora.data.repository

import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.domain.transfer.CardKey
import kotlinx.coroutines.flow.Flow

class CardRepository(private val db: YamoraDatabase) {

    companion object {
        /** The user-facing message shown whenever a save is blocked by duplicate detection. */
        fun duplicateMessage(word: String, partOfSpeech: String): String {
            val pos = partOfSpeech.trim()
            val label = if (pos.isEmpty()) "“${word.trim()}”" else "“${word.trim()}” ($pos)"
            return "$label is already in this deck. Choose another deck or a different part of speech."
        }
    }

    private val cardDao get() = db.cardDao()
    private val scheduleDao get() = db.cardScheduleDao()
    private val tagDao get() = db.tagDao()

    // --- reads ---

    fun observeCard(id: Long): Flow<CardWithDetails?> = cardDao.observeCardWithDetails(id)

    suspend fun getCard(id: Long): CardWithDetails? = cardDao.getCardWithDetails(id)

    fun observeAll(): Flow<List<CardWithDetails>> = cardDao.observeAllWithDetails()

    fun observeForDeck(deckId: Long): Flow<List<CardWithDetails>> = cardDao.observeCardsForDeck(deckId)

    fun search(query: String): Flow<List<CardWithDetails>> = cardDao.searchWithDetails(query.trim())

    fun observeTags(): Flow<List<TagEntity>> = tagDao.observeAll()

    // --- duplicate detection ---

    /**
     * True when [deckId] already holds a card with the same word AND part of speech ([CardKey]: case-insensitive in any
     * script, whitespace-normalised on both sides). "firm" as a noun and "firm" as an adjective are different cards and
     * may live in the same deck. Pass [excludeCardId] when editing a card. The same rule decides duplicates in imports
     * and merges (B2.6), so a preview and its result agree.
     */
    suspend fun isDuplicate(
        deckId: Long,
        word: String,
        partOfSpeech: String,
        excludeCardId: Long = 0
    ): Boolean {
        val key = CardKey.of(word, partOfSpeech)
        return cardDao.cardKeysInDeck(deckId).any { it.id != excludeCardId && CardKey.of(it.word, it.partOfSpeech) == key }
    }

    suspend fun countWithWord(word: String): Int = cardDao.countByWord(word.trim())

    // --- writes ---

    /**
     * Insert a new card, give it an initial (NEW, due-now) schedule and attach its tags — all in a
     * single transaction so a card can never exist without a schedule.
     */
    suspend fun addCard(card: CardEntity, tags: List<String>): Long = db.withTransaction {
        DatasetGeneration.checkCaller()
        val now = System.currentTimeMillis()
        val id = cardDao.insert(card.copy(id = 0, createdAt = now, updatedAt = now))
        scheduleDao.upsert(initialSchedule(id, now))
        applyTags(id, tags)
        id
    }

    /** Like [addCard], but returns null (and writes nothing) when the deck already has the word + part of speech. */
    suspend fun addCardIfNew(card: CardEntity, tags: List<String>): Long? = db.withTransaction {
        DatasetGeneration.checkCaller()
        if (isDuplicate(card.deckId, card.word, card.partOfSpeech)) null else addCard(card, tags)
    }

    suspend fun updateCard(card: CardEntity, tags: List<String>) = db.withTransaction {
        DatasetGeneration.checkCaller()
        cardDao.update(card.copy(updatedAt = System.currentTimeMillis()))
        applyTags(card.id, tags)
        tagDao.deleteOrphanTags()
    }

    suspend fun deleteCard(card: CardEntity) = db.withTransaction {
        DatasetGeneration.checkCaller()
        cardDao.delete(card)
        tagDao.deleteOrphanTags()
    }

    /** Every card in a language pair, for pickers such as the card-link chooser. */
    suspend fun getCardsForPair(pairId: Long): List<CardEntity> = cardDao.getCardsForPair(pairId)

    // --- Concept clusters: links between related / easily confused cards ---

    private val cardLinkDao get() = db.cardLinkDao()

    /** Ids of the cards linked to [cardId]. */
    suspend fun linkedCardIds(cardId: Long): List<Long> = cardLinkDao.linkedIds(cardId)

    /** The cards linked to [cardId], for showing the cluster on the edit screen. */
    suspend fun linkedCards(cardId: Long): List<CardEntity> = cardLinkDao.linkedCards(cardId)

    /**
     * Replace [cardId]'s cluster with [linkedIds]. Links are stored in both directions so either
     * card finds the other; self-links are ignored.
     */
    suspend fun setLinkedCards(cardId: Long, linkedIds: List<Long>) = db.withTransaction {
        DatasetGeneration.checkCaller()
        cardLinkDao.deleteAllForCard(cardId)
        val targets = linkedIds.filter { it > 0 && it != cardId }.distinct()
        if (targets.isNotEmpty()) {
            cardLinkDao.insertAll(
                targets.flatMap {
                    listOf(CardLinkCrossRef(cardId, it), CardLinkCrossRef(it, cardId))
                }
            )
        }
    }

    suspend fun deleteCardById(id: Long) = db.withTransaction {
        DatasetGeneration.checkCaller()
        cardDao.deleteById(id)
        tagDao.deleteOrphanTags()
    }

    /** Replaces the card's tag set, creating any tags that don't exist yet. */
    private suspend fun applyTags(cardId: Long, tags: List<String>) {
        tagDao.clearTagsForCard(cardId)
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .forEach { name ->
                val tagId = tagDao.getByName(name)?.id
                    ?: tagDao.insertTag(TagEntity(name = name)).takeIf { it != -1L }
                    ?: tagDao.getByName(name)?.id
                    ?: return@forEach
                tagDao.insertCrossRef(CardTagCrossRef(cardId = cardId, tagId = tagId))
            }
    }
}
