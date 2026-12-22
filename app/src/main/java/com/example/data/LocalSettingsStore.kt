package com.example.data

import android.content.Context
import com.example.ui.theme.AppThemeId

/**
 * Synchronous SharedPreferences mirror of UserSettings and background reminder state
 * so the app launches on frame 1 with the chosen theme and AlarmManager receivers
 * can evaluate tomorrow's readiness without network calls.
 */
class LocalSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UserSettings = UserSettings(
        themeId = prefs.getString(KEY_THEME, AppThemeId.EDITORIAL_LIGHT.name)
            ?: AppThemeId.EDITORIAL_LIGHT.name,
        defaultTone = prefs.getString(KEY_TONE, "Playful") ?: "Playful",
        defaultEmojiLevel = prefs.getString(KEY_EMOJI, EmojiLevel.BALANCED.name)
            ?: EmojiLevel.BALANCED.name,
        defaultLength = prefs.getString(KEY_LENGTH, CaptionLength.AUTO.name)
            ?: CaptionLength.AUTO.name,
        defaultAudience = prefs.getString(KEY_AUDIENCE, "") ?: "",
        defaultHashtagCount = prefs.getInt(KEY_HASHTAG_COUNT, 6).coerceIn(0, 12),
        defaultBibleTranslation = prefs.getString(KEY_BIBLE_VERSION, "NIV") ?: "NIV",
        fastModeEnabled = prefs.getBoolean(KEY_FAST_MODE, true),
        autoDetectContext = prefs.getBoolean(KEY_AUTO_DETECT, true),
        autoSuggestScripture = prefs.getBoolean(KEY_AUTO_SCRIPTURE, true),
        eveningPromptEnabled = prefs.getBoolean(KEY_EVENING_PROMPT_ENABLED, true),
        eveningPromptMinutes = prefs.getInt(KEY_EVENING_PROMPT_MINUTES, 20 * 60).coerceIn(0, 1439)
    )

    fun save(settings: UserSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.themeEnum.name)
            .putString(KEY_TONE, settings.defaultTone)
            .putString(KEY_EMOJI, settings.emojiLevelEnum.name)
            .putString(KEY_LENGTH, settings.lengthEnum.name)
            .putString(KEY_AUDIENCE, settings.defaultAudience)
            .putInt(KEY_HASHTAG_COUNT, settings.defaultHashtagCount.coerceIn(0, 12))
            .putString(KEY_BIBLE_VERSION, settings.defaultBibleTranslation)
            .putBoolean(KEY_FAST_MODE, settings.fastModeEnabled)
            .putBoolean(KEY_AUTO_DETECT, settings.autoDetectContext)
            .putBoolean(KEY_AUTO_SCRIPTURE, settings.autoSuggestScripture)
            .putBoolean(KEY_EVENING_PROMPT_ENABLED, settings.eveningPromptEnabled)
            .putInt(KEY_EVENING_PROMPT_MINUTES, settings.eveningPromptMinutes.coerceIn(0, 1439))
            .apply()
    }

    fun getSnoozedUntilMillis(): Long = prefs.getLong(KEY_SNOOZED_UNTIL, 0L)

    fun setSnoozedUntilMillis(millis: Long) {
        prefs.edit().putLong(KEY_SNOOZED_UNTIL, millis).apply()
    }

    fun getDismissedPromptDate(): String = prefs.getString(KEY_DISMISSED_DATE, "") ?: ""

    fun setDismissedPromptDate(dateKey: String) {
        prefs.edit().putString(KEY_DISMISSED_DATE, dateKey).apply()
    }

    fun getConfirmedPlanDate(): String = prefs.getString(KEY_CONFIRMED_DATE, "") ?: ""

    fun setConfirmedPlanDate(dateKey: String) {
        prefs.edit().putString(KEY_CONFIRMED_DATE, dateKey).apply()
    }

    fun getTomorrowTimetableCount(): Int = prefs.getInt(KEY_TOMORROW_TIMETABLE_COUNT, 0)

    fun getTomorrowFirstSessionLabel(): String = prefs.getString(KEY_TOMORROW_FIRST_SESSION, "") ?: ""

    fun saveTomorrowTimetableMeta(dateKey: String, count: Int, firstSessionLabel: String) {
        prefs.edit()
            .putString(KEY_TOMORROW_META_DATE, dateKey)
            .putInt(KEY_TOMORROW_TIMETABLE_COUNT, count)
            .putString(KEY_TOMORROW_FIRST_SESSION, firstSessionLabel)
            .apply()
    }

    fun getTomorrowMetaDate(): String = prefs.getString(KEY_TOMORROW_META_DATE, "") ?: ""

    private companion object {
        const val PREFS_NAME = "captionier_local_settings"
        const val KEY_THEME = "theme_id"
        const val KEY_TONE = "default_tone"
        const val KEY_EMOJI = "default_emoji"
        const val KEY_LENGTH = "default_length"
        const val KEY_AUDIENCE = "default_audience"
        const val KEY_HASHTAG_COUNT = "default_hashtag_count"
        const val KEY_BIBLE_VERSION = "default_bible_version"
        const val KEY_FAST_MODE = "fast_mode_enabled"
        const val KEY_AUTO_DETECT = "auto_detect_context"
        const val KEY_AUTO_SCRIPTURE = "auto_suggest_scripture"
        const val KEY_EVENING_PROMPT_ENABLED = "evening_prompt_enabled"
        const val KEY_EVENING_PROMPT_MINUTES = "evening_prompt_minutes"
        const val KEY_SNOOZED_UNTIL = "evening_snoozed_until"
        const val KEY_DISMISSED_DATE = "evening_dismissed_date"
        const val KEY_CONFIRMED_DATE = "evening_confirmed_date"
        const val KEY_TOMORROW_META_DATE = "tomorrow_meta_date"
        const val KEY_TOMORROW_TIMETABLE_COUNT = "tomorrow_timetable_count"
        const val KEY_TOMORROW_FIRST_SESSION = "tomorrow_first_session"
    }
}
