package com.rahmanilab.yamora.data.backup

/*
 * B2.6 (M1): why a file cannot be used, as **structured** facts. The data layer never words them; the UI does, in the
 * app's language with plurals (roadmap §8.4 item 2). Counts, numbers and kinds only — never a deck name or a card's
 * content, with one exception: a Lexico 1a card whose two meanings conflict is named by its own word, on screen only,
 * so the user can find it in the file (it is never logged).
 */

/** What a repeated identity is (HD-16, HD-17; `BackupIdentity.kt`). */
enum class IdentityKind {
    WORKSPACE_ID, WORKSPACE_LANGUAGES_AND_NAME, DECK_ID, CARD_ID, CARD_SCHEDULE, TAG_ID, TAG_NAME, TAG_LINK, CARD_LINK,
    REVIEW_LOG_ID, BOOK_ID, CHAPTER_ID
}

/** What a broken reference points from and to (`BackupValidation.kt`). */
enum class ReferenceKind {
    /** The same deck id more than once (HD-16). */
    REPEATED_DECK_ID,
    CARD_TO_DECK, SCHEDULE_TO_CARD, REVIEW_LOG_TO_CARD, TAG_LINK_TO_CARD_OR_TAG, CARD_LINK_TO_CARD, CHAPTER_TO_BOOK
}

/** [count] references of [kind] point at nothing the file holds (or at the id 0). */
data class ReferenceProblem(val kind: ReferenceKind, val count: Int)

/** A file that cannot be used, and why. */
sealed interface FileProblem {
    /** Not a Yamora full backup (or damaged beyond recognition). */
    data object NotAFullBackup : FileProblem

    /** A selective export, not a full backup: use Import selection. */
    data object SelectiveExport : FileProblem

    /** A card export, not a full backup: use Import cards. */
    data object CardExport : FileProblem

    /** Made by a newer version of the app (format [version]): update the app. */
    data class NewerFormat(val version: Int) : FileProblem

    /** A format number no version ever wrote. */
    data class UnknownFormat(val version: Int) : FileProblem

    /** Recognised, but it cannot be read. */
    data object Damaged : FileProblem

    /**
     * A Lexico 1a card ([card], its own word; [position] its place in a card file, 1-based, when known) with two
     * different meanings, or ([notTextKey]) a meaning that is not text.
     */
    data class LegacyMeaning(val card: String, val position: Int?, val notTextKey: String?) : FileProblem

    /** Identities repeat, so records would silently replace others (HD-16, HD-17). */
    data class RepeatedIdentities(val conflicts: List<IdentityConflict>) : FileProblem

    /** References to records the file does not hold: it cannot be restored. */
    data class MissingReferences(val problems: List<ReferenceProblem>) : FileProblem

    /** References to the id 0, which identifies no record: it cannot be merged. */
    data class ZeroIdReferences(val problems: List<ReferenceProblem>) : FileProblem

    /** Larger than this device can import safely ([limitBytes]). */
    data class TooLarge(val sizeBytes: Long, val limitBytes: Long) : FileProblem

    /** Not a card file that can be read (CSV, JSON or Anki text). */
    data object NotACardFile : FileProblem

    /** Not a selective export or full backup that can be browsed. */
    data object NotABundle : FileProblem

    /** The file could not be opened or read. */
    data object Unreadable : FileProblem
}

/**
 * Resource safeguards (B2.6): the largest file each reader accepts. Full backups are **streamed** and have no limit here
 * (their recovery backup checks free space). Card files and selective exports are read as text, so their limit follows
 * the heap: at most [CEILING_BYTES], and never more than an eighth of the heap (text in memory takes twice its size,
 * parsing more again).
 */
object ImportLimits {
    const val CEILING_BYTES: Long = 64L * 1024 * 1024

    fun textFileLimit(maxHeapBytes: Long = Runtime.getRuntime().maxMemory()): Long = minOf(CEILING_BYTES, maxHeapBytes / 8)

    /** The problem for a file of [sizeBytes], or null when it may be read. An unknown size is read, and stopped at the limit. */
    fun check(sizeBytes: Long?, limit: Long = textFileLimit()): FileProblem.TooLarge? =
        if (sizeBytes != null && sizeBytes > limit) FileProblem.TooLarge(sizeBytes, limit) else null

    /** A card file read as text, or why it was not. */
    sealed interface TextRead {
        data class Text(val text: String) : TextRead
        data class Refused(val problem: FileProblem) : TextRead
    }

    /**
     * Reads a card file as UTF-8 text, refusing it when it is larger than [limit]: by its size when known ([sizeBytes],
     * before opening it), and otherwise while reading (stopped at the limit, so a file that lies about its size or has
     * none never fills the memory). A file that cannot be opened or read is [FileProblem.Unreadable].
     */
    fun readText(open: () -> java.io.InputStream?, sizeBytes: Long?, limit: Long = textFileLimit()): TextRead {
        check(sizeBytes, limit)?.let { return TextRead.Refused(it) }
        val input = runCatching { open() }.getOrNull() ?: return TextRead.Refused(FileProblem.Unreadable)
        return input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = try { stream.read(buffer) } catch (e: java.io.IOException) { return TextRead.Refused(FileProblem.Unreadable) }
                if (n < 0) break
                total += n
                if (total > limit) return TextRead.Refused(FileProblem.TooLarge(total, limit))
                out.write(buffer, 0, n)
            }
            TextRead.Text(out.toByteArray().decodeToString())
        }
    }
}
