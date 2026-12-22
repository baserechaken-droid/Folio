package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.DeadlineCategory
import com.example.data.DeadlinePriority
import com.example.data.FolioDateUtils
import com.example.data.FolioDeadline
import com.example.data.UiState

private enum class DeadlineFilter(val label: String) {
    OPEN("Open"),
    EXAMS("Exams"),
    ASSIGNMENTS("Assignments"),
    DONE("Done")
}

@Composable
fun FolioDeadlinesScreen(
    deadlinesState: UiState<List<FolioDeadline>>,
    onSaveDeadline: (FolioDeadline, () -> Unit) -> Unit,
    onToggleCompleted: (FolioDeadline) -> Unit,
    onDeleteDeadline: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf(DeadlineFilter.OPEN) }
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FolioDeadline?>(null) }

    val allDeadlines = (deadlinesState as? UiState.Success)?.data.orEmpty()
    val filtered = remember(allDeadlines, filter) {
        when (filter) {
            DeadlineFilter.OPEN -> allDeadlines.filter { !it.completed }
            DeadlineFilter.EXAMS -> allDeadlines.filter {
                !it.completed && (it.categoryEnum == DeadlineCategory.MIDTERM ||
                    it.categoryEnum == DeadlineCategory.FINAL ||
                    it.categoryEnum == DeadlineCategory.QUIZ)
            }
            DeadlineFilter.ASSIGNMENTS -> allDeadlines.filter {
                !it.completed && (it.categoryEnum == DeadlineCategory.ASSIGNMENT ||
                    it.categoryEnum == DeadlineCategory.PROJECT)
            }
            DeadlineFilter.DONE -> allDeadlines.filter { it.completed }
        }.sortedBy { it.dueEpochMillis }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editing = null
                    showDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_deadline_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add deadline")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Tasks & Deadlines",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${allDeadlines.count { !it.completed }} open · ${allDeadlines.count { it.completed }} completed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DeadlineFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("deadline_filter_${option.name.lowercase()}")
                        )
                    }
                }
            }

            when (deadlinesState) {
                is UiState.Loading -> item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                is UiState.Error -> item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = deadlinesState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                else -> if (filtered.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Nothing here yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Tap + to add an assignment, quiz, project, or exam.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        DeadlineRowCard(
                            deadline = item,
                            onToggle = { onToggleCompleted(item) },
                            onEdit = {
                                editing = item
                                showDialog = true
                            },
                            onDelete = { onDeleteDeadline(item.id) }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(68.dp)) }
        }
    }

    if (showDialog) {
        DeadlineEditorDialog(
            initial = editing,
            onSave = { dl ->
                onSaveDeadline(dl) { showDialog = false }
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
private fun DeadlineRowCard(
    deadline: FolioDeadline,
    onToggle: () -> Unit,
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
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = deadline.completed,
                onCheckedChange = { onToggle() }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deadline.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (deadline.completed) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (deadline.completed) TextDecoration.LineThrough else TextDecoration.None
                )
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = listOf(deadline.courseCode, deadline.categoryEnum.label)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = FolioDateUtils.formatDueShort(deadline.dueEpochMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = "Edit deadline",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete deadline",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun DeadlineEditorDialog(
    initial: FolioDeadline?,
    onSave: (FolioDeadline) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var courseCode by remember(initial) { mutableStateOf(initial?.courseCode.orEmpty()) }
    var notes by remember(initial) { mutableStateOf(initial?.notes.orEmpty()) }
    var category by remember(initial) { mutableStateOf(initial?.categoryEnum ?: DeadlineCategory.ASSIGNMENT) }
    var priority by remember(initial) { mutableStateOf(initial?.priorityEnum ?: DeadlinePriority.MEDIUM) }
    var daysAhead by remember(initial) { mutableIntStateOf(2) }
    var dueMillis by remember(initial) {
        mutableStateOf(initial?.dueEpochMillis ?: FolioDateUtils.endOfDayMillisDaysFromNow(2))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Deadline" else "Edit Deadline") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(160) },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("deadline_title_input")
                )
                OutlinedTextField(
                    value = courseCode,
                    onValueChange = { courseCode = it.take(40) },
                    label = { Text("Course code (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeadlineCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                Text("Due in", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Today", 1 to "Tomorrow", 3 to "3 days", 7 to "1 week", 14 to "2 weeks").forEach { (d, lbl) ->
                        FilterChip(
                            selected = daysAhead == d,
                            onClick = {
                                daysAhead = d
                                dueMillis = FolioDateUtils.endOfDayMillisDaysFromNow(d)
                            },
                            label = { Text(lbl) }
                        )
                    }
                }
                Text("Priority", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DeadlinePriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(400) },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val saved = (initial ?: FolioDeadline()).copy(
                        title = title.trim(),
                        courseCode = courseCode.trim(),
                        category = category.name,
                        priority = priority.name,
                        dueEpochMillis = dueMillis,
                        notes = notes.trim()
                    )
                    onSave(saved)
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_deadline_btn")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
