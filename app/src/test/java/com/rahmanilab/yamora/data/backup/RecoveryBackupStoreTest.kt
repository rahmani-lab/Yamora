package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files

/** B2.0.2a: the file side of recovery backups (JVM; the directory fsync is recorded instead of performed). */
class RecoveryBackupStoreTest {

    private lateinit var dir: File
    private val synced = mutableListOf<File>()
    private var now = 1_765_100_000_000L
    private var suffixes = ArrayDeque<String>()

    private fun store(
        space: Long = Long.MAX_VALUE,
        wrap: (OutputStream) -> OutputStream = { it },
        sync: (File) -> Unit = { synced += it }
    ) = RecoveryBackupStore(
        directory = dir, json = FullBackupJson, syncDirectory = sync, usableSpace = { space }, clock = { now },
        randomSuffix = { suffixes.removeFirstOrNull() ?: java.util.UUID.randomUUID().toString().substring(0, 8) },
        wrapOutput = wrap
    )

    private val data = BackupData(
        languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1)),
        decks = listOf(DeckEntity(id = 1, name = "D", createdAt = 1), DeckEntity(id = 2, name = "Child", createdAt = 1, parentId = 1)),
        cards = (1L..50L).map { CardEntity(id = it, deckId = 1 + it % 2, word = "w$it", meaning = "m$it", createdAt = 1, updatedAt = 1) },
        schedules = (1L..50L).map { CardScheduleEntity(cardId = it, state = "REVIEW", dueAt = it) },
        reviewLogs = (1L..50L).map { ReviewLogEntity(cardId = it, rating = 3, reviewedAt = it, previousIntervalDays = 1, nextIntervalDays = 2) }
    )

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("recovery").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun files() = dir.listFiles()!!.map { it.name }.sorted()

    @Test
    fun createPublishesAVerifiedBackupInTheCurrentFormat() {
        val b = store().create(data, RecoveryOperation.RESTORE, 10_000)
        assertTrue(b.file.isFile)
        assertTrue(b.fileName, b.fileName.matches(Regex("""yamora-recovery-20251207T\d{9}Z-before-restore-[0-9a-f]{8}\.json""")))
        assertEquals(listOf(b.fileName, b.fileName + ".meta"), files())
        assertEquals(listOf(dir), synced)
        // The file is an ordinary full backup: recognised by the restore pipeline, same content.
        val check = checkFullBackup(b.file.readText(), FullBackupJson)
        assertEquals(data.copy(exportedAt = (check as FullBackupCheck.Valid).backup.exportedAt), check.backup)
        assertEquals(RecoveryBackupSummary.of(data), b.summary)
        assertEquals(b.sizeBytes, b.file.length())
    }

    @Test
    fun theFileHoldsOnlyTheBackupFormatNoOtherKeys() {
        val b = store().create(data, RecoveryOperation.MERGE, 10_000)
        val keys = (FullBackupJson.parseToJsonElement(b.file.readText()) as kotlinx.serialization.json.JsonObject).keys
        assertEquals(
            setOf("version", "exportedAt", "languagePairs", "decks", "cards", "schedules", "tags", "cardTags", "cardLinks", "reviewLogs", "readingBooks", "readingChapters"),
            keys
        )
    }

    @Test
    fun listShowsPublishedBackupsNewestFirstWithMetadata() {
        val s = store()
        val first = s.create(data, RecoveryOperation.RESTORE, 10_000)
        now += 1_000
        val second = s.create(data.copy(cards = data.cards.take(3), schedules = data.schedules.take(3), reviewLogs = emptyList()), RecoveryOperation.MERGE, 10_000)
        val listed = s.list()
        assertEquals(listOf(second.fileName, first.fileName), listed.map { it.fileName })
        assertEquals(RecoveryOperation.MERGE, listed[0].operation)
        assertEquals(3, listed[0].summary!!.cards)
        assertEquals(now, listed[0].createdAt)
        assertEquals(listed.sumOf { it.sizeBytes }, s.totalBytes())
    }

    @Test
    fun aNameCollisionNeverOverwrites() {
        suffixes = ArrayDeque(listOf("aaaaaaaa", "aaaaaaaa", "bbbbbbbb"))
        val s = store()
        val first = s.create(data, RecoveryOperation.RESTORE, 10_000)
        val content = first.file.readBytes()
        val second = s.create(data.copy(cards = emptyList(), schedules = emptyList(), reviewLogs = emptyList()), RecoveryOperation.RESTORE, 10_000)
        assertTrue(second.fileName.endsWith("-bbbbbbbb.json"))
        assertTrue(content.contentEquals(first.file.readBytes()))
    }

    @Test
    fun insufficientSpaceFailsBeforeWritingAnything() {
        try {
            store(space = 1024).create(data, RecoveryOperation.RESTORE, 10_000)
            fail()
        } catch (e: RecoveryBackupException) {
            assertEquals(RecoveryBackupException.Reason.INSUFFICIENT_SPACE, e.reason)
        }
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun aWriteFailureMidwayLeavesNothingBehind() {
        var written = 0
        val failing: (OutputStream) -> OutputStream = { out ->
            object : FilterOutputStream(out) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    written += len
                    if (written > 4_000) throw IOException("No space left on device")
                    out.write(b, off, len)
                }
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            }
        }
        try {
            store(wrap = failing).create(data, RecoveryOperation.RESTORE, 10_000)
            fail()
        } catch (e: RecoveryBackupException) {
            assertEquals(RecoveryBackupException.Reason.WRITE_FAILED, e.reason)
        }
        assertEquals(emptyList<String>(), files())
    }

    /** Silent corruption between writing and re-reading (e.g. a faulty disk) is caught by the hash check. */
    @Test
    fun verificationCatchesContentThatDiffersFromWhatWasWritten() {
        val s = store()
        s.stepObserver = { step ->
            if (step == RecoveryBackupStore.Step.SYNCED) {
                val partial = dir.listFiles()!!.single { it.name.endsWith(".partial") }
                partial.appendText(" ")
            }
        }
        try {
            s.create(data, RecoveryOperation.RESTORE, 10_000)
            fail()
        } catch (e: RecoveryBackupException) {
            assertEquals(RecoveryBackupException.Reason.VERIFICATION_FAILED, e.reason)
        }
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun aFailureAtAnyStepBeforePublicationPublishesNothing() {
        for (step in listOf(RecoveryBackupStore.Step.SYNCED, RecoveryBackupStore.Step.VERIFIED, RecoveryBackupStore.Step.METADATA_PUBLISHED)) {
            val s = store()
            s.stepObserver = { if (it == step) throw IOException("injected at $step") }
            try {
                s.create(data, RecoveryOperation.RESTORE, 10_000)
                fail()
            } catch (e: RecoveryBackupException) {
                assertNotNull(e.message)
            }
            assertEquals("after a failure at $step", emptyList<String>(), files())
            assertEquals(emptyList<RecoveryBackup>(), s.list())
        }
    }

    /** A failure after publication (e.g. the directory sync) keeps the complete, verified backup: never deleted silently. */
    @Test
    fun aFailureAfterPublicationKeepsTheBackup() {
        val s = store(sync = { throw IOException("fsync failed") })
        try {
            s.create(data, RecoveryOperation.RESTORE, 10_000)
            fail()
        } catch (e: RecoveryBackupException) {
            assertEquals(RecoveryBackupException.Reason.PUBLISH_FAILED, e.reason)
        }
        assertEquals(1, s.list().size)
        assertTrue(checkFullBackup(s.list().single().file.readText(), FullBackupJson) is FullBackupCheck.Valid)
    }

    /** What a killed process leaves behind is never listed and is removed by the clean-up; published backups are kept. */
    @Test
    fun leftoversOfAKilledProcessAreIgnoredAndCleanedUp() {
        val s = store()
        val kept = s.create(data, RecoveryOperation.RESTORE, 10_000)
        val stamp = "yamora-recovery-20251207T120000000Z-before-restore-0badf00d.json"
        File(dir, "$stamp.partial").writeText("{\"version\":3,\"dec") // died while writing
        File(dir, "$stamp.meta").writeText("{}") // died between publishing the metadata and the backup
        File(dir, "$stamp.meta.partial").writeText("{")
        File(dir, "unrelated.txt").writeText("x")
        assertEquals(listOf(kept.fileName), s.list().map { it.fileName })
        assertEquals(3, s.cleanUpIncomplete())
        assertEquals(listOf(kept.fileName, kept.fileName + ".meta", "unrelated.txt").sorted(), files())
    }

    @Test
    fun aBackupWithoutReadableMetadataIsStillListed() {
        val s = store()
        val b = s.create(data, RecoveryOperation.RESTORE, 10_000)
        File(dir, b.fileName + ".meta").writeText("damaged")
        val listed = s.list().single()
        assertEquals(b.fileName, listed.fileName)
        assertEquals(null, listed.summary)
        assertEquals(RecoveryOperation.RESTORE, listed.operation)
        assertEquals(b.createdAt, listed.createdAt)
    }

    @Test
    fun deleteRemovesOnlyTheNamedBackup() {
        val s = store()
        val a = s.create(data, RecoveryOperation.RESTORE, 10_000)
        now += 1
        val b = s.create(data, RecoveryOperation.MERGE, 10_000)
        assertFalse(s.delete("../outside.json"))
        assertFalse(s.delete("unrelated.txt"))
        assertTrue(s.delete(a.fileName))
        assertEquals(listOf(b.fileName, b.fileName + ".meta"), files())
    }

    /** The app writes recovery backups compactly: same format and content, no pretty-printing, smaller, fully verified. */
    @Test
    fun compactRecoveryBackupsHaveTheSameContentAndAreSmaller() {
        val pretty = store().create(data, RecoveryOperation.RESTORE, 10_000)
        now += 1
        val compactStore = RecoveryBackupStore(dir, CompactBackupJson, { synced += it }, usableSpace = { Long.MAX_VALUE }, clock = { now })
        val compact = compactStore.create(data, RecoveryOperation.RESTORE, 10_000)
        val text = compact.file.readText()
        assertFalse("no pretty-printing", text.contains("\n  "))
        assertTrue(compact.sizeBytes < pretty.sizeBytes)
        val fromCompact = (checkFullBackup(text, FullBackupJson) as FullBackupCheck.Valid).backup
        val fromPretty = (checkFullBackup(pretty.file.readText(), FullBackupJson) as FullBackupCheck.Valid).backup
        assertEquals(fromPretty, fromCompact)
        assertEquals(
            (FullBackupJson.parseToJsonElement(pretty.file.readText()) as kotlinx.serialization.json.JsonObject).keys,
            (FullBackupJson.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject).keys
        )
    }
}
