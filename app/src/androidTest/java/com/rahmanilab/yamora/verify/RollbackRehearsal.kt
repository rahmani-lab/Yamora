package com.rahmanilab.yamora.verify

import android.database.Cursor
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.domain.model.Rating
import com.rahmanilab.yamora.testsupport.message
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/**
 * VERIFICATION ONLY (branch verify/m3a-checks, never merged). M3a's database checks on an isolated CI emulator, run one
 * method at a time by the workflow between installs of main's build (Kotlin 2.0.21, Room 2.6.1) and M3a's (Kotlin
 * 2.4.21, Room 2.7.2), on the app's **real** database file (`lingodo.db`) and through the app's own container:
 *
 * * [dumpSchema]: `sqlite_master` (every table, index and trigger with its SQL), the identity hash Room stores and the
 *   schema version, as the build that opened the file sees them.
 * * [seed]: a realistic dataset (the B2.4d acceptance backup: 2 workspaces, 281 decks, 318 cards, 41 reviews) restored
 *   through the app's restore path, then a deck, a card and a review written by this build; the expected digest saved.
 * * [verifyThenWrite]: the database opens in this build, every table's content equals the saved digest, and this
 *   build then writes a deck, a card and a review; the new digest is saved.
 *
 * Never run on a phone: it replaces the app's data.
 */
@RunWith(AndroidJUnit4::class)
class RollbackRehearsal {

    private val app: YamoraApplication get() = ApplicationProvider.getApplicationContext()
    private val c get() = app.container
    private val dir: File get() = File(app.filesDir, "m3a-rehearsal").apply { mkdirs() }
    private val label: String get() = InstrumentationRegistry.getArguments().getString("label") ?: "unlabelled"

    private fun log(line: String) = Log.i("M3aRehearsal", line)

    /** The app's start-up work (seeding, workspace checks) is finished before anything is read or written. */
    private fun settle() = runBlocking {
        withTimeout(60_000) { while (!c.settingsRepository.isSeeded()) delay(100) }
        delay(2_000)
    }

    private fun schemaLines(): List<String> {
        val db = c.database.openHelper.readableDatabase
        val out = mutableListOf<String>()
        db.query("SELECT type, name, tbl_name, sql FROM sqlite_master ORDER BY type, name").use { cur ->
            while (cur.moveToNext()) out += "${cur.getString(0)}|${cur.getString(1)}|${cur.getString(2)}|${cur.getString(3)}"
        }
        db.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { cur ->
            assertTrue("room_master_table has the identity row", cur.moveToFirst())
            out += "identity|${cur.getString(0)}"
        }
        out += "user_version|${db.version}"
        return out
    }

    /** Every table's row count and a SHA-256 of all its rows (in rowid order, typed values). */
    private fun digest(): List<String> {
        val db = c.database.openHelper.readableDatabase
        val tables = mutableListOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT IN ('android_metadata') ORDER BY name").use { cur ->
            while (cur.moveToNext()) tables += cur.getString(0)
        }
        return tables.map { t ->
            val md = MessageDigest.getInstance("SHA-256")
            var rows = 0
            db.query("SELECT * FROM `$t` ORDER BY rowid").use { cur ->
                while (cur.moveToNext()) {
                    rows++
                    for (i in 0 until cur.columnCount) {
                        val v = when (cur.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> "null"
                            Cursor.FIELD_TYPE_BLOB -> cur.getBlob(i).joinToString(",")
                            else -> cur.getString(i)
                        }
                        md.update("${cur.getType(i)}:$v\u0001".toByteArray())
                    }
                    md.update("\n".toByteArray())
                }
            }
            "$t rows=$rows sha256=${md.digest().joinToString("") { "%02x".format(it) }}"
        }
    }

    /** A deck, a card in it and a review of that card, written by this build through the app's repositories. */
    private fun writeSome(tag: String) = runBlocking {
        val ws = c.settingsRepository.activePairId.first()
        val deckId = c.deckRepository.createDeck("M3a rehearsal $tag", languagePairId = ws)
        val now = System.currentTimeMillis()
        val cardId = c.cardRepository.addCard(CardEntity(deckId = deckId, word = "rehearsal $tag", meaning = "m", createdAt = now, updatedAt = now), emptyList())
        c.reviewRepository.answer(c.cardRepository.getCard(cardId)!!, Rating.GOOD)
        log("$label wrote deck $deckId, card $cardId and a review")
    }

    private fun save(d: List<String>) = File(dir, "expected.txt").writeText(d.joinToString("\n"))

    @Test
    fun dumpSchema() {
        settle()
        schemaLines().forEach { log("SCHEMA $label $it") }
    }

    @Test
    fun seed() {
        settle()
        val json = InstrumentationRegistry.getInstrumentation().context.assets.open("acceptance/b24d-accept.json").bufferedReader().use { it.readText() }
        val result = runBlocking { c.importExportRepository.restoreBackupJson(json, SafetyBackup.SKIP) }
        assertTrue(result.message, result.success)
        writeSome(label)
        val d = digest()
        d.forEach { log("DIGEST $label $it") }
        save(d)
    }

    @Test
    fun verifyThenWrite() {
        settle()
        val expected = File(dir, "expected.txt").readText().split("\n")
        val actual = digest()
        actual.forEach { log("DIGEST $label $it") }
        assertEquals("$label: the data written by the other build, unchanged", expected, actual)
        log("VERIFIED $label ${actual.size} tables equal")
        writeSome(label)
        val d = digest()
        d.forEach { log("DIGEST $label after-write $it") }
        save(d)
    }
}
