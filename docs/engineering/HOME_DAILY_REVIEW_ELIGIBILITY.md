# Home statistics correction: daily-review eligibility

**Status:** implemented in its own PR, awaiting review. Authorised by the owner on 2026-12-12
(`docs/design/B2.4_RECURSIVE_DECKS_PROPOSAL.md`, Appendix A).

## Defect

* Home's **Due** and **New** counted every card of the active workspace
  (`StatsRepository.observeDueCountForPair` / `observeNewCountForPair`).
* **Start review** builds the global session (`ReviewRepository.buildQueue(null)`), which **leaves out the decks
  excluded in Study decks**.
* With excluded decks, Home therefore promised cards that Start review did not offer.
* Home also captured "today" once, when its screen model was created. A Home screen left open over midnight kept the
  previous day's new-card allowance.

## Correction

* **One authoritative source**, `DailyReviewEligibility`, for what the global session offers now.
  * Two `COUNT(*)` queries, `CardDao.observeGlobalDueCount` / `observeGlobalNewCount`.
  * They are built from the **same SQL constants** as the session's card queries (`GlobalReviewSql.kt`, now used by
    `getDueCardsExcluding` and `getNewCardsExcluding` too):
    * the active workspace;
    * minus the decks excluded in Study decks;
    * *due* = studied before and due now;
    * *new* = never studied.
  * No queue is built to show a count.
* **The same daily cap:** `DailyReviewEligibility.remainingNewAllowance`, now used by `buildQueue` as well: the limit
  minus the new cards studied today, never negative.
* **Kept current:** a one-minute clock tick re-evaluates "due now" and the day, so the counts follow:
  * cards falling due;
  * the midnight reset of the allowance.

  Settings and Room flows re-emit on:
  * exclusion changes;
  * reviews;
  * workspace switches;
  * restore and Undo. These drop the exclusions of the replaced data, as before.
* **Home** takes its Due and New from this source. Its total (used only to recognise an empty workspace),
  `selectHomeContent`, layout, wording and states are **unchanged**. With every deck excluded, Home shows *caught up*.
* **Unchanged:**
  * raw deck statistics and learning progress (they never depend on exclusions or the cap);
  * the scheduling algorithms;
  * the daily-limit semantics;
  * navigation;
  * the database schema.

## Tests

`HomeEligibilityConsistencyTest` (instrumented, in-memory database, isolated settings). Home's figures, through
`selectHomeContent`, equal `buildQueue(null)`'s due and new counts:
* with no exclusions;
* with one excluded deck;
* with a partly excluded subtree;
* with everything excluded (*caught up*);
* with the daily limit partly used, and used up;
* in two workspaces, before and after a switch;
* after a review, and after excluding and re-including a deck;
* across a restore and its Undo.

The allowance also resets at midnight without restarting anything (injected clock). `selectHomeContent`'s unit tests
are unchanged.

## Device check (Yamora Debug, synthetic data)

1. In a workspace with at least two decks that both have due cards, note Home's **Due** and **New**.
2. Settings → **Study decks**: switch one deck off.
   * **Expected:** Home's Due drops by exactly that deck's due cards.
   * New drops by its new cards, within the daily limit.
3. Tap **Start review**.
   * **Expected:** the session offers exactly Home's Due, plus New up to the daily limit.
   * Leave the session with Back without answering.
4. Switch the deck on again. **Expected:** Home's figures return to step 1's.
5. Answer one due card in a session, then go back to Home. **Expected:** Due is one less.
6. Switch the workspace. **Expected:** Home shows the other workspace's figures, and Start review agrees.
7. Restore a backup, then tap **Undo**. **Expected:** after each step, Home's figures equal what Start review offers.
   The restore re-includes every deck.
8. With Home open just before midnight, wait until after midnight.
   * **Expected:** within about a minute, New uses the new day's full allowance.
   * This step is optional.
