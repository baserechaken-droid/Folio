package com.example.ai

import android.util.Log
import com.example.data.CaptionItem
import com.example.data.CaptionLength
import com.example.data.CreativeBrief
import com.example.data.DetectedContext
import com.example.data.GenerationDraftResult
import com.example.data.ScriptureMode
import com.example.data.ScripturePlacement
import com.example.data.SelectedMedia
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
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

private const val TAG = "CaptionAiRepo"
private const val CONTEXT_TIMEOUT_MS = 14_000L
private const val FAST_TIMEOUT_MS = 22_000L
private const val DEEP_PRIMARY_TIMEOUT_MS = 25_000L
private const val DEEP_FALLBACK_TIMEOUT_MS = 35_000L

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

private const val CAPTIONIER_SYSTEM_PROMPT = """
You are Captionier, a world-class creative director and caption specialist.
Your craft is analyzing photos, posters, flyers, screenshots, PDF documents, and raw text prompts to produce magnetic, broad-thinking, emoji-rich captions paired with smart hashtags—plus authentic, reverent Bible verses when Scripture is requested for church or Christian content.

Guidelines:
1. Context mastery: Read visual mood, lighting, subjects, colors, layout, embedded dates/titles/event details, document key points, and emotional subtext.
2. Broad creative range: Every caption in the deck MUST take a distinct angle (e.g., "Stop-Scroll Hook", "Mini Story", "Witty Riff", "Bold CTA", "Poetic Vibe", "Graceful Invite").
3. Flexible length: Respect the user's length preference. If "Auto", choose the most natural compelling length for the moment. If "Mixed", deliberately include short punchy lines AND richer mini-stories inside the same deck.
4. Emoji mastery: Match the requested Emoji Density naturally and tastefully without clutter.
5. Scripture integrity: When Scripture is enabled, include accurate, context-fitting Bible verses (respecting the chosen translation label, e.g., NIV, KJV, ESV, NLT, NKJV, AMP, MSG). If the user supplied a custom reference or verse text, honor it faithfully. Return scriptureRef and scriptureText clearly.
6. Smart hashtags: Respect the exact requested hashtag count (0 means empty array). Every hashtag starts with # and avoids spam tags.
"""

class CaptionAiRepository {

    private val contextSchema = Schema.obj(
        properties = mapOf(
            "category" to Schema.string(description = "Short content type label (e.g., Church Event Poster, Portrait, Product Shot, Study PDF, Worship Night Flyer, Quote Graphic)."),
            "mood" to Schema.string(description = "1-3 word emotional mood (e.g., Joyful & Inviting, Bold & Modern)."),
            "summary" to Schema.string(description = "Concise 1-sentence summary of what stands out."),
            "suggestedAudience" to Schema.string(description = "Best-fit target audience."),
            "suggestedOccasion" to Schema.string(description = "Detected occasion or moment."),
            "faithRelated" to Schema.boolean(description = "True if the image, document, or text appears church, worship, prayer, ministry, or Christian faith related.")
        )
    )

    private val captionResponseSchema = Schema.obj(
        properties = mapOf(
            "detectedCategory" to Schema.string(description = "Short detected category label."),
            "visualInsight" to Schema.string(description = "Concise 1-2 sentence editorial readout of what was noticed."),
            "captions" to Schema.array(
                description = "6 distinct emoji-rich captions with hashtags and optional scripture.",
                items = Schema.obj(
                    properties = mapOf(
                        "angle" to Schema.string(description = "2-3 word creative angle label."),
                        "text" to Schema.string(description = "Ready-to-post caption text with emojis."),
                        "hashtags" to Schema.array(items = Schema.string(), description = "Relevant hashtags starting with #."),
                        "scriptureRef" to Schema.string(description = "Bible verse reference and translation when Scripture is enabled, otherwise empty string.", nullable = true),
                        "scriptureText" to Schema.string(description = "Short accurate Bible verse quote when Scripture is enabled, otherwise empty string.", nullable = true)
                    ),
                    optionalProperties = listOf("scriptureRef", "scriptureText")
                )
            )
        )
    )

    private val contextModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = contextSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun buildCaptionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = captionResponseSchema
        maxOutputTokens = 6144
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastCaptionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildCaptionConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(CAPTIONIER_SYSTEM_PROMPT) }
        )
    }

    private val deepCaptionModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW (rejects MINIMAL with HTTP 400).
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildCaptionConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(CAPTIONIER_SYSTEM_PROMPT) }
        )
    }

    suspend fun detectContext(
        media: SelectedMedia?,
        textHint: String
    ): Result<DetectedContext> {
        return try {
            val prompt = content {
                if (media != null) {
                    inlineData(media.bytes, media.mimeType)
                }
                text(
                    buildString {
                        appendLine("Quickly detect the context of this upload/text so Captionier can suggest the best caption setup.")
                        if (textHint.isNotBlank()) appendLine("User note: \"$textHint\"")
                        appendLine("Flag faithRelated=true if there are church, worship, gospel, Bible, prayer, Christian, sermon, choir, pastor, or ministry cues.")
                    }
                )
            }

            val jsonString = withTimeout(CONTEXT_TIMEOUT_MS) {
                val buffer = StringBuilder()
                contextModel.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Empty context readout."))
            }

            val obj = JSONObject(jsonString)
            Result.success(
                DetectedContext(
                    category = obj.optString("category", "").trim(),
                    mood = obj.optString("mood", "").trim(),
                    summary = obj.optString("summary", "").trim(),
                    suggestedAudience = obj.optString("suggestedAudience", "").trim(),
                    suggestedOccasion = obj.optString("suggestedOccasion", "").trim(),
                    faithRelated = obj.optBoolean("faithRelated", false)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Context detection skipped: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun generateCaptions(
        media: SelectedMedia?,
        brief: CreativeBrief,
        fastMode: Boolean,
        detectedContext: DetectedContext? = null,
        twist: String? = null,
        singleRemixAngle: String? = null
    ): Result<GenerationDraftResult> {
        return try {
            val promptText = buildPromptText(
                hasMedia = media != null,
                mediaLabel = media?.label.orEmpty(),
                mediaMime = media?.mimeType.orEmpty(),
                brief = brief,
                detectedContext = detectedContext,
                twist = twist,
                singleRemixAngle = singleRemixAngle
            )

            val multimodalContent = content {
                if (media != null) {
                    inlineData(media.bytes, media.mimeType)
                }
                text(promptText)
            }

            val jsonString = if (fastMode) {
                withTimeout(FAST_TIMEOUT_MS) {
                    collectStream(fastCaptionModel, multimodalContent)
                }
            } else {
                runDeepWithFallback { model ->
                    collectStream(model, multimodalContent)
                }
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("The AI returned an empty response. Please try again."))
            }

            val parsed = parseResponseJson(jsonString, brief)
            if (parsed.captions.isEmpty()) {
                return Result.failure(IllegalStateException("Could not parse captions from the response."))
            }

            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Caption generation timed out", e)
            Result.failure(IllegalStateException("Generation timed out. Try Ultra-Fast mode or retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Caption generation failed", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to generate captions."))
        }
    }

    private suspend fun collectStream(
        model: GenerativeModel,
        prompt: com.google.firebase.ai.type.Content
    ): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private fun buildPromptText(
        hasMedia: Boolean,
        mediaLabel: String,
        mediaMime: String,
        brief: CreativeBrief,
        detectedContext: DetectedContext?,
        twist: String?,
        singleRemixAngle: String?
    ): String = buildString {
        if (hasMedia) {
            val kind = if (mediaMime.contains("pdf")) "PDF document" else "image/poster"
            appendLine("Analyze the attached $kind carefully ($mediaLabel). Capture visual mood, details, and embedded text/headlines.")
        } else {
            appendLine("Analyze the user's text prompt and craft standout captions from it.")
        }

        if (detectedContext != null && detectedContext.category.isNotBlank()) {
            appendLine("Detected Context: ${detectedContext.category} — ${detectedContext.mood}. ${detectedContext.summary}")
        }

        if (brief.userContext.isNotBlank()) {
            appendLine("User Context / Text Input: \"${brief.userContext.trim()}\"")
        }

        val lengthInstruction = when (brief.length) {
            CaptionLength.AUTO -> "AUTO (flexible — choose the ideal natural length for each caption based on content & occasion)"
            CaptionLength.MIXED -> "MIXED VARIETY (include 2 ultra-punchy short hooks, 2 medium social captions, and 2 richer mini-stories)"
            CaptionLength.MICRO -> "MICRO (super crisp, memorable 4–10 word spark)"
            CaptionLength.SHORT -> "SHORT (punchy 1-sentence hook)"
            CaptionLength.MEDIUM -> "MEDIUM (2–3 engaging, well-paced lines)"
            CaptionLength.LONG -> "LONG (thoughtful mini-storytelling paragraph)"
        }

        val tagCount = brief.hashtagCount.coerceIn(0, 12)

        appendLine()
        appendLine("Creative Brief:")
        appendLine("- Tone: ${brief.tone.ifBlank { "Playful" }}")
        appendLine("- Emoji Density: ${brief.emojiLevel.label} (${brief.emojiLevel.hint})")
        appendLine("- Caption Length: $lengthInstruction")
        appendLine("- Hashtags per caption: exactly $tagCount relevant hashtags (0 means return empty array)")
        appendLine("- Target Audience: ${brief.audience.ifBlank { "Infer best-fitting audience from content" }}")
        appendLine("- Occasion / Moment: ${brief.occasion.ifBlank { "Infer best-fitting occasion from content" }}")
        appendLine("- Goal / Outcome: ${brief.goal.ifBlank { "Maximize resonance, saves, and engagement" }}")

        if (brief.scripture.enabled) {
            appendLine()
            appendLine("BIBLE SCRIPTURE INTEGRATION (ENABLED):")
            appendLine("- Preferred Translation: ${brief.scripture.translation}")
            when (brief.scripture.mode) {
                ScriptureMode.AUTO_MATCH -> {
                    appendLine("- Pick fitting, accurate, uplifting Bible verses that genuinely connect with this image/document/occasion.")
                    if (brief.scripture.referenceOrQuery.isNotBlank()) {
                        appendLine("- Theme / keyword hint: \"${brief.scripture.referenceOrQuery.trim()}\"")
                    }
                }
                ScriptureMode.CUSTOM -> {
                    if (brief.scripture.referenceOrQuery.isNotBlank()) {
                        appendLine("- Requested Verse Reference: ${brief.scripture.referenceOrQuery.trim()} (${brief.scripture.translation})")
                    }
                    if (brief.scripture.customVerseText.isNotBlank()) {
                        appendLine("- Exact Verse Text provided by user: \"${brief.scripture.customVerseText.trim()}\"")
                    }
                }
            }
            when (brief.scripture.placement) {
                ScripturePlacement.SEPARATE_QUOTE -> {
                    appendLine("- Placement: Put the caption copy in 'text', and return the matched verse in 'scriptureRef' (e.g. \"Psalm 23:1 (NIV)\") and 'scriptureText'.")
                }
                ScripturePlacement.OPENING -> {
                    appendLine("- Placement: Weave the verse warmly as the opening hook inside 'text', AND also populate 'scriptureRef' & 'scriptureText'.")
                }
                ScripturePlacement.END -> {
                    appendLine("- Placement: Close 'text' smoothly with the verse or reference, AND also populate 'scriptureRef' & 'scriptureText'.")
                }
            }
        } else {
            appendLine("- Scripture: Disabled (leave scriptureRef and scriptureText empty).")
        }

        if (!twist.isNullOrBlank()) {
            appendLine()
            appendLine("Creative Twist requested: Shift the fresh batch noticeably toward \"$twist\".")
        }

        if (!singleRemixAngle.isNullOrBlank()) {
            appendLine()
            appendLine("Give 6 elevated variations inspired by the \"$singleRemixAngle\" angle.")
        } else {
            appendLine()
            appendLine("Deliver 6 remarkably varied captions with distinct creative angles, a concise detectedCategory, and a sharp 1-2 sentence visualInsight.")
        }
    }

    private fun parseResponseJson(rawJson: String, brief: CreativeBrief): GenerationDraftResult {
        val root = JSONObject(rawJson)
        val insight = root.optString("visualInsight", "").trim()
        val detectedCat = root.optString("detectedCategory", "").trim()
        val arr = root.optJSONArray("captions") ?: return GenerationDraftResult(insight, detectedCat, emptyList())
        val maxTags = brief.hashtagCount.coerceIn(0, 12)
        val items = mutableListOf<CaptionItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val angle = obj.optString("angle", "Creative").trim().ifBlank { "Option ${i + 1}" }
            val text = obj.optString("text", "").trim()
            if (text.isBlank()) continue
            val tagsArray = obj.optJSONArray("hashtags")
            val tags = if (maxTags == 0) {
                emptyList()
            } else {
                buildList {
                    if (tagsArray != null) {
                        for (t in 0 until tagsArray.length()) {
                            val rawTag = tagsArray.optString(t, "").trim()
                            if (rawTag.isNotBlank()) {
                                add(if (rawTag.startsWith("#")) rawTag else "#$rawTag")
                            }
                        }
                    }
                }.distinct().take(maxTags)
            }
            val sRef = if (brief.scripture.enabled && !obj.isNull("scriptureRef")) {
                obj.optString("scriptureRef", "").trim()
            } else ""
            val sText = if (brief.scripture.enabled && !obj.isNull("scriptureText")) {
                obj.optString("scriptureText", "").trim()
            } else ""
            items.add(
                CaptionItem(
                    id = "cap_${i + 1}",
                    angle = angle,
                    text = text,
                    hashtags = tags,
                    favorited = false,
                    scriptureRef = sRef,
                    scriptureText = sText
                )
            )
        }
        return GenerationDraftResult(
            visualInsight = insight,
            detectedCategory = detectedCat,
            captions = items
        )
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

    private suspend fun <T> runDeepWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(DEEP_PRIMARY_TIMEOUT_MS) { block(deepCaptionModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Deep model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Deep model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(DEEP_FALLBACK_TIMEOUT_MS) { block(fastCaptionModel) }
    }
}
