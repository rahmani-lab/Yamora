package com.rahmanilab.yamora.ui.editcard

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rahmanilab.yamora.data.DatasetGeneration
import com.rahmanilab.yamora.data.local.entity.CardEntity
import com.rahmanilab.yamora.data.local.entity.DeckEntity
import com.rahmanilab.yamora.data.preferences.SettingsRepository
import com.rahmanilab.yamora.data.repository.CardRepository
import com.rahmanilab.yamora.data.repository.DeckRepository
import com.rahmanilab.yamora.data.repository.LanguagePairRepository
import com.rahmanilab.yamora.domain.autofill.AutoFillData
import com.rahmanilab.yamora.domain.autofill.AutoFillEngine
import com.rahmanilab.yamora.domain.autofill.AutoFillOutcome
import com.rahmanilab.yamora.domain.model.CardType
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.domain.model.Example
import com.rahmanilab.yamora.domain.model.WordForm
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.ui.UiText
import com.rahmanilab.yamora.ui.appContainer
import androidx.lifecycle.createSavedStateHandle
import com.rahmanilab.yamora.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Editable form model for a card. */
data class EditCardForm(
    val deckId: Long = Routes.NO_ID,
    /** VOCABULARY or FREEFORM; free-form cards use [word]/[meaning] as free front/back text. */
    val cardType: CardType = CardType.VOCABULARY,
    /** Ids of cards linked to this one (concept cluster of related/confusable words). */
    val linkedCardIds: List<Long> = emptyList(),
    val word: String = "",
    val partOfSpeech: String = "",
    val phonetic: String = "",
    val pronunciationHint: String = "",
    val meaning: String = "",
    val englishDefinition: String = "",
    val examples: List<Example> = emptyList(),
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList(),
    val collocations: List<String> = emptyList(),
    val wordForms: List<WordForm> = emptyList(),
    val notes: String = "",
    val source: String = "",
    val imageUri: String? = null,
    val languageCode: String = "en-US",
    val tags: List<String> = emptyList()
)

data class EditCardUiState(
    val form: EditCardForm = EditCardForm(),
    val isEditing: Boolean = false,
    val decks: List<DeckEntity> = emptyList(),
    /** Cards currently linked to this one, for the concept-cluster chips. */
    val linkedCards: List<CardEntity> = emptyList(),
    /** Candidates for the "+ Link card" picker (other cards in the active pair). */
    val linkCandidates: List<CardEntity> = emptyList(),
    val tagSuggestions: List<String> = emptyList(),
    val duplicateWarning: Boolean = false,
    val loading: Boolean = true,
    val saved: Boolean = false,
    val autoFilling: Boolean = false,
    /** The active workspace is GENERAL: Front/Back cards only, no language-specific fields. */
    val generalMode: Boolean = false
) {
    val canSave: Boolean
        get() = form.word.isNotBlank() && form.meaning.isNotBlank()
}

class EditCardViewModel(
    private val cardRepository: CardRepository,
    private val deckRepository: DeckRepository,
    private val languagePairRepository: LanguagePairRepository,
    private val autoFillEngine: AutoFillEngine,
    private val settingsRepository: SettingsRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    /**
     * The dataset this screen's data comes from: every write runs in it, so a write prepared before a restore replaced
     * the data is refused instead of changing an unrelated restored entity (see [DatasetGeneration]).
     */
    private val dataSession = DatasetGeneration.session()


    private var activePairId: Long = DeckEntity.DEFAULT_PAIR_ID
    private var activeSourceCode: String = "fa"
    private var activeTargetCode: String = "en"

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 2)
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    private val cardId: Long = savedStateHandle[Routes.ARG_CARD_ID] ?: Routes.NO_ID
    private val initialDeckId: Long = savedStateHandle[Routes.ARG_DECK_ID] ?: Routes.NO_ID

    private val _uiState = MutableStateFlow(EditCardUiState())
    val uiState: StateFlow<EditCardUiState> = _uiState.asStateFlow()

    private var originalWord: String = ""
    private var originalDeckId: Long = Routes.NO_ID
    private var originalCreatedAt: Long = 0L

    init {
        viewModelScope.launch(dataSession) {
            // Decks/tags for the active language pair, for the selector and suggestions.
            val activePair = languagePairRepository.activePair()
            activePairId = activePair.id
            activeSourceCode = activePair.source.code
            activeTargetCode = activePair.target.code
            val decks = deckRepository.observeDecksForPair(activePairId).first()
            val tags = cardRepository.observeTags().first().map { it.name }
            // Resolved here (suspending) because StateFlow.update takes a non-suspending block.
            val candidates = loadLinkCandidates()

            if (cardId != Routes.NO_ID) {
                val details = cardRepository.getCard(cardId)
                if (details != null) {
                    val c = details.card
                    originalWord = c.word
                    originalDeckId = c.deckId
                    originalCreatedAt = c.createdAt
                    val linked = cardRepository.linkedCards(cardId)
                    _uiState.update {
                        it.copy(
                            form = EditCardForm(
                                deckId = c.deckId,
                                cardType = CardType.fromName(c.cardType),
                                linkedCardIds = linked.map { l -> l.id },
                                word = c.word,
                                partOfSpeech = c.partOfSpeech,
                                phonetic = c.phonetic,
                                pronunciationHint = c.pronunciationHint,
                                meaning = c.meaning,
                                englishDefinition = c.englishDefinition,
                                examples = c.examples,
                                synonyms = c.synonyms,
                                antonyms = c.antonyms,
                                collocations = c.collocations,
                                wordForms = c.wordForms,
                                notes = c.notes,
                                source = c.source,
                                imageUri = c.imageUri,
                                languageCode = c.languageCode,
                                tags = details.tags.map { t -> t.name }
                            ),
                            isEditing = true,
                            generalMode = activePair.mode == WorkspaceMode.GENERAL,
                            decks = decks,
                            linkedCards = linked,
                            linkCandidates = candidates,
                            tagSuggestions = tags,
                            loading = false
                        )
                    }
                    return@launch
                }
            }

            // Creating a new card: prefer the deck the screen was opened for, then the deck the user
            // last added to (so adding a new deck elsewhere doesn't hijack the selection), then any
            // deck. The TTS locale defaults to the active pair's target language.
            val lastUsedDeckId = settingsRepository.currentLastDeckId()
            val defaultDeckId = decks.firstOrNull { it.id == initialDeckId }?.id
                ?: decks.firstOrNull { it.id == lastUsedDeckId }?.id
                ?: decks.firstOrNull()?.id
                ?: Routes.NO_ID
            _uiState.update {
                it.copy(
                    form = it.form.copy(
                        deckId = defaultDeckId,
                        languageCode = activePair.target.ttsTag,
                        // General study workspaces default to plain Front / Back cards.
                        cardType = if (activePair.mode == WorkspaceMode.GENERAL) CardType.FREEFORM else it.form.cardType
                    ),
                    generalMode = activePair.mode == WorkspaceMode.GENERAL,
                    isEditing = false,
                    decks = decks,
                    linkCandidates = candidates,
                    tagSuggestions = tags,
                    loading = false
                )
            }
        }
    }

    private fun edit(block: (EditCardForm) -> EditCardForm) {
        _uiState.update { it.copy(form = block(it.form)) }
    }

    fun setDeck(id: Long) { edit { it.copy(deckId = id) }; refreshDuplicate() }

    fun setCardType(type: CardType) = edit { it.copy(cardType = type) }

    /** Add a card to this one's concept cluster. */
    fun linkCard(id: Long) {
        if (id <= 0 || id == cardId) return
        _uiState.update { state ->
            if (id in state.form.linkedCardIds) return@update state
            val added = state.linkCandidates.firstOrNull { it.id == id }
            state.copy(
                form = state.form.copy(linkedCardIds = state.form.linkedCardIds + id),
                linkedCards = if (added != null) state.linkedCards + added else state.linkedCards
            )
        }
    }

    fun unlinkCard(id: Long) = _uiState.update { state ->
        state.copy(
            form = state.form.copy(linkedCardIds = state.form.linkedCardIds - id),
            linkedCards = state.linkedCards.filterNot { it.id == id }
        )
    }

    /** Other cards in the active pair that this card can be linked to. */
    private suspend fun loadLinkCandidates(): List<CardEntity> =
        cardRepository.getCardsForPair(activePairId)
            .filter { it.id != cardId }
            .sortedBy { it.word.lowercase() }
    fun setWord(v: String) { edit { it.copy(word = v) }; refreshDuplicate() }
    fun setPartOfSpeech(v: String) { edit { it.copy(partOfSpeech = v) }; refreshDuplicate() }
    fun setPhonetic(v: String) = edit { it.copy(phonetic = v) }
    fun setPronunciationHint(v: String) = edit { it.copy(pronunciationHint = v) }
    fun setMeaning(v: String) = edit { it.copy(meaning = v) }
    fun setEnglishDefinition(v: String) = edit { it.copy(englishDefinition = v) }
    fun setNotes(v: String) = edit { it.copy(notes = v) }
    fun setSource(v: String) = edit { it.copy(source = v) }
    fun setImageUri(v: String?) = edit { it.copy(imageUri = v) }
    fun setLanguageCode(v: String) = edit { it.copy(languageCode = v) }

    fun addExample() = edit { it.copy(examples = it.examples + Example("", "")) }
    fun removeExample(index: Int) = edit {
        it.copy(examples = it.examples.filterIndexed { i, _ -> i != index })
    }
    fun setExampleText(index: Int, text: String) = edit {
        it.copy(examples = it.examples.mapIndexed { i, e -> if (i == index) e.copy(text = text) else e })
    }
    fun setExampleTranslation(index: Int, text: String) = edit {
        it.copy(examples = it.examples.mapIndexed { i, e -> if (i == index) e.copy(translation = text) else e })
    }

    fun addSynonym(v: String) = edit { it.copy(synonyms = it.synonyms.addToken(v)) }
    fun removeSynonym(v: String) = edit { it.copy(synonyms = it.synonyms - v) }
    fun addAntonym(v: String) = edit { it.copy(antonyms = it.antonyms.addToken(v)) }
    fun removeAntonym(v: String) = edit { it.copy(antonyms = it.antonyms - v) }
    fun addCollocation(v: String) = edit { it.copy(collocations = it.collocations.addToken(v)) }
    fun removeCollocation(v: String) = edit { it.copy(collocations = it.collocations - v) }

    fun addWordForm() = edit { it.copy(wordForms = it.wordForms + WordForm("", "")) }
    fun removeWordForm(index: Int) = edit {
        it.copy(wordForms = it.wordForms.filterIndexed { i, _ -> i != index })
    }
    fun setWordFormLabel(index: Int, label: String) = edit {
        it.copy(wordForms = it.wordForms.mapIndexed { i, w -> if (i == index) w.copy(label = label) else w })
    }
    fun setWordFormValue(index: Int, form: String) = edit {
        it.copy(wordForms = it.wordForms.mapIndexed { i, w -> if (i == index) w.copy(form = form) else w })
    }

    fun addTag(v: String) = edit { it.copy(tags = it.tags.addToken(v)) }
    fun removeTag(v: String) = edit { it.copy(tags = it.tags - v) }

    private fun List<String>.addToken(value: String): List<String> {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || any { it.equals(trimmed, ignoreCase = true) }) return this
        return this + trimmed
    }

    /**
     * User-triggered (✨) auto-fill. Enriches the card from the word and active pair, merging results
     * into empty fields only — never overwriting anything the user typed.
     */
    fun autoFill() {
        val form = _uiState.value.form
        val word = form.word.trim()
        if (word.isBlank()) {
            _messages.tryEmit(UiText.of(R.string.card_type_word_first))
            return
        }
        // A part of speech the user already chose pins the sense the engine must describe.
        val pinnedPos = form.partOfSpeech.trim()
        viewModelScope.launch(dataSession) {
            _uiState.update { it.copy(autoFilling = true) }
            when (val outcome = autoFillEngine.enrich(word, activeSourceCode, activeTargetCode, pinnedPos)) {
                is AutoFillOutcome.Success -> {
                    mergeIntoEmptyFields(outcome.data)
                    refreshDuplicate() // the filled-in part of speech may now collide
                    // A non-fatal AI problem (rate limit, bad model…) is reported with what was filled.
                    val note = outcome.data.warning
                    _messages.tryEmit(
                        when {
                            note.isNotBlank() -> UiText.of(R.string.card_autofilled_with_note, note)
                            pinnedPos.isBlank() -> UiText.of(R.string.card_autofilled)
                            else -> UiText.of(R.string.card_autofilled_for_pos, pinnedPos)
                        }
                    )
                }
                is AutoFillOutcome.Unavailable -> _messages.tryEmit(UiText.raw(outcome.reason))
                is AutoFillOutcome.Error -> _messages.tryEmit(UiText.raw(outcome.message))
            }
            _uiState.update { it.copy(autoFilling = false) }
        }
    }

    private fun mergeIntoEmptyFields(data: AutoFillData) = edit { f ->
        f.copy(
            phonetic = f.phonetic.ifBlank { data.phonetic },
            partOfSpeech = f.partOfSpeech.ifBlank { data.partOfSpeech },
            meaning = f.meaning.ifBlank { data.meaning },
            englishDefinition = f.englishDefinition.ifBlank { data.definition },
            examples = f.examples.ifEmpty { data.examples },
            synonyms = f.synonyms.ifEmpty { data.synonyms },
            antonyms = f.antonyms.ifEmpty { data.antonyms },
            collocations = f.collocations.ifEmpty { data.collocations },
            wordForms = f.wordForms.ifEmpty { data.wordForms },
            tags = f.tags.ifEmpty { data.tags }
        )
    }

    private fun refreshDuplicate() {
        val form = _uiState.value.form
        if (form.word.isBlank() || form.deckId <= 0) {
            _uiState.update { it.copy(duplicateWarning = false) }
            return
        }
        viewModelScope.launch(dataSession) {
            val duplicate = cardRepository.isDuplicate(
                form.deckId, form.word, form.partOfSpeech,
                excludeCardId = if (_uiState.value.isEditing) cardId else 0
            )
            _uiState.update { it.copy(duplicateWarning = duplicate) }
        }
    }

    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        viewModelScope.launch(dataSession) {
            val form = state.form
            val deckId = ensureDeck(form.deckId)
            // Same deck + word + part of speech is blocked; a different part of speech is fine.
            if (cardRepository.isDuplicate(deckId, form.word, form.partOfSpeech, if (state.isEditing) cardId else 0)) {
                _uiState.update { it.copy(duplicateWarning = true) }
                _messages.tryEmit(
                    UiText.of(
                        R.string.lookup_duplicate_message,
                        form.word.trim(),
                        form.partOfSpeech.trim().let { if (it.isEmpty()) "" else " ($it)" }
                    )
                )
                return@launch
            }
            val entity = CardEntity(
                id = if (state.isEditing) cardId else 0,
                deckId = deckId,
                cardType = form.cardType.name,
                word = form.word.trim(),
                partOfSpeech = form.partOfSpeech.trim(),
                phonetic = form.phonetic.trim(),
                pronunciationHint = form.pronunciationHint.trim(),
                meaning = form.meaning.trim(),
                englishDefinition = form.englishDefinition.trim(),
                examples = form.examples.filter { it.text.isNotBlank() },
                synonyms = form.synonyms,
                antonyms = form.antonyms,
                collocations = form.collocations,
                wordForms = form.wordForms.filter { it.form.isNotBlank() },
                notes = form.notes.trim(),
                source = form.source.trim(),
                imageUri = form.imageUri,
                languageCode = form.languageCode,
                // Preserved on edit; overwritten by addCard() for new cards.
                createdAt = if (state.isEditing) originalCreatedAt else 0L,
                updatedAt = 0L
            )
            val savedId = if (state.isEditing) {
                cardRepository.updateCard(entity, form.tags)
                cardId
            } else {
                cardRepository.addCard(entity, form.tags)
            }
            cardRepository.setLinkedCards(savedId, form.linkedCardIds)
            // Remember the deck so the next "Add card" defaults to it.
            settingsRepository.setLastDeckId(deckId)
            // Remember the last vocabulary deck so Reading can default to it from other workspaces.
            if (!state.generalMode) settingsRepository.setLastVocabularyDeckId(deckId)
            _uiState.update { it.copy(saved = true) }
        }
    }

    /** Guarantee a deck exists to attach the card to, creating a default one if necessary. */
    private suspend fun ensureDeck(deckId: Long): Long {
        if (deckId > 0) return deckId
        return deckRepository.createDeck("My Words", "", activePairId)
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                EditCardViewModel(
                    appContainer.cardRepository,
                    appContainer.deckRepository,
                    appContainer.languagePairRepository,
                    appContainer.autoFillEngine,
                    appContainer.settingsRepository,
                    createSavedStateHandle()
                )
            }
        }
    }
}
