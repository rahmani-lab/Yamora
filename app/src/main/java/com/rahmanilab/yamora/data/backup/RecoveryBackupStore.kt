package com.rahmanilab.yamora.data.backup

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The operation a recovery backup was made before. */
enum class RecoveryOperation(val fileTag: String) {
    RESTORE("before-restore"),
    MERGE("before-merge"),

    /** Before importing a card file or a selection (B2.6). */
    IMPORT("before-import"),

    /** Before restoring a recovery backup (from the Recovery backups screen, or Undo). */
    RECOVERY("before-recovery"),

    /** Before merging or grouping decks (M2). */
    REORGANIZE("before-reorganize");

    companion object {
        fun fromFileTag(tag: String): RecoveryOperation? = values().firstOrNull { it.fileTag == tag }
    }
}

/** Row counts of a recovery backup (shown to the user; ids and contents are never part of it). */
@Serializable
data class RecoveryBackupSummary(
    val workspaces: Int = 0,
    val decks: Int = 0,
    val cards: Int = 0,
    val schedules: Int = 0,
    val reviewLogs: Int = 0,
    val tags: Int = 0,
    val cardLinks: Int = 0,
    val readingBooks: Int = 0,
    val readingChapters: Int = 0
) {
    companion object {
        fun of(b: BackupData) = RecoveryBackupSummary(
            workspaces = b.languagePairs.size, decks = b.decks.size, cards = b.cards.size, schedules = b.schedules.size,
            reviewLogs = b.reviewLogs.size, tags = b.tags.size, cardLinks = b.cardLinks.size,
            readingBooks = b.readingBooks.size, readingChapters = b.readingChapters.size
        )
    }
}

/** Side-car metadata of a published recovery backup (`<name>.meta`). The backup file itself is authoritative. */
@Serializable
data class RecoveryBackupMetadata(
    val createdAt: Long,
    val operation: String,
    val sha256: String,
    val sizeBytes: Long,
    val summary: RecoveryBackupSummary
)

/** A published, verified recovery backup. [summary] is null only when its metadata file is missing or unreadable. */
data class RecoveryBackup(
    val file: File,
    val createdAt: Long,
    val operation: RecoveryOperation,
    val sizeBytes: Long,
    val sha256: String?,
    val summary: RecoveryBackupSummary?
) {
    val fileName: String get() = file.name
}

/** SHA-256 of [file] in lowercase hex, read in chunks (the checksum recorded in a recovery backup's metadata). */
fun sha256Of(file: File): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** Why a recovery backup could not be created. Nothing was published when this is thrown. */
class RecoveryBackupException(val reason: Reason, message: String, cause: Throwable? = null) : IOException(message, cause) {
    enum class Reason { INSUFFICIENT_SPACE, WRITE_FAILED, VERIFICATION_FAILED, PUBLISH_FAILED }
}

/**
 * Recovery backups ("safety backups") of the current data, made before a restore or merge (phase B2.0.2).
 *
 * Files live in one app-private directory (the app uses `noBackupFilesDir/recovery-backups`: persistent, never cleared
 * by the system, not uploaded by Android Auto Backup). Each file is an ordinary full backup ([BackupData], the current
 * format), so it can be restored, merged or shared like any other.
 *
 * [create] is the only writer and is **blocking**; the repository calls it inside its database transaction. A backup is
 * published only after it is complete, durable and verified:
 *
 * 1. space check; 2. stream the JSON to `<name>.partial` while hashing it (never a whole serialized copy in memory);
 * 3. flush + `fsync`; 4. re-read the file: the bytes must hash to the same SHA-256 and decode to the same row counts,
 * with no broken relationship; 5. write `<name>.meta` the same way; 6. publish by a same-directory rename to a name that
 * does not exist yet (never overwriting), then `fsync` the directory.
 *
 * Any failure deletes what this call created and throws [RecoveryBackupException]: nothing half-written is ever
 * listed. Files left behind by a killed process (`*.partial`, a `.meta` without its backup) are never listed and are
 * removed by [cleanUpIncomplete]. Nothing is ever deleted except by [cleanUpIncomplete] (incomplete files only) and an
 * explicit [delete].
 */
class RecoveryBackupStore(
    val directory: File,
    private val json: Json,
    private val syncDirectory: (File) -> Unit,
    private val usableSpace: (File) -> Long = { it.usableSpace },
    private val clock: () -> Long = System::currentTimeMillis,
    private val randomSuffix: () -> String = { java.util.UUID.randomUUID().toString().substring(0, 8) },
    /** Test seam: wraps the output stream of each file being written (to inject a failing disk). */
    private val wrapOutput: (OutputStream) -> OutputStream = { it }
) {

    /** Test seam: called at each step of [create]; throwing simulates a failure (or a process death) at that point. */
    @androidx.annotation.VisibleForTesting
    internal var stepObserver: ((Step) -> Unit)? = null

    enum class Step {
        /** The temporary file is complete and fsynced. */
        SYNCED,
        /** Re-read and verified. */
        VERIFIED,
        /** The metadata is published; the backup itself is not yet. */
        METADATA_PUBLISHED,
        /** Renamed into place and the directory fsynced. */
        PUBLISHED
    }

    /**
     * Writes [backup] (a snapshot the caller took inside its transaction) as a new recovery backup and returns it once it
     * is published. [estimatedBytes] is the caller's size estimate for the space check.
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun create(backup: BackupData, operation: RecoveryOperation, estimatedBytes: Long): RecoveryBackup {
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw RecoveryBackupException(RecoveryBackupException.Reason.WRITE_FAILED, "The recovery backup folder could not be created.")
        }
        val needed = estimatedBytes * 2 + SPACE_MARGIN_BYTES
        val available = usableSpace(directory)
        if (available < needed) {
            throw RecoveryBackupException(
                RecoveryBackupException.Reason.INSUFFICIENT_SPACE,
                "Not enough free storage for a recovery backup (about ${mb(needed)} MB needed, ${mb(available)} MB free)."
            )
        }

        val createdAt = clock()
        val name = uniqueName(createdAt, operation)
        val target = File(directory, name)
        val partial = File(directory, "$name$PARTIAL")
        val meta = File(directory, "$name$META")
        val metaPartial = File(directory, "$name$META$PARTIAL")
        var published = false
        try {
            // 2–3. Stream, hash, flush and fsync.
            val digest = MessageDigest.getInstance("SHA-256")
            writeDurably(partial) { out ->
                DigestOutputStream(out, digest).let { hashing ->
                    json.encodeToStream(BackupData.serializer(), backup, hashing)
                    hashing.flush()
                }
            }
            stepObserver?.invoke(Step.SYNCED)
            val sha = digest.digest().toHex()

            // 4. Verify what is on disk, not what was meant to be written.
            verify(partial, sha, backup)
            stepObserver?.invoke(Step.VERIFIED)

            // 5. Metadata, written and published the same way (it is only a cache of what the backup holds).
            val metadata = RecoveryBackupMetadata(createdAt, operation.fileTag, sha, partial.length(), RecoveryBackupSummary.of(backup))
            writeDurably(metaPartial) { out -> json.encodeToStream(RecoveryBackupMetadata.serializer(), metadata, out) }
            rename(metaPartial, meta)
            stepObserver?.invoke(Step.METADATA_PUBLISHED)

            // 6. Publish: same directory, so the rename is atomic; the name is new, so nothing is overwritten.
            rename(partial, target)
            published = true
            syncDirectory(directory)
            stepObserver?.invoke(Step.PUBLISHED)
            return RecoveryBackup(target, createdAt, operation, target.length(), sha, metadata.summary)
        } catch (e: Exception) {
            partial.delete()
            metaPartial.delete()
            if (!published) meta.delete()
            if (e is RecoveryBackupException) throw e
            val reason = if (published) RecoveryBackupException.Reason.PUBLISH_FAILED else RecoveryBackupException.Reason.WRITE_FAILED
            throw RecoveryBackupException(reason, "The recovery backup could not be saved (${e::class.java.simpleName}).", e)
        }
    }

    /** Every published recovery backup, newest first. Incomplete files are never included. */
    fun list(): List<RecoveryBackup> {
        val files = directory.listFiles { f -> f.isFile && f.name.startsWith(PREFIX) && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { file ->
            val parsed = parseName(file.name) ?: return@mapNotNull null
            val metadata = runCatching { json.decodeFromString(RecoveryBackupMetadata.serializer(), File(directory, file.name + META).readText()) }.getOrNull()
                ?.takeIf { it.sizeBytes == file.length() }
            RecoveryBackup(file, metadata?.createdAt ?: parsed.first, parsed.second, file.length(), metadata?.sha256, metadata?.summary)
        }.sortedByDescending { it.createdAt }
    }

    fun totalBytes(): Long = list().sumOf { it.sizeBytes }

    /** Deletes one recovery backup (and its metadata). Only ever called on the user's explicit request. */
    fun delete(fileName: String): Boolean {
        val file = File(directory, fileName)
        if (parseName(fileName) == null || file.parentFile != directory || !file.isFile) return false
        val deleted = file.delete()
        File(directory, fileName + META).delete()
        return deleted
    }

    /**
     * Removes files a killed process may have left: `*.partial`, and `.meta` files whose backup was never published.
     * Never touches a published backup. Must not run while [create] is in progress (the repository calls both under its
     * database transaction / at launch). Returns how many files were removed.
     */
    fun cleanUpIncomplete(): Int {
        val files = directory.listFiles() ?: return 0
        var removed = 0
        for (f in files) {
            val orphanMeta = f.name.endsWith(META) && !File(directory, f.name.removeSuffix(META)).isFile
            if ((f.name.endsWith(PARTIAL) || orphanMeta) && f.name.startsWith(PREFIX) && f.delete()) removed++
        }
        return removed
    }

    // ---------------------------------------------------------------- internals

    private fun writeDurably(file: File, body: (OutputStream) -> Unit) {
        // createNewFile is atomic: it fails if the file exists, so a temporary file is never shared or overwritten.
        if (!file.createNewFile()) throw IOException("temporary file already exists")
        FileOutputStream(file).use { fos ->
            val out = BufferedOutputStream(wrapOutput(fos), BUFFER)
            body(out)
            out.flush()
            fos.fd.sync()
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun verify(file: File, expectedSha: String, expected: BackupData) {
        fun fail(what: String): Nothing =
            throw RecoveryBackupException(RecoveryBackupException.Reason.VERIFICATION_FAILED, "The recovery backup failed verification ($what).")
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        if (digest.digest().toHex() != expectedSha) fail("content differs from what was written")
        val decoded = runCatching { BufferedInputStream(file.inputStream(), BUFFER).use { json.decodeFromStream(BackupData.serializer(), it) } }
            .getOrElse { fail("unreadable") }
        if (RecoveryBackupSummary.of(decoded) != RecoveryBackupSummary.of(expected)) fail("row counts differ")
        if (decoded.restoreProblems().isNotEmpty()) fail("broken relationships")
    }

    private fun rename(from: File, to: File) {
        if (to.exists()) throw RecoveryBackupException(RecoveryBackupException.Reason.PUBLISH_FAILED, "A recovery backup with this name already exists.")
        if (!from.renameTo(to)) throw RecoveryBackupException(RecoveryBackupException.Reason.PUBLISH_FAILED, "The recovery backup could not be published.")
    }

    /** `yamora-recovery-20261207T153012123Z-before-restore-1a2b3c4d.json` (UTC; a random suffix avoids collisions). */
    private fun uniqueName(createdAt: Long, operation: RecoveryOperation): String {
        repeat(16) {
            val name = "$PREFIX${stamp(createdAt)}-${operation.fileTag}-${randomSuffix()}.json"
            if (listOf("", PARTIAL, META, "$META$PARTIAL").none { File(directory, name + it).exists() }) return name
        }
        throw RecoveryBackupException(RecoveryBackupException.Reason.WRITE_FAILED, "No free recovery backup name.")
    }

    private fun parseName(name: String): Pair<Long, RecoveryOperation>? {
        val m = NAME.matchEntire(name) ?: return null
        val time = runCatching { format().parse(m.groupValues[1])?.time }.getOrNull() ?: return null
        val op = RecoveryOperation.fromFileTag(m.groupValues[2]) ?: return null
        return time to op
    }

    companion object {
        const val PREFIX = "yamora-recovery-"
        const val PARTIAL = ".partial"
        const val META = ".meta"
        private const val BUFFER = 64 * 1024
        /** Head room kept free beyond twice the estimate (the restore itself needs journal space too). */
        const val SPACE_MARGIN_BYTES = 16L * 1024 * 1024
        private val NAME = Regex("""yamora-recovery-(\d{8}T\d{9}Z)-([a-z-]+?)-[0-9a-f]{8}\.json""")

        private fun format() = SimpleDateFormat("yyyyMMdd'T'HHmmssSSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        private fun stamp(t: Long) = format().format(Date(t))
        private fun mb(bytes: Long) = (bytes + 1024 * 1024 - 1) / (1024 * 1024)
        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
