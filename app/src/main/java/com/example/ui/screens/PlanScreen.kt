package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DailyPlan
import com.example.data.DailyPlanItem
import com.example.data.PlanPriority
import com.example.data.PlannerDateUtils
import com.example.data.TimelineSlot
import com.example.data.TimetableDay
import com.example.data.TimetableEntry
import com.example.data.UiState

private enum class PlanSegment { TOMORROW, TIMETABLE }

@Composable
fun PlanScreen(
    tomorrowLabel: String,
    tomorrowDay: TimetableDay,
    eveningPromptEnabled: Boolean,
    eveningPromptMinutes: Int,
    timetableState: UiState<List<TimetableEntry>>,
    tomorrowPlanState: UiState<DailyPlan?>,
    aiSuggestionState: UiState<Unit>,
    timetableImportState: UiState<List<TimetableEntry>>,
    onOpenReminderSettings: () -> Unit,
    onSuggestTomorrowPlan: (prioritiesText: String) -> Unit,
    onSavePlanItem: (DailyPlanItem, () -> Unit) -> Unit,
    onTogglePlanItemCompleted: (String) -> Unit,
    onDeletePlanItem: (String) -> Unit,
    onSaveFocusNote: (String) -> Unit,
    onToggleConfirmed: (Boolean) -> Unit,
    onSaveTimetableEntry: (TimetableEntry, () -> Unit) -> Unit,
    onDeleteTimetableEntry: (String) -> Unit,
    onScanTimetableImage: (Uri) -> Unit,
    onScanTimetableDocument: (Uri) -> Unit,
    onScanTimetableText: (String) -> Unit,
    onConfirmImportedTimetable: (List<TimetableEntry>) -> Unit,
    onDismissImportedTimetable: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSegment by remember { mutableStateOf(PlanSegment.TOMORROW) }
    var selectedTimetableDay by remember(tomorrowDay) { mutableStateOf(tomorrowDay) }
    var prioritiesInput by remember { mutableStateOf("") }

    var editingPlanItem by remember { mutableStateOf<DailyPlanItem?>(null) }
    var showPlanBlockDialog by remember { mutableStateOf(false) }
    var dialogStartMins by remember { mutableStateOf(9 * 60) }
    var dialogEndMins by remember { mutableStateOf(10 * 60) }

    var editingTimetableEntry by remember { mutableStateOf<TimetableEntry?>(null) }
    var showTimetableDialog by remember { mutableStateOf(false) }
    var showPasteTimetableDialog by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onScanTimetableImage(uri) }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onScanTimetableDocument(uri) }

    val allTimetable = (timetableState as? UiState.Success)?.data.orEmpty()
    val tomorrowTimetable = remember(allTimetable, tomorrowDay) {
        allTimetable.filter { it.dayOfWeek == tomorrowDay.isoDay }.sortedBy { it.startMinutes }
    }
    val tomorrowPlan = (tomorrowPlanState as? UiState.Success)?.data
    val plannedItems = tomorrowPlan?.items.orEmpty()
    val isConfirmed = tomorrowPlan?.confirmed == true

    val openGaps = remember(tomorrowTimetable, plannedItems) {
        PlannerDateUtils.computeOpenGaps(tomorrowTimetable, plannedItems)
    }
    val totalFreeMinutes = remember(openGaps) { openGaps.sumOf { it.durationMinutes } }
    val unifiedTimeline = remember(tomorrowTimetable, plannedItems) {
        PlannerDateUtils.buildUnifiedTimeline(tomorrowTimetable, plannedItems)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Editorial Header + Check-In Bell Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = if (activeSegment == PlanSegment.TOMORROW) "Tomorrow's Plan" else "Weekly Timetable",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (activeSegment == PlanSegment.TOMORROW) {
                            "$tomorrowLabel · Around your timetable"
                        } else {
                            "${allTimetable.size} recurring ${if (allTimetable.size == 1) "session" else "sessions"} saved"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = if (eveningPromptEnabled) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (eveningPromptEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onOpenReminderSettings)
                        .testTag("evening_reminder_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (eveningPromptEnabled) Icons.Outlined.NotificationsActive
                            else Icons.Outlined.NotificationsOff,
                            contentDescription = "Daily check-in reminder settings",
                            tint = if (eveningPromptEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (eveningPromptEnabled) {
                                PlannerDateUtils.formatMinutes(eveningPromptMinutes)
                            } else "Off",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (eveningPromptEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Segment Switcher: Tomorrow vs Timetable
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PlanSegmentPill(
                        label = "Tomorrow (${tomorrowDay.shortLabel})",
                        selected = activeSegment == PlanSegment.TOMORROW,
                        onClick = { activeSegment = PlanSegment.TOMORROW },
                        testTag = "segment_tomorrow",
                        modifier = Modifier.weight(1f)
                    )
                    PlanSegmentPill(
                        label = "Timetable (${allTimetable.size})",
                        selected = activeSegment == PlanSegment.TIMETABLE,
                        onClick = { activeSegment = PlanSegment.TIMETABLE },
                        testTag = "segment_timetable",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (activeSegment == PlanSegment.TOMORROW) {
            // Readiness & Lock-In Card
            item {
                TomorrowReadinessCard(
                    timetableCount = tomorrowTimetable.size,
                    freeMinutes = totalFreeMinutes,
                    plannedCount = plannedItems.size,
                    focusNote = tomorrowPlan?.focusNote.orEmpty(),
                    aiSummary = tomorrowPlan?.aiSummary.orEmpty(),
                    isConfirmed = isConfirmed,
                    onSaveFocusNote = onSaveFocusNote,
                    onToggleConfirmed = { onToggleConfirmed(!isConfirmed) }
                )
            }

            // AI Plan Suggestion Bar
            item {
                val isSuggesting = aiSuggestionState is UiState.Loading
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PLAN AROUND TOMORROW'S TIMETABLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = {
                                    val firstGap = openGaps.firstOrNull()
                                    dialogStartMins = firstGap?.startMinutes ?: (9 * 60)
                                    dialogEndMins = if (firstGap != null) {
                                        (firstGap.startMinutes + 60).coerceAtMost(firstGap.endMinutes)
                                    } else 10 * 60
                                    editingPlanItem = null
                                    showPlanBlockDialog = true
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Manual Block")
                            }
                        }

                        OutlinedTextField(
                            value = prioritiesInput,
                            onValueChange = { prioritiesInput = it.take(400) },
                            placeholder = { Text("What do you want to fit in tomorrow? (e.g., Revise notes, gym, prep post)") },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.background,
                                unfocusedContainerColor = MaterialTheme.colorScheme.background,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tomorrow_priorities_input")
                        )

                        Button(
                            onClick = { onSuggestTomorrowPlan(prioritiesInput) },
                            enabled = !isSuggesting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ai_suggest_tomorrow_btn")
                        ) {
                            if (isSuggesting) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Building timetable-aware plan…")
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Suggest Plan Around Timetable")
                            }
                        }

                        if (aiSuggestionState is UiState.Error) {
                            Text(
                                text = aiSuggestionState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Timeline Section Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${tomorrowDay.fullLabel.uppercase()} TIMELINE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                    if (tomorrowTimetable.isEmpty()) {
                        TextButton(
                            onClick = { activeSegment = PlanSegment.TIMETABLE },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("+ Add timetable")
                        }
                    }
                }
            }

            if (timetableState is UiState.Loading || tomorrowPlanState is UiState.Loading) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else {
                items(unifiedTimeline) { slot ->
                    when (slot) {
                        is TimelineSlot.TimetableSlot -> TimetableTimelineCard(
                            entry = slot.entry,
                            onEditInTimetable = {
                                selectedTimetableDay = slot.entry.dayEnum
                                activeSegment = PlanSegment.TIMETABLE
                            }
                        )
                        is TimelineSlot.PlannedSlot -> PlannedBlockCard(
                            item = slot.item,
                            overlapsTimetable = slot.overlapsTimetable,
                            onToggleCompleted = { onTogglePlanItemCompleted(slot.item.id) },
                            onEdit = {
                                editingPlanItem = slot.item
                                showPlanBlockDialog = true
                            },
                            onDelete = { onDeletePlanItem(slot.item.id) }
                        )
                        is TimelineSlot.OpenWindowSlot -> OpenWindowRow(
                            startMinutes = slot.gap.startMinutes,
                            endMinutes = slot.gap.endMinutes,
                            onAddIntoGap = {
                                editingPlanItem = null
                                dialogStartMins = slot.gap.startMinutes
                                dialogEndMins = (slot.gap.startMinutes + 60).coerceAtMost(slot.gap.endMinutes)
                                showPlanBlockDialog = true
                            }
                        )
                    }
                }
            }
        } else {
            // TIMETABLE SEGMENT
            item {
                TimetableAiImportCard(
                    isImporting = timetableImportState is UiState.Loading,
                    errorText = (timetableImportState as? UiState.Error)?.message,
                    onPickImage = {
                        imagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickPdf = {
                        docPickerLauncher.launch(arrayOf("application/pdf", "text/plain", "image/*"))
                    },
                    onOpenPasteText = { showPasteTimetableDialog = true }
                )
            }

            // Day Selector Strip (Mon - Sun)
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TimetableDay.entries.forEach { day ->
                        val count = allTimetable.count { it.dayOfWeek == day.isoDay }
                        val selected = selectedTimetableDay == day
                        val isTomorrow = day == tomorrowDay
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.onBackground
                                else if (isTomorrow) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { selectedTimetableDay = day }
                                .testTag("tt_day_${day.shortLabel.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (isTomorrow) "${day.shortLabel} •" else day.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.background
                                    else if (isTomorrow) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.background.copy(alpha = 0.75f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedTimetableDay == tomorrowDay) {
                            "${selectedTimetableDay.fullLabel} (Tomorrow)"
                        } else {
                            selectedTimetableDay.fullLabel
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Button(
                        onClick = {
                            editingTimetableEntry = null
                            showTimetableDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("add_timetable_session_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Session", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            val dayEntries = allTimetable
                .filter { it.dayOfWeek == selectedTimetableDay.isoDay }
                .sortedBy { it.startMinutes }

            if (dayEntries.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "No sessions on ${selectedTimetableDay.fullLabel}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Add recurring classes, work shifts, or upload a timetable PDF/photo above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(dayEntries, key = { it.id }) { entry ->
                    TimetableManageCard(
                        entry = entry,
                        onEdit = {
                            editingTimetableEntry = entry
                            showTimetableDialog = true
                        },
                        onDelete = { onDeleteTimetableEntry(entry.id) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }

    if (showPlanBlockDialog) {
        PlanBlockEditorDialog(
            initialItem = editingPlanItem,
            defaultStartMinutes = dialogStartMins,
            defaultEndMinutes = dialogEndMins,
            tomorrowTimetable = tomorrowTimetable,
            onSave = { item ->
                onSavePlanItem(item) { showPlanBlockDialog = false }
            },
            onDismiss = { showPlanBlockDialog = false }
        )
    }

    if (showTimetableDialog) {
        TimetableEntryDialog(
            initialEntry = editingTimetableEntry,
            defaultDay = selectedTimetableDay,
            onSave = { entry ->
                onSaveTimetableEntry(entry) { showTimetableDialog = false }
            },
            onDismiss = { showTimetableDialog = false }
        )
    }

    if (showPasteTimetableDialog) {
        PasteTimetableTextDialog(
            onScan = { raw ->
                showPasteTimetableDialog = false
                onScanTimetableText(raw)
            },
            onDismiss = { showPasteTimetableDialog = false }
        )
    }

    if (timetableImportState is UiState.Success) {
        TimetableImportPreviewSheet(
            extractedEntries = timetableImportState.data,
            onConfirmImport = onConfirmImportedTimetable,
            onDismiss = onDismissImportedTimetable
        )
    }
}

@Composable
private fun TomorrowReadinessCard(
    timetableCount: Int,
    freeMinutes: Int,
    plannedCount: Int,
    focusNote: String,
    aiSummary: String,
    isConfirmed: Boolean,
    onSaveFocusNote: (String) -> Unit,
    onToggleConfirmed: () -> Unit
) {
    var editingFocus by remember { mutableStateOf(false) }
    var focusDraft by remember(focusNote) { mutableStateOf(focusNote) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isConfirmed) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isConfirmed) MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniStatBadge(
                    value = "$timetableCount",
                    label = "Timetable",
                    modifier = Modifier.weight(1f)
                )
                MiniStatBadge(
                    value = PlannerDateUtils.formatDuration(freeMinutes),
                    label = "Open",
                    modifier = Modifier.weight(1f)
                )
                MiniStatBadge(
                    value = "$plannedCount",
                    label = "Planned",
                    modifier = Modifier.weight(1f)
                )
            }

            if (aiSummary.isNotBlank()) {
                Text(
                    text = aiSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = editingFocus) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = focusDraft,
                        onValueChange = { focusDraft = it.take(240) },
                        label = { Text("Tomorrow's main focus") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onSaveFocusNote(focusDraft)
                            editingFocus = false
                        }
                    ) {
                        Text("Save")
                    }
                }
            }

            if (!editingFocus) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { editingFocus = true },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MAIN INTENTION",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = focusNote.ifBlank { "Tap to set a focus note for tomorrow…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (focusNote.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit focus note",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Button(
                onClick = onToggleConfirmed,
                shape = RoundedCornerShape(14.dp),
                colors = if (isConfirmed) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onBackground,
                        contentColor = MaterialTheme.colorScheme.background
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("confirm_tomorrow_plan_btn")
            ) {
                Icon(
                    imageVector = if (isConfirmed) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isConfirmed) "Tomorrow's Plan Locked In ✓ (Tap to Reopen)" else "Confirm & Lock In Tomorrow's Plan",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun MiniStatBadge(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TimetableTimelineCard(
    entry: TimetableEntry,
    onEditInTimetable: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditInTimetable)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Fixed timetable session",
                    tint = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${PlannerDateUtils.formatMinutes(entry.startMinutes)} – ${PlannerDateUtils.formatMinutes(entry.endMinutes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "· TIMETABLE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Text(
                    text = "${entry.categoryEnum.emoji} ${entry.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.location.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Place,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = entry.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlannedBlockCard(
    item: DailyPlanItem,
    overlapsTimetable: Boolean,
    onToggleCompleted: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (overlapsTimetable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.completed,
                onCheckedChange = { onToggleCompleted() }
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${PlannerDateUtils.formatMinutes(item.startMinutes)} – ${PlannerDateUtils.formatMinutes(item.endMinutes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (item.priorityEnum == PlanPriority.HIGH) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "MUST DO",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${item.categoryEnum.emoji} ${item.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None
                )
                if (item.notes.isNotBlank()) {
                    Text(
                        text = item.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (overlapsTimetable) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Overlaps timetable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete block",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun OpenWindowRow(
    startMinutes: Int,
    endMinutes: Int,
    onAddIntoGap: () -> Unit
) {
    val duration = PlannerDateUtils.formatDuration(endMinutes - startMinutes)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onAddIntoGap)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Open · ${PlannerDateUtils.formatMinutes(startMinutes)} – ${PlannerDateUtils.formatMinutes(endMinutes)} ($duration)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "+ Plan",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun TimetableAiImportCard(
    isImporting: Boolean,
    errorText: String?,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onOpenPasteText: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Import Timetable with AI",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Upload a photo, PDF timetable, or paste your weekly schedule so tomorrow's plan respects every session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isImporting) {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Extracting weekly timetable sessions…", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickImage,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Photo", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPickPdf,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenPasteText,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Text", maxLines = 1)
                    }
                }
            }

            if (errorText != null) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun TimetableManageCard(
    entry: TimetableEntry,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(entry.categoryEnum.emoji, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${PlannerDateUtils.formatMinutes(entry.startMinutes)} – ${PlannerDateUtils.formatMinutes(entry.endMinutes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (entry.location.isNotBlank()) {
                    Text(
                        text = entry.location,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete timetable session",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PlanSegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PasteTimetableTextDialog(
    onScan: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste Timetable", style = MaterialTheme.typography.headlineMedium) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(4000) },
                label = { Text("Weekly sessions") },
                placeholder = { Text("e.g., Mon 9:00-10:30 CS 101 Hall B\nTue 14:00-16:00 Lab 2") },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onScan(text) },
                enabled = text.isNotBlank()
            ) {
                Text("Extract Sessions")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
