# Home statistics correction: daily-review eligibility

**Status: completed.**
* Merged with PR #63 (merge commit `93c90d0`, 2026-12-18) after physical-device acceptance and the owner's approval.
* Authorised by the owner on 2026-12-12 (`docs/design/B2.4_RECURSIVE_DECKS_PROPOSAL.md`, Appendix A).
* Acceptance record: see the end of this document.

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

## Physical-device acceptance: passed (owner, 2026-12-18)

| Item | Recorded value |
|---|---|
| Accepted commit | `16beeb98ab8ae27cfb63e6e55f739795def977e8`: PR #63 merged with main after B2.4a (PR #62). Merged into main unchanged, as `93c90d0`. |
| Device | Samsung Galaxy A73 5G (SM-A736B), Android 16 (API 36), `com.rahmanilab.yamora.debug` |
| Update | in place over the accepted B2.3 + NAV-01 build, with `adb install -r`. The signing certificates of the installed and the new APK matched. The original first-install timestamp was unchanged. Database v10, no migration. |
| Scenarios | **all 8 passed**: A baseline; B excluded deck; C partial subtree exclusion; D daily new-card limit; E workspace switching; F restore and Undo; G review progress; H visual regression (Light, Dark, Persian RTL, bottom navigation) |
| Local checks | the Gradle unit-test suite, lint and the debug APK build passed on the owner's Windows machine |
| CI at the accepted commit | JVM 329 / 329; instrumented 219 / 219 on API 26 and on API 36; lint, debug build, `10.json` from-scratch check |

**Finding during the local checks.** On Windows, Git's `core.autocrlf=true` converted byte-exact historical files to
CRLF, so six provenance tests failed until a fresh LF worktree was used. This is not a defect of this change. It is
addressed separately by the maintenance PR #64 (`.gitattributes`; `docs/maintenance/WINDOWS_CHECKOUT.md`).

