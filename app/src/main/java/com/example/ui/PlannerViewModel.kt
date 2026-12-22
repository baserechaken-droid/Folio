package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MediaProcessor
import com.example.ai.PlannerAiRepository
import com.example.data.DailyPlan
import com.example.data.DailyPlanItem
import com.example.data.LocalSettingsStore
import com.example.data.PlannerDateUtils
import com.example.data.PlannerFirestoreRepository
import com.example.data.SourceType
import com.example.data.TimeGap
import com.example.data.TimetableDay
import com.example.data.TimetableEntry
import com.example.data.UiState
import com.example.data.UserSettings
import com.example.planner.EveningPlanScheduler
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class EveningCheckInPromptState(
    val visible: Boolean = false,
    val isPreview: Boolean = false,
    val enabled: Boolean = true,
    val scheduledMinutes: Int = 20 * 60,
    val tomorrowDateKey: String = PlannerDateUtils.tomorrowDateKey(),
    val tomorrowLabel: String = PlannerDateUtils.tomorrowDisplayLabel(),
    val timetableCount: Int = 0,
    val freeMinutesTotal: Int = 0,
    val tomorrowConfirmed: Boolean = false
)

class PlannerViewModel(
    private val uid: String,
    private val plannerRepo: PlannerFirestoreRepository,
    private val plannerAiRepo: PlannerAiRepository,
    private val localSettingsStore: LocalSettingsStore,
    private val appContext: Context,
    initialSettings: UserSettings
) : ViewModel() {

    private val _tomorrowDateKey = MutableStateFlow(PlannerDateUtils.tomorrowDateKey())
    val tomorrowDateKey: StateFlow<String> = _tomorrowDateKey.asStateFlow()

    private val _tomorrowDay = MutableStateFlow(PlannerDateUtils.tomorrowDay())
    val tomorrowDay: StateFlow<TimetableDay> = _tomorrowDay.asStateFlow()

    private val _tomorrowLabel = MutableStateFlow(PlannerDateUtils.tomorrowDisplayLabel())
    val tomorrowLabel: StateFlow<String> = _tomorrowLabel.asStateFlow()

    private val _settings = MutableStateFlow(initialSettings)
    private val _nowMillis = MutableStateFlow(System.currentTimeMillis())
    private val _snoozedUntilMillis = MutableStateFlow(localSettingsStore.getSnoozedUntilMillis())
    private val _dismissedPromptDate = MutableStateFlow(localSettingsStore.getDismissedPromptDate())
    private val _previewPrompt = MutableStateFlow(false)

    private val _aiSuggestionState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val aiSuggestionState: StateFlow<UiState<Unit>> = _aiSuggestionState.asStateFlow()

    private val _timetableImportState = MutableStateFlow<UiState<List<TimetableEntry>>>(UiState.Idle)
    val timetableImportState: StateFlow<UiState<List<TimetableEntry>>> = _timetableImportState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val timetableState: StateFlow<UiState<List<TimetableEntry>>> =
        plannerRepo.observeTimetable(uid)
            .map<List<TimetableEntry>, UiState<List<TimetableEntry>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Failed to load timetable."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    val tomorrowPlanState: StateFlow<UiState<DailyPlan?>> =
        plannerRepo.observeDailyPlan(uid, _tomorrowDateKey.value)
            .map<DailyPlan?, UiState<DailyPlan?>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && fsError == null) throw error
                emit(UiState.Error((fsError ?: error).localizedMessage ?: "Failed to load tomorrow's plan."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    val checkInPromptState: StateFlow<EveningCheckInPromptState> = combine(
        _settings,
        _nowMillis,
        _snoozedUntilMillis,
        _dismissedPromptDate,
        _previewPrompt,
        timetableState,
        tomorrowPlanState
    ) { values ->
        val settings = values[0] as UserSettings
        val nowMillis = values[1] as Long
        val snoozedUntil = values[2] as Long
        val dismissedDate = values[3] as String
        val preview = values[4] as Boolean
        @Suppress("UNCHECKED_CAST")
        val ttState = values[5] as UiState<List<TimetableEntry>>
        @Suppress("UNCHECKED_CAST")
        val planState = values[6] as UiState<DailyPlan?>

        val dateKey = _tomorrowDateKey.value
        val day = _tomorrowDay.value
        val label = _tomorrowLabel.value

        val allTt = (ttState as? UiState.Success)?.data.orEmpty()
        val tomorrowTt = allTt.filter { it.dayOfWeek == day.isoDay }.sortedBy { it.startMinutes }
        val plan = (planState as? UiState.Success)?.data
        val confirmed = plan?.confirmed == true

        val gaps: List<TimeGap> = PlannerDateUtils.computeOpenGaps(
            timetableForDay = tomorrowTt,
            plannedItems = plan?.items.orEmpty()
        )
        val freeMins = gaps.sumOf { it.durationMinutes }

        // Mirror readiness into LocalSettingsStore so background notifications stay smart
        val firstSession = tomorrowTt.firstOrNull()?.let {
            "${PlannerDateUtils.formatMinutes(it.startMinutes)} ${it.title}"
        }.orEmpty()
        localSettingsStore.saveTomorrowTimetableMeta(dateKey, tomorrowTt.size, firstSession)
        if (confirmed) {
            localSettingsStore.setConfirmedPlanDate(dateKey)
        } else if (localSettingsStore.getConfirmedPlanDate() == dateKey) {
            localSettingsStore.setConfirmedPlanDate("")
        }

        val currentMins = PlannerDateUtils.currentMinutesOfDay(nowMillis)
        val timeReached = currentMins >= settings.eveningPromptMinutes
        val notSnoozed = nowMillis >= snoozedUntil
        val notDismissed = dismissedDate != dateKey

        val shouldShow = preview || (
            settings.eveningPromptEnabled &&
                timeReached &&
                !confirmed &&
                notSnoozed &&
                notDismissed
            )

        EveningCheckInPromptState(
            visible = shouldShow,
            isPreview = preview,
            enabled = settings.eveningPromptEnabled,
            scheduledMinutes = settings.eveningPromptMinutes,
            tomorrowDateKey = dateKey,
            tomorrowLabel = label,
            timetableCount = tomorrowTt.size,
            freeMinutesTotal = freeMins,
            tomorrowConfirmed = confirmed
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        EveningCheckInPromptState(
            enabled = initialSettings.eveningPromptEnabled,
            scheduledMinutes = initialSettings.eveningPromptMinutes
        )
    )

    init {
        // Keep time ticker alive every 30s so the check-in prompt appears right on schedule
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _nowMillis.value = now
                val newKey = PlannerDateUtils.tomorrowDateKey(now)
                if (newKey != _tomorrowDateKey.value) {
                    _tomorrowDateKey.value = newKey
                    _tomorrowDay.value = PlannerDateUtils.tomorrowDay(now)
                    _tomorrowLabel.value = PlannerDateUtils.tomorrowDisplayLabel(now)
                }
                delay(30_000L)
            }
        }

        // Schedule alarm on startup according to cached settings
        EveningPlanScheduler.scheduleDailyCheckIn(
            context = appContext,
            enabled = initialSettings.eveningPromptEnabled,
            promptMinutes = initialSettings.eveningPromptMinutes
        )
    }

    fun syncSettings(settings: UserSettings) {
        val prev = _settings.value
        _settings.value = settings
        if (prev.eveningPromptEnabled != settings.eveningPromptEnabled ||
            prev.eveningPromptMinutes != settings.eveningPromptMinutes
        ) {
            EveningPlanScheduler.scheduleDailyCheckIn(
                context = appContext,
                enabled = settings.eveningPromptEnabled,
                promptMinutes = settings.eveningPromptMinutes
            )
        }
    }

    fun snoozeEveningPromptOneHour() {
        val until = System.currentTimeMillis() + 60 * 60 * 1000L
        _snoozedUntilMillis.value = until
        _previewPrompt.value = false
        localSettingsStore.setSnoozedUntilMillis(until)
        _message.value = "Snoozed for 1 hour"
    }

    fun dismissEveningPromptTonight() {
        val key = _tomorrowDateKey.value
        _dismissedPromptDate.value = key
        _previewPrompt.value = false
        localSettingsStore.setDismissedPromptDate(key)
        _message.value = "We'll check back tomorrow evening"
    }

    fun previewEveningPromptNow() {
        _previewPrompt.value = true
    }

    fun sendTestNotification(): Boolean {
        val sent = EveningPlanScheduler.showCheckInNotification(appContext, forcePreview = true)
        _message.value = if (sent) {
            "Test reminder notification sent!"
        } else {
            "Enable notifications permission to receive reminders."
        }
        return sent
    }

    fun saveTimetableEntry(entry: TimetableEntry, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            plannerRepo.saveTimetableEntry(entry)
                .onSuccess {
                    _message.value = if (entry.id.isBlank()) "Added \"${entry.title}\" to timetable" else "Updated timetable session"
                    onDone()
                }
                .onFailure {
                    _message.value = it.localizedMessage ?: "Couldn't save timetable session."
                }
        }
    }

    fun deleteTimetableEntry(entryId: String) {
        viewModelScope.launch {
            plannerRepo.deleteTimetableEntry(entryId)
                .onSuccess { _message.value = "Removed timetable session" }
                .onFailure { _message.value = it.localizedMessage ?: "Couldn't remove session." }
        }
    }

    fun scanTimetableFromImage(uri: Uri) {
        viewModelScope.launch {
            _timetableImportState.value = UiState.Loading
            val mediaRes = MediaProcessor.loadImageFromUri(appContext, uri, SourceType.IMAGE)
            mediaRes.onSuccess { media ->
                val aiRes = plannerAiRepo.extractTimetable(media, "")
                aiRes.onSuccess { entries ->
                    _timetableImportState.value = UiState.Success(entries)
                }.onFailure { err ->
                    _timetableImportState.value = UiState.Error(err.localizedMessage ?: "Couldn't read timetable.")
                }
            }.onFailure { err ->
                _timetableImportState.value = UiState.Error(err.localizedMessage ?: "Couldn't load image.")
            }
        }
    }

    fun scanTimetableFromDocument(uri: Uri) {
        viewModelScope.launch {
            _timetableImportState.value = UiState.Loading
            val mediaRes = MediaProcessor.loadDocumentFromUri(appContext, uri)
            mediaRes.onSuccess { media ->
                val aiRes = plannerAiRepo.extractTimetable(media, "")
                aiRes.onSuccess { entries ->
                    _timetableImportState.value = UiState.Success(entries)
                }.onFailure { err ->
                    _timetableImportState.value = UiState.Error(err.localizedMessage ?: "Couldn't read timetable PDF.")
                }
            }.onFailure { err ->
                _timetableImportState.value = UiState.Error(err.localizedMessage ?: "Couldn't open document.")
            }
        }
    }

    fun scanTimetableFromText(rawText: String) {
        if (rawText.isBlank()) {
            _message.value = "Paste your timetable text first."
            return
        }
        viewModelScope.launch {
            _timetableImportState.value = UiState.Loading
            plannerAiRepo.extractTimetable(null, rawText)
                .onSuccess { entries ->
                    _timetableImportState.value = UiState.Success(entries)
                }
                .onFailure { err ->
                    _timetableImportState.value = UiState.Error(err.localizedMessage ?: "Couldn't parse timetable text.")
                }
        }
    }

    fun confirmExtractedTimetable(entries: List<TimetableEntry>) {
        if (entries.isEmpty()) {
            _timetableImportState.value = UiState.Idle
            return
        }
        viewModelScope.launch {
            plannerRepo.saveTimetableBatch(entries)
                .onSuccess { count ->
                    _timetableImportState.value = UiState.Idle
                    _message.value = "Added $count sessions to your timetable!"
                }
                .onFailure { err ->
                    _message.value = err.localizedMessage ?: "Couldn't save extracted timetable."
                }
        }
    }

    fun clearTimetableImport() {
        _timetableImportState.value = UiState.Idle
    }

    fun suggestTomorrowPlan(prioritiesText: String) {
        val ttList = (timetableState.value as? UiState.Success)?.data.orEmpty()
        val tomorrowTt = ttList.filter { it.dayOfWeek == _tomorrowDay.value.isoDay }.sortedBy { it.startMinutes }
        val currentPlan = (tomorrowPlanState.value as? UiState.Success)?.data
        val existingItems = currentPlan?.items.orEmpty()
        val openGaps = PlannerDateUtils.computeOpenGaps(tomorrowTt, existingItems)

        viewModelScope.launch {
            _aiSuggestionState.value = UiState.Loading
            val res = plannerAiRepo.suggestNextDayPlan(
                tomorrowLabel = _tomorrowLabel.value,
                timetableForTomorrow = tomorrowTt,
                openGaps = openGaps,
                userPriorities = prioritiesText,
                existingItems = existingItems
            )
            res.onSuccess { draft ->
                val mergedItems = (existingItems + draft.items).sortedBy { it.startMinutes }.take(24)
                val saveRes = plannerRepo.saveDailyPlan(
                    dateKey = _tomorrowDateKey.value,
                    confirmed = false,
                    focusNote = draft.focusNote.ifBlank { currentPlan?.focusNote.orEmpty() },
                    aiSummary = draft.summary,
                    items = mergedItems,
                    existsAlready = currentPlan != null
                )
                saveRes.onSuccess {
                    _aiSuggestionState.value = UiState.Success(Unit)
                    _previewPrompt.value = false
                    _message.value = "Suggested ${draft.items.size} blocks around your timetable ✨"
                }.onFailure { err ->
                    _aiSuggestionState.value = UiState.Error(err.localizedMessage ?: "Failed to save suggested plan.")
                }
            }.onFailure { err ->
                _aiSuggestionState.value = UiState.Error(err.localizedMessage ?: "Couldn't suggest plan.")
            }
        }
    }

    fun addOrUpdatePlanItem(item: DailyPlanItem, onDone: () -> Unit = {}) {
        if (item.title.isBlank()) {
            _message.value = "Please enter a title for this block."
            return
        }
        val currentPlan = (tomorrowPlanState.value as? UiState.Success)?.data
        val existingItems = currentPlan?.items.orEmpty()
        val cleanId = item.id.ifBlank { "plan_${UUID.randomUUID().toString().replace("-", "").take(10)}" }
        val normalized = item.copy(id = cleanId)

        val updatedList = if (existingItems.any { it.id == cleanId }) {
            existingItems.map { if (it.id == cleanId) normalized else it }
        } else {
            existingItems + normalized
        }.sortedBy { it.startMinutes }

        viewModelScope.launch {
            plannerRepo.saveDailyPlan(
                dateKey = _tomorrowDateKey.value,
                confirmed = currentPlan?.confirmed ?: false,
                focusNote = currentPlan?.focusNote.orEmpty(),
                aiSummary = currentPlan?.aiSummary.orEmpty(),
                items = updatedList,
                existsAlready = currentPlan != null
            ).onSuccess {
                _message.value = "Saved \"${normalized.title}\""
                onDone()
            }.onFailure { err ->
                _message.value = err.localizedMessage ?: "Couldn't save plan block."
            }
        }
    }

    fun togglePlanItemCompleted(itemId: String) {
        val currentPlan = (tomorrowPlanState.value as? UiState.Success)?.data ?: return
        val updated = currentPlan.items.map { item ->
            if (item.id == itemId) item.copy(completed = !item.completed) else item
        }
        viewModelScope.launch {
            plannerRepo.saveDailyPlan(
                dateKey = _tomorrowDateKey.value,
                confirmed = currentPlan.confirmed,
                focusNote = currentPlan.focusNote,
                aiSummary = currentPlan.aiSummary,
                items = updated,
                existsAlready = true
            ).onFailure { err ->
                _message.value = err.localizedMessage ?: "Update failed."
            }
        }
    }

    fun deletePlanItem(itemId: String) {
        val currentPlan = (tomorrowPlanState.value as? UiState.Success)?.data ?: return
        val updated = currentPlan.items.filterNot { it.id == itemId }
        viewModelScope.launch {
            plannerRepo.saveDailyPlan(
                dateKey = _tomorrowDateKey.value,
                confirmed = currentPlan.confirmed,
                focusNote = currentPlan.focusNote,
                aiSummary = currentPlan.aiSummary,
                items = updated,
                existsAlready = true
            ).onSuccess {
                _message.value = "Removed block"
            }.onFailure { err ->
                _message.value = err.localizedMessage ?: "Couldn't remove block."
            }
        }
    }

    fun updateFocusNote(note: String) {
        val currentPlan = (tomorrowPlanState.value as? UiState.Success)?.data
        viewModelScope.launch {
            plannerRepo.saveDailyPlan(
                dateKey = _tomorrowDateKey.value,
                confirmed = currentPlan?.confirmed ?: false,
                focusNote = note.trim().take(240),
                aiSummary = currentPlan?.aiSummary.orEmpty(),
                items = currentPlan?.items.orEmpty(),
                existsAlready = currentPlan != null
            ).onSuccess {
                _message.value = "Saved tomorrow's focus"
            }.onFailure { err ->
                _message.value = err.localizedMessage ?: "Couldn't save focus note."
            }
        }
    }

    fun setTomorrowConfirmed(confirmed: Boolean) {
        val currentPlan = (tomorrowPlanState.value as? UiState.Success)?.data
        viewModelScope.launch {
            plannerRepo.saveDailyPlan(
                dateKey = _tomorrowDateKey.value,
                confirmed = confirmed,
                focusNote = currentPlan?.focusNote.orEmpty(),
                aiSummary = currentPlan?.aiSummary.orEmpty(),
                items = currentPlan?.items.orEmpty(),
                existsAlready = currentPlan != null
            ).onSuccess {
                _previewPrompt.value = false
                if (confirmed) {
                    localSettingsStore.setConfirmedPlanDate(_tomorrowDateKey.value)
                    _message.value = "Tomorrow's plan is locked in! ✓"
                } else {
                    localSettingsStore.setConfirmedPlanDate("")
                    _message.value = "Plan reopened for edits"
                }
            }.onFailure { err ->
                _message.value = err.localizedMessage ?: "Couldn't update plan status."
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
