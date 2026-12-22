package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class DeadlineCategory(val label: String) {
    ASSIGNMENT("Assignment"),
    QUIZ("Quiz"),
    MIDTERM("Midterm"),
    FINAL("Final"),
    PROJECT("Project");

    companion object {
        fun fromRaw(raw: String?): DeadlineCategory =
            entries.firstOrNull { it.name == raw } ?: ASSIGNMENT
    }
}

enum class DeadlinePriority(val label: String) {
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low");

    companion object {
        fun fromRaw(raw: String?): DeadlinePriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

@Keep
@IgnoreExtraProperties
data class FolioDeadline(
    @DocumentId val id: String = "",
    val title: String = "",
    val courseCode: String = "",
    val category: String = DeadlineCategory.ASSIGNMENT.name,
    val dueEpochMillis: Long = System.currentTimeMillis() + 2 * 86_400_000L,
    val priority: String = DeadlinePriority.MEDIUM.name,
    val completed: Boolean = false,
    val notes: String = "",
    val reminderEnabled: Boolean = true,
    val userId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val categoryEnum: DeadlineCategory get() = DeadlineCategory.fromRaw(category)
    val priorityEnum: DeadlinePriority get() = DeadlinePriority.fromRaw(priority)
}

@Keep
@IgnoreExtraProperties
data class FolioFocusSession(
    @DocumentId val id: String = "",
    val title: String = "",
    val courseCode: String = "",
    val durationMinutes: Int = 25,
    val completedAtMillis: Long = 0L,
    val userId: String = "",
    val createdAt: Timestamp? = null
)

object FolioDateUtils {
    fun todayDay(nowMillis: Long = System.currentTimeMillis()): TimetableDay {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return TimetableDay.fromCalendarDayOfWeek(cal.get(Calendar.DAY_OF_WEEK))
    }

    fun todayDisplayLabel(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(cal.time)
    }

    fun greetingForHour(nowMillis: Long = System.currentTimeMillis()): String {
        val hour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun formatDueShort(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val calDue = Calendar.getInstance().apply { timeInMillis = epochMillis }
        val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val dayDue = calDue.get(Calendar.YEAR) * 1000 + calDue.get(Calendar.DAY_OF_YEAR)
        val dayNow = calNow.get(Calendar.YEAR) * 1000 + calNow.get(Calendar.DAY_OF_YEAR)
        val diffDays = dayDue - dayNow
        return when {
            diffDays < 0 -> "Overdue (${-diffDays}d)"
            diffDays == 0 -> "Due today"
            diffDays == 1 -> "Due tomorrow"
            diffDays <= 7 -> "In $diffDays days"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(epochMillis))
        }
    }

    fun formatDueFull(epochMillis: Long): String =
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(epochMillis))

    fun endOfDayMillisDaysFromNow(daysAhead: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, daysAhead)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
