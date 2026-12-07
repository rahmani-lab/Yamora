package com.rahmanilab.yamora.data.repository

import androidx.room.withTransaction
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.YamoraDatabase
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.domain.model.Language
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.util.TextUtils
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow

/** A pair resolved into rich [Language] values for the UI/TTS. */
data class LanguagePair(
    val id: Long,
    val source: Language,
    val target: Language,
    val name: String = "",
    val mode: WorkspaceMode = WorkspaceMode.LANGUAGE
) {
    companion object {
        fun from(entity: LanguagePairEntity) = LanguagePair(
            id = entity.id,
            source = Language.fromCode(entity.sourceCode),
            target = Language.fromCode(entity.targetCode),
            name = entity.name,
            mode = WorkspaceMode.fromName(entity.mode)
        )
    }
}

/** Result of [LanguagePairRepository.createWorkspace]: the workspace id and whether it already existed. */
data class WorkspaceCreation(val id: Long, val existed: Boolean)

/** The workspace's [WorkspaceMode]. */
val LanguagePairEntity.workspaceMode: WorkspaceMode get() = WorkspaceMode.fromName(mode)

/** What to call the workspace in lists: its name, or "Persian → English" for an unnamed language pair. */
val LanguagePairEntity.displayTitle: String
    get() = name.ifBlank {
        val src = Language.fromCode(sourceCode).displayName.substringBefore(" —").trim()
        val tgt = Language.fromCode(targetCode).displayName.substringBefore(" —").trim()
        "$src → $tgt"
    }

private const val MAX_NAME_ATTEMPTS = 50

class LanguagePairRepository(
    private val db: YamoraDatabase,
    private val settingsRepository: SettingsRepository
) {

    private val pairDao get() = db.languagePairDao()
    private val deckDao get() = db.deckDao()

    fun observePairs(): Flow<List<LanguagePairEntity>> = pairDao.observeAll()

    val activePairId: Flow<Long> = settingsRepository.activePairId

    /** The active workspace's mode; drives which parts of the UI are shown. */
    val activeMode: Flow<WorkspaceMode> =
        combine(observePairs(), activePairId) { pairs, id ->
            (pairs.firstOrNull { it.id == id } ?: pairs.firstOrNull())?.workspaceMode ?: WorkspaceMode.LANGUAGE
        }.distinctUntilChanged()

    suspend fun getPair(id: Long): LanguagePairEntity? = pairDao.getById(id)

    suspend fun activePair(): LanguagePair {
        val id = settingsRepository.currentActivePairId()
        val entity = pairDao.getById(id) ?: pairDao.getAll().firstOrNull() ?: ensureDefault()
        return LanguagePair.from(entity)
    }

    /** BCP-47 tag of the active pair's target language, for defaulting a new card's TTS locale. */
    suspend fun activeTargetTtsTag(): String = activePair().target.ttsTag

    /** Create the app's default pair on first run (or after a wipe) and mark it active. */
    suspend fun ensureDefault(): LanguagePairEntity {
        pairDao.getAll().firstOrNull()?.let { return it }
        val id = pairDao.insert(
            LanguagePairEntity(sourceCode = "fa", targetCode = "en", createdAt = System.currentTimeMillis())
        ).takeIf { it != -1L } ?: pairDao.find("fa", "en", "")!!.id
        settingsRepository.setActivePairId(id)
        return pairDao.getById(id)!!
    }

    /**
     * Makes sure the active workspace id names an existing workspace; if it does not (for example after a restore whose
     * final preference write failed), the first workspace becomes active. Returns the active id.
     */
    suspend fun ensureActivePairValid(): Long {
        val active = settingsRepository.currentActivePairId()
        if (pairDao.getById(active) != null) return active
        val fallback = ensureDefault()
        if (fallback.id != active) settingsRepository.setActivePairId(fallback.id)
        return fallback.id
    }

    /** Create (or reuse) a language pair and return its id. */
    suspend fun createPair(sourceCode: String, targetCode: String): Long =
        createWorkspace(WorkspaceMode.LANGUAGE, sourceCode, targetCode, name = "").id

    /**
     * Create a workspace of the requested [mode]. A GENERAL workspace is identified by its [name]
     * (languages are irrelevant there and stored as English→English); a LANGUAGE one by its
     * (source, target) pair.
     *
     * An existing workspace is only reused when it has the same identity **and the same mode**.
     * If the identity is taken by a workspace of the other mode, a distinct name ("… (2)") is used,
     * so the new workspace is never silently replaced by one of the wrong type. The stored row is
     * read back and corrected if it does not carry the requested mode.
     */
    suspend fun createWorkspace(
        mode: WorkspaceMode,
        sourceCode: String,
        targetCode: String,
        name: String
    ): WorkspaceCreation {
        val (src, tgt) = if (mode == WorkspaceMode.GENERAL) "en" to "en" else sourceCode to targetCode
        var title = name.trim()
        val existing = pairDao.find(src, tgt, title)
        if (existing != null) {
            if (existing.workspaceMode == mode) return WorkspaceCreation(existing.id, existed = true)
            // uniqueName's predicate is not suspending, so look the taken names up first.
            val taken = (1..MAX_NAME_ATTEMPTS)
                .map { n -> if (n == 1) title else "${title.ifBlank { "Workspace" }} ($n)" }
                .filter { pairDao.find(src, tgt, it) != null }
                .toSet()
            title = TextUtils.uniqueName(title) { it in taken }
        }
        var id = pairDao.insert(
            LanguagePairEntity(
                sourceCode = src,
                targetCode = tgt,
                createdAt = System.currentTimeMillis(),
                name = title,
                mode = mode.name
            )
        )
        if (id == -1L) id = pairDao.find(src, tgt, title)?.id ?: return WorkspaceCreation(-1L, existed = false)
        // Read back: whatever was stored must be the type (and languages) the user picked.
        pairDao.getById(id)?.let { stored ->
            if (stored.mode != mode.name || stored.sourceCode != src || stored.targetCode != tgt) {
                pairDao.update(stored.copy(sourceCode = src, targetCode = tgt, mode = mode.name))
            }
        }
        return WorkspaceCreation(id, existed = false)
    }

    /**
     * Rename a workspace and/or switch its mode; existing decks and cards are untouched. Pass
     * [sourceCode]/[targetCode] only when turning a GENERAL workspace into a language one (so it
     * gets real languages); null keeps what is stored. Returns an error message, or null on success.
     */
    suspend fun updateWorkspace(
        id: Long,
        name: String,
        mode: WorkspaceMode,
        sourceCode: String? = null,
        targetCode: String? = null
    ): String? = db.withTransaction {
        DatasetGeneration.checkCaller()
        val current = pairDao.getById(id) ?: return@withTransaction null
        val src = sourceCode ?: current.sourceCode
        val tgt = targetCode ?: current.targetCode
        val title = name.trim()
        if (mode == WorkspaceMode.LANGUAGE && src == tgt) return@withTransaction "Source and target languages must differ."
        if (mode == WorkspaceMode.GENERAL && title.isEmpty()) return@withTransaction "Give the workspace a name."
        val clash = pairDao.find(src, tgt, title)
        if (clash != null && clash.id != id) return@withTransaction "A workspace like this already exists."
        pairDao.update(current.copy(sourceCode = src, targetCode = tgt, name = title, mode = mode.name))
        null
    }

    suspend fun setActive(id: Long) = settingsRepository.setActivePairId(id)

    /**
     * Delete a pair. Refuses if it still has decks or is the only remaining pair, returning a short
     * reason instead; the caller surfaces it.
     */
    suspend fun deletePair(pair: LanguagePairEntity): String? {
        val refusal = db.withTransaction {
            DatasetGeneration.checkCaller()
            if (pairDao.count() <= 1) return@withTransaction "You need at least one language pair."
            if (deckDao.countByPair(pair.id) > 0) return@withTransaction "This pair still has decks. Move or delete them first."
            // Its Reading library goes with it (chapters cascade); nothing may point at a deleted workspace.
            db.readingDao().deleteBooksForWorkspace(pair.id)
            pairDao.delete(pair)
            null
        }
        if (refusal != null) return refusal
        if (settingsRepository.currentActivePairId() == pair.id) {
            pairDao.getAll().firstOrNull()?.let { settingsRepository.setActivePairId(it.id) }
        }
        return null
    }
}
