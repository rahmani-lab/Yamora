package com.rahmanilab.yamora.ui.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.local.entity.LanguagePairEntity
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.data.repository.displayTitle
import com.rahmanilab.yamora.data.repository.toDeckRecord
import com.rahmanilab.yamora.domain.hierarchy.DeckForest
import com.rahmanilab.yamora.domain.hierarchy.SiblingOrder
import com.rahmanilab.yamora.data.translate.OfflineTranslator
import com.rahmanilab.yamora.data.repository.workspaceMode
import com.rahmanilab.yamora.domain.autofill.AutoFillEngine
import com.rahmanilab.yamora.domain.autofill.AutoFillOutcome
import com.rahmanilab.yamora.domain.model.Example
import com.rahmanilab.yamora.domain.model.Language
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.tts.PronunciationManager
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.appContainer
import com.rahmanilab.yamora.ui.navigation.Routes
import com.rahmanilab.yamora.util.TextUtils
import com.rahmanilab.yamora.util.WordHit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The word popup: what was looked up and what the lookup found. */
data class WordLookup(
    val word: String,
    val sentence: String,
    /** Where the word came from ("Book — Chapter", or empty), stored on the saved card. */
    val source: String = "",
    /** Character range in the reader text, or -1 when the word did not come from the reader. */
    val start: Int = -1,
    val endExclusive: Int = -1,
    val loading: Boolean = true,
    val error: String? = null,
    /** Served from the local cache (instant, offline). */
    val fromCache: Boolean = false,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val meaning: String = "",
    val definition: String = "",
    val extraExamples: List<Example> = emptyList(),
    val tags: List<String> = emptyList(),
    /** The deck already holds this word with this part of speech. */
    val duplicate: Boolean = false,
    val saving: Boolean = false,
    /** On-device (ML Kit) translation of the word into the native language, shown with every lookup. */
    val offlineText: String = "",
    val offlineStatus: OfflineStatus = OfflineStatus.IDLE,
    /** Name of the language the offline translation is into (for the download prompt). */
    val offlineLanguage: String = "",
    /**
     * On-device English gloss, only when neither the studied nor the native language is English:
     * it stands in for the dictionary definition that exists only for English words.
     */
    val offlineEnglish: String = ""
) {
    /** The card's back: cloud meaning, else the on-device translation, else the English definition. */
    val backText: String get() = meaning.ifBlank { offlineText }.ifBlank { definition }
    val canSave: Boolean get() = !loading && !saving && !duplicate && backText.isNotBlank()
}

/** State of the on-device translation shown in the lookup sheet. */
enum class OfflineStatus { IDLE, TRANSLATING, READY, NEEDS_DOWNLOAD, DOWNLOADING, UNSUPPORTED, FAILED }

/** A selectable deck in the picker. */
data class DeckOption(val id: Long, val label: String)

/** All decks of one workspace, for the grouped (cross-workspace) deck picker. */
data class DeckGroup(
    val workspaceId: Long,
    val title: String,
    val mode: WorkspaceMode,
    val decks: List<DeckOption>
)

data class WordLookupUiState(
    val lookup: WordLookup? = null,
    val groups: List<DeckGroup> = emptyList(),
    val selectedDeckId: Long = Routes.NO_ID
) {
    val hasDecks: Boolean get() = groups.any { it.decks.isNotEmpty() }
    val selectedLabel: String
        get() = groups.firstNotNullOfOrNull { g ->
            g.decks.firstOrNull { it.id == selectedDeckId }?.let { "${g.title} › ${it.label}" }
        }.orEmpty()
}

/**
 * Tap-a-word lookup shared by the Reading screen and the system-wide PROCESS_TEXT activity: looks
 * the word up (dictionary + AI, with the surrounding sentence as context), lets the user pick the
 * part of speech, and saves a card into any deck of **any workspace** — so a word met in a General
 * (lecture-notes) workspace can land in a Language workspace's vocabulary deck.
 */
class WordLookupViewModel(
    private val cardRepository: CardRepository,
    private val deckRepository: DeckRepository,
    private val languagePairRepository: LanguagePairRepository,
    private val autoFillEngine: AutoFillEngine,
    private val settingsRepository: SettingsRepository,
    private val pronunciationManager: PronunciationManager,
    private val offlineTranslator: OfflineTranslator
) : ViewModel() {

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    private val _uiState = MutableStateFlow(WordLookupUiState())
    val uiState: StateFlow<WordLookupUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    private var pairs: List<LanguagePairEntity> = emptyList()
    private var decks: List<DeckEntity> = emptyList()

    /** The language pair the lookup is translated for: that of the chosen vocabulary deck. */
    private var lookupPair: LanguagePairEntity? = null
    private val ready = CompletableDeferred<Unit>()
    private var lookupJob: Job? = null

    init {
        viewModelScope.launch(dataSession) {
            pairs = languagePairRepository.observePairs().first()
            decks = deckRepository.observeDecks().first()
            val activeId = languagePairRepository.activePair().id
            val languagePairIds = pairs.filter { it.workspaceMode == WorkspaceMode.LANGUAGE }.map { it.id }.toSet()

            // Default to the last-used VOCABULARY deck, even when reading inside a General workspace.
            val lastVocab = settingsRepository.currentLastVocabularyDeckId()
            val lastAny = settingsRepository.currentLastDeckId()
            fun isVocab(d: DeckEntity) = d.languagePairId in languagePairIds
            val selected = decks.firstOrNull { it.id == lastVocab && isVocab(it) }
                ?: decks.firstOrNull { it.id == lastAny && isVocab(it) }
                ?: decks.firstOrNull { it.languagePairId == activeId && isVocab(it) }
                ?: decks.firstOrNull { isVocab(it) }
                ?: decks.firstOrNull()

            lookupPair = selected?.let { d -> pairs.firstOrNull { it.id == d.languagePairId } }
                ?.takeIf { it.workspaceMode == WorkspaceMode.LANGUAGE }
                ?: pairs.firstOrNull { it.workspaceMode == WorkspaceMode.LANGUAGE }
                ?: pairs.firstOrNull { it.id == activeId }
                ?: pairs.firstOrNull()

            _uiState.update { it.copy(groups = buildGroups(), selectedDeckId = selected?.id ?: Routes.NO_ID) }
            ready.complete(Unit)
        }
    }

    /** Language workspaces first, then General ones; decks named "Book › Lesson" when nested. */
    /**
     * Each workspace's decks in hierarchy order (by name), labelled with their whole path ("A › B › C"), so decks at any
     * depth, and identically named ones in different places, can be told apart (B2.5a).
     */
    private fun buildGroups(): List<DeckGroup> {
        val forest = DeckForest.build(decks.map { it.toDeckRecord() }, SiblingOrder.BY_NAME)
        return pairs
            .sortedBy { if (it.workspaceMode == WorkspaceMode.LANGUAGE) 0 else 1 }
            .map { pair ->
                DeckGroup(
                    workspaceId = pair.id,
                    title = pair.displayTitle,
                    mode = pair.workspaceMode,
                    decks = forest.preOrder(pair.id).map { id -> DeckOption(id, forest.pathNamesOf(id).joinToString(" › ")) }
                )
            }
            .filter { it.decks.isNotEmpty() }
    }

    // --- entry points ---

    /** A word was tapped in the reader: open the popup and look it up. */
    fun onWordTapped(hit: WordHit, source: String) {
        // Capitalised only because it opens a sentence → look up / save the lower-case word.
        val word = if (hit.atSentenceStart && hit.word.drop(1).none { it.isUpperCase() }) {
            hit.word.lowercase()
        } else {
            hit.word
        }
        begin(WordLookup(word, hit.sentence, source, hit.start, hit.endExclusive))
    }

    /**
     * Text selected in another app (ACTION_PROCESS_TEXT). A word or short phrase is looked up as-is;
     * longer selections use their first word, with the whole selection as the context sentence.
     */
    fun onTextSelected(selection: CharSequence?) {
        val text = selection?.toString()?.trim().orEmpty().replace(Regex("\\s+"), " ")
        if (text.isBlank()) return
        val trim: (String) -> String = { it.trim { c -> !c.isLetterOrDigit() } }
        val words = text.split(' ').map(trim).filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val phrase = words.size <= MAX_PHRASE_WORDS
        val word = if (phrase) words.joinToString(" ") else words.first()
        val sentence = if (words.size > 1) text else ""
        begin(WordLookup(word, sentence))
    }

    private fun begin(lookup: WordLookup) {
        viewModelScope.launch(dataSession) {
            ready.await()
            _uiState.update { it.copy(lookup = lookup) }
            translateOffline()
            runLookup(pinnedPos = "", refresh = false)
        }
    }

    // --- lookup ---

    /**
     * Re-run the lookup for the sense the user picked in the part-of-speech field. This bypasses
     * the local cache and overwrites its entry with the fresh result.
     */
    fun lookUpAgain() {
        val lookup = _uiState.value.lookup ?: return
        runLookup(pinnedPos = lookup.partOfSpeech.trim(), refresh = true)
    }

    private fun runLookup(pinnedPos: String, refresh: Boolean) {
        val current = _uiState.value.lookup ?: return
        val pair = lookupPair
        val source = pair?.sourceCode ?: "fa"
        val target = pair?.targetCode ?: "en"
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch(dataSession) {
            setLookup { it.copy(loading = true, error = null, fromCache = false) }
            // The sentence is passed along so the AI tier can pick the sense that fits.
            when (val outcome = autoFillEngine.enrich(current.word, source, target, pinnedPos, current.sentence, refresh)) {
                is AutoFillOutcome.Success -> {
                    val d = outcome.data
                    setLookup {
                        it.copy(
                            loading = false,
                            // A non-fatal AI problem (e.g. rate limit) is shown beside the result.
                            error = d.warning.ifBlank { null },
                            fromCache = d.fromCache,
                            phonetic = d.phonetic,
                            partOfSpeech = d.partOfSpeech.ifBlank { pinnedPos },
                            meaning = d.meaning,
                            definition = d.definition,
                            extraExamples = d.examples,
                            tags = d.tags
                        )
                    }
                }
                is AutoFillOutcome.Unavailable -> setLookup { it.copy(loading = false, error = outcome.reason) }
                is AutoFillOutcome.Error -> setLookup { it.copy(loading = false, error = outcome.message) }
            }
            refreshDuplicate()
        }
    }

    // --- on-device translation (ML Kit) ---

    private var offlineJob: Job? = null

    /** Translate the looked-up word into the native language on the device (no key, no network). */
    private fun translateOffline() {
        val lookup = _uiState.value.lookup ?: return
        val pair = lookupPair ?: return
        val from = pair.targetCode
        val to = pair.sourceCode
        val toName = Language.fromCode(to).displayName.substringBefore(" —").trim()
        offlineJob?.cancel()
        offlineJob = viewModelScope.launch(dataSession) {
            setLookup { it.copy(offlineStatus = OfflineStatus.TRANSLATING, offlineLanguage = toName, offlineText = "", offlineEnglish = "") }
            val status = try {
                when (offlineTranslator.availability(from, to)) {
                    OfflineTranslator.Availability.Ready -> {
                        val text = offlineTranslator.translate(lookup.word, from, to)
                        setLookup { it.copy(offlineText = text) }
                        // Also give an English gloss (the English model is already required as pivot).
                        if (from != ENGLISH && to != ENGLISH) {
                            runCatching { offlineTranslator.translate(lookup.word, from, ENGLISH) }
                                .getOrNull()?.takeIf { it.isNotBlank() }
                                ?.let { gloss -> setLookup { it.copy(offlineEnglish = gloss) } }
                        }
                        OfflineStatus.READY
                    }
                    is OfflineTranslator.Availability.NeedsDownload -> OfflineStatus.NEEDS_DOWNLOAD
                    OfflineTranslator.Availability.Unsupported -> OfflineStatus.UNSUPPORTED
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                OfflineStatus.FAILED
            }
            setLookup { it.copy(offlineStatus = status) }
        }
    }

    /** One-time model download for the current language pair, then translate. */
    fun downloadOfflineModels() {
        val pair = lookupPair ?: return
        offlineJob?.cancel()
        offlineJob = viewModelScope.launch(dataSession) {
            setLookup { it.copy(offlineStatus = OfflineStatus.DOWNLOADING) }
            try {
                offlineTranslator.downloadFor(pair.targetCode, pair.sourceCode)
                translateOffline()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setLookup { it.copy(offlineStatus = OfflineStatus.FAILED) }
            }
        }
    }

    // --- default destination deck ---

    /**
     * Pre-select [deckId] (e.g. the chapter's own sub-deck) as the destination. Ignored when the
     * deck no longer exists, so a deleted linked deck just leaves the usual default in place. The
     * picker stays editable.
     */
    fun setPreferredDeck(deckId: Long?) {
        if (deckId == null) return
        viewModelScope.launch(dataSession) {
            ready.await()
            val deck = decks.firstOrNull { it.id == deckId } ?: return@launch
            _uiState.update { it.copy(selectedDeckId = deck.id) }
            pairs.firstOrNull { it.id == deck.languagePairId }
                ?.takeIf { it.workspaceMode == WorkspaceMode.LANGUAGE }
                ?.let { lookupPair = it }
        }
    }

    private fun duplicateText(word: String, partOfSpeech: String): UiText {
        val pos = partOfSpeech.trim()
        return UiText.of(R.string.lookup_duplicate_message, word.trim(), if (pos.isEmpty()) "" else " ($pos)")
    }

    fun setPartOfSpeech(value: String) {
        setLookup { it.copy(partOfSpeech = value) }
        viewModelScope.launch(dataSession) { refreshDuplicate() }
    }

    /** Pick the destination deck — in any workspace. Moving to another language re-runs the lookup. */
    fun selectDeck(id: Long) {
        _uiState.update { it.copy(selectedDeckId = id) }
        val pair = decks.firstOrNull { it.id == id }?.let { d -> pairs.firstOrNull { it.id == d.languagePairId } }
        if (pair != null && pair.workspaceMode == WorkspaceMode.LANGUAGE && pair.id != lookupPair?.id) {
            lookupPair = pair
            val lookup = _uiState.value.lookup
            if (lookup != null) {
                translateOffline()
                runLookup(pinnedPos = lookup.partOfSpeech.trim(), refresh = false)
                return
            }
        }
        viewModelScope.launch(dataSession) { refreshDuplicate() }
    }

    fun dismiss() {
        lookupJob?.cancel()
        _uiState.update { it.copy(lookup = null) }
    }

    fun speak(word: String) {
        viewModelScope.launch(dataSession) {
            val accent = settingsRepository.current().ttsAccent
            val code = lookupPair?.targetCode ?: "en"
            pronunciationManager.speak(word, PronunciationManager.resolveTtsLocale(code, accent))
        }
    }

    /** Same deck + word + part of speech is a duplicate; another part of speech is a new card. */
    private suspend fun refreshDuplicate() {
        val state = _uiState.value
        val lookup = state.lookup ?: return
        val duplicate = state.selectedDeckId > 0 &&
            cardRepository.isDuplicate(state.selectedDeckId, lookup.word, lookup.partOfSpeech)
        setLookup { it.copy(duplicate = duplicate) }
    }

    fun saveToDeck() {
        val state = _uiState.value
        val lookup = state.lookup ?: return
        if (state.selectedDeckId <= 0) {
            _messages.tryEmit(UiText.of(R.string.reading_no_decks))
            return
        }
        if (lookup.backText.isBlank()) {
            _messages.tryEmit(UiText.of(R.string.lookup_no_definition))
            return
        }
        viewModelScope.launch(dataSession) {
            setLookup { it.copy(saving = true) }
            val examples = (listOf(Example(lookup.sentence)) + lookup.extraExamples)
                .filter { it.text.isNotBlank() }
                .distinctBy { TextUtils.normalizeKey(it.text) }
                .take(3)
            val targetCode = lookupPair?.targetCode ?: "en"
            val card = CardEntity(
                deckId = state.selectedDeckId,
                word = lookup.word,
                partOfSpeech = lookup.partOfSpeech.trim(),
                phonetic = lookup.phonetic,
                meaning = lookup.backText,
                englishDefinition = lookup.definition,
                examples = examples,
                source = lookup.source,
                languageCode = Language.fromCode(targetCode).ttsTag,
                createdAt = 0L,
                updatedAt = 0L
            )
            val id = cardRepository.addCardIfNew(card, lookup.tags)
            if (id == null) {
                setLookup { it.copy(saving = false, duplicate = true) }
                _messages.tryEmit(duplicateText(lookup.word, lookup.partOfSpeech))
            } else {
                // Remembered separately from the general "last deck" so a General workspace's own
                // decks never become the default vocabulary destination.
                settingsRepository.setLastVocabularyDeckId(state.selectedDeckId)
                _messages.tryEmit(UiText.of(R.string.lookup_saved, lookup.word, state.selectedLabel))
                _uiState.update { it.copy(lookup = null) }
            }
        }
    }

    private fun setLookup(block: (WordLookup) -> WordLookup) {
        _uiState.update { s -> s.lookup?.let { s.copy(lookup = block(it)) } ?: s }
    }

    companion object {
        /** Selections up to this many words are looked up as a phrase. */
        const val MAX_PHRASE_WORDS = 4
        private const val ENGLISH = "en"

        val Factory = viewModelFactory {
            initializer {
                WordLookupViewModel(
                    appContainer.cardRepository,
                    appContainer.deckRepository,
                    appContainer.languagePairRepository,
                    appContainer.autoFillEngine,
                    appContainer.settingsRepository,
                    appContainer.pronunciationManager,
                    appContainer.offlineTranslator
                )
            }
        }
    }
}
