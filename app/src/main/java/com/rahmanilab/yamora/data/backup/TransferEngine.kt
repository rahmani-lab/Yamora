package com.rahmanilab.yamora.data.backup

import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.CardLinkCrossRef
import com.rahmanilab.yamora.data.local.entity.CardScheduleEntity
import com.rahmanilab.yamora.data.local.entity.CardTagCrossRef
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.local.entity.ReadingBookEntity
import com.rahmanilab.yamora.data.local.entity.ReadingChapterEntity
import com.rahmanilab.yamora.data.local.entity.ReviewLogEntity
import com.rahmanilab.yamora.data.local.entity.TagEntity
import com.rahmanilab.yamora.data.repository.initialSchedule
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.DeckRecord
import com.rahmanilab.yamora.domain.transfer.CardFate
import com.rahmanilab.yamora.domain.transfer.CardKey
import com.rahmanilab.yamora.domain.transfer.CardPlan
import com.rahmanilab.yamora.domain.transfer.CardPlanner
import com.rahmanilab.yamora.domain.transfer.DeckAction
import com.rahmanilab.yamora.domain.transfer.DeckRef
import com.rahmanilab.yamora.domain.transfer.HierarchicalImportPlanner
import com.rahmanilab.yamora.domain.transfer.NewParent
import com.rahmanilab.yamora.domain.transfer.TransferCard
import com.rahmanilab.yamora.domain.transfer.TransferChoices
import com.rahmanilab.yamora.domain.transfer.TransferDeck
import com.rahmanilab.yamora.domain.transfer.TransferDestination
import com.rahmanilab.yamora.domain.transfer.TransferPlan
import com.rahmanilab.yamora.domain.transfer.TransferWorkspace
import com.rahmanilab.yamora.domain.transfer.WorkspaceReason
import com.rahmanilab.yamora.domain.transfer.WorkspaceTarget
import com.rahmanilab.yamora.util.TextUtils

/*
 * B2.6 (M1): one engine for everything that adds data from a file — the full-backup merge (HD-18), the selective import
 * and the card-file import. Each format is turned into a [TransferSource]; the engine plans it against the current data
 * ([compute], the preview) and writes exactly that plan ([execute], the commit). The caller runs [compute] again inside
 * the commit's transaction and compares: equal computations are the same import, so the preview and the result agree
 * (OD-9); a different one is refused as stale and nothing is written.
 */

/** A deck of the source, with what a created deck keeps. */
data class SourceDeck(val deck: TransferDeck, val description: String, val createdAt: Long)

/**
 * A card of the source: its fields ([template]; its `id` and `deckId` are the source's), with what comes with it. A null
 * [schedule] starts the card as new.
 */
class SourceCard(
    val template: CardEntity,
    val tags: List<String>,
    val schedule: CardScheduleEntity?,
    val reviewLogs: List<ReviewLogEntity>
)

data class SourceChapter(val id: Long, val title: String, val orderIndex: Int, val content: String, val deckId: Long?)

data class SourceBook(
    val id: Long,
    val workspaceId: Long,
    val title: String,
    val description: String,
    val deckId: Long?,
    val chapters: List<SourceChapter>
)

/** Everything a file would add, in the planner's terms. Ids are the file's own. */
class TransferSource(
    val workspaces: List<TransferWorkspace>,
    val decks: List<SourceDeck>,
    val cards: List<SourceCard>,
    val cardLinks: List<CardLinkCrossRef>,
    val books: List<SourceBook>
)

/** A card end of a link: a card this import adds (by source id), or an existing card. */
sealed interface CardEnd {
    data class Added(val sourceCardId: Long) : CardEnd
    data class Existing(val cardId: Long) : CardEnd
}

/** Where a source book goes. */
sealed interface BookTarget {
    data class Existing(val bookId: Long) : BookTarget
    data object New : BookTarget
    /** Into the book an earlier source book of the same title creates. */
    data class SameAs(val sourceBookId: Long) : BookTarget
}

/** What happens to one source book: where it goes and which of its chapters are added (source ids, in order). */
data class BookFate(val sourceBookId: Long, val target: BookTarget, val newChapters: List<Long>)

/**
 * The preview of an import, and what its commit must find again: the plan, each card's and book's fate, the links it adds
 * and the counts it reports. Null parts while the plan still has choices to make.
 */
data class TransferComputation(
    val generation: Long,
    val plan: TransferPlan,
    val cards: CardPlan?,
    val books: List<BookFate>?,
    val links: List<Pair<CardEnd, CardEnd>>?,
    val counts: TransferCounts?
) {
    val isResolved: Boolean get() = counts != null
}

/** A workspace as the preview names it (the UI words it). */
data class WorkspaceLabel(val id: Long, val mode: String, val sourceCode: String, val targetCode: String, val name: String)

/**
 * An existing deck the user may choose, with its path — and, so that decks of the same name at the same place can be
 * told apart, its own cards and sub-decks.
 */
data class DeckCandidate(val deckId: Long, val path: List<String>, val cards: Int, val subDecks: Int)

/** A choice the user must make before the import can run. */
sealed interface TransferQuestion {
    /** Where a source workspace goes: a new workspace, or one of [candidates]. */
    data class Workspace(
        val sourceWorkspaceId: Long,
        val source: WorkspaceLabel?,
        val reason: WorkspaceReason,
        val candidates: List<WorkspaceLabel>
    ) : TransferQuestion

    /** Where a source deck goes: into one of [candidates], or a separate new deck there. */
    data class Deck(
        val sourceDeckId: Long,
        val sourcePath: List<String>,
        val workspace: WorkspaceLabel?,
        val candidates: List<DeckCandidate>
    ) : TransferQuestion
}

/** What the preview shows besides the counts. */
data class TransferOverview(
    val questions: List<TransferQuestion>,
    /** Workspaces this import creates. */
    val newWorkspaces: List<WorkspaceLabel>,
    /** Existing workspaces that receive content. */
    val usedWorkspaces: List<WorkspaceLabel>
)

internal class TransferEngine(private val db: YamoraDatabase) {

    private class Destination(
        val workspaces: List<LanguagePairEntity>,
        val decks: List<DeckEntity>,
        val planning: TransferDestination
    )

    private suspend fun destination(defaultWorkspaceId: Long): Destination {
        val workspaces = db.languagePairDao().getAll()
        val decks = db.deckDao().getAll()
        return Destination(
            workspaces,
            decks,
            TransferDestination(
                workspaces.map { TransferWorkspace(it.id, it.mode, it.sourceCode, it.targetCode, it.name) },
                decks.map { DeckRecord(it.id, it.parentId, it.languagePairId, it.name, it.createdAt) },
                defaultWorkspaceId
            )
        )
    }

    /**
     * Plans [source] against the current data. **Call inside a database transaction**, so the plan is made against one
     * consistent state (and, for the commit, the state it writes to).
     */
    suspend fun compute(source: TransferSource, choices: TransferChoices, defaultWorkspaceId: Long): TransferComputation =
        compute(source, choices, destination(defaultWorkspaceId))

    private suspend fun compute(source: TransferSource, choices: TransferChoices, dest: Destination): TransferComputation {
        val generation = DatasetGeneration.inTransaction()
        val plan = HierarchicalImportPlanner.plan(
            source.workspaces, source.decks.map { it.deck }, dest.planning, choices,
            alsoWorkspaces = source.books.map { it.workspaceId }
        )
        if (!plan.isResolved) return TransferComputation(generation, plan, null, null, null, null)

        // ---- Cards: already there, repeated in the source, or added (with what comes with them).
        val cardDao = db.cardDao()
        // The cards already in each deck the plan merges into, by duplicate key (the only decks a card can already be in).
        val existingKeys = HashMap<Long, Map<String, Long>>()
        for (d in plan.decks) {
            val into = (d.action as? DeckAction.MergeInto)?.deckId ?: continue
            if (into !in existingKeys) existingKeys[into] = cardDao.cardKeysInDeck(into).associate { CardKey.of(it.word, it.partOfSpeech) to it.id }
        }
        val blank = source.cards.filterTo(HashSet()) { it.template.word.isBlank() }.mapTo(HashSet()) { it.template.id }
        val cards = CardPlanner.classify(
            plan,
            source.cards.map { TransferCard(it.template.id, it.template.deckId, CardKey.of(it.template.word, it.template.partOfSpeech)) },
            blank = { it in blank }
        ) { deckId -> existingKeys.getValue(deckId) }

        // ---- Links between cards: each end is an added card or an existing one; at least one end is added, no self-links.
        val links = linksOf(source, cards)

        // ---- Books and chapters, matched by title in their target workspace (existing content is never changed).
        val books = booksOf(source, plan)

        val counts = countsOf(source, plan, cards, books, links)
        return TransferComputation(generation, plan, cards, books, links, counts)
    }

    private fun linksOf(source: TransferSource, cards: CardPlan): List<Pair<CardEnd, CardEnd>> {
        fun end(sourceCardId: Long): CardEnd? = when (val fate = cards.fates[sourceCardId]) {
            is CardFate.Add -> CardEnd.Added(sourceCardId)
            is CardFate.AlreadyThere -> CardEnd.Existing(fate.existingCardId)
            is CardFate.RepeatedInSource -> when (val first = cards.fates[fate.firstSourceCardId]) {
                is CardFate.Add -> CardEnd.Added(fate.firstSourceCardId)
                is CardFate.AlreadyThere -> CardEnd.Existing(first.existingCardId)
                else -> null
            }
            else -> null
        }
        val seen = LinkedHashSet<Pair<CardEnd, CardEnd>>()
        for (link in source.cardLinks) {
            val a = end(link.cardId) ?: continue
            val b = end(link.linkedCardId) ?: continue
            if (a == b) continue
            if (a !is CardEnd.Added && b !is CardEnd.Added) continue // between existing cards: never changed
            seen += a to b
        }
        return seen.toList()
    }

    private suspend fun booksOf(source: TransferSource, plan: TransferPlan): List<BookFate> {
        val readingDao = db.readingDao()
        val targetByWorkspace = plan.workspaces.associate { it.sourceWorkspaceId to it.target!! }
        val existingBooks = readingDao.getAllBooks()
        // (target workspace id, title key) -> existing book; new workspaces hold no books yet.
        val byTitle = HashMap<Pair<Long, String>, ReadingBookEntity>()
        for (b in existingBooks) byTitle.putIfAbsent(b.workspaceId to matchKey(b.title), b)
        val createdByTitle = HashMap<Pair<WorkspaceTarget, String>, Long>() // -> first source book creating it
        val knownChapters = HashMap<Long, MutableSet<String>>() // existing book id -> chapter title keys
        val createdChapters = HashMap<Long, MutableSet<String>>() // first source book id -> chapter title keys
        val fates = ArrayList<BookFate>(source.books.size)
        for (book in source.books) {
            val ws = targetByWorkspace.getValue(book.workspaceId)
            val key = matchKey(book.title)
            val existing = (ws as? WorkspaceTarget.Existing)?.let { byTitle[it.workspaceId to key] }
            val target: BookTarget
            val titles: MutableSet<String>
            if (existing != null) {
                target = BookTarget.Existing(existing.id)
                titles = knownChapters.getOrPut(existing.id) { readingDao.getChapters(existing.id).mapTo(HashSet()) { matchKey(it.title) } }
            } else {
                val first = createdByTitle[ws to key]
                if (first != null) {
                    target = BookTarget.SameAs(first)
                    titles = createdChapters.getValue(first)
                } else {
                    target = BookTarget.New
                    createdByTitle[ws to key] = book.id
                    titles = HashSet<String>().also { createdChapters[book.id] = it }
                }
            }
            val added = book.chapters.sortedWith(compareBy({ it.orderIndex }, { it.id }))
                .filter { titles.add(matchKey(it.title)) }
                .map { it.id }
            fates += BookFate(book.id, target, added)
        }
        return fates
    }

    private fun countsOf(
        source: TransferSource,
        plan: TransferPlan,
        cards: CardPlan,
        books: List<BookFate>,
        links: List<Pair<CardEnd, CardEnd>>
    ): TransferCounts {
        var schedules = 0
        var reviews = 0
        var tagLinks = 0
        for (card in source.cards) {
            if (cards.fates[card.template.id] !is CardFate.Add) continue
            if (card.schedule != null) schedules++
            reviews += card.reviewLogs.size
            tagLinks += distinctTags(card.tags).size
        }
        val usedExisting = plan.workspaces.mapNotNull { (it.target as? WorkspaceTarget.Existing)?.workspaceId }.toSet()
        return TransferCounts(
            workspacesCreated = plan.workspacesCreated,
            workspacesUsed = usedExisting.size,
            decksCreated = plan.decksCreated,
            decksMerged = plan.decksMerged,
            cardsAdded = cards.added,
            cardsAlreadyThere = cards.alreadyThere,
            cardsRepeated = cards.repeatedInSource,
            blankCards = cards.blank,
            schedules = schedules,
            reviewRecords = reviews,
            tagLinks = tagLinks,
            cardLinks = links.size,
            books = books.count { it.target == BookTarget.New },
            chapters = books.sumOf { it.newChapters.size },
            repairedLinks = plan.repairedLinks
        )
    }

    // ------------------------------------------------------------------------------------------------ the preview

    /** The choices to make and the workspaces involved, with their names and paths (call inside the same transaction). */
    suspend fun overview(source: TransferSource, computation: TransferComputation, defaultWorkspaceId: Long): TransferOverview {
        val dest = destination(defaultWorkspaceId)
        val forest = DeckForest.build(dest.planning.decks)
        val labels = dest.workspaces.associate { it.id to WorkspaceLabel(it.id, it.mode, it.sourceCode, it.targetCode, it.name) }
        fun sourceLabel(w: TransferWorkspace?) = w?.let { WorkspaceLabel(it.id, it.mode, it.sourceCode, it.targetCode, it.name) }
        val plan = computation.plan
        val questions = ArrayList<TransferQuestion>()
        for (w in plan.pendingWorkspaces) {
            questions += TransferQuestion.Workspace(w.sourceWorkspaceId, sourceLabel(w.source), w.reason, w.candidates.mapNotNull { labels[it] })
        }
        val workspaceOf = plan.workspaces.associateBy { it.sourceWorkspaceId }
        for (d in plan.pendingDecks) {
            val ambiguous = d.action as DeckAction.Ambiguous
            val target = (workspaceOf[d.sourceWorkspaceId]?.target as? WorkspaceTarget.Existing)?.workspaceId
            questions += TransferQuestion.Deck(
                d.sourceDeckId,
                plan.sourcePathOf(d.sourceDeckId),
                target?.let { labels[it] },
                ambiguous.candidates.map { DeckCandidate(it, forest.pathNamesOf(it), db.cardDao().countInDeck(it), forest.childrenOf(it).size) }
            )
        }
        val newWorkspaces = plan.workspaces.filter { it.target == WorkspaceTarget.New }.mapNotNull { sourceLabel(it.source) }
        val used = plan.workspaces.mapNotNull { (it.target as? WorkspaceTarget.Existing)?.workspaceId }.distinct().mapNotNull { labels[it] }
        return TransferOverview(questions, newWorkspaces, used)
    }

    // ------------------------------------------------------------------------------------------------ the commit

    /**
     * Writes [computation] — which the caller has just computed again **inside this same transaction** and found equal
     * to the preview's. [afterCard] is called after each added card (its index among the added cards), for cancellation
     * checkpoints and tests. Returns the counts, which are [computation]'s.
     */
    suspend fun execute(source: TransferSource, computation: TransferComputation, afterCard: suspend (Int) -> Unit): TransferCounts {
        check(db.openHelper.writableDatabase.inTransaction()) { "an import must be written inside its transaction" }
        val plan = computation.plan
        val cards = checkNotNull(computation.cards)
        val now = System.currentTimeMillis()

        // ---- Workspaces.
        val workspaceIds = HashMap<Long, Long>()
        for (w in plan.workspaces) {
            workspaceIds[w.sourceWorkspaceId] = when (val t = checkNotNull(w.target)) {
                is WorkspaceTarget.Existing -> t.workspaceId
                WorkspaceTarget.New -> createWorkspace(checkNotNull(w.source), now)
            }
        }

        // ---- Decks, parents first. Created decks are dated just before now, in the source's own order, so they are
        //      shown among their new siblings as the source showed them (newest first).
        val sourceDecks = source.decks.associateBy { it.deck.id }
        val toCreate = plan.decks.filter { it.action is DeckAction.Create }
            .sortedWith(compareBy({ sourceDecks[it.sourceDeckId]?.createdAt ?: 0L }, { it.sourceDeckId }))
        val deckRank = toCreate.withIndex().associate { (i, d) -> d.sourceDeckId to i }
        val deckBase = now - toCreate.size
        val deckIds = HashMap<Long, Long>() // source deck id -> destination deck id (created or merged into)
        for (d in plan.decks) {
            when (val a = d.action) {
                is DeckAction.MergeInto -> deckIds[d.sourceDeckId] = a.deckId
                is DeckAction.Create -> {
                    val parentId = when (val p = a.parent) {
                        NewParent.TopLevel -> null
                        is NewParent.ExistingDeck -> p.deckId
                        is NewParent.CreatedDeck -> deckIds.getValue(p.sourceDeckId)
                    }
                    val sd = sourceDecks.getValue(d.sourceDeckId)
                    deckIds[d.sourceDeckId] = db.deckDao().insert(
                        DeckEntity(
                            name = sd.deck.name.trim(),
                            description = sd.description.trim(),
                            createdAt = deckBase + deckRank.getValue(d.sourceDeckId),
                            languagePairId = workspaceIds.getValue(d.sourceWorkspaceId),
                            parentId = parentId
                        )
                    )
                }
                else -> error("the plan is not resolved")
            }
        }
        fun deckOf(ref: DeckRef): Long = when (ref) {
            is DeckRef.Existing -> ref.deckId
            is DeckRef.Created -> deckIds.getValue(ref.sourceDeckId)
        }

        // ---- Cards, with their schedules, review history and tags. Dated just before now in the source's order, so
        //      new cards keep their relative place in the new-card queue and come after the cards already here.
        val added = source.cards.filter { cards.fates[it.template.id] is CardFate.Add }
        val cardRank = added.sortedWith(compareBy({ it.template.createdAt }, { it.template.id }))
            .withIndex().associate { (i, c) -> c.template.id to i }
        val cardBase = now - added.size
        val cardIds = HashMap<Long, Long>(added.size * 2) // source card id -> new card id
        val tagIds = HashMap<String, Long>()
        val cardDao = db.cardDao()
        val scheduleDao = db.cardScheduleDao()
        val tagDao = db.tagDao()
        val reviewDao = db.reviewLogDao()
        for ((index, card) in added.withIndex()) {
            val fate = cards.fates.getValue(card.template.id) as CardFate.Add
            val at = cardBase + cardRank.getValue(card.template.id)
            val newId = cardDao.insert(card.template.copy(id = 0, deckId = deckOf(fate.deck), createdAt = at, updatedAt = at))
            cardIds[card.template.id] = newId
            scheduleDao.upsert(card.schedule?.copy(cardId = newId) ?: initialSchedule(newId, now))
            for (name in distinctTags(card.tags)) {
                val tagId = tagIds.getOrPut(name) {
                    tagDao.getByName(name)?.id
                        ?: tagDao.insertTag(TagEntity(name = name)).takeIf { it != -1L }
                        ?: checkNotNull(tagDao.getByName(name)).id
                }
                tagDao.insertCrossRef(CardTagCrossRef(cardId = newId, tagId = tagId))
            }
            if (card.reviewLogs.isNotEmpty()) reviewDao.insertAll(card.reviewLogs.map { it.copy(id = 0, cardId = newId) })
            afterCard(index)
        }

        // ---- Links.
        val links = checkNotNull(computation.links).map { (a, b) -> CardLinkCrossRef(idOf(a, cardIds), idOf(b, cardIds)) }
        if (links.isNotEmpty()) db.cardLinkDao().insertAll(links)

        // ---- Books and chapters.
        val readingDao = db.readingDao()
        val sourceBooks = source.books.associateBy { it.id }
        val bookIds = HashMap<Long, Long>()
        for (fate in checkNotNull(computation.books)) {
            val book = sourceBooks.getValue(fate.sourceBookId)
            val bookId = when (val t = fate.target) {
                is BookTarget.Existing -> t.bookId
                is BookTarget.SameAs -> bookIds.getValue(t.sourceBookId)
                BookTarget.New -> readingDao.insertBook(
                    ReadingBookEntity(
                        title = book.title.trim(),
                        description = book.description,
                        createdAt = now,
                        updatedAt = now,
                        deckId = book.deckId?.let { deckIds[it] },
                        workspaceId = workspaceIds.getValue(book.workspaceId)
                    )
                )
            }
            bookIds[book.id] = bookId
            if (fate.newChapters.isEmpty()) continue
            val chapters = book.chapters.associateBy { it.id }
            var next = readingDao.maxOrderIndex(bookId) + 1
            for (chapterId in fate.newChapters) {
                val chapter = chapters.getValue(chapterId)
                readingDao.insertChapter(
                    ReadingChapterEntity(
                        bookId = bookId,
                        title = chapter.title.trim(),
                        orderIndex = next++,
                        content = chapter.content,
                        createdAt = now,
                        updatedAt = now,
                        deckId = chapter.deckId?.let { deckIds[it] }
                    )
                )
            }
            if (fate.target !is BookTarget.New) readingDao.touchBook(bookId, now)
        }
        return checkNotNull(computation.counts)
    }

    private fun idOf(end: CardEnd, cardIds: Map<Long, Long>): Long = when (end) {
        is CardEnd.Added -> cardIds.getValue(end.sourceCardId)
        is CardEnd.Existing -> end.cardId
    }

    /** A new workspace like [source]; a name already used by these languages gets " (2)", " (3)"… (unique index). */
    private suspend fun createWorkspace(source: TransferWorkspace, now: Long): Long {
        val dao = db.languagePairDao()
        val taken = HashSet<String>()
        var n = 1
        while (true) {
            val candidate = if (n == 1) source.name else "${source.name.ifBlank { "Workspace" }} ($n)"
            if (dao.find(source.sourceCode, source.targetCode, candidate) == null) break
            taken += candidate
            n++
        }
        val name = TextUtils.uniqueName(source.name) { it in taken }
        val id = dao.insert(LanguagePairEntity(sourceCode = source.sourceCode, targetCode = source.targetCode, createdAt = now, name = name, mode = source.mode))
        check(id != -1L) { "the new workspace could not be created" }
        return id
    }

    companion object {
        /** The tags a card gets: trimmed, non-blank, once each whatever their case (as the card editor applies them). */
        fun distinctTags(tags: List<String>): List<String> =
            tags.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    }
}
