package com.rahmanilab.yamora.home

import com.rahmanilab.yamora.testsupport.message
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rahmanilab.yamora.data.backup.AndroidFileSync
import com.rahmanilab.yamora.data.backup.BackupData
import com.rahmanilab.yamora.data.backup.CompactBackupJson
import com.rahmanilab.yamora.data.backup.FullBackupJson
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.backup.ImportExportRepository.SafetyBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupStore
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.hierarchy.HierarchyTestEnv
import com.rahmanilab.yamora.testsupport.IsolatedSettings
import com.rahmanilab.yamora.ui.home.HomeContent
import com.rahmanilab.yamora.ui.home.HomeCounts
import com.rahmanilab.yamora.ui.home.selectHomeContent
import com.rahmanilab.yamora.util.DateUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Home statistics correction (2026-12-12): Home's Due and New — [DailyReviewEligibility] with the daily cap, as Home
 * shows them through [selectHomeContent] — equal what "Start review" builds ([com.rahmanilab.yamora.data.repository.ReviewRepository.buildQueue]
 * with no deck): same workspace, same Study decks exclusions, same remaining daily allowance.
 *
 * Isolation: in-memory database, isolated settings. Each deck holds 2 due, 2 new and 1 learned card (`fill`).
 */
@RunWith(AndroidJUnit4::class)
class HomeEligibilityConsistencyTest {

    private fun rig(block: (HierarchyTestEnv, IsolatedSettings) -> Unit) =
        IsolatedSettings(ApplicationProvider.getApplicationContext()).use { s -> HierarchyTestEnv(s.repository).use { block(it, s) } }

    /** What Home shows: (due, new) after the daily cap, from the shared source. */
    private fun HierarchyTestEnv.home(pair: Long = runBlocking { settings.currentActivePairId() }, eligibility: DailyReviewEligibility = DailyReviewEligibility(db, settings)): Pair<Int, Int> = runBlocking {
        val e = eligibility.observe(pair).first()
        val remaining = eligibility.observeRemainingNewToday().first()
        when (val c = selectHomeContent(HomeCounts(pair, e.due, e.newAvailable, total = 1), pair, remaining)) {
            is HomeContent.Review -> c.dueCount to c.newCount
            else -> 0 to 0
        }
    }

    /** What "Start review" builds. */
    private fun HierarchyTestEnv.session(): Pair<Int, Int> = runBlocking {
        val q = review.buildQueue(null, includeNew = true, respectDailyLimit = true)
        q.dueCount to q.newCount
    }

    private fun HierarchyTestEnv.assertConsistent(what: String) = assertEquals(what, session(), home())

    @Test
    fun noExclusions() = rig { e, _ ->
        e.chain(4); e.fill(e.deck("Flat"))
        assertEquals(10 to 10, e.home())
        e.assertConsistent("no exclusions")
    }

    @Test
    fun excludedDecksAndPartlyExcludedSubtrees() = rig { e, _ ->
        val ids = e.chain(4)
        val flat = e.deck("Flat"); e.fill(flat)
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(flat), included = false) }
        assertEquals(8 to 8, e.home())
        e.assertConsistent("one excluded deck")
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids[1]), included = false) } // only the middle of the chain
        assertEquals(6 to 6, e.home())
        e.assertConsistent("a partly excluded subtree")
        runBlocking { e.settings.setDecksIncludedInGlobal(ids + flat, included = false) }
        assertEquals(0 to 0, e.home())
        e.assertConsistent("everything excluded")
        // everything excluded is "caught up", not an empty workspace
        assertEquals(HomeContent.CaughtUp, selectHomeContent(HomeCounts(e.pair, 0, 0, total = 25), e.pair, 20))
    }

    @Test
    fun theRemainingDailyAllowance() = rig { e, _ ->
        e.chain(5)                                                   // 10 new
        runBlocking { e.settings.setDailyNewLimit(12) }
        assertEquals(10 to 10, e.home())
        runBlocking { e.settings.recordNewCardsStudied(7, DateUtils.todayEpochDay()) }
        assertEquals(10 to 5, e.home())
        e.assertConsistent("limit partly used")
        runBlocking { e.settings.recordNewCardsStudied(9, DateUtils.todayEpochDay()) }
        assertEquals(10 to 0, e.home())
        e.assertConsistent("limit used up")
    }

    @Test
    fun twoWorkspacesAndASwitch() = rig { e, _ ->
        e.chain(2)
        val second = e.pair + 1
        val other = e.deck("Other", pair = second); e.fill(other, due = 3, new = 1)
        assertEquals(4 to 4, e.home())
        e.assertConsistent("workspace 1")
        runBlocking { e.settings.setActivePairId(second) }
        assertEquals(3 to 1, e.home(pair = second))
        e.assertConsistent("after switching to workspace 2")
    }

    @Test
    fun countsFollowReviewsAndExclusionChanges() = rig { e, _ ->
        val ids = e.chain(3)
        val eligibility = DailyReviewEligibility(e.db, e.settings)
        assertEquals(6 to 6, e.home(eligibility = eligibility))
        // a review answered: one due card is no longer due
        val due = runBlocking { e.review.buildQueue(null).cards.first { it.schedule!!.state != "NEW" }.card.id }
        runBlocking { e.db.cardScheduleDao().upsert(CardScheduleEntity(cardId = due, state = "REVIEW", dueAt = e.now + 86_400_000L * 3, repetitions = 4, intervalDays = 6)) }
        assertEquals(5 to 6, e.home(eligibility = eligibility))
        e.assertConsistent("after a review")
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids[0]), included = false) }
        assertEquals(e.session(), e.home(eligibility = eligibility))
        runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids[0]), included = true) }
        assertEquals(5 to 6, e.home(eligibility = eligibility))
    }

    @Test
    fun theAllowanceResetsAtMidnightWhileHomeIsOpen() = rig { e, _ ->
        e.chain(5)
        runBlocking { e.settings.setDailyNewLimit(10) }
        var clock = System.currentTimeMillis()
        val eligibility = DailyReviewEligibility(e.db, e.settings, clock = { clock }, tickMillis = 50)
        runBlocking { e.settings.recordNewCardsStudied(8, DateUtils.epochDay(clock)) }
        runBlocking {
            withTimeout(5_000) { eligibility.observeRemainingNewToday().first { it == 2 } }
            clock += 86_400_000L                                     // the next day, without restarting anything
            withTimeout(5_000) { eligibility.observeRemainingNewToday().first { it == 10 } }
        }
    }

    @Test
    fun restoreAndUndoKeepHomeAndTheSessionInStep() = rig { e, _ ->
        val ids = e.chain(3)
        val dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().noBackupFilesDir, "test-home-${UUID.randomUUID()}")
        try {
            val store = RecoveryBackupStore(dir, CompactBackupJson, AndroidFileSync::syncDirectory)
            val repo = ImportExportRepository(e.db, e.decks, e.cards, e.settings, store)
            val recovery = RecoveryBackupRepository(store, repo, e.db)
            val exported = FullBackupJson.decodeFromString(BackupData.serializer(), runBlocking { repo.exportBackupJson() })
            val backup = exported.copy(languagePairs = exported.languagePairs.ifEmpty {
                listOf(LanguagePairEntity(id = e.pair, sourceCode = "fa", targetCode = "en", createdAt = 1, name = "W"))
            })
            runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids[2]), included = false) }
            assertEquals(4 to 4, e.home())
            e.assertConsistent("before the restore")

            val restored = runBlocking { repo.restoreBackupJson(FullBackupJson.encodeToString(BackupData.serializer(), backup), SafetyBackup.CREATE) }
            assertEquals(restored.message, true, restored.success)
            // the restore drops the exclusions of the replaced data: Home follows the session
            assertEquals(6 to 6, e.home())
            e.assertConsistent("after the restore")

            runBlocking { e.settings.setDecksIncludedInGlobal(listOf(ids[0]), included = false) }
            e.assertConsistent("excluded again after the restore")
            val undo = runBlocking { recovery.restore(restored.recoveryBackup!!, SafetyBackup.SKIP) }
            assertEquals(undo.message, true, undo.success)
            assertEquals(6 to 6, e.home())
            e.assertConsistent("after Undo")
        } finally {
            dir.deleteRecursively()
        }
    }
}
