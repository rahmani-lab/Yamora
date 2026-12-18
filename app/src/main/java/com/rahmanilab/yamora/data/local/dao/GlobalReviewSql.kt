package com.rahmanilab.yamora.data.local.dao

/*
 * The selection of the global (daily) review session, in one place (Home statistics correction, 2026-12-12).
 *
 * The session's card queries (CardDao.getDueCardsExcluding / getNewCardsExcluding, used by ReviewRepository.buildQueue)
 * and the eligibility counts shown on Home (CardDao.observeGlobalDueCount / observeGlobalNewCount, used by
 * DailyReviewEligibility) are built from these same constants, so what Home counts is by construction what
 * "Start review" selects: the active workspace, minus the decks excluded in Study decks (one text parameter, see
 * deckIdList), due = reviewed and due now, new = never studied. The daily new-card cap is applied on top, by the same
 * function in both places (DailyReviewEligibility.remainingNewAllowance).
 */

/** Cards joined with their schedule and deck. */
const val GLOBAL_REVIEW_FROM =
    "FROM cards c INNER JOIN card_schedule s ON s.cardId = c.id INNER JOIN decks d ON d.id = c.deckId"

/** Not in an excluded deck, in the workspace (`:pairId`, or every workspace when null). */
const val GLOBAL_REVIEW_SCOPE =
    "instr(:excludedDeckIdList, ',' || c.deckId || ',') = 0 AND (:pairId IS NULL OR d.languagePairId = :pairId)"

/** Due now: studied before and due at or before `:now`. */
const val GLOBAL_REVIEW_DUE = "WHERE $GLOBAL_REVIEW_SCOPE AND s.state != 'NEW' AND s.dueAt <= :now"

/** New: never studied. */
const val GLOBAL_REVIEW_NEW = "WHERE $GLOBAL_REVIEW_SCOPE AND s.state = 'NEW'"
