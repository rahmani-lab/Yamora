package com.rahmanilab.yamora.data.local.dao

/**
 * **The subtree of one deck, in SQL (B2.2).** Prefix of every query that needs "this deck and every deck below it";
 * it defines the recursive table `sub(id)` for the bound parameter `:rootId`. Queries append their own
 * `SELECT … FROM sub …` (or `… IN (SELECT id FROM sub)`), so no query ever binds one variable per deck (HD-12).
 *
 * It computes **exactly** the set `DeckForest.subtreeOf(rootId)` gives for the same stored rows — the hierarchy view
 * that does not trust malformed v9 links (`docs/engineering/TREE_DOMAIN_ENGINE.md` §3), so a screen, a count, a
 * study session, an export or a deletion never disagree about which decks a subtree holds:
 *
 * * A parent link is followed only to an **existing** deck in the **same workspace** that is **not the deck itself**;
 *   both walks below check this at every step. A self-parent, a missing parent and a parent in another workspace
 *   therefore make the deck top-level, as in the engine.
 * * `UNION` keeps one row per deck id (the rows hold nothing but the id — no depth or path that would make a row on
 *   a loop look new), so both walks end on any data, loops included: at most one row per deck.
 * * A loop of parent links is cut at its **lowest id**, as the engine does. The cut matters for one case only: when
 *   the root itself lies on a loop and is not its lowest deck. Walking *down* from such a root would otherwise come
 *   round the loop to the lowest deck and include it, although the view has made it top-level. `up` collects the
 *   root's stored ancestors; the root is among them exactly when it lies on a loop, and then `up` is that loop, so
 *   `cut` is its lowest id and the downward walk `sub` never steps into it. For a root not on a loop `cut` is NULL and
 *   `IS NOT` lets every deck through. (A loop can only be below a root that lies on it: every deck has one parent.)
 *
 * The engine/SQL equivalence is tested on clean and malformed v9 data on API 26 and API 36
 * (`SubtreeQueryConsistencyTest`). Only syntax available in SQLite 3.18 (API 26) is used.
 */
internal const val SUBTREE_CTE = """
WITH RECURSIVE
  up(id) AS (
    SELECT p.id FROM decks c JOIN decks p ON p.id = c.parentId
     WHERE c.id = :rootId AND p.languagePairId = c.languagePairId AND p.id != c.id
    UNION
    SELECT p.id FROM up JOIN decks c ON c.id = up.id JOIN decks p ON p.id = c.parentId
     WHERE p.languagePairId = c.languagePairId AND p.id != c.id
  ),
  cut(id) AS (
    SELECT MIN(id) FROM up WHERE EXISTS (SELECT 1 FROM up WHERE id = :rootId)
  ),
  sub(id) AS (
    SELECT id FROM decks WHERE id = :rootId
    UNION
    SELECT d.id FROM sub JOIN decks p ON p.id = sub.id JOIN decks d ON d.parentId = p.id
     WHERE d.languagePairId = p.languagePairId AND d.id != p.id AND d.id IS NOT (SELECT id FROM cut)
  )
"""

/**
 * A set of deck ids as **one** SQL text parameter, `",3,17,42,"`, for `instr(:list, ',' || deckId || ',')` tests: no
 * bound variable per deck, so no limit on the number of ids (B2.2b). Ids are plain numbers, so no escaping is needed.
 */
fun deckIdList(ids: Collection<Long>): String = ids.joinToString(separator = ",", prefix = ",", postfix = ",")
