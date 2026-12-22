package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class TimetableDay(
    val isoDay: Int,
    val shortLabel: String,
    val fullLabel: String
) {
    MON(1, "Mon", "Monday"),
    TUE(2, "Tue", "Tuesday"),
    WED(3, "Wed", "Wednesday"),
    THU(4, "Thu", "Thursday"),
    FRI(5, "Fri", "Friday"),
    SAT(6, "Sat", "Saturday"),
    SUN(7, "Sun", "Sunday");

    companion object {
        fun fromIsoDay(iso: Int): TimetableDay =
            entries.firstOrNull { it.isoDay == iso } ?: MON

        fun fromCalendarDayOfWeek(calDay: Int): TimetableDay = when (calDay) {
            Calendar.MONDAY -> MON
            Calendar.TUESDAY -> TUE
            Calendar.WEDNESDAY -> WED
            Calendar.THURSDAY -> THU
            Calendar.FRIDAY -> FRI
            Calendar.SATURDAY -> SAT
            Calendar.SUNDAY -> SUN
            else -> MON
        }
    }
}

enum class PlanBlockCategory(val label: String, val emoji: String) {
    TIMETABLE("Timetable", "📚"),
    FOCUS("Deep Work", "🎯"),
    CONTENT("Create & Post", "✨"),
    PERSONAL("Personal", "🌿"),
    FAITH("Faith & Ministry", "🕊️"),
    BREAK("Rest & Buffer", "☕");

    companion object {
        fun fromRaw(raw: String?): PlanBlockCategory =
            entries.firstOrNull { it.name == raw } ?: FOCUS
    }
}

enum class PlanPriority(val label: String) {
    HIGH("Must do"),
    NORMAL("Planned"),
    FLEX("Flexible");

    companion object {
        fun fromRaw(raw: String?): PlanPriority =
            entries.firstOrNull { it.name == raw } ?: NORMAL
    }
}

@Keep
@IgnoreExtraProperties
data class TimetableEntry(
    @DocumentId val id: String = "",
    val title: String = "",
    val dayOfWeek: Int = 1,
    val startMinutes: Int = 9 * 60,
    val endMinutes: Int = 10 * 60,
    val location: String = "",
    val category: String = PlanBlockCategory.TIMETABLE.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val dayEnum: TimetableDay get() = TimetableDay.fromIsoDay(dayOfWeek)
    val categoryEnum: PlanBlockCategory get() = PlanBlockCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class DailyPlanItem(
    val id: String = "",
    val title: String = "",
    val startMinutes: Int = 9 * 60,
    val endMinutes: Int = 10 * 60,
    val category: String = PlanBlockCategory.FOCUS.name,
    val priority: String = PlanPriority.NORMAL.name,
    val completed: Boolean = false,
    val notes: String = ""
) {
    val categoryEnum: PlanBlockCategory get() = PlanBlockCategory.fromRaw(category)
    val priorityEnum: PlanPriority get() = PlanPriority.fromRaw(priority)

    fun toMap(): Map<String, Any> = buildMap {
        put("id", id.trim().take(64).ifBlank { "item_1" })
        put("title", title.trim().take(120).ifBlank { "Planned block" })
        put("startMinutes", startMinutes.coerceIn(0, 1439))
        put("endMinutes", endMinutes.coerceIn((startMinutes + 5).coerceAtMost(1440), 1440))
        put("category", categoryEnum.name)
        put("priority", priorityEnum.name)
        put("completed", completed)
        put("notes", notes.trim().take(300))
    }
}

@Keep
@IgnoreExtraProperties
data class DailyPlan(
    @DocumentId val dateKey: String = "",
    val confirmed: Boolean = false,
    val focusNote: String = "",
    val aiSummary: String = "",
    val items: List<DailyPlanItem> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class TimeGap(
    val startMinutes: Int,
    val endMinutes: Int
) {
    val durationMinutes: Int get() = (endMinutes - startMinutes).coerceAtLeast(0)
}

sealed interface TimelineSlot {
    val startMinutes: Int
    val endMinutes: Int

    data class TimetableSlot(val entry: TimetableEntry) : TimelineSlot {
        override val startMinutes: Int get() = entry.startMinutes
        override val endMinutes: Int get() = entry.endMinutes
    }

    data class PlannedSlot(
        val item: DailyPlanItem,
        val overlapsTimetable: Boolean
    ) : TimelineSlot {
        override val startMinutes: Int get() = item.startMinutes
        override val endMinutes: Int get() = item.endMinutes
    }

    data class OpenWindowSlot(val gap: TimeGap) : TimelineSlot {
        override val startMinutes: Int get() = gap.startMinutes
        override val endMinutes: Int get() = gap.endMinutes
    }
}

data class SuggestedPlanDraft(
    val focusNote: String,
    val summary: String,
    val items: List<DailyPlanItem>
)

object PlannerDateUtils {
    private const val DAY_START_MINS = 7 * 60
    private const val DAY_END_MINS = 22 * 60
    private const val MIN_GAP_MINS = 30

    fun todayDateKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return formatDateKey(cal)
    }

    fun tomorrowDateKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return formatDateKey(cal)
    }

    fun tomorrowDay(nowMillis: Long = System.currentTimeMillis()): TimetableDay {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return TimetableDay.fromCalendarDayOfWeek(cal.get(Calendar.DAY_OF_WEEK))
    }

    fun tomorrowDisplayLabel(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(cal.time)
    }

    fun currentMinutesOfDay(nowMillis: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    fun formatMinutes(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 1440)
        val hour24 = if (clamped == 1440) 24 else clamped / 60
        val min = if (clamped == 1440) 0 else clamped % 60
        val amPm = if (hour24 < 12 || hour24 == 24) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 || hour24 == 24 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, min, amPm)
    }

    fun formatDuration(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        val h = m / 60
        val rem = m % 60
        return when {
            h > 0 && rem > 0 -> "${h}h ${rem}m"
            h > 0 -> "${h}h"
            else -> "${rem}m"
        }
    }

    fun parseHhMmToMinutes(raw: String, fallback: Int = 9 * 60): Int {
        val parts = raw.trim().split(":")
        if (parts.size != 2) return fallback
        val h = parts[0].toIntOrNull() ?: return fallback
        val m = parts[1].take(2).toIntOrNull() ?: return fallback
        return (h.coerceIn(0, 23) * 60 + m.coerceIn(0, 59)).coerceIn(0, 1439)
    }

    fun minutesToHhMm(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 1439)
        return String.format(Locale.US, "%02d:%02d", clamped / 60, clamped % 60)
    }

    /**
     * Computes open windows around BOTH fixed timetable entries and already-planned items
     * so users & AI can drop tasks cleanly into truly free blocks.
     */
    fun computeOpenGaps(
        timetableForDay: List<TimetableEntry>,
        plannedItems: List<DailyPlanItem> = emptyList(),
        windowStart: Int = DAY_START_MINS,
        windowEnd: Int = DAY_END_MINS
    ): List<TimeGap> {
        val busyIntervals = buildList {
            timetableForDay.forEach { add(it.startMinutes to it.endMinutes) }
            plannedItems.forEach { add(it.startMinutes to it.endMinutes) }
        }
            .map { (s, e) -> s.coerceIn(windowStart, windowEnd) to e.coerceIn(windowStart, windowEnd) }
            .filter { (s, e) -> e > s }
            .sortedBy { it.first }

        val merged = mutableListOf<Pair<Int, Int>>()
        for (interval in busyIntervals) {
            if (merged.isEmpty() || interval.first > merged.last().second) {
                merged.add(interval)
            } else {
                val last = merged.removeAt(merged.lastIndex)
                merged.add(last.first to maxOf(last.second, interval.second))
            }
        }

        val gaps = mutableListOf<TimeGap>()
        var cursor = windowStart
        for ((busyStart, busyEnd) in merged) {
            if (busyStart - cursor >= MIN_GAP_MINS) {
                gaps.add(TimeGap(cursor, busyStart))
            }
            cursor = maxOf(cursor, busyEnd)
        }
        if (windowEnd - cursor >= MIN_GAP_MINS) {
            gaps.add(TimeGap(cursor, windowEnd))
        }
        return gaps
    }

    fun overlapsAnyTimetable(
        startMinutes: Int,
        endMinutes: Int,
        timetableForDay: List<TimetableEntry>
    ): Boolean = timetableForDay.any { entry ->
        startMinutes < entry.endMinutes && endMinutes > entry.startMinutes
    }

    fun buildUnifiedTimeline(
        timetableForDay: List<TimetableEntry>,
        plannedItems: List<DailyPlanItem>
    ): List<TimelineSlot> {
        val slots = mutableListOf<TimelineSlot>()
        timetableForDay.forEach { slots.add(TimelineSlot.TimetableSlot(it)) }
        plannedItems.forEach { item ->
            val conflict = overlapsAnyTimetable(item.startMinutes, item.endMinutes, timetableForDay)
            slots.add(TimelineSlot.PlannedSlot(item, overlapsTimetable = conflict))
        }
        val gaps = computeOpenGaps(timetableForDay, plannedItems)
        gaps.forEach { slots.add(TimelineSlot.OpenWindowSlot(it)) }
        return slots.sortedWith(compareBy<TimelineSlot> { it.startMinutes }.thenBy { it.endMinutes })
    }

    private fun formatDateKey(cal: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}
