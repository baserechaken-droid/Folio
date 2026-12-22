package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FolioDateUtils
import com.example.data.FolioFocusSession
import com.example.data.PlannerDateUtils
import com.example.data.TimetableEntry
import com.example.data.UiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun FolioFocusScreen(
    initialDurationMinutes: Int,
    initialLabel: String,
    timetableState: UiState<List<TimetableEntry>>,
    focusSessionsState: UiState<List<FolioFocusSession>>,
    onSessionCompleted: (title: String, courseCode: String, durationMinutes: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var totalMinutes by remember(initialDurationMinutes) {
        mutableIntStateOf(initialDurationMinutes.coerceIn(5, 120))
    }
    var remainingSeconds by remember(totalMinutes) { mutableIntStateOf(totalMinutes * 60) }
    var running by remember { mutableStateOf(false) }
    var label by remember(initialLabel) { mutableStateOf(initialLabel.ifBlank { "Deep Focus Sprint" }) }

    val allTimetable = (timetableState as? UiState.Success)?.data.orEmpty()
    val todayDay = remember { FolioDateUtils.todayDay() }
    val todaySessions = remember(allTimetable, todayDay) {
        allTimetable.filter { it.dayOfWeek == todayDay.isoDay }.sortedBy { it.startMinutes }
    }
    val openGaps = remember(todaySessions) { PlannerDateUtils.computeOpenGaps(todaySessions) }
    val bestGap = remember(openGaps) {
        val nowMins = PlannerDateUtils.currentMinutesOfDay()
        openGaps.firstOrNull { it.endMinutes > nowMins } ?: openGaps.firstOrNull()
    }
    val history = (focusSessionsState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(running) {
        while (running && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
            if (remainingSeconds <= 0) {
                running = false
                onSessionCompleted(label, "", totalMinutes)
            }
        }
    }

    val progress = if (totalMinutes > 0) {
        1f - (remainingSeconds.toFloat() / (totalMinutes * 60).toFloat())
    } else 0f

    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Focus Timer",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (bestGap != null) {
                        "Next open window: ${PlannerDateUtils.formatMinutes(bestGap.startMinutes)} – ${PlannerDateUtils.formatMinutes(bestGap.endMinutes)} (${PlannerDateUtils.formatDuration(bestGap.durationMinutes)})"
                    } else {
                        "Sized around your timetable gaps"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Preset durations
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15 to "15m Quick", 25 to "25m Classic", 45 to "45m Deep", 5 to "5m Break").forEach { (mins, text) ->
                    FilterChip(
                        selected = totalMinutes == mins && !running,
                        onClick = {
                            running = false
                            totalMinutes = mins
                            remainingSeconds = mins * 60
                        },
                        label = { Text(text) }
                    )
                }
            }
        }

        // Editorial Analog Arc Dial
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Box(
                        modifier = Modifier.size(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 14.dp.toPx()
                            val inset = stroke / 2f
                            val arcSize = Size(size.width - stroke, size.height - stroke)
                            drawArc(
                                color = trackColor,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = primaryColor,
                                startAngle = -90f,
                                sweepAngle = (360f * progress.coerceIn(0f, 1f)),
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val mm = remainingSeconds / 60
                            val ss = remainingSeconds % 60
                            Text(
                                text = String.format(Locale.US, "%02d:%02d", mm, ss),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (running) "IN FOCUS" else "READY",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(120) },
                        label = { Text("Focus intention") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (remainingSeconds <= 0) remainingSeconds = totalMinutes * 60
                                running = !running
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("focus_play_pause_btn")
                        ) {
                            Icon(
                                if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (running) "Pause" else "Start Sprint")
                        }
                        OutlinedButton(
                            onClick = {
                                running = false
                                remainingSeconds = totalMinutes * 60
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Reset timer")
                        }
                    }
                }
            }
        }

        // Recent Focus History
        item {
            Text(
                text = "RECENT SPRINTS (${history.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (history.isEmpty()) {
            item {
                Text(
                    text = "Complete your first sprint to start logging study streaks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            items(history.take(8), key = { it.id }) { s ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = s.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${s.durationMinutes}m",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}
