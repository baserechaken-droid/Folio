package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.CaptionAiRepository
import com.example.ai.MediaProcessor
import com.example.data.BriefPreset
import com.example.data.CaptionFirestoreRepository
import com.example.data.CaptionGeneration
import com.example.data.CaptionItem
import com.example.data.CaptionLength
import com.example.data.CreativeBrief
import com.example.data.DetectedContext
import com.example.data.EmojiLevel
import com.example.data.FavoriteCaption
import com.example.data.LocalSettingsStore
import com.example.data.ScriptureConfig
import com.example.data.ScriptureMode
import com.example.data.ScripturePlacement
import com.example.data.SelectedMedia
import com.example.data.SourceType
import com.example.data.UiState
import com.example.data.UserSettings
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class InputMode {
    MEDIA, TEXT
}

data class StudioDraftState(
    val inputMode: InputMode = InputMode.MEDIA,
    val selectedMedia: SelectedMedia? = null,
    val brief: CreativeBrief = CreativeBrief(),
    val fastMode: Boolean = true,
    val isLoadingMedia: Boolean = false,
    val isDetectingContext: Boolean = false,
    val detectedContext: DetectedContext? = null,
    val contextApplied: Boolean = false,
    val scriptureSuggestionDismissed: Boolean = false
)

class CaptionierViewModel(
    private val uid: String,
    private val firestoreRepo: CaptionFirestoreRepository,
    private val aiRepo: CaptionAiRepository,
    private val localSettingsStore: LocalSettingsStore,
    private val appContext: Context,
    initialSettings: UserSettings
) : ViewModel() {

    private val _settings = MutableStateFlow(initialSettings)
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val _draftState = MutableStateFlow(
        StudioDraftState(
            brief = briefFromSettings(initialSettings),
            fastMode = initialSettings.fastModeEnabled
        )
    )
    val draftState: StateFlow<StudioDraftState> = _draftState.asStateFlow()

    private val _generationState = MutableStateFlow<UiState<CaptionGeneration>>(UiState.Idle)
    val generationState: StateFlow<UiState<CaptionGeneration>> = _generationState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var contextJob: Job? = null

    val historyState: StateFlow<UiState<List<CaptionGeneration>>> =
        firestoreRepo.observeGenerations(uid)
            .map<List<CaptionGeneration>, UiState<List<CaptionGeneration>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Failed to load history."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    val favoritesState: StateFlow<UiState<List<FavoriteCaption>>> =
        firestoreRepo.observeFavorites(uid)
            .map<List<FavoriteCaption>, UiState<List<FavoriteCaption>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Failed to load favorites."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    val customPresetsState: StateFlow<UiState<List<BriefPreset>>> =
        firestoreRepo.observePresets(uid)
            .map<List<BriefPreset>, UiState<List<BriefPreset>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Failed to load presets."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    init {
        // Hydrate cloud settings silently in background without blocking frame 1
        viewModelScope.launch {
            firestoreRepo.observeSettings(uid)
                .catch { /* Keep local cache active on transient error */ }
                .collect { remote ->
                    if (remote != null) {
                        _settings.value = remote
                        localSettingsStore.save(remote)
                    }
                }
        }
    }

    fun updateSettings(newSettings: UserSettings, applyDefaultsToStudio: Boolean = false) {
        _settings.value = newSettings
        localSettingsStore.save(newSettings)
        if (applyDefaultsToStudio) {
            _draftState.update { draft ->
                draft.copy(
                    fastMode = newSettings.fastModeEnabled,
                    brief = draft.brief.copy(
                        tone = newSettings.defaultTone,
                        emojiLevel = newSettings.emojiLevelEnum,
                        length = newSettings.lengthEnum,
                        audience = newSettings.defaultAudience.ifBlank { draft.brief.audience },
                        hashtagCount = newSettings.defaultHashtagCount,
                        scripture = draft.brief.scripture.copy(translation = newSettings.defaultBibleTranslation)
                    )
                )
            }
        } else {
            _draftState.update { draft ->
                draft.copy(
                    fastMode = newSettings.fastModeEnabled,
                    brief = draft.brief.copy(
                        hashtagCount = newSettings.defaultHashtagCount,
                        scripture = draft.brief.scripture.copy(translation = newSettings.defaultBibleTranslation)
                    )
                )
            }
        }
        viewModelScope.launch {
            firestoreRepo.saveSettings(newSettings)
                .onFailure { _message.value = "Saved locally — cloud sync retry later." }
        }
    }

    fun resetBriefToDefaults() {
        val s = _settings.value
        _draftState.update {
            it.copy(
                fastMode = s.fastModeEnabled,
                brief = briefFromSettings(s),
                contextApplied = false
            )
        }
        _message.value = "Brief reset to your saved defaults"
    }

    fun setInputMode(mode: InputMode) {
        _draftState.update { it.copy(inputMode = mode) }
    }

    fun setFastMode(fast: Boolean) {
        _draftState.update { it.copy(fastMode = fast) }
    }

    fun updateUserContext(text: String) {
        _draftState.update { it.copy(brief = it.brief.copy(userContext = text.take(4000))) }
    }

    fun updateAudience(text: String) {
        _draftState.update { it.copy(brief = it.brief.copy(audience = text.take(180))) }
    }

    fun updateOccasion(text: String) {
        _draftState.update { it.copy(brief = it.brief.copy(occasion = text.take(180))) }
    }

    fun updateGoal(text: String) {
        _draftState.update { it.copy(brief = it.brief.copy(goal = text.take(180))) }
    }

    fun selectTone(tone: String) {
        _draftState.update { it.copy(brief = it.brief.copy(tone = tone)) }
    }

    fun selectEmojiLevel(level: EmojiLevel) {
        _draftState.update { it.copy(brief = it.brief.copy(emojiLevel = level)) }
    }

    fun selectLength(length: CaptionLength) {
        _draftState.update { it.copy(brief = it.brief.copy(length = length)) }
    }

    fun updateHashtagCount(count: Int) {
        _draftState.update { it.copy(brief = it.brief.copy(hashtagCount = count.coerceIn(0, 12))) }
    }

    fun updateScripture(transform: (ScriptureConfig) -> ScriptureConfig) {
        _draftState.update {
            it.copy(brief = it.brief.copy(scripture = transform(it.brief.scripture)))
        }
    }

    fun enableSuggestedScripture() {
        _draftState.update {
            it.copy(
                brief = it.brief.copy(
                    scripture = it.brief.scripture.copy(
                        enabled = true,
                        mode = ScriptureMode.AUTO_MATCH,
                        translation = _settings.value.defaultBibleTranslation
                    )
                ),
                scriptureSuggestionDismissed = true
            )
        }
        _message.value = "Bible verse matching turned on 📖"
    }

    fun dismissScriptureSuggestion() {
        _draftState.update { it.copy(scriptureSuggestionDismissed = true) }
    }

    fun applyDetectedContext() {
        val ctx = _draftState.value.detectedContext ?: return
        _draftState.update { draft ->
            draft.copy(
                brief = draft.brief.copy(
                    audience = ctx.suggestedAudience.ifBlank { draft.brief.audience },
                    occasion = ctx.suggestedOccasion.ifBlank { draft.brief.occasion }
                ),
                contextApplied = true
            )
        }
        _message.value = "Applied detected audience & occasion!"
    }

    fun clearMedia() {
        contextJob?.cancel()
        _draftState.update {
            it.copy(
                selectedMedia = null,
                detectedContext = null,
                isDetectingContext = false,
                contextApplied = false,
                scriptureSuggestionDismissed = false
            )
        }
    }

    fun loadImageUri(uri: Uri, sourceType: SourceType = SourceType.IMAGE) {
        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isLoadingMedia = true,
                    detectedContext = null,
                    contextApplied = false,
                    scriptureSuggestionDismissed = false
                )
            }
            val result = MediaProcessor.loadImageFromUri(appContext, uri, sourceType)
            result.onSuccess { media ->
                _draftState.update {
                    it.copy(
                        inputMode = InputMode.MEDIA,
                        selectedMedia = media,
                        isLoadingMedia = false
                    )
                }
                if (_settings.value.autoDetectContext) {
                    runContextDetection(media, _draftState.value.brief.userContext)
                }
            }.onFailure { err ->
                _draftState.update { it.copy(isLoadingMedia = false) }
                _message.value = err.localizedMessage ?: "Couldn't load image."
            }
        }
    }

    fun loadDocumentUri(uri: Uri) {
        viewModelScope.launch {
            _draftState.update {
                it.copy(
                    isLoadingMedia = true,
                    detectedContext = null,
                    contextApplied = false,
                    scriptureSuggestionDismissed = false
                )
            }
            val result = MediaProcessor.loadDocumentFromUri(appContext, uri)
            result.onSuccess { media ->
                _draftState.update {
                    it.copy(
                        inputMode = InputMode.MEDIA,
                        selectedMedia = media,
                        isLoadingMedia = false
                    )
                }
                if (_settings.value.autoDetectContext) {
                    runContextDetection(media, _draftState.value.brief.userContext)
                }
            }.onFailure { err ->
                _draftState.update { it.copy(isLoadingMedia = false) }
                _message.value = err.localizedMessage ?: "Couldn't open document."
            }
        }
    }

    fun detectCurrentContext() {
        val draft = _draftState.value
        val activeMedia = if (draft.inputMode == InputMode.MEDIA) draft.selectedMedia else null
        if (activeMedia == null && draft.brief.userContext.isBlank()) {
            _message.value = "Add a photo, PDF, or text first to detect context."
            return
        }
        runContextDetection(activeMedia, draft.brief.userContext)
    }

    private fun runContextDetection(media: SelectedMedia?, textHint: String) {
        contextJob?.cancel()
        contextJob = viewModelScope.launch {
            _draftState.update { it.copy(isDetectingContext = true) }
            val res = aiRepo.detectContext(media, textHint)
            res.onSuccess { ctx ->
                _draftState.update {
                    it.copy(
                        isDetectingContext = false,
                        detectedContext = ctx,
                        contextApplied = false
                    )
                }
            }.onFailure {
                _draftState.update { it.copy(isDetectingContext = false) }
            }
        }
    }

    fun applyPreset(preset: BriefPreset) {
        val isFaithPreset = preset.id.contains("church", true) ||
            preset.id.contains("devotional", true) ||
            preset.occasion.contains("worship", true) ||
            preset.occasion.contains("devotional", true)
        _draftState.update {
            it.copy(
                brief = it.brief.copy(
                    tone = preset.tone,
                    emojiLevel = preset.emojiLevelEnum,
                    length = preset.lengthEnum,
                    audience = preset.audience,
                    occasion = preset.occasion,
                    goal = preset.goal,
                    scripture = it.brief.scripture.copy(
                        enabled = if (isFaithPreset) true else it.brief.scripture.enabled,
                        translation = _settings.value.defaultBibleTranslation
                    )
                )
            )
        }
        _message.value = "Applied \"${preset.name}\" brief"
    }

    fun hydrateFromGeneration(gen: CaptionGeneration) {
        _draftState.update {
            it.copy(
                inputMode = InputMode.TEXT,
                selectedMedia = null,
                detectedContext = null,
                brief = CreativeBrief(
                    userContext = gen.userContext.ifBlank { gen.visualInsight },
                    audience = gen.audience,
                    occasion = gen.occasion,
                    goal = gen.goal,
                    tone = gen.tone,
                    emojiLevel = gen.emojiLevelEnum,
                    length = gen.lengthEnum,
                    hashtagCount = _settings.value.defaultHashtagCount,
                    scripture = ScriptureConfig(
                        enabled = gen.bibleTranslation.isNotBlank(),
                        translation = gen.bibleTranslation.ifBlank { _settings.value.defaultBibleTranslation }
                    )
                )
            )
        }
        _generationState.value = UiState.Idle
        _message.value = "Loaded brief into Studio — tweak or add media to re-craft!"
    }

    fun generateCaptions(twist: String? = null, singleRemixAngle: String? = null) {
        val draft = _draftState.value
        val activeMedia = if (draft.inputMode == InputMode.MEDIA) draft.selectedMedia else null
        val textContext = draft.brief.userContext.trim()

        if (activeMedia == null && textContext.isBlank()) {
            _message.value = "Upload a photo/PDF, snap a picture, or type some text first."
            return
        }

        val sourceType = activeMedia?.sourceType ?: SourceType.TEXT
        val sourceLabel = activeMedia?.label ?: textContext.take(60).ifBlank { "Text prompt" }

        viewModelScope.launch {
            _generationState.value = UiState.Loading
            val aiResult = aiRepo.generateCaptions(
                media = activeMedia,
                brief = draft.brief,
                fastMode = draft.fastMode,
                detectedContext = draft.detectedContext,
                twist = twist,
                singleRemixAngle = singleRemixAngle
            )
            aiResult.onSuccess { generated ->
                val saveRes = firestoreRepo.saveGeneration(
                    sourceType = sourceType,
                    sourceLabel = sourceLabel,
                    brief = draft.brief,
                    result = generated
                )
                saveRes.onSuccess { savedGen ->
                    _generationState.value = UiState.Success(savedGen)
                    _message.value = when {
                        twist != null -> "Remixed with \"$twist\"!"
                        singleRemixAngle != null -> "Fresh spins on \"$singleRemixAngle\"!"
                        else -> "Crafted ${savedGen.captions.size} captions!"
                    }
                }.onFailure { err ->
                    _generationState.value = UiState.Success(
                        CaptionGeneration(
                            sourceType = sourceType.name,
                            sourceLabel = sourceLabel,
                            userContext = draft.brief.userContext,
                            audience = draft.brief.audience,
                            occasion = draft.brief.occasion,
                            goal = draft.brief.goal,
                            tone = draft.brief.tone,
                            emojiLevel = draft.brief.emojiLevel.name,
                            length = draft.brief.length.name,
                            visualInsight = generated.visualInsight,
                            detectedCategory = generated.detectedCategory,
                            bibleTranslation = if (draft.brief.scripture.enabled) draft.brief.scripture.translation else "",
                            captions = generated.captions
                        )
                    )
                    _message.value = "Crafted captions (sync pending: ${err.localizedMessage})"
                }
            }.onFailure { err ->
                _generationState.value = UiState.Error(
                    err.localizedMessage ?: "Couldn't craft captions. Please try again."
                )
            }
        }
    }

    fun toggleFavorite(generation: CaptionGeneration, captionItem: CaptionItem) {
        if (generation.id.isBlank()) {
            _message.value = "Save failed — please retry generating."
            return
        }
        viewModelScope.launch {
            val res = firestoreRepo.toggleFavorite(generation, captionItem)
            res.onSuccess { nowFav ->
                val current = (_generationState.value as? UiState.Success)?.data
                if (current != null && current.id == generation.id) {
                    _generationState.value = UiState.Success(
                        current.copy(
                            captions = current.captions.map {
                                if (it.id == captionItem.id) it.copy(favorited = nowFav) else it
                            }
                        )
                    )
                }
                _message.value = if (nowFav) "Saved to Favorites ⭐" else "Removed from Favorites"
            }.onFailure { err ->
                _message.value = err.localizedMessage ?: "Couldn't update favorite."
            }
        }
    }

    fun removeFavorite(favorite: FavoriteCaption) {
        viewModelScope.launch {
            firestoreRepo.removeFavorite(favorite)
                .onSuccess { _message.value = "Removed from Favorites" }
                .onFailure { _message.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun deleteGeneration(generationId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteGeneration(generationId)
                .onSuccess {
                    val current = (_generationState.value as? UiState.Success)?.data
                    if (current?.id == generationId) _generationState.value = UiState.Idle
                    _message.value = "Deleted from Library"
                }
                .onFailure { _message.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun savePreset(preset: BriefPreset, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            firestoreRepo.savePreset(preset)
                .onSuccess {
                    _message.value = "Saved preset \"${preset.name}\""
                    onDone()
                }
                .onFailure { _message.value = it.localizedMessage ?: "Could not save preset." }
        }
    }

    fun deletePreset(presetId: String) {
        viewModelScope.launch {
            firestoreRepo.deletePreset(presetId)
                .onSuccess { _message.value = "Preset deleted" }
                .onFailure { _message.value = it.localizedMessage ?: "Could not delete preset." }
        }
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun briefFromSettings(s: UserSettings): CreativeBrief = CreativeBrief(
        tone = s.defaultTone,
        emojiLevel = s.emojiLevelEnum,
        length = s.lengthEnum,
        audience = s.defaultAudience,
        hashtagCount = s.defaultHashtagCount,
        scripture = ScriptureConfig(
            enabled = false,
            mode = ScriptureMode.AUTO_MATCH,
            translation = s.defaultBibleTranslation,
            placement = ScripturePlacement.SEPARATE_QUOTE
        )
    )
}
