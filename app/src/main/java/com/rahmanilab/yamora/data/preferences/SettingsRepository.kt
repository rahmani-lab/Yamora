package com.rahmanilab.yamora.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rahmanilab.yamora.data.preferences.model.AppSettings
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.SchedulerType
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.data.preferences.model.TtsAccent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * DataStore-backed store for [AppSettings] plus a couple of internal bookkeeping values (the
 * one-time seed flag and the per-day "new cards studied" counter used to enforce the daily limit).
 */
class SettingsRepository(
    context: Context,
    /** The preference store; the app always uses the default. Tests pass an isolated one. */
    private val store: DataStore<Preferences> = context.dataStore
) {

    val settings: Flow<AppSettings> = store.data.map { it.toAppSettings() }

    suspend fun current(): AppSettings = store.data.first().toAppSettings()

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME] = mode.name }
    suspend fun setBrandPalette(palette: BrandPalette) = edit { it[Keys.PALETTE] = palette.name }
    suspend fun setSurfaceMode(mode: SurfaceMode) = edit { it[Keys.SURFACE] = mode.name }
    suspend fun setReaderTextScale(scale: Float) = edit { it[Keys.READER_SCALE] = scale.coerceIn(0.8f, 1.8f) }
    suspend fun setAccent(accent: TtsAccent) = edit { it[Keys.ACCENT] = accent.name }
    suspend fun setSpeechRate(rate: Float) = edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.5f, 1.5f) }
    suspend fun setSelectedVoice(voice: String?) = edit {
        if (voice == null) it.remove(Keys.VOICE) else it[Keys.VOICE] = voice
    }
    suspend fun setAutoPlay(enabled: Boolean) = edit { it[Keys.AUTO_PLAY] = enabled }
    suspend fun setShowPhonetic(show: Boolean) = edit { it[Keys.SHOW_PHONETIC] = show }
    suspend fun setDailyNewLimit(limit: Int) = edit { it[Keys.DAILY_NEW_LIMIT] = limit.coerceIn(0, 500) }
    suspend fun setSessionLength(minutes: Int) = edit { it[Keys.SESSION_LENGTH] = minutes.coerceIn(0, 600) }
    suspend fun setReminderEnabled(enabled: Boolean) = edit { it[Keys.REMINDER_ENABLED] = enabled }
    suspend fun setReminderTime(hour: Int, minute: Int) = edit {
        it[Keys.REMINDER_HOUR] = hour.coerceIn(0, 23)
        it[Keys.REMINDER_MINUTE] = minute.coerceIn(0, 59)
    }
    suspend fun setSchedulerType(type: SchedulerType) = edit { it[Keys.SCHEDULER] = type.name }

    // --- active language pair (global workspace) ---

    val activePairId: Flow<Long> = store.data.map { it[Keys.ACTIVE_PAIR] ?: 1L }

    suspend fun currentActivePairId(): Long = store.data.first()[Keys.ACTIVE_PAIR] ?: 1L

    suspend fun setActivePairId(id: Long) = edit { it[Keys.ACTIVE_PAIR] = id }

    // --- AI auto-fill provider selection (the key itself lives in SecureKeyStore) ---

    val aiProviderName: Flow<String> = store.data.map { it[Keys.AI_PROVIDER] ?: "GEMINI" }

    suspend fun currentAiProviderName(): String =
        store.data.first()[Keys.AI_PROVIDER] ?: "GEMINI"

    suspend fun setAiProviderName(name: String) = edit { it[Keys.AI_PROVIDER] = name }

    // --- Dictionary source for auto-fill definitions/pronunciation ---

    val dictionarySourceName: Flow<String> =
        store.data.map { it[Keys.DICTIONARY_SOURCE] ?: "FREE_DICTIONARY" }

    suspend fun currentDictionarySourceName(): String =
        store.data.first()[Keys.DICTIONARY_SOURCE] ?: "FREE_DICTIONARY"

    suspend fun setDictionarySourceName(name: String) = edit { it[Keys.DICTIONARY_SOURCE] = name }

    // --- Smart Practice styles (custom prompt templates + active selection) ---

    val customPracticeStylesJson: Flow<String> =
        store.data.map { it[Keys.PRACTICE_STYLES] ?: "" }

    suspend fun currentCustomPracticeStylesJson(): String =
        store.data.first()[Keys.PRACTICE_STYLES] ?: ""

    suspend fun setCustomPracticeStylesJson(json: String) = edit { it[Keys.PRACTICE_STYLES] = json }

    val activePracticeStyleId: Flow<String> =
        store.data.map { it[Keys.ACTIVE_PRACTICE_STYLE] ?: "" }

    suspend fun currentActivePracticeStyleId(): String =
        store.data.first()[Keys.ACTIVE_PRACTICE_STYLE] ?: ""

    suspend fun setActivePracticeStyleId(id: String) = edit { it[Keys.ACTIVE_PRACTICE_STYLE] = id }

    // --- Master switch for every cloud AI feature (default on) ---

    val aiEnabled: Flow<Boolean> = store.data.map { it[Keys.AI_ENABLED] ?: true }

    suspend fun currentAiEnabled(): Boolean = store.data.first()[Keys.AI_ENABLED] ?: true

    suspend fun setAiEnabled(enabled: Boolean) = edit { it[Keys.AI_ENABLED] = enabled }

    // --- AI model per provider, and the optional fallback provider ---

    fun aiModel(providerName: String): Flow<String> =
        store.data.map { it[modelKey(providerName)] ?: "" }

    suspend fun currentAiModel(providerName: String): String =
        store.data.first()[modelKey(providerName)] ?: ""

    suspend fun setAiModel(providerName: String, model: String) = edit {
        if (model.isBlank()) it.remove(modelKey(providerName)) else it[modelKey(providerName)] = model.trim()
    }

    val aiFallbackProviderName: Flow<String> =
        store.data.map { it[Keys.AI_FALLBACK] ?: "" }

    suspend fun currentAiFallbackProviderName(): String =
        store.data.first()[Keys.AI_FALLBACK] ?: ""

    suspend fun setAiFallbackProviderName(name: String) = edit {
        if (name.isBlank()) it.remove(Keys.AI_FALLBACK) else it[Keys.AI_FALLBACK] = name
    }

    private fun modelKey(providerName: String) = stringPreferencesKey("ai_model_$providerName")

    // --- Writing & Grammar prompts (separate from the vocabulary Smart Practice styles) ---

    val customWritingPromptsJson: Flow<String> =
        store.data.map { it[Keys.WRITING_PROMPTS] ?: "" }

    suspend fun currentCustomWritingPromptsJson(): String =
        store.data.first()[Keys.WRITING_PROMPTS] ?: ""

    suspend fun setCustomWritingPromptsJson(json: String) = edit { it[Keys.WRITING_PROMPTS] = json }

    val activeWritingPromptId: Flow<String> =
        store.data.map { it[Keys.ACTIVE_WRITING_PROMPT] ?: "" }

    suspend fun currentActiveWritingPromptId(): String =
        store.data.first()[Keys.ACTIVE_WRITING_PROMPT] ?: ""

    suspend fun setActiveWritingPromptId(id: String) = edit { it[Keys.ACTIVE_WRITING_PROMPT] = id }

    // --- Cross-workspace saving: the vocabulary deck words were last saved to ---

    suspend fun currentLastVocabularyDeckId(): Long =
        store.data.first().let { if (it[Keys.FULL_RESTORE_PENDING] == true) null else it[Keys.LAST_VOCAB_DECK] } ?: -1L

    suspend fun setLastVocabularyDeckId(id: Long) = edit { it[Keys.LAST_VOCAB_DECK] = id }

    // --- Quick Word Lookup (IN_APP | SYSTEM_WIDE) ---

    val quickLookupModeName: Flow<String> =
        store.data.map { it[Keys.QUICK_LOOKUP] ?: "IN_APP" }

    suspend fun currentQuickLookupModeName(): String =
        store.data.first()[Keys.QUICK_LOOKUP] ?: "IN_APP"

    suspend fun setQuickLookupModeName(name: String) = edit { it[Keys.QUICK_LOOKUP] = name }

    // --- Add-card convenience: the deck the user last added a card to ---

    // Like the study-deck exclusions, the remembered decks name ids of the database they were saved with: ignored while a
    // full restore is pending and dropped when it completes, so a restored deck that reuses the id is never preselected.
    suspend fun currentLastDeckId(): Long =
        store.data.first().let { if (it[Keys.FULL_RESTORE_PENDING] == true) null else it[Keys.LAST_DECK] } ?: -1L

    suspend fun setLastDeckId(id: Long) = edit { it[Keys.LAST_DECK] = id }

    // --- Decks excluded from global (all-decks) review and practice ---

    //
    // Deck ids only mean something for the database they were saved with. A full restore replaces that database, so the
    // stored exclusions are invalid from the moment a restore starts until it is settled (see the full-restore section
    // below): while the marker is set they are ignored, never applied to the restored decks.

    val excludedDeckIds: Flow<Set<Long>> = store.data.map { it.validExcludedDeckIds() }

    suspend fun currentExcludedDeckIds(): Set<Long> = store.data.first().validExcludedDeckIds()

    suspend fun setDeckIncludedInGlobal(deckId: Long, included: Boolean) = edit { prefs ->
        val current = prefs.validExcludedDeckIds().toMutableSet()
        if (included) current.remove(deckId) else current.add(deckId)
        prefs[Keys.EXCLUDED_DECKS] = current.map { it.toString() }.toSet()
        prefs.remove(Keys.FULL_RESTORE_PENDING)
    }

    /** Include/exclude many decks at once (a parent deck and all its descendants). */
    suspend fun setDecksIncludedInGlobal(deckIds: Collection<Long>, included: Boolean) = edit { prefs ->
        val current = prefs.validExcludedDeckIds().toMutableSet()
        if (included) current.removeAll(deckIds.toSet()) else current.addAll(deckIds)
        prefs[Keys.EXCLUDED_DECKS] = current.map { it.toString() }.toSet()
        prefs.remove(Keys.FULL_RESTORE_PENDING)
    }

    private fun Preferences.validExcludedDeckIds(): Set<Long> =
        if (this[Keys.FULL_RESTORE_PENDING] == true) emptySet() else this[Keys.EXCLUDED_DECKS].toDeckIds()

    private fun Set<String>?.toDeckIds(): Set<Long> =
        this.orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    // --- Full database restore (ImportExportRepository.restoreBackupJson) ---

    /** Before the restore transaction: from now on the stored deck exclusions are ignored. */
    suspend fun beginFullRestore() = edit { it[Keys.FULL_RESTORE_PENDING] = true }

    /** The restore did not commit (failure or cancellation): the old database and its exclusions stay valid. */
    suspend fun abortFullRestore() = edit { it.remove(Keys.FULL_RESTORE_PENDING) }

    /**
     * The restore committed: in **one** atomic preference write, drop the exclusions and remembered decks of the replaced
     * database, switch to the restored workspace and clear the marker. If this write fails the marker stays, so the old exclusions remain
     * ignored, and [recoverInterruptedFullRestore] finishes the job at the next launch.
     */
    suspend fun completeFullRestore(activePairId: Long) = edit {
        it.remove(Keys.EXCLUDED_DECKS)
        it.remove(Keys.LAST_DECK)
        it.remove(Keys.LAST_VOCAB_DECK)
        it[Keys.ACTIVE_PAIR] = activePairId
        it.remove(Keys.FULL_RESTORE_PENDING)
    }

    /**
     * At launch: a marker left behind means a restore's preference step did not finish. Whether or not that restore
     * committed cannot be known here, so the exclusions are dropped (the safe direction: every deck takes part in
     * review again; no learning data is affected). Returns whether anything was recovered.
     */
    suspend fun recoverInterruptedFullRestore(): Boolean {
        if (store.data.first()[Keys.FULL_RESTORE_PENDING] != true) return false
        edit {
            it.remove(Keys.EXCLUDED_DECKS)
            it.remove(Keys.LAST_DECK)
            it.remove(Keys.LAST_VOCAB_DECK)
            it.remove(Keys.FULL_RESTORE_PENDING)
        }
        return true
    }

    suspend fun isFullRestorePending(): Boolean = store.data.first()[Keys.FULL_RESTORE_PENDING] == true

    // --- one-time database seeding flag ---

    suspend fun isSeeded(): Boolean = store.data.first()[Keys.SEEDED] ?: false

    suspend fun markSeeded() = edit { it[Keys.SEEDED] = true }

    // --- daily "new cards studied" counter (resets automatically each day) ---

    suspend fun newCardsStudiedToday(todayEpochDay: Long): Int {
        val prefs = store.data.first()
        val storedDay = prefs[Keys.NEW_STUDIED_DAY] ?: -1L
        return if (storedDay == todayEpochDay) prefs[Keys.NEW_STUDIED_COUNT] ?: 0 else 0
    }

    fun newCardsStudiedTodayFlow(todayEpochDay: Long): Flow<Int> =
        store.data.map { prefs ->
            val storedDay = prefs[Keys.NEW_STUDIED_DAY] ?: -1L
            if (storedDay == todayEpochDay) prefs[Keys.NEW_STUDIED_COUNT] ?: 0 else 0
        }

    suspend fun recordNewCardsStudied(count: Int, todayEpochDay: Long) {
        if (count <= 0) return
        edit { prefs ->
            val storedDay = prefs[Keys.NEW_STUDIED_DAY] ?: -1L
            val base = if (storedDay == todayEpochDay) prefs[Keys.NEW_STUDIED_COUNT] ?: 0 else 0
            prefs[Keys.NEW_STUDIED_DAY] = todayEpochDay
            prefs[Keys.NEW_STUDIED_COUNT] = base + count
        }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    private fun Preferences.toAppSettings() = AppSettings(
        themeMode = ThemeMode.fromName(this[Keys.THEME]),
        brandPalette = BrandPalette.fromName(this[Keys.PALETTE]),
        surfaceMode = SurfaceMode.fromName(this[Keys.SURFACE]),
        readerTextScale = this[Keys.READER_SCALE] ?: 1.0f,
        ttsAccent = TtsAccent.fromName(this[Keys.ACCENT]),
        speechRate = this[Keys.SPEECH_RATE] ?: 1.0f,
        selectedVoice = this[Keys.VOICE],
        autoPlayPronunciation = this[Keys.AUTO_PLAY] ?: true,
        showPhonetic = this[Keys.SHOW_PHONETIC] ?: true,
        dailyNewLimit = this[Keys.DAILY_NEW_LIMIT] ?: 20,
        sessionLengthMinutes = this[Keys.SESSION_LENGTH] ?: 0,
        reminderEnabled = this[Keys.REMINDER_ENABLED] ?: false,
        reminderHour = this[Keys.REMINDER_HOUR] ?: 20,
        reminderMinute = this[Keys.REMINDER_MINUTE] ?: 0,
        schedulerType = SchedulerType.fromName(this[Keys.SCHEDULER])
    )

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("brand_palette")
        val SURFACE = stringPreferencesKey("surface_mode")
        val READER_SCALE = floatPreferencesKey("reader_text_scale")
        val ACCENT = stringPreferencesKey("tts_accent")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val VOICE = stringPreferencesKey("tts_voice")
        val AUTO_PLAY = booleanPreferencesKey("auto_play")
        val SHOW_PHONETIC = booleanPreferencesKey("show_phonetic")
        val DAILY_NEW_LIMIT = intPreferencesKey("daily_new_limit")
        val SESSION_LENGTH = intPreferencesKey("session_length")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val SCHEDULER = stringPreferencesKey("scheduler_type")
        val ACTIVE_PAIR = longPreferencesKey("active_pair_id")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val PRACTICE_STYLES = stringPreferencesKey("practice_styles")
        val ACTIVE_PRACTICE_STYLE = stringPreferencesKey("active_practice_style")
        val SEEDED = booleanPreferencesKey("seeded")
        val NEW_STUDIED_DAY = longPreferencesKey("new_studied_day")
        val NEW_STUDIED_COUNT = intPreferencesKey("new_studied_count")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val AI_FALLBACK = stringPreferencesKey("ai_fallback_provider")
        val WRITING_PROMPTS = stringPreferencesKey("writing_prompts")
        val ACTIVE_WRITING_PROMPT = stringPreferencesKey("active_writing_prompt")
        val LAST_VOCAB_DECK = longPreferencesKey("last_vocab_deck_id")
        val QUICK_LOOKUP = stringPreferencesKey("quick_lookup_mode")
        val LAST_DECK = longPreferencesKey("last_deck_id")
        val EXCLUDED_DECKS = stringSetPreferencesKey("excluded_deck_ids")
        val FULL_RESTORE_PENDING = booleanPreferencesKey("full_restore_pending")
        val DICTIONARY_SOURCE = stringPreferencesKey("dictionary_source")
    }
}
