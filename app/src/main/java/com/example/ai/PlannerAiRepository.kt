package com.example.ai

import android.util.Log
import com.example.data.DailyPlanItem
import com.example.data.PlanBlockCategory
import com.example.data.PlanPriority
import com.example.data.PlannerDateUtils
import com.example.data.SelectedMedia
import com.example.data.SuggestedPlanDraft
import com.example.data.TimeGap
import com.example.data.TimetableEntry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "PlannerAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private const val PLANNER_SYSTEM_PROMPT = """
You are a calm, practical daily planning assistant.
Your job is to help the user set a realistic, conflict-free schedule for tomorrow while strictly respecting their fixed timetable commitments (classes, shifts, services, or recurring sessions).

Rules:
1. NEVER place any suggested task inside or overlapping any fixed timetable session. Only schedule into the open free windows provided.
2. Leave brief breathing room (10-15 min buffer) around fixed timetable blocks when possible.
3. Match energy realistically: place high-priority deep work in clear morning/afternoon windows, lighter errands or creative prep in shorter gaps, and avoid overstuffing the evening.
4. Keep titles crisp and actionable (3-7 words), times in 24-hour HH:mm format, and notes practical.
"""

private const val TIMETABLE_PARSER_PROMPT = """
You are a precise timetable extraction specialist.
Analyze the uploaded timetable image, PDF, or text and extract every recurring weekly session (classes, lectures, labs, work shifts, church meetings, etc.).
Use 24-hour HH:mm times, dayOfWeek integer (1=Monday .. 7=Sunday), concise title, room/location if shown, and appropriate category.
If a session repeats on multiple days (e.g. Mon/Wed/Fri), emit one entry per day.
"""

class PlannerAiRepository {

    private val planSuggestionSchema = Schema.obj(
        properties = mapOf(
            "focusNote" to Schema.string(description = "A concise, motivating 1-sentence main focus or theme for tomorrow."),
            "summary" to Schema.string(description = "1-2 sentences explaining how the plan fits cleanly around tomorrow's timetable."),
            "items" to Schema.array(
                description = "3 to 7 practical plan blocks placed strictly inside open free windows.",
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Actionable task title (3-7 words)."),
                        "startTime" to Schema.string(description = "24h HH:mm start time inside an open gap."),
                        "endTime" to Schema.string(description = "24h HH:mm end time inside the same open gap."),
                        "category" to Schema.enumeration(
                            values = listOf("FOCUS", "CONTENT", "PERSONAL", "FAITH", "BREAK"),
                            description = "Block category."
                        ),
                        "priority" to Schema.enumeration(
                            values = listOf("HIGH", "NORMAL", "FLEX"),
                            description = "Priority level."
                        ),
                        "notes" to Schema.string(description = "Short helpful tip or prep note.", nullable = true)
                    ),
                    optionalProperties = listOf("notes")
                )
            )
        )
    )

    private val timetableExtractSchema = Schema.obj(
        properties = mapOf(
            "sessions" to Schema.array(
                description = "Extracted recurring weekly timetable sessions.",
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Course, shift, or commitment title."),
                        "dayOfWeek" to Schema.integer(description = "1=Monday, 2=Tuesday, ..., 7=Sunday."),
                        "startTime" to Schema.string(description = "24h HH:mm start time."),
                        "endTime" to Schema.string(description = "24h HH:mm end time."),
                        "location" to Schema.string(description = "Room, venue, or link if shown, else empty.", nullable = true),
                        "category" to Schema.enumeration(
                            values = listOf("TIMETABLE", "FOCUS", "CONTENT", "PERSONAL", "FAITH"),
                            description = "Session category."
                        )
                    ),
                    optionalProperties = listOf("location")
                )
            )
        )
    )

    private fun planConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSuggestionSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun timetableConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = timetableExtractSchema
        maxOutputTokens = 6144
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = planConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(PLANNER_SYSTEM_PROMPT) }
        )
    }

    private val fallbackPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = planConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(PLANNER_SYSTEM_PROMPT) }
        )
    }

    private val primaryTimetableModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = timetableConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(TIMETABLE_PARSER_PROMPT) }
        )
    }

    private val fallbackTimetableModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = timetableConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(TIMETABLE_PARSER_PROMPT) }
        )
    }

    suspend fun suggestNextDayPlan(
        tomorrowLabel: String,
        timetableForTomorrow: List<TimetableEntry>,
        openGaps: List<TimeGap>,
        userPriorities: String,
        existingItems: List<DailyPlanItem>
    ): Result<SuggestedPlanDraft> {
        return try {
            val promptText = buildString {
                appendLine("Plan tomorrow: $tomorrowLabel")
                appendLine()
                appendLine("FIXED TIMETABLE COMMITMENTS (DO NOT OVERLAP):")
                if (timetableForTomorrow.isEmpty()) {
                    appendLine("- No fixed timetable sessions tomorrow (full day is flexible).")
                } else {
                    timetableForTomorrow.sortedBy { it.startMinutes }.forEach { tt ->
                        val loc = if (tt.location.isNotBlank()) " @ ${tt.location}" else ""
                        appendLine("- ${PlannerDateUtils.minutesToHhMm(tt.startMinutes)}-${PlannerDateUtils.minutesToHhMm(tt.endMinutes)}: ${tt.title}$loc")
                    }
                }
                appendLine()
                appendLine("AVAILABLE FREE WINDOWS:")
                if (openGaps.isEmpty()) {
                    appendLine("- Very tight day; only suggest short 15-30m prep or evening wrap-up if safe.")
                } else {
                    openGaps.forEach { gap ->
                        appendLine("- ${PlannerDateUtils.minutesToHhMm(gap.startMinutes)} to ${PlannerDateUtils.minutesToHhMm(gap.endMinutes)} (${gap.durationMinutes} mins)")
                    }
                }
                if (existingItems.isNotEmpty()) {
                    appendLine()
                    appendLine("ALREADY PLANNED BY USER (KEEP OR COMPLEMENT WITHOUT OVERLAPPING):")
                    existingItems.forEach { item ->
                        appendLine("- ${PlannerDateUtils.minutesToHhMm(item.startMinutes)}-${PlannerDateUtils.minutesToHhMm(item.endMinutes)}: ${item.title}")
                    }
                }
                appendLine()
                if (userPriorities.isNotBlank()) {
                    appendLine("USER'S PRIORITIES / GOALS FOR TOMORROW:")
                    appendLine("\"${userPriorities.trim()}\"")
                } else {
                    appendLine("USER PROVIDED NO SPECIFIC NOTES: Suggest a balanced, thoughtful day with prep around timetable sessions, deep focus, creative/content block, and a rest buffer.")
                }
            }

            val json = runWithFallback(primaryPlanModel, fallbackPlanModel) { model ->
                collectStream(model, content { text(promptText) })
            }
            if (json.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty plan. Please try again."))
            }

            val parsed = parseSuggestedPlan(json, timetableForTomorrow)
            if (parsed.items.isEmpty()) {
                return Result.failure(IllegalStateException("No plan blocks could be generated. Try adding a priority note."))
            }
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Plan suggestion timed out", e)
            Result.failure(IllegalStateException("Planning suggestion timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to suggest tomorrow plan", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "Couldn't suggest tomorrow's plan."))
        }
    }

    suspend fun extractTimetable(
        media: SelectedMedia?,
        rawText: String
    ): Result<List<TimetableEntry>> {
        return try {
            val prompt = content {
                if (media != null) {
                    inlineData(media.bytes, media.mimeType)
                }
                text(
                    buildString {
                        appendLine("Extract all weekly recurring timetable sessions from the provided input.")
                        if (rawText.isNotBlank()) {
                            appendLine("Additional timetable text:")
                            appendLine(rawText.trim())
                        }
                    }
                )
            }

            val json = runWithFallback(primaryTimetableModel, fallbackTimetableModel) { model ->
                collectStream(model, prompt)
            }
            if (json.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty timetable readout."))
            }

            val sessions = parseTimetableJson(json)
            if (sessions.isEmpty()) {
                return Result.failure(IllegalStateException("No timetable sessions were detected. Try a clearer image or text."))
            }
            Result.success(sessions)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Timetable extraction timed out", e)
            Result.failure(IllegalStateException("Timetable scan timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to extract timetable", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "Couldn't scan timetable."))
        }
    }

    private fun parseSuggestedPlan(
        rawJson: String,
        timetableForTomorrow: List<TimetableEntry>
    ): SuggestedPlanDraft {
        val root = JSONObject(rawJson)
        val focusNote = root.optString("focusNote", "").trim().take(240)
        val summary = root.optString("summary", "").trim().take(600)
        val arr = root.optJSONArray("items")
        val items = mutableListOf<DailyPlanItem>()

        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim().take(120)
                if (title.isBlank()) continue
                val start = PlannerDateUtils.parseHhMmToMinutes(obj.optString("startTime", "09:00"), 9 * 60)
                val rawEnd = PlannerDateUtils.parseHhMmToMinutes(obj.optString("endTime", "10:00"), start + 45)
                val end = rawEnd.coerceIn((start + 15).coerceAtMost(1440), 1440)
                val cat = PlanBlockCategory.fromRaw(obj.optString("category", "FOCUS")).name
                val prio = PlanPriority.fromRaw(obj.optString("priority", "NORMAL")).name
                val notes = if (!obj.isNull("notes")) obj.optString("notes", "").trim().take(300) else ""

                // Guarantee zero overlap with fixed timetable blocks; if overlapped, shift into the next open gap
                val safeSlot = resolveConflictFreeWindow(start, end, timetableForTomorrow, items)
                if (safeSlot != null) {
                    items.add(
                        DailyPlanItem(
                            id = "ai_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                            title = title,
                            startMinutes = safeSlot.first,
                            endMinutes = safeSlot.second,
                            category = cat,
                            priority = prio,
                            completed = false,
                            notes = notes
                        )
                    )
                }
            }
        }
        return SuggestedPlanDraft(
            focusNote = focusNote,
            summary = summary,
            items = items.sortedBy { it.startMinutes }
        )
    }

    private fun resolveConflictFreeWindow(
        desiredStart: Int,
        desiredEnd: Int,
        timetable: List<TimetableEntry>,
        alreadyAccepted: List<DailyPlanItem>
    ): Pair<Int, Int>? {
        val duration = (desiredEnd - desiredStart).coerceIn(20, 180)
        val overlapsTimetable = PlannerDateUtils.overlapsAnyTimetable(desiredStart, desiredEnd, timetable)
        val overlapsAccepted = alreadyAccepted.any { desiredStart < it.endMinutes && desiredEnd > it.startMinutes }
        if (!overlapsTimetable && !overlapsAccepted) {
            return desiredStart to desiredEnd
        }
        val gaps = PlannerDateUtils.computeOpenGaps(timetable, alreadyAccepted)
        val fittingGap = gaps.firstOrNull { it.durationMinutes >= duration }
            ?: gaps.maxByOrNull { it.durationMinutes }?.takeIf { it.durationMinutes >= 20 }
            ?: return null
        val start = fittingGap.startMinutes
        val end = (start + duration).coerceAtMost(fittingGap.endMinutes)
        return start to end
    }

    private fun parseTimetableJson(rawJson: String): List<TimetableEntry> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("sessions") ?: return emptyList()
        val result = mutableListOf<TimetableEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val title = obj.optString("title", "").trim().take(100)
            if (title.isBlank()) continue
            val day = obj.optInt("dayOfWeek", 1).coerceIn(1, 7)
            val start = PlannerDateUtils.parseHhMmToMinutes(obj.optString("startTime", "09:00"), 9 * 60)
            val rawEnd = PlannerDateUtils.parseHhMmToMinutes(obj.optString("endTime", "10:00"), start + 60)
            val end = rawEnd.coerceIn((start + 15).coerceAtMost(1440), 1440)
            val location = if (!obj.isNull("location")) obj.optString("location", "").trim().take(100) else ""
            val category = PlanBlockCategory.fromRaw(obj.optString("category", "TIMETABLE")).name
            result.add(
                TimetableEntry(
                    id = "",
                    title = title,
                    dayOfWeek = day,
                    startMinutes = start,
                    endMinutes = end,
                    location = location,
                    category = category
                )
            )
        }
        return result.sortedWith(compareBy<TimetableEntry> { it.dayOfWeek }.thenBy { it.startMinutes })
    }

    private suspend fun collectStream(model: GenerativeModel, prompt: Content): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) buffer.append(delta)
        }
        return buffer.toString()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary planner model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary planner model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }
}
