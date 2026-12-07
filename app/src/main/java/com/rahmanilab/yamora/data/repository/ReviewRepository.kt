package com.rahmanilab.yamora.data.repository

import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.relation.CardWithDetails
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.preferences.model.SchedulerType
import com.rahmanilab.yamora.domain.model.CardState
import com.rahmanilab.yamora.domain.model.Rating
import com.rahmanilab.yamora.domain.scheduler.Scheduler
import com.rahmanilab.yamora.domain.scheduler.SchedulingState
import com.rahmanilab.yamora.util.DateUtils

/** The cards selected for a study session, split so the UI can show "new vs due" counts. */
data class ReviewQueue(
    val cards: List<CardWithDetails>,
    val dueCount: Int,
    val newCount: Int
) {
    val total: Int get() = cards.size
    val isEmpty: Boolean get() = cards.isEmpty()
}

class ReviewRepository(
    private val db: YamoraDatabase,
    private val sm2Scheduler: Scheduler,
    private val fsrsScheduler: Scheduler,
    private val settingsRepository: SettingsRepository
) {

    private val cardDao get() = db.cardDao()
    private val scheduleDao get() = db.cardScheduleDao()
    private val reviewLogDao get() = db.reviewLogDao()
    private val deckDao get() = db.deckDao()
    private val cardLinkDao get() = db.cardLinkDao()

    /** The scheduler chosen in Settings, resolved when a session's queue is built. */
    @Volatile
    private var activeScheduler: Scheduler = fsrsScheduler

    private suspend fun resolveActiveScheduler() {
        activeScheduler = when (settingsRepository.current().schedulerType) {
            SchedulerType.FSRS -> fsrsScheduler
            SchedulerType.SM2 -> sm2Scheduler
        }
    }

    /**
     * Build a study queue: every due card plus up to the remaining daily allowance of new cards.
     *
     * @param deckId restrict to one deck, or null for all decks
     * @param includeNew whether to introduce new cards at all
     * @param respectDailyLimit when false, the daily new-card cap is ignored (e.g. "cram" mode)
     */
    suspend fun buildQueue(
        deckId: Long?,
        includeNew: Boolean = true,
        respectDailyLimit: Boolean = true
    ): ReviewQueue {
        val now = System.currentTimeMillis()
        val settings = settingsRepository.current()
        resolveActiveScheduler()

        // Restrict the session to the active language pair's decks. A parent deck ("book") expands
        // to itself plus all of its lessons, so "Study all" reviews the whole book in one session.
        val pairId = settingsRepository.currentActivePairId()
        val deckIds = deckId?.let { listOf(it) + deckDao.childDeckIds(it) }
        // A global session honours the decks the user switched off in Settings; studying a specific
        // deck always includes it, even when it sits out of global review.
        val excluded = if (deckIds == null) settingsRepository.currentExcludedDeckIds() else emptySet()

        val due = when {
            deckIds != null -> cardDao.getDueCardsIn(now, deckIds, pairId)
            excluded.isNotEmpty() -> cardDao.getDueCardsExcluding(now, excluded.toList(), pairId)
            else -> cardDao.getDueCards(now, null, pairId)
        }

        val newCards = if (includeNew) {
            val limit = if (respectDailyLimit) {
                val studied = settingsRepository.newCardsStudiedToday(DateUtils.todayEpochDay())
                (settings.dailyNewLimit - studied).coerceAtLeast(0)
            } else {
                Int.MAX_VALUE
            }
            if (limit > 0) {
                when {
                    deckIds != null -> cardDao.getNewCardsIn(deckIds, limit, pairId)
                    excluded.isNotEmpty() -> cardDao.getNewCardsExcluding(excluded.toList(), limit, pairId)
                    else -> cardDao.getNewCards(null, limit, pairId)
                }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        // Due cards first (already ordered by due time), then new cards, with linked cards pulled
        // together so a confusable cluster is reviewed back to back.
        val ordered = clusterLinkedCards(due + newCards)
        return ReviewQueue(cards = ordered, dueCount = due.size, newCount = newCards.size)
    }

    /**
     * Reorders a queue so linked cards ("concept clusters" like fact / truth / trust) sit next to
     * each other, while otherwise preserving the original order. Each card keeps its place the
     * first time it appears; its still-queued cluster partners are pulled in immediately after it,
     * so the learner contrasts the confusable words in one go instead of weeks apart.
     */
    private suspend fun clusterLinkedCards(cards: List<CardWithDetails>): List<CardWithDetails> {
        if (cards.size < 2) return cards
        val byId = cards.associateBy { it.card.id }
        val placed = mutableSetOf<Long>()
        val result = ArrayList<CardWithDetails>(cards.size)
        for (card in cards) {
            val id = card.card.id
            if (!placed.add(id)) continue
            result += card
            for (linkedId in cardLinkDao.linkedIds(id)) {
                val partner = byId[linkedId] ?: continue
                if (placed.add(linkedId)) result += partner
            }
        }
        return result
    }

    /** Preview the interval each rating would produce, for labelling the four answer buttons. */
    fun preview(card: CardWithDetails, now: Long = System.currentTimeMillis()): Map<Rating, SchedulingState> {
        val existing = card.schedule ?: initialSchedule(card.card.id, now)
        return activeScheduler.preview(existing.toSchedulingState(), now)
    }

    /** Record an answer: advance the schedule, append an immutable review log, and count new cards. */
    suspend fun answer(
        card: CardWithDetails,
        rating: Rating,
        responseTimeMillis: Long? = null,
        now: Long = System.currentTimeMillis()
    ): CardScheduleEntity {
        // Ensure the configured scheduler is active even when answering outside a review session
        // (e.g. from Smart Practice).
        resolveActiveScheduler()
        val existing = card.schedule ?: initialSchedule(card.card.id, now)
        val wasNew = CardState.fromString(existing.state) == CardState.NEW
        val currentState = existing.toSchedulingState()
        val next = activeScheduler.schedule(currentState, rating, now)
        val nextEntity = next.toEntity(card.card.id, existing)

        db.withTransaction {
            // Refuse an answer for a card from a dataset a restore has since replaced.
            DatasetGeneration.checkCaller()
            scheduleDao.upsert(nextEntity)
            reviewLogDao.insert(
                ReviewLogEntity(
                    cardId = card.card.id,
                    rating = rating.value,
                    reviewedAt = now,
                    previousIntervalDays = currentState.intervalDays,
                    nextIntervalDays = next.intervalDays,
                    responseTimeMillis = responseTimeMillis
                )
            )
        }

        if (wasNew) {
            settingsRepository.recordNewCardsStudied(1, DateUtils.todayEpochDay())
        }
        return nextEntity
    }
}
