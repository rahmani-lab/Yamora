package com.rahmanilab.yamora.data.backup

/**
 * Why a full backup cannot be restored, checked **before** the database is touched. Empty when it can.
 *
 * It checks exactly the relationships the database enforces with foreign keys (a card's deck, a schedule's / review
 * log's / tag link's / card link's card, a tag link's tag, a chapter's book), so it rejects only backups that the
 * restore could never insert — every backup that restored before still restores. Soft references that the database
 * does not enforce (a deck's parent, a deck's workspace, a reading book's or chapter's deck) are deliberately not
 * checked here. Messages hold counts only, never names or card contents.
 */
fun BackupData.restoreProblems(): List<String> {
    val deckIds = decks.mapTo(HashSet()) { it.id }
    val cardIds = cards.mapTo(HashSet()) { it.id }
    val tagIds = tags.mapTo(HashSet()) { it.id }
    val bookIds = readingBooks.mapTo(HashSet()) { it.id }
    val problems = ArrayList<String>()
    fun check(count: Int, what: String) { if (count > 0) problems += "$count $what" }
    check(cards.count { it.deckId !in deckIds }, "card(s) refer to a deck that is not in the backup")
    check(schedules.count { it.cardId !in cardIds }, "schedule(s) refer to a card that is not in the backup")
    check(reviewLogs.count { it.cardId !in cardIds }, "review log(s) refer to a card that is not in the backup")
    check(cardTags.count { it.cardId !in cardIds || it.tagId !in tagIds }, "tag link(s) refer to a card or tag that is not in the backup")
    check(cardLinks.count { it.cardId !in cardIds || it.linkedCardId !in cardIds }, "card link(s) refer to a card that is not in the backup")
    check(readingChapters.count { it.bookId !in bookIds }, "reading chapter(s) refer to a book that is not in the backup")
    return problems
}
