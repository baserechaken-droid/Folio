package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CaptionFirestoreRepository
import com.example.data.FolioDeadline
import com.example.data.FolioFirestoreRepository
import com.example.data.FolioFocusSession
import com.example.data.LocalSettingsStore
import com.example.data.UiState
import com.example.data.UserSettings
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolioViewModel(
    private val uid: String,
    private val folioRepo: FolioFirestoreRepository,
    private val settingsRepo: CaptionFirestoreRepository,
    private val localSettingsStore: LocalSettingsStore,
    initialSettings: UserSettings
) : ViewModel() {

    private val _settings = MutableStateFlow(initialSettings)
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val deadlinesState: StateFlow<UiState<List<FolioDeadline>>> =
        folioRepo.observeDeadlines(uid)
            .map<List<FolioDeadline>, UiState<List<FolioDeadline>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Couldn't load deadlines."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    val focusSessionsState: StateFlow<UiState<List<FolioFocusSession>>> =
        folioRepo.observeFocusSessions(uid)
            .map<List<FolioFocusSession>, UiState<List<FolioFocusSession>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Couldn't load focus sessions."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    init {
        viewModelScope.launch {
            settingsRepo.observeSettings(uid)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (error is CancellationException && fsError == null) throw error
                }
                .collect { remote ->
                    if (remote != null) {
                        _settings.value = remote
                        localSettingsStore.save(remote)
                    }
                }
        }
    }

    fun updateSettings(newSettings: UserSettings) {
        _settings.value = newSettings
        localSettingsStore.save(newSettings)
        viewModelScope.launch {
            settingsRepo.saveSettings(newSettings)
                .onFailure { err ->
                    _message.value = err.localizedMessage ?: "Saved locally; cloud sync pending."
                }
        }
    }

    fun saveDeadline(deadline: FolioDeadline, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            folioRepo.saveDeadline(deadline)
                .onSuccess {
                    _message.value = if (deadline.id.isBlank()) "Added \"${deadline.title}\"" else "Updated deadline"
                    onDone()
                }
                .onFailure { err ->
                    _message.value = err.localizedMessage ?: "Couldn't save deadline."
                }
        }
    }

    fun toggleDeadlineCompleted(deadline: FolioDeadline) {
        viewModelScope.launch {
            folioRepo.toggleDeadlineCompleted(deadline)
                .onFailure { err ->
                    _message.value = err.localizedMessage ?: "Couldn't update deadline."
                }
        }
    }

    fun deleteDeadline(deadlineId: String) {
        viewModelScope.launch {
            folioRepo.deleteDeadline(deadlineId)
                .onSuccess { _message.value = "Removed deadline" }
                .onFailure { err ->
                    _message.value = err.localizedMessage ?: "Couldn't delete deadline."
                }
        }
    }

    fun logFocusSession(title: String, courseCode: String, durationMinutes: Int) {
        viewModelScope.launch {
            folioRepo.logFocusSession(title, courseCode, durationMinutes)
                .onSuccess { _message.value = "Logged ${durationMinutes}m focus sprint" }
                .onFailure { err ->
                    _message.value = err.localizedMessage ?: "Couldn't save focus session."
                }
        }
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }
}
