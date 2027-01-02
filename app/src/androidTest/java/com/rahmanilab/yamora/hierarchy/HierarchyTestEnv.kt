package com.rahmanilab.yamora.hierarchy

import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rahmanilab.yamora.YamoraApplication
import com.rahmanilab.yamora.data.backup.BundleRepository
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.DeckExpansionSession
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DailyReviewEligibility
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.data.repository.DeckOperations
import com.rahmanilab.yamora.data.repository.DeletionOutcome
import com.rahmanilab.yamora.data.repository.DeletionPlan
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.ReviewRepository
import com.rahmanilab.yamora.data.repository.StatsRepository
import com.rahmanilab.yamora.domain.scheduler.FsrsScheduler
import com.rahmanilab.yamora.domain.scheduler.Sm2Scheduler
import com.rahmanilab.yamora.ui.decks.DeckGroup
import com.rahmanilab.yamora.ui.decks.DecksUiState
import com.rahmanilab.yamora.ui.decks.DecksViewModel
import com.rahmanilab.yamora.ui.decks.tree.FontClass
import com.rahmanilab.yamora.ui.decks.tree.RowLead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Test support for the hierarchy baseline (phase B2.0).
 *
 * Every test gets its own **in-memory** Room database and the app's real DAOs, repositories and
 * [DecksViewModel]. Nothing here opens the app's database file. The app's settings are **only read**
 * (the active workspace id, daily limits and excluded decks used by [ReviewRepository]); tests create
 * their decks in the currently active workspace so the real code paths see them. No test writes the app's settings;
 * tests that must write settings pass an isolated store (`testsupport.IsolatedSettings`).
 */
class HierarchyTestEnv(
    /** The app's settings (read only) by default; restore tests pass an isolated store they may write. */
    val settings: SettingsRepository = SettingsRepository(ApplicationProvider.getApplicationContext<YamoraApplication>())
) : AutoCloseable {

    val ctx: YamoraApplication get() = ApplicationProvider.getApplicationContext()
    val db: YamoraDatabase = Room.inMemoryDatabaseBuilder(ctx, YamoraDatabase::class.java).allowMainThreadQueries().build()
    val decks = DeckRepository(db.deckDao())
    val operations = DeckOperations(db)
    val cards = CardRepository(db)
    val bundle = BundleRepository(db, cards, decks, settings)
    val review = ReviewRepository(db, Sm2Scheduler(), FsrsScheduler(), settings)
    val stats = StatsRepository(db)
    val now = System.currentTimeMillis()

    /** The workspace the real code paths (review queue, Decks screen) look at; read, never written. */
    val pair: Long = runBlocking { settings.currentActivePairId() }

    private var seq = 0

    fun deck(name: String, parent: Long? = null, pair: Long = this.pair): Long =
        runBlocking { decks.createDeck(name, "", pair, parent) }

    fun deckEntity(id: Long): DeckEntity = runBlocking { decks.getDeck(id) }!!

    /** Deletes [id] and its whole subtree through the previewed operation (B2.2c); fails the test if it is refused. */
    fun deleteSubtree(id: Long) = runBlocking {
        val plan = operations.previewSubtreeDeletion(id)
        check(plan is DeletionPlan.Ready) { "deletion of $id refused: $plan" }
        check(operations.delete(plan.preview) == DeletionOutcome.Done) { "deletion of $id did not run" }
    }

    /** Adds cards: [due] reviewed and overdue, [new] never studied, [learned] reviewed and not yet due. */
    fun fill(deckId: Long, due: Int = 2, new: Int = 2, learned: Int = 1): List<Long> = runBlocking {
        val dao = db.cardDao()
        val sd = db.cardScheduleDao()
        val ids = ArrayList<Long>()
        suspend fun card(): Long =
            dao.insert(CardEntity(deckId = deckId, word = "w$deckId-${seq++}", meaning = "m", createdAt = now, updatedAt = now)).also { ids += it }
        repeat(due) { sd.upsert(CardScheduleEntity(cardId = card(), state = "REVIEW", dueAt = now - 3_600_000, repetitions = 3, intervalDays = 5)) }
        repeat(new) { sd.upsert(CardScheduleEntity(cardId = card(), state = "NEW", dueAt = now)) }
        repeat(learned) { sd.upsert(CardScheduleEntity(cardId = card(), state = "REVIEW", dueAt = now + 3 * 86_400_000L, repetitions = 3, intervalDays = 5)) }
        ids
    }

    /** `L0 › L1 › … › L(depth-1)`, each deck with 2 due, 2 new and 1 learned card. Returns the ids root first. */
    fun chain(depth: Int = 5, prefix: String = "L"): List<Long> {
        val ids = ArrayList<Long>()
        for (i in 0 until depth) {
            ids += deck("$prefix$i", ids.lastOrNull())
            fill(ids.last())
        }
        return ids
    }

    fun allDecks(): List<DeckEntity> = runBlocking { db.deckDao().getAll() }
    fun deckNames(): Set<String> = allDecks().map { it.name }.toSet()
    fun cardCount(): Int = runBlocking { db.cardDao().getAllCards().size }

    /** Deck names whose parent id points at no existing deck. */
    fun orphanNames(): Set<String> {
        val all = allDecks()
        val ids = all.map { it.id }.toSet()
        return all.filter { it.parentId != null && it.parentId !in ids }.map { it.name }.toSet()
    }

    /** Where the Decks screen's debounced expansion writes run; cancelled before this environment closes. */
    private val expansionWriters = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The real Decks screen ViewModel over this environment's database and settings. */
    fun decksViewModel(
        focus: DecksViewModel.DeckFocusRoute? = null,
        session: DeckExpansionSession? = null,
        savedState: SavedStateHandle? = null,
        searchDebounceMillis: Long = 120L,
        /** Merge and Group (M2), with Undo's recovery restore; null where a test does not use them. */
        reorganizer: com.rahmanilab.yamora.data.repository.DeckReorganizer? = null,
        recovery: com.rahmanilab.yamora.data.backup.RecoveryBackupRepository? = null
    ): DecksViewModel =
        DecksViewModel(
            decks, settings, bundle, operations, LanguagePairRepository(db, settings), DailyReviewEligibility(db, settings),
            writerScope = expansionWriters,
            expansionSession = session,
            focus = focus,
            savedState = savedState,
            searchDebounceMillis = searchDebounceMillis,
            reorganizer = reorganizer,
            recovery = recovery
        )

    /** A focused view's route for [deckId], in the current workspace and dataset (as the list would open it). */
    fun focusRoute(deckId: Long): DecksViewModel.DeckFocusRoute =
        DecksViewModel.DeckFocusRoute(deckId, runBlocking { settings.currentActivePairId() }, runBlocking { settings.currentDatasetEpoch() })

    /** A shared expanded-deck state over this environment's settings, as the app holds one (B2.4c). */
    fun expansionSession(): DeckExpansionSession = DeckExpansionSession(settings, expansionWriters)

    /**
     * The recursive Decks screen's state (B2.4b) from the real ViewModel: the first ready state after [act] that
     * satisfies [until]. Expanding writes the remembered expansion, so a test that acts passes an **isolated** settings
     * store (`testsupport.IsolatedSettings`).
     */
    fun decksScreenState(
        fontClass: FontClass = FontClass.NORMAL,
        act: DecksViewModel.() -> Unit = {},
        focus: DecksViewModel.DeckFocusRoute? = null,
        until: (DecksUiState.Ready) -> Boolean = { true }
    ): DecksUiState.Ready = runBlocking {
        val vm = decksViewModel(focus)
        try {
            vm.setFontClass(fontClass)
            withTimeout(10_000) {
                vm.state.filterIsInstance<DecksUiState.Ready>().first()
                vm.act()
                vm.state.filterIsInstance<DecksUiState.Ready>().first { until(it) }
            }
        } finally {
            vm.flushPendingExpansion()
            vm.stopAndWait()
        }
    }

    /** The Decks screen with every deck expanded ("Expand all"): what is reachable inline. Isolated settings only. */
    fun decksScreenAllExpanded(fontClass: FontClass = FontClass.NORMAL): DecksUiState.Ready =
        decksScreenState(fontClass, act = { expandAll() }, until = { s -> s.rows.none { it.lead == RowLead.EXPAND } })

    /** What the real Decks screen ViewModel publishes for the active workspace (the B2.2 grouping its deletion uses). */
    fun decksScreen(): List<DeckGroup> = runBlocking {
        val vm = decksViewModel()
        try {
            withTimeoutOrNull(10_000) { vm.groups.first { it.isNotEmpty() } } ?: emptyList()
        } finally {
            vm.stopAndWait()
        }
    }

    fun visibleOnDecksScreen(): Set<String> =
        decksScreen().flatMap { g -> listOf(g.parent.name) + g.children.map { it.name } }.toSet()

    /** Due / new counts of the real review queue for [deckId] (null = global session), ignoring the daily cap. */
    fun queue(deckId: Long?): Pair<Int, Int> = runBlocking {
        val q = review.buildQueue(deckId, includeNew = true, respectDailyLimit = false)
        q.dueCount to q.newCount
    }

    fun queueCardIds(deckId: Long?): List<Long> = runBlocking {
        review.buildQueue(deckId, includeNew = true, respectDailyLimit = false).cards.map { it.card.id }
    }

    fun integrity(): HierarchyIntegrityProbe.Report = HierarchyIntegrityProbe.inspect(db.openHelper.readableDatabase)

    override fun close() {
        expansionWriters.cancel()
        db.close()
    }
}

/**
 * Cancels this view model's coroutines **and waits until they have finished**, so none of them (e.g. Room's flow clean-up,
 * which runs after cancellation on the flow's dispatcher) touches a database the test is about to close. A bare
 * `cancel()` returns at once and leaves that clean-up racing the close. Not to be called on the main thread.
 */
internal fun androidx.lifecycle.ViewModel.stopAndWait() = runBlocking {
    withTimeout(10_000) { viewModelScope.coroutineContext.job.cancelAndJoin() }
}
