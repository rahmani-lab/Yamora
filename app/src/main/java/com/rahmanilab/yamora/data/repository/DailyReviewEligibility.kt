package com.rahmanilab.yamora.data.repository

import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.dao.deckIdList
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.util.DateUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * The authoritative source of **daily-review eligibility** (Home statistics correction, 2026-12-12): how many cards
 * "Start review" (the global session, [ReviewRepository.buildQueue] with no deck) offers now. Home uses it; the Decks
 * overview (B2.4b) will.
 *
 * * **Same selection as the session**: the active workspace, minus the decks excluded in Study decks, due and new as
 *   the session's queries define them — the counts are built from the same SQL (`GlobalReviewSql.kt`). No queue is
 *   built: two `COUNT(*)` queries, re-run when the data changes.
 * * **Same daily cap**: new cards are capped by [remainingNewAllowance], the function [ReviewRepository.buildQueue] uses.
 * * **Kept current**: a clock tick (every [tickMillis]) re-evaluates "due now" and the day, so cards that fall due and
 *   the midnight reset of the daily allowance are picked up while Home stays open. Exclusion changes, reviews,
 *   restores and Undo re-emit through the settings and Room flows.
 *
 * Raw deck statistics and learning progress are **not** this: they stay independent of exclusions and the daily cap.
 */
class DailyReviewEligibility(
    private val db: YamoraDatabase,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val tickMillis: Long = 60_000L
) {
    /** Cards of [pairId] the global session can select now: due, and new **before** the daily cap. */
    data class Eligible(val pairId: Long, val due: Int, val newAvailable: Int)

    private val ticks: Flow<Long> = flow {
        while (true) {
            emit(clock())
            delay(tickMillis)
        }
    }

    /** Eligible counts of [pairId], kept current (see the class description). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(pairId: Long): Flow<Eligible> =
        combine(settings.excludedDeckIds, ticks) { excluded, now -> deckIdList(excluded) to now }
            .flatMapLatest { (excludedList, now) ->
                val dao = db.cardDao()
                combine(
                    dao.observeGlobalDueCount(now, excludedList, pairId),
                    dao.observeGlobalNewCount(excludedList, pairId)
                ) { due, new -> Eligible(pairId, due, new) }
            }
            .distinctUntilChanged()

    /** New cards the daily limit still admits today; follows the day ([clock]) and the cards studied. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRemainingNewToday(): Flow<Int> =
        ticks.map { DateUtils.epochDay(it) }
            .distinctUntilChanged()
            .flatMapLatest { day ->
                combine(settings.settings, settings.newCardsStudiedTodayFlow(day)) { s, studied ->
                    remainingNewAllowance(s.dailyNewLimit, studied)
                }
            }
            .distinctUntilChanged()

    companion object {
        /** The daily new-card allowance left: the limit minus the new cards studied today, never negative. */
        fun remainingNewAllowance(dailyNewLimit: Int, studiedToday: Int): Int = (dailyNewLimit - studiedToday).coerceAtLeast(0)
    }
}
