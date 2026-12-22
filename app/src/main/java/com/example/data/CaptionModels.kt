package com.example.data

import androidx.annotation.Keep
import com.example.ui.theme.AppThemeId
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class SourceType(val label: String, val emoji: String) {
    IMAGE("Photo", "🖼️"),
    PDF("PDF / Doc", "📄"),
    CAMERA("Camera", "📸"),
    TEXT("Text", "✍️");

    companion object {
        fun fromRaw(raw: String?): SourceType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class EmojiLevel(val label: String, val hint: String, val emoji: String) {
    SUBTLE("Subtle", "1–2 tasteful accents", "✨"),
    BALANCED("Balanced", "Natural social flow", "🎉"),
    EXPRESSIVE("Expressive", "Rich & vibrant energy", "🔥");

    companion object {
        fun fromRaw(raw: String?): EmojiLevel =
            entries.firstOrNull { it.name == raw } ?: BALANCED
    }
}

enum class CaptionLength(val label: String, val hint: String) {
    AUTO("Auto", "Best fit for context"),
    MIXED("Mixed", "Short + story variety"),
    MICRO("Micro", "Ultra-short spark"),
    SHORT("Short", "Punchy 1-liner"),
    MEDIUM("Medium", "2–3 engaging lines"),
    LONG("Long", "Rich storytelling");

    companion object {
        fun fromRaw(raw: String?): CaptionLength =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

enum class ScriptureMode(val label: String) {
    AUTO_MATCH("AI Auto-Match"),
    CUSTOM("Custom / Search")
}

enum class ScripturePlacement(val label: String, val hint: String) {
    SEPARATE_QUOTE("Quote card", "Shown neatly beneath caption"),
    END("End of caption", "Woven gently at the close"),
    OPENING("Opening hook", "Leads the caption with grace")
}

data class ScriptureConfig(
    val enabled: Boolean = false,
    val mode: ScriptureMode = ScriptureMode.AUTO_MATCH,
    val translation: String = "NIV",
    val referenceOrQuery: String = "",
    val customVerseText: String = "",
    val placement: ScripturePlacement = ScripturePlacement.SEPARATE_QUOTE
)

data class DetectedContext(
    val category: String = "",
    val mood: String = "",
    val summary: String = "",
    val suggestedAudience: String = "",
    val suggestedOccasion: String = "",
    val faithRelated: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class UserSettings(
    val themeId: String = AppThemeId.EDITORIAL_LIGHT.name,
    val defaultTone: String = "Playful",
    val defaultEmojiLevel: String = EmojiLevel.BALANCED.name,
    val defaultLength: String = CaptionLength.AUTO.name,
    val defaultAudience: String = "",
    val defaultHashtagCount: Int = 6,
    val defaultBibleTranslation: String = "NIV",
    val fastModeEnabled: Boolean = true,
    val autoDetectContext: Boolean = true,
    val autoSuggestScripture: Boolean = true,
    val eveningPromptEnabled: Boolean = true,
    val eveningPromptMinutes: Int = 20 * 60,
    val updatedAt: Timestamp? = null
) {
    val themeEnum: AppThemeId get() = AppThemeId.fromRaw(themeId)
    val emojiLevelEnum: EmojiLevel get() = EmojiLevel.fromRaw(defaultEmojiLevel)
    val lengthEnum: CaptionLength get() = CaptionLength.fromRaw(defaultLength)
}

object CaptionDefaults {
    val tones = listOf(
        "Witty", "Warm", "Bold", "Editorial", "Playful",
        "Hype", "Minimal", "Poetic", "Inspirational", "Reverent", "Professional"
    )

    val bibleTranslations = listOf("NIV", "KJV", "ESV", "NLT", "NKJV", "AMP", "MSG")

    val faithThemeChips = listOf(
        "Sunday Service", "Worship Night", "Thanksgiving",
        "Grace & Mercy", "Prayer & Fasting", "Youth Revival", "Encouragement"
    )

    val audienceSuggestions = listOf(
        "Church Family", "Gen Z Creators", "Founders & Pros",
        "Local Community", "Youth & Students", "Friends & Family"
    )

    val occasionSuggestions = listOf(
        "Sunday Service", "Event Poster", "Product Launch",
        "Bible Study", "Weekend Recap", "Milestone"
    )

    val goalSuggestions = listOf(
        "Inspire Faith", "Drive RSVPs", "Boost Comments",
        "Spark Shares", "Build Trust", "Celebrate"
    )

    val twistOptions = listOf(
        "Funnier 😄",
        "Shorter ⚡",
        "More Hype 🔥",
        "Warmer 💛",
        "More Reverent 🙏",
        "Stronger CTA 🎯"
    )

    val builtInPresets = listOf(
        BriefPreset(
            id = "builtin_church_sunday",
            name = "Sunday Service",
            description = "Warm, welcoming church poster captions with matched scripture.",
            tone = "Warm",
            emojiLevel = EmojiLevel.BALANCED.name,
            length = CaptionLength.AUTO.name,
            audience = "Church family & newcomers",
            occasion = "Sunday worship service",
            goal = "Invite & encourage attendance",
            builtIn = true
        ),
        BriefPreset(
            id = "builtin_poster",
            name = "Event Poster",
            description = "High-energy hooks that turn flyers & posters into RSVPs.",
            tone = "Hype",
            emojiLevel = EmojiLevel.EXPRESSIVE.name,
            length = CaptionLength.SHORT.name,
            audience = "Local community & students",
            occasion = "Live event or meetup",
            goal = "Drive RSVPs & shares",
            builtIn = true
        ),
        BriefPreset(
            id = "builtin_launch",
            name = "Brand Launch",
            description = "Crisp editorial storytelling with clean hashtags.",
            tone = "Editorial",
            emojiLevel = EmojiLevel.SUBTLE.name,
            length = CaptionLength.MIXED.name,
            audience = "Early adopters & creators",
            occasion = "Product or project launch",
            goal = "Build excitement & clicks",
            builtIn = true
        ),
        BriefPreset(
            id = "builtin_document",
            name = "PDF / Guide Drop",
            description = "Digestible value-first takeaways from slides or docs.",
            tone = "Professional",
            emojiLevel = EmojiLevel.BALANCED.name,
            length = CaptionLength.MEDIUM.name,
            audience = "Curious learners & pros",
            occasion = "Sharing a resource or report",
            goal = "Save-worthy value & trust",
            builtIn = true
        ),
        BriefPreset(
            id = "builtin_devotional",
            name = "Daily Devotional",
            description = "Reflective, grace-filled encouragement rooted in scripture.",
            tone = "Reverent",
            emojiLevel = EmojiLevel.SUBTLE.name,
            length = CaptionLength.AUTO.name,
            audience = "Believers & seekers",
            occasion = "Morning devotional thought",
            goal = "Encourage & uplift hearts",
            builtIn = true
        )
    )
}

@Keep
@IgnoreExtraProperties
data class CaptionItem(
    val id: String = "",
    val angle: String = "",
    val text: String = "",
    val hashtags: List<String> = emptyList(),
    val favorited: Boolean = false,
    val scriptureRef: String = "",
    val scriptureText: String = ""
) {
    fun toMap(): Map<String, Any> = buildMap {
        put("id", id.take(64).ifBlank { "cap_1" })
        put("angle", angle.take(80).ifBlank { "Creative" })
        put("text", text.take(3000))
        put("hashtags", hashtags.take(20).map { it.trim() }.filter { it.isNotBlank() })
        put("favorited", favorited)
        if (scriptureRef.isNotBlank()) put("scriptureRef", scriptureRef.take(120))
        if (scriptureText.isNotBlank()) put("scriptureText", scriptureText.take(1000))
    }

    fun formattedWithHashtags(includeScripture: Boolean = true): String = buildString {
        append(text.trim())
        if (includeScripture && (scriptureRef.isNotBlank() || scriptureText.isNotBlank())) {
            append("\n\n")
            if (scriptureText.isNotBlank()) {
                append("\"$scriptureText\"")
                if (scriptureRef.isNotBlank()) append(" — $scriptureRef")
            } else {
                append("📖 $scriptureRef")
            }
        }
        val tags = hashtags.joinToString(" ") { tag ->
            val cleaned = tag.trim()
            if (cleaned.startsWith("#")) cleaned else "#$cleaned"
        }
        if (tags.isNotBlank()) {
            append("\n\n")
            append(tags)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CaptionGeneration(
    @DocumentId val id: String = "",
    val sourceType: String = SourceType.TEXT.name,
    val sourceLabel: String = "",
    val userContext: String = "",
    val audience: String = "",
    val occasion: String = "",
    val goal: String = "",
    val tone: String = "Playful",
    val emojiLevel: String = EmojiLevel.BALANCED.name,
    val length: String = CaptionLength.AUTO.name,
    val visualInsight: String = "",
    val detectedCategory: String = "",
    val bibleTranslation: String = "",
    val captions: List<CaptionItem> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val sourceTypeEnum: SourceType get() = SourceType.fromRaw(sourceType)
    val emojiLevelEnum: EmojiLevel get() = EmojiLevel.fromRaw(emojiLevel)
    val lengthEnum: CaptionLength get() = CaptionLength.fromRaw(length)
}

@Keep
@IgnoreExtraProperties
data class FavoriteCaption(
    @DocumentId val id: String = "",
    val angle: String = "",
    val text: String = "",
    val hashtags: List<String> = emptyList(),
    val tone: String = "Playful",
    val audience: String = "",
    val occasion: String = "",
    val sourceType: String = SourceType.TEXT.name,
    val generationId: String = "",
    val scriptureRef: String = "",
    val scriptureText: String = "",
    val createdAt: Timestamp? = null
) {
    val sourceTypeEnum: SourceType get() = SourceType.fromRaw(sourceType)

    fun formattedWithHashtags(includeScripture: Boolean = true): String = buildString {
        append(text.trim())
        if (includeScripture && (scriptureRef.isNotBlank() || scriptureText.isNotBlank())) {
            append("\n\n")
            if (scriptureText.isNotBlank()) {
                append("\"$scriptureText\"")
                if (scriptureRef.isNotBlank()) append(" — $scriptureRef")
            } else {
                append("📖 $scriptureRef")
            }
        }
        val tags = hashtags.joinToString(" ") { tag ->
            val cleaned = tag.trim()
            if (cleaned.startsWith("#")) cleaned else "#$cleaned"
        }
        if (tags.isNotBlank()) {
            append("\n\n")
            append(tags)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class BriefPreset(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val tone: String = "Playful",
    val emojiLevel: String = EmojiLevel.BALANCED.name,
    val length: String = CaptionLength.AUTO.name,
    val audience: String = "",
    val occasion: String = "",
    val goal: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
    val builtIn: Boolean = false
) {
    val emojiLevelEnum: EmojiLevel get() = EmojiLevel.fromRaw(emojiLevel)
    val lengthEnum: CaptionLength get() = CaptionLength.fromRaw(length)
}

data class CreativeBrief(
    val userContext: String = "",
    val audience: String = "",
    val occasion: String = "",
    val goal: String = "",
    val tone: String = "Playful",
    val emojiLevel: EmojiLevel = EmojiLevel.BALANCED,
    val length: CaptionLength = CaptionLength.AUTO,
    val hashtagCount: Int = 6,
    val scripture: ScriptureConfig = ScriptureConfig()
)

data class GenerationDraftResult(
    val visualInsight: String,
    val detectedCategory: String = "",
    val captions: List<CaptionItem>
)

data class SelectedMedia(
    val sourceType: SourceType,
    val label: String,
    val mimeType: String,
    val bytes: ByteArray,
    val previewBitmap: android.graphics.Bitmap? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SelectedMedia) return false
        return sourceType == other.sourceType && label == other.label &&
            mimeType == other.mimeType && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = sourceType.hashCode()
        result = 31 * result + label.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}
