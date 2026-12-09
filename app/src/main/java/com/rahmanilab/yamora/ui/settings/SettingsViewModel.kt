package com.rahmanilab.yamora.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.backup.ImportExportRepository
import com.rahmanilab.yamora.data.practice.PracticeStyleRepository
import com.rahmanilab.yamora.data.practice.WritingPromptRepository
import com.rahmanilab.yamora.data.autofill.AiChatService
import com.rahmanilab.yamora.data.backup.BackupSource
import com.rahmanilab.yamora.data.backup.FullBackupCheck
import com.rahmanilab.yamora.data.backup.RecoveryBackup
import com.rahmanilab.yamora.data.backup.RecoveryBackupRepository
import com.rahmanilab.yamora.data.backup.RecoveryBackupSummary
import com.rahmanilab.yamora.data.net.AiErrors
import com.rahmanilab.yamora.data.repository.DictionaryCacheRepository
import com.rahmanilab.yamora.data.repository.ReadingRepository
import com.rahmanilab.yamora.data.translate.OfflineTranslator
import com.rahmanilab.yamora.domain.model.QuickLookupMode
import com.rahmanilab.yamora.domain.practice.WritingPrompt
import com.rahmanilab.yamora.lookup.QuickLookupManager
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.preferences.model.AppSettings
import com.rahmanilab.yamora.data.preferences.model.SchedulerType
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.data.preferences.model.TtsAccent
import com.rahmanilab.yamora.data.repository.AiConfigRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.DictionaryConfigRepository
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.domain.model.AiProvider
import com.rahmanilab.yamora.domain.model.DictionarySource
import com.rahmanilab.yamora.domain.model.Language
import com.rahmanilab.yamora.domain.practice.PracticeStyle
import com.rahmanilab.yamora.tts.PronunciationManager
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.ui.backup.DataOperationRunner
import com.rahmanilab.yamora.ui.backup.DataOperationUi
import com.rahmanilab.yamora.ui.backup.PickedFile
import com.rahmanilab.yamora.work.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val reminderScheduler: ReminderScheduler,
    private val pronunciationManager: PronunciationManager,
    private val importExportRepository: ImportExportRepository,
    private val aiConfigRepository: AiConfigRepository,
    private val practiceStyleRepository: PracticeStyleRepository,
    private val languagePairRepository: LanguagePairRepository,
    private val deckRepository: DeckRepository,
    private val dictionaryConfigRepository: DictionaryConfigRepository,
    private val writingPromptRepository: WritingPromptRepository,
    private val quickLookupManager: QuickLookupManager,
    private val dictionaryCacheRepository: DictionaryCacheRepository,
    private val offlineTranslator: OfflineTranslator,
    private val aiChatService: AiChatService,
    private val readingRepository: ReadingRepository,
    private val recoveryBackupRepository: RecoveryBackupRepository
) : ViewModel() {

    /** The active pair's target language — drives the TTS locale, voice list and voice test. */
    val activeTargetLanguage: StateFlow<Language> = languagePairRepository.activePairId
        .map { languagePairRepository.activePair().target }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Language.ENGLISH)

    /**
     * The active workspace's decks as two trees — Reading (book/chapter decks) and regular decks —
     * each deck carrying whether it counts toward global review/practice.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val studyDecks: StateFlow<StudyDecksTree> = settingsRepository.activePairId
        .flatMapLatest { pairId -> deckRepository.observeDecksForPair(pairId) }
        .combine(settingsRepository.excludedDeckIds) { decks, excluded -> decks to excluded }
        .combine(readingRepository.observeLinkedDeckIds()) { (decks, excluded), readingIds ->
            buildStudyDecksTree(
                decks.map { DeckLite(it.id, it.name, it.parentId) },
                excluded,
                readingIds.toSet()
            )
        }
        .flowOn(Dispatchers.Default) // the tree is built off the main thread (B2.2)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StudyDecksTree(emptyList(), emptyList()))

    /** Switch a deck — and, when [ids] holds a whole subtree, all of its sub-decks — on or off. */
    fun setDecksIncluded(ids: Collection<Long>, included: Boolean) = launch {
        settingsRepository.setDecksIncludedInGlobal(ids, included)
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val aiProvider: StateFlow<AiProvider> = aiConfigRepository.provider
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiProvider.GEMINI)

    /** Whether the currently selected provider has a saved API key. */
    val hasApiKey: StateFlow<Boolean> = aiConfigRepository.provider
        .map { aiConfigRepository.hasKey(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val aiEnabled: StateFlow<Boolean> = aiConfigRepository.enabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setAiEnabled(enabled: Boolean) = launch { aiConfigRepository.setEnabled(enabled) }

    // --- model id + fallback provider ---

    /** The model id in use for the selected provider (custom, or the provider's default). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val aiModel: StateFlow<String> = aiConfigRepository.provider
        .flatMapLatest { aiConfigRepository.modelFor(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiProvider.GEMINI.defaultModel)

    fun setAiModel(model: String) = launch {
        aiConfigRepository.setModel(aiConfigRepository.currentProvider(), model)
        _messages.tryEmit("Model saved.")
    }

    /** Back to the provider's built-in default model. */
    fun resetAiModel() = launch { aiConfigRepository.setModel(aiConfigRepository.currentProvider(), "") }

    val aiFallback: StateFlow<AiProvider?> = aiConfigRepository.fallbackProvider
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val keyChanges = MutableStateFlow(0)

    val hasFallbackKey: StateFlow<Boolean> = combine(aiConfigRepository.fallbackProvider, keyChanges) { p, _ -> p }
        .map { p -> p != null && aiConfigRepository.hasKey(p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setAiFallback(provider: AiProvider?) = launch { aiConfigRepository.setFallback(provider) }

    fun saveFallbackKey(key: String) = launch {
        val provider = aiConfigRepository.currentFallback() ?: return@launch
        if (key.isBlank()) return@launch
        aiConfigRepository.setKey(provider, key)
        keyChanges.value++
        _messages.tryEmit("Fallback key saved securely on this device.")
    }

    fun clearFallbackKey() = launch {
        val provider = aiConfigRepository.currentFallback() ?: return@launch
        aiConfigRepository.clearKey(provider)
        keyChanges.value++
    }

    // --- OpenRouter: live list of free models (so presets can never be stale) ---

    private val _openRouterFree = MutableStateFlow<List<String>>(emptyList())
    val openRouterFreeModels: StateFlow<List<String>> = _openRouterFree

    fun refreshOpenRouterFreeModels() = launch {
        runCatching { aiChatService.openRouterFreeModels() }
            .onSuccess {
                _openRouterFree.value = it
                _messages.tryEmit("Found ${it.size} free OpenRouter models.")
            }
            .onFailure { _messages.tryEmit(AiErrors.friendlyMessage(it)) }
    }

    // --- offline translation (ML Kit) models ---

    data class OfflineModelsUi(val downloaded: Set<String> = emptySet(), val busy: Set<String> = emptySet())

    private val _offlineModels = MutableStateFlow(OfflineModelsUi())
    val offlineModels: StateFlow<OfflineModelsUi> = _offlineModels

    fun refreshOfflineModels() = launch {
        val downloaded = runCatching { offlineTranslator.downloadedCodes() }.getOrDefault(emptySet())
        _offlineModels.value = _offlineModels.value.copy(downloaded = downloaded)
    }

    /** Whether ML Kit has a model for [code] (some app languages may be unsupported). */
    fun isOfflineSupported(code: String) = offlineTranslator.isSupported(code)

    fun downloadOfflineModel(code: String) = launch {
        _offlineModels.value = _offlineModels.value.copy(busy = _offlineModels.value.busy + code)
        runCatching { offlineTranslator.download(code) }
            .onFailure { _messages.tryEmit("Download failed — check your connection and try again.") }
        _offlineModels.value = _offlineModels.value.copy(busy = _offlineModels.value.busy - code)
        refreshOfflineModels()
    }

    fun deleteOfflineModel(code: String) = launch {
        _offlineModels.value = _offlineModels.value.copy(busy = _offlineModels.value.busy + code)
        runCatching { offlineTranslator.delete(code) }
        _offlineModels.value = _offlineModels.value.copy(busy = _offlineModels.value.busy - code)
        refreshOfflineModels()
    }

    // --- dictionary cache ---

    val dictionaryCacheCount: StateFlow<Int> = dictionaryCacheRepository.count
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun clearDictionaryCache() = launch {
        dictionaryCacheRepository.clear()
        _messages.tryEmit("Dictionary cache cleared.")
    }

    val practiceStyles: StateFlow<List<PracticeStyle>> = practiceStyleRepository.styles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeStyle.presets)

    val activePracticeStyleId: StateFlow<String> = practiceStyleRepository.activeStyleId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeStyle.DEFAULT_ID)

    val quickLookupMode: StateFlow<QuickLookupMode> = quickLookupManager.mode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QuickLookupMode.IN_APP)

    /** Saves the mode and enables/disables the system-wide PROCESS_TEXT activity accordingly. */
    fun setQuickLookupMode(mode: QuickLookupMode) = launch {
        _quickLookupOk.value = quickLookupManager.setMode(mode)
    }

    fun quickLookupTestIntent() = quickLookupManager.testIntent()

    private val _quickLookupOk = MutableStateFlow(true)

    /**
     * Whether the system state matches the chosen mode (the "Yamora" text-selection entry is
     * registered when system-wide is on, and absent when it is off). False means it didn't take.
     */
    val quickLookupOk: StateFlow<Boolean> = _quickLookupOk

    val writingPrompts: StateFlow<List<WritingPrompt>> = writingPromptRepository.prompts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WritingPrompt.presets)

    val activeWritingPromptId: StateFlow<String> = writingPromptRepository.activePromptId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WritingPrompt.DEFAULT_ID)

    fun setActiveWritingPrompt(id: String) = launch { writingPromptRepository.setActive(id) }
    fun saveWritingPrompt(prompt: WritingPrompt) = launch { writingPromptRepository.save(prompt) }
    fun deleteWritingPrompt(id: String) = launch { writingPromptRepository.delete(id) }

    fun setActivePracticeStyle(id: String) = launch { practiceStyleRepository.setActive(id) }
    fun savePracticeStyle(style: PracticeStyle) = launch { practiceStyleRepository.saveCustom(style) }
    fun deletePracticeStyle(id: String) = launch { practiceStyleRepository.deleteCustom(id) }

    /** Installed voices for the active target language, for the Settings voice picker. */
    val voices: StateFlow<List<String>> =
        combine(pronunciationManager.isReady, activeTargetLanguage) { ready, lang -> ready to lang }
            .filter { it.first }
            .map { pronunciationManager.availableVoices(it.second.ttsTag) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTheme(mode: ThemeMode) = launch { settingsRepository.setThemeMode(mode) }
    fun setBrandPalette(palette: BrandPalette) = launch { settingsRepository.setBrandPalette(palette) }
    fun setSurfaceMode(mode: SurfaceMode) = launch { settingsRepository.setSurfaceMode(mode) }
    fun setAccent(accent: TtsAccent) = launch { settingsRepository.setAccent(accent) }
    fun setSpeechRate(rate: Float) = launch { settingsRepository.setSpeechRate(rate) }
    fun setVoice(name: String?) = launch { settingsRepository.setSelectedVoice(name) }
    fun setAutoPlay(enabled: Boolean) = launch { settingsRepository.setAutoPlay(enabled) }
    fun setShowPhonetic(show: Boolean) = launch { settingsRepository.setShowPhonetic(show) }
    fun setDailyNewLimit(limit: Int) = launch { settingsRepository.setDailyNewLimit(limit) }
    fun setSessionLength(minutes: Int) = launch { settingsRepository.setSessionLength(minutes) }
    fun setScheduler(type: SchedulerType) = launch { settingsRepository.setSchedulerType(type) }

    // --- Dictionary source (definitions + pronunciation) ---

    val dictionarySource: StateFlow<DictionarySource> = dictionaryConfigRepository.source
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DictionarySource.FREE_DICTIONARY)

    /** Whether the selected source has a saved key (keyless sources report true). */
    val dictionaryReady: StateFlow<Boolean> = dictionaryConfigRepository.source
        .map { dictionaryConfigRepository.isUsable(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setDictionarySource(source: DictionarySource) = launch {
        dictionaryConfigRepository.setSource(source)
    }

    fun saveDictionaryKey(key: String) = launch {
        if (key.isBlank()) return@launch
        dictionaryConfigRepository.setKey(dictionaryConfigRepository.currentSource(), key)
        _messages.tryEmit("Dictionary key saved securely on this device.")
    }

    fun clearDictionaryKey() = launch {
        dictionaryConfigRepository.clearKey(dictionaryConfigRepository.currentSource())
        _messages.tryEmit("Dictionary key removed.")
    }

    // --- AI auto-fill (BYOK) ---

    fun setAiProvider(provider: AiProvider) = launch { aiConfigRepository.setProvider(provider) }

    fun saveApiKey(key: String) = launch {
        if (key.isBlank()) return@launch
        aiConfigRepository.setKey(aiConfigRepository.currentProvider(), key)
        _messages.tryEmit("API key saved securely on this device.")
    }

    fun clearApiKey() = launch {
        aiConfigRepository.clearKey(aiConfigRepository.currentProvider())
        _messages.tryEmit("API key removed.")
    }

    fun setReminderEnabled(enabled: Boolean) = launch {
        settingsRepository.setReminderEnabled(enabled)
        applyReminder()
    }

    fun setReminderTime(hour: Int, minute: Int) = launch {
        settingsRepository.setReminderTime(hour, minute)
        applyReminder()
    }

    /** Preview the current voice/rate with a sample word in the active target language. */
    fun testVoice() {
        val current = settings.value
        val target = activeTargetLanguage.value
        val locale = PronunciationManager.resolveTtsLocale(target.ttsTag, current.ttsAccent)
        pronunciationManager.speak(target.sampleWord, locale, current.selectedVoice, current.speechRate)
    }

    // ------------------------------------------------------------ data import/export

    fun exportCards(resolver: ContentResolver, uri: Uri, asJson: Boolean) = viewModelScope.launch {
        runCatching {
            val text = if (asJson) importExportRepository.exportCardsJson()
            else importExportRepository.exportCardsCsv()
            writeText(resolver, uri, text)
        }.onSuccess { _messages.tryEmit("Cards exported.") }
            .onFailure { _messages.tryEmit("Export failed: ${it.message}") }
    }

    fun exportBackup(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        runCatching { writeText(resolver, uri, importExportRepository.exportBackupJson()) }
            .onSuccess { _messages.tryEmit("Backup saved.") }
            .onFailure { _messages.tryEmit("Backup failed: ${it.message}") }
    }

    fun importCards(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        runCatching {
            val text = readText(resolver, uri)
            val trimmed = text.trimStart()
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                importExportRepository.importJson(text)
            } else {
                importExportRepository.importCsv(text)
            }
        }.onSuccess { _messages.tryEmit(it.message) }
            .onFailure { _messages.tryEmit("Import failed: ${it.message}") }
    }

    fun importAnki(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        runCatching { importExportRepository.importAnkiTsv(readText(resolver, uri)) }
            .onSuccess { _messages.tryEmit(it.message) }
            .onFailure { _messages.tryEmit("Anki import failed: ${it.message}") }
    }

    // ---------------------------------------------------------------- full restore / merge / undo (B2.0.2b)

    /** Restore and merge of a full-backup file, and Undo: dialogs, real stages, one operation at a time. */
    val operations = DataOperationRunner(viewModelScope)
    private var inspection: Job? = null

    /** A file was picked: read it as a full backup (nothing is changed), then ask Merge or Replace. */
    fun onBackupFilePicked(resolver: ContentResolver, uri: Uri) {
        if (operations.busy || inspection?.isActive == true) return
        val file = PickedFile(
            label = uri.lastPathSegment.orEmpty(),
            sizeBytes = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()?.takeIf { it >= 0 },
            open = { resolver.openInputStream(uri) ?: throw java.io.IOException("The file could not be opened.") }
        )
        operations.update { DataOperationUi.Running(ImportExportRepository.Phase.CHECKING) }
        inspection = viewModelScope.launch {
            val check = try {
                importExportRepository.inspectBackup(BackupSource { file.open() }, file.sizeBytes)
            } catch (e: CancellationException) {
                operations.update { DataOperationUi.None }
                throw e
            } catch (e: Exception) {
                FullBackupCheck.Invalid(e.message ?: "The file could not be read.")
            }
            when (check) {
                is FullBackupCheck.Invalid -> {
                    operations.update { DataOperationUi.None }
                    operations.message(UiText.raw("${check.reason} Your current data was not changed."))
                }
                is FullBackupCheck.Valid -> operations.update { DataOperationUi.ConfirmFile(file, RecoveryBackupSummary.of(check.backup)) }
            }
        }
    }

    fun setSafetyBackup(on: Boolean) = operations.update {
        when (it) {
            is DataOperationUi.ConfirmFile -> it.copy(safetyBackup = on)
            is DataOperationUi.ConfirmRecovery -> it.copy(safetyBackup = on)
            else -> it
        }
    }

    /** Non-destructive: adds the backup's cards to the current data (atomically), skipping duplicates. */
    fun confirmMerge() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmFile ?: return
        operations.run { progress ->
            importExportRepository.mergeBackup(BackupSource { confirm.source.open() }, confirm.source.sizeBytes, confirm.safety(), progress)
        }
    }

    /** Replaces all current data with the backup (atomically); an empty backup was already confirmed in the dialog. */
    fun confirmReplace() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmFile ?: return
        operations.run { progress ->
            importExportRepository.restoreBackup(
                BackupSource { confirm.source.open() }, confirm.source.sizeBytes, confirm.safety(),
                allowEmptyBackup = confirm.isEmpty, progress = progress
            )
        }
    }

    /** Undo after a restore or merge: restore the recovery backup made just before it (asks first). */
    fun requestUndo(backup: RecoveryBackup, finishedAt: Long) {
        viewModelScope.launch {
            operations.show(DataOperationUi.ConfirmRecovery(backup, undo = true, reviewsSince = recoveryBackupRepository.reviewsSince(finishedAt)))
        }
    }

    fun confirmRecovery() {
        val confirm = operations.ui.value as? DataOperationUi.ConfirmRecovery ?: return
        val safety = if (confirm.safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP
        operations.run { progress -> recoveryBackupRepository.restore(confirm.backup, safety, progress) }
    }

    fun cancelOperation() {
        if (inspection?.isActive == true) inspection?.cancel() else operations.cancel()
    }

    fun dismissOperation() = operations.dismiss()

    private fun DataOperationUi.ConfirmFile.safety() =
        if (safetyBackup) ImportExportRepository.SafetyBackup.CREATE else ImportExportRepository.SafetyBackup.SKIP

    private suspend fun writeText(resolver: ContentResolver, uri: Uri, text: String) =
        withContext(Dispatchers.IO) {
            resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
                ?: error("Could not open file for writing")
        }

    private suspend fun readText(resolver: ContentResolver, uri: Uri): String =
        withContext(Dispatchers.IO) {
            resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                ?: error("Could not open file for reading")
        }

    private suspend fun applyReminder() {
        val current = settingsRepository.current()
        if (current.reminderEnabled) {
            reminderScheduler.schedule(current.reminderHour, current.reminderMinute)
        } else {
            reminderScheduler.cancel()
        }
    }

    init {
        refreshOfflineModels()
        launch { _quickLookupOk.value = quickLookupManager.syncComponentState() }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    appContainer.settingsRepository,
                    appContainer.reminderScheduler,
                    appContainer.pronunciationManager,
                    appContainer.importExportRepository,
                    appContainer.aiConfigRepository,
                    appContainer.practiceStyleRepository,
                    appContainer.languagePairRepository,
                    appContainer.deckRepository,
                    appContainer.dictionaryConfigRepository,
                    appContainer.writingPromptRepository,
                    appContainer.quickLookupManager,
                    appContainer.dictionaryCacheRepository,
                    appContainer.offlineTranslator,
                    appContainer.aiChatService,
                    appContainer.readingRepository,
                    appContainer.recoveryBackupRepository
                )
            }
        }
    }
}
