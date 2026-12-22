package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CaptionDefaults
import com.example.data.CaptionLength
import com.example.data.EmojiLevel
import com.example.data.UserSettings
import com.example.ui.theme.AppThemeId
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    currentSettings: UserSettings,
    onPreviewTheme: (AppThemeId) -> Unit,
    onSave: (UserSettings, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var themeId by remember(currentSettings) { mutableStateOf(currentSettings.themeEnum) }
    var defaultTone by remember(currentSettings) { mutableStateOf(currentSettings.defaultTone) }
    var defaultEmoji by remember(currentSettings) { mutableStateOf(currentSettings.emojiLevelEnum) }
    var defaultLength by remember(currentSettings) { mutableStateOf(currentSettings.lengthEnum) }
    var defaultAudience by remember(currentSettings) { mutableStateOf(currentSettings.defaultAudience) }
    var hashtagSlider by remember(currentSettings) { mutableFloatStateOf(currentSettings.defaultHashtagCount.toFloat()) }
    var bibleVersion by remember(currentSettings) { mutableStateOf(currentSettings.defaultBibleTranslation) }
    var fastMode by remember(currentSettings) { mutableStateOf(currentSettings.fastModeEnabled) }
    var autoDetect by remember(currentSettings) { mutableStateOf(currentSettings.autoDetectContext) }
    var autoSuggestScripture by remember(currentSettings) { mutableStateOf(currentSettings.autoSuggestScripture) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Themes & Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Personalize your studio look & saved defaults",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }

            // Theme Picker Gallery
            SectionHeader(icon = Icons.Outlined.Palette, title = "Studio Theme")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppThemeId.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { option ->
                            ThemeSwatchCard(
                                theme = option,
                                selected = themeId == option,
                                onClick = {
                                    themeId = option
                                    onPreviewTheme(option)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Speed & Smart Intelligence
            SectionHeader(icon = Icons.Outlined.Bolt, title = "Speed & Context")
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    ToggleSettingRow(
                        title = "Ultra-Fast default",
                        subtitle = "Instant captions with optional Deep Creativity toggle",
                        checked = fastMode,
                        onCheckedChange = { fastMode = it }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ToggleSettingRow(
                        title = "Auto-detect photo & PDF context",
                        subtitle = "Suggests occasion & audience right on upload",
                        checked = autoDetect,
                        onCheckedChange = { autoDetect = it }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ToggleSettingRow(
                        title = "Auto-suggest Bible verses",
                        subtitle = "Gently offers scripture when faith content is detected",
                        checked = autoSuggestScripture,
                        onCheckedChange = { autoSuggestScripture = it }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Remembered Studio Defaults
            SectionHeader(icon = Icons.Outlined.Tune, title = "Remembered Studio Defaults")

            Text("Default tone", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CaptionDefaults.tones.forEach { tone ->
                    FilterChip(
                        selected = defaultTone == tone,
                        onClick = { defaultTone = tone },
                        label = { Text(tone) }
                    )
                }
            }

            Text("Default emoji energy", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EmojiLevel.entries.forEach { lvl ->
                    FilterChip(
                        selected = defaultEmoji == lvl,
                        onClick = { defaultEmoji = lvl },
                        label = { Text("${lvl.emoji} ${lvl.label}", maxLines = 1) }
                    )
                }
            }

            Text("Default caption length", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CaptionLength.entries.forEach { len ->
                    FilterChip(
                        selected = defaultLength == len,
                        onClick = { defaultLength = len },
                        label = { Text(len.label) }
                    )
                }
            }

            OutlinedTextField(
                value = defaultAudience,
                onValueChange = { defaultAudience = it.take(180) },
                label = { Text("Default audience (optional)") },
                placeholder = { Text("e.g., Church family, young creators…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Column {
                val count = hashtagSlider.roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Default hashtag count",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (count == 0) "None" else "$count tags",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = hashtagSlider,
                    onValueChange = { hashtagSlider = it },
                    valueRange = 0f..12f,
                    steps = 11
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Bible Verse Defaults
            SectionHeader(icon = Icons.Outlined.MenuBook, title = "Default Bible Version")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CaptionDefaults.bibleTranslations.forEach { ver ->
                    FilterChip(
                        selected = bibleVersion == ver,
                        onClick = { bibleVersion = ver },
                        label = { Text(ver) }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val updated = UserSettings(
                            themeId = themeId.name,
                            defaultTone = defaultTone,
                            defaultEmojiLevel = defaultEmoji.name,
                            defaultLength = defaultLength.name,
                            defaultAudience = defaultAudience.trim(),
                            defaultHashtagCount = hashtagSlider.roundToInt().coerceIn(0, 12),
                            defaultBibleTranslation = bibleVersion,
                            fastModeEnabled = fastMode,
                            autoDetectContext = autoDetect,
                            autoSuggestScripture = autoSuggestScripture,
                            eveningPromptEnabled = currentSettings.eveningPromptEnabled,
                            eveningPromptMinutes = currentSettings.eveningPromptMinutes
                        )
                        onSave(updated, true)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("save_settings_button")
                ) {
                    Text("Save & Apply to Studio", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ThemeSwatchCard(
    theme: AppThemeId,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = theme.previewBg,
        border = BorderStroke(
            width = if (selected) 2.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("theme_${theme.name.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(14.dp).background(theme.previewPrimary, CircleShape))
                    Box(Modifier.size(14.dp).background(theme.previewSecondary, CircleShape))
                    Box(Modifier.size(14.dp).background(theme.previewTertiary, CircleShape))
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected theme",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = theme.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = if (theme.isDark) androidx.compose.ui.graphics.Color(0xFFF4F1EC)
                else androidx.compose.ui.graphics.Color(0xFF1A1714)
            )
            Text(
                text = theme.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (theme.isDark) androidx.compose.ui.graphics.Color(0xFFB5AFA5)
                else androidx.compose.ui.graphics.Color(0xFF666057),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
