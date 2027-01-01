package com.rahmanilab.yamora.backup

import com.rahmanilab.yamora.data.backup.ReferenceKind
import com.rahmanilab.yamora.testsupport.message
import com.rahmanilab.yamora.testsupport.missing
import com.rahmanilab.yamora.testsupport.problem
import com.rahmanilab.yamora.testsupport.unchanged
import com.rahmanilab.yamora.testsupport.zeroReferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.hierarchy.V9Fixture
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * **The id 0 identifies no record (B2.3).** A generated id of 0 means "not set", may repeat, and the insert gives each
 * such record a new id. So no card, schedule, tag or link may be attached through a reference to 0:
 *
 * * a restore refuses a reference to 0 before writing anything (it is a reference to a record not in the backup);
 * * a merge — which resolves references by id inside the file — refuses it too, instead of attaching one schedule or
 *   tag to every card without an id;
 * * records with id 0 that nothing refers to are still accepted, as always.
 */
@RunWith(AndroidJUnit4::class)
class ZeroIdReferenceTest {

    private class Rig(val env: HierarchyTestEnv) {
        val repo = ImportExportRepository(env.db, env.decks, env.cards, env.settings)
        fun snapshot() = DatabaseSnapshot.take(env.db.openHelper.readableDatabase)
        fun text(b: BackupData) = FullBackupJson.encodeToString(BackupData.serializer(), b)
    }

    private fun rig(block: Rig.() -> Unit) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        IsolatedSettings(ctx).use { prefs ->
            HierarchyTestEnv(prefs.repository).use { env ->
                V9Fixture.writeMigrated(env.db.openHelper.writableDatabase)
                runBlocking { env.settings.setActivePairId(1L) }
                Rig(env).block()
            }
        }
    }

    private fun card(id: Long, deck: Long, word: String) = CardEntity(id = id, deckId = deck, word = word, meaning = "m", createdAt = 1, updatedAt = 1)

    /** Two cards without an id, one schedule and one tag link "for card 0": which card would they belong to? */
    private val ambiguous = BackupData(
        version = 3,
        languagePairs = listOf(LanguagePairEntity(id = 1, sourceCode = "fa", targetCode = "en", createdAt = 1)),
        decks = listOf(DeckEntity(id = 5, name = "Zero test", createdAt = 1)),
        cards = listOf(card(0, 5, "first without id"), card(0, 5, "second without id")),
        schedules = listOf(CardScheduleEntity(cardId = 0, state = "REVIEW", dueAt = 1, repetitions = 7, intervalDays = 30)),
        tags = listOf(TagEntity(id = 3, name = "zero-tag")),
        cardTags = listOf(CardTagCrossRef(cardId = 0, tagId = 3))
    )

    @Test
    fun aRestoreRefusesReferencesToIdZeroBeforeWritingAnything() = rig {
        val before = snapshot()
        val result = runBlocking { repo.restoreBackupJson(text(ambiguous), SafetyBackup.SKIP) }
        assertFalse(result.message, result.success)
        assertTrue(result.message, result.problem.missing(ReferenceKind.SCHEDULE_TO_CARD))
        assertTrue(result.message, result.problem.missing(ReferenceKind.TAG_LINK_TO_CARD_OR_TAG))
        assertTrue(result.message, result.unchanged)
        assertEquals(before, snapshot())

        val cardsToDeckZero = ambiguous.copy(decks = ambiguous.decks + DeckEntity(id = 0, name = "no id", createdAt = 1), cards = listOf(card(9, 0, "w")), schedules = emptyList(), cardTags = emptyList())
        val second = runBlocking { repo.restoreBackupJson(text(cardsToDeckZero), SafetyBackup.SKIP) }
        assertFalse(second.message, second.success)
        assertTrue(second.message, second.problem.missing(ReferenceKind.CARD_TO_DECK))
        assertEquals(before, snapshot())
    }

    @Test
    fun aMergeRefusesReferencesToIdZeroInsteadOfAttachingThemToEveryCardWithoutAnId() = rig {
        val before = snapshot()
        val result = runBlocking { repo.mergeBackupJson(text(ambiguous), SafetyBackup.SKIP) }
        assertFalse(result.message, result.success)
        assertTrue(result.message, result.problem.zeroReferences(ReferenceKind.SCHEDULE_TO_CARD, 1) && result.problem.zeroReferences(ReferenceKind.TAG_LINK_TO_CARD_OR_TAG, 1))
        assertTrue(result.message, result.unchanged)
        assertEquals("no card, schedule or tag was attached anywhere", before, snapshot())
    }

    @Test
    fun recordsWithIdZeroThatNothingRefersToAreStillAccepted() = rig {
        val plain = ambiguous.copy(schedules = emptyList(), cardTags = emptyList())
        val merged = runBlocking { repo.mergeBackupJson(text(plain), SafetyBackup.SKIP) }
        assertTrue(merged.message, merged.success)
        assertEquals(2, merged.imported)
        val restored = runBlocking { repo.restoreBackupJson(text(plain), SafetyBackup.SKIP) }
        assertTrue(restored.message, restored.success)
        val cards = runBlocking { env.db.cardDao().getAllCards() }
        assertEquals(setOf("first without id", "second without id"), cards.map { it.word }.toSet())
        assertTrue("each got its own new id", cards.none { it.id == 0L } && cards.map { it.id }.toSet().size == 2)
    }
}
