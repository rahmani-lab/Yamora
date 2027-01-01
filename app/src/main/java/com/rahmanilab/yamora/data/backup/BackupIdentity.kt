package com.rahmanilab.yamora.data.backup

/**
 * **Identities in a full backup** (follow-up to HD-16). A restore inserts every table with the database's identity rules:
 * most tables with REPLACE (a second record with the same identity silently **replaces** the first — and, through a
 * cascade, can delete what hangs off it), card links with IGNORE (silently **dropped**), review logs with ABORT (the
 * restore fails with an unexplained database error). A merge looks records up by these identities (the last one wins).
 * So a file that names one identity twice is refused — never deduplicated, renumbered or repaired.
 *
 * The identity of each table is its primary key or unique index in the v9 schema, unchanged in meaning since the
 * versions that introduced each table (tags' unique name since Lexico v1; workspaces unique by languages since LingoDo,
 * by languages and name since the workspace modes — every older backup satisfies the newer, wider key):
 *
 * | Table | Identity |
 * |---|---|
 * | `languagePairs` | `id`; and (`sourceCode`, `targetCode`, `name`) |
 * | `decks`, `cards`, `reviewLogs`, `readingBooks`, `readingChapters` | `id` |
 * | `tags` | `id`; and `name` |
 * | `schedules` | `cardId` (one schedule per card) |
 * | `cardTags` | (`cardId`, `tagId`) |
 * | `cardLinks` | (`cardId`, `linkedCardId`) |
 *
 * Repeated **references** are legitimate and never refused: many review logs, tags or links for one card, many cards
 * per deck, many chapters per book. An auto-generated id of 0 means "no id" (the database inserts a new row for each),
 * so repeated zeros are not an identity conflict. A schedule's `cardId` is not auto-generated: 0 counts like any card.
 *
 * Cost: one primitive `LongArray` per table, sorted and scanned (8 bytes per row, freed after the table; composite keys
 * are packed into one long when both parts fit in 31 bits, else hashed). Small next to the decoded records themselves.
 */
data class IdentityConflict(
    /** What repeats (the UI names it in the app's language, B2.6). */
    val kind: IdentityKind,
    /** How many identities repeat. */
    val count: Int,
    /**
     * A few repeated identities, as language-neutral tokens of ids only — never names or card contents: "101", a tag
     * link "101 – 7", a card link "101 → 102", a shared name or languages "3 + 5".
     */
    val examples: List<String>
)

private const val EXAMPLES = 3
private const val MAX31 = (1L shl 31) - 1

/** The values that occur more than once among [n] keys, ascending; zeros skipped when [skipZero]. */
private inline fun repeated(n: Int, skipZero: Boolean, key: (Int) -> Long): List<Long> {
    val values = LongArray(n)
    var m = 0
    for (i in 0 until n) {
        val v = key(i)
        if (!(skipZero && v == 0L)) values[m++] = v
    }
    if (m < 2) return emptyList()
    values.sort(0, m)
    val out = ArrayList<Long>()
    for (k in 1 until m) {
        if (values[k] == values[k - 1] && (out.isEmpty() || out[out.size - 1] != values[k])) out += values[k]
    }
    return out
}

/** The (first, second) pairs that occur more than once among [n] records, in ascending order. */
private inline fun repeatedPairs(n: Int, first: (Int) -> Long, second: (Int) -> Long): List<Pair<Long, Long>> {
    var packable = true
    for (i in 0 until n) {
        if (first(i) !in 0..MAX31 || second(i) !in 0..MAX31) {
            packable = false
            break
        }
    }
    if (packable) return repeated(n, skipZero = false) { (first(it) shl 31) or second(it) }.map { (it ushr 31) to (it and MAX31) }
    val seen = HashSet<Pair<Long, Long>>(n * 2)
    val out = sortedSetOf(compareBy<Pair<Long, Long>>({ it.first }, { it.second }))
    for (i in 0 until n) {
        val p = first(i) to second(i)
        if (!seen.add(p)) out += p
    }
    return out.toList()
}

/** Groups of records sharing a non-id key (a name, languages and name), as their ids; only groups of two or more. */
private inline fun <K> sharedKeys(n: Int, key: (Int) -> K, id: (Int) -> Long): List<List<Long>> {
    val byKey = HashMap<K, MutableList<Long>>(n * 2)
    for (i in 0 until n) byKey.getOrPut(key(i)) { ArrayList(1) } += id(i)
    return byKey.values.filter { it.size > 1 }.map { it.sorted() }.sortedBy { it.first() }
}

private fun conflict(kind: IdentityKind, items: List<String>) =
    if (items.isEmpty()) null else IdentityConflict(kind, items.size, items.take(EXAMPLES))

/** Every identity this backup repeats, table by table, in the order of the format; empty for a valid backup. */
fun BackupData.identityConflicts(): List<IdentityConflict> = listOfNotNull(
    conflict(IdentityKind.WORKSPACE_ID, repeated(languagePairs.size, true) { languagePairs[it].id }.map { "$it" }),
    conflict(
        IdentityKind.WORKSPACE_LANGUAGES_AND_NAME,
        sharedKeys(languagePairs.size, { Triple(languagePairs[it].sourceCode, languagePairs[it].targetCode, languagePairs[it].name) }, { languagePairs[it].id })
            .map { ids -> ids.joinToString(" + ") }
    ),
    conflict(IdentityKind.DECK_ID, repeated(decks.size, true) { decks[it].id }.map { "$it" }),
    conflict(IdentityKind.CARD_ID, repeated(cards.size, true) { cards[it].id }.map { "$it" }),
    conflict(IdentityKind.CARD_SCHEDULE, repeated(schedules.size, false) { schedules[it].cardId }.map { "$it" }),
    conflict(IdentityKind.TAG_ID, repeated(tags.size, true) { tags[it].id }.map { "$it" }),
    conflict(IdentityKind.TAG_NAME, sharedKeys(tags.size, { tags[it].name }, { tags[it].id }).map { ids -> ids.joinToString(" + ") }),
    conflict(IdentityKind.TAG_LINK, repeatedPairs(cardTags.size, { cardTags[it].cardId }, { cardTags[it].tagId }).map { (c, t) -> "$c – $t" }),
    conflict(IdentityKind.CARD_LINK, repeatedPairs(cardLinks.size, { cardLinks[it].cardId }, { cardLinks[it].linkedCardId }).map { (a, b) -> "$a → $b" }),
    conflict(IdentityKind.REVIEW_LOG_ID, repeated(reviewLogs.size, true) { reviewLogs[it].id }.map { "$it" }),
    conflict(IdentityKind.BOOK_ID, repeated(readingBooks.size, true) { readingBooks[it].id }.map { "$it" }),
    conflict(IdentityKind.CHAPTER_ID, repeated(readingChapters.size, true) { readingChapters[it].id }.map { "$it" })
)

/**
 * Why both full-backup readers refuse a backup that repeats identities — so the confirmation preview, a restore, a merge
 * and a recovery restore all refuse it the same way, before anything is written. Null for a valid backup.
 */
internal fun BackupData.identityProblem(): FileProblem.RepeatedIdentities? =
    identityConflicts().takeIf { it.isNotEmpty() }?.let { FileProblem.RepeatedIdentities(it) }
