package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class AppThemeId(
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val previewBg: Color,
    val previewCard: Color,
    val previewPrimary: Color,
    val previewSecondary: Color,
    val previewTertiary: Color
) {
    EDITORIAL_LIGHT(
        displayName = "Parchment",
        subtitle = "Warm paper, espresso & terracotta",
        isDark = false,
        previewBg = StudioPaper,
        previewCard = StudioCard,
        previewPrimary = ElectricVermilion,
        previewSecondary = StudioCobalt,
        previewTertiary = SunlitMarigold
    ),
    MIDNIGHT_DARK(
        displayName = "Study Ink",
        subtitle = "Deep espresso dark & terracotta",
        isDark = true,
        previewBg = DarkCanvas,
        previewCard = DarkCard,
        previewPrimary = CoralGlow,
        previewSecondary = SkyCobalt,
        previewTertiary = WarmAmber
    ),
    SOFT_SAGE(
        displayName = "Forest Sage",
        subtitle = "Calm botanical linen & clay",
        isDark = false,
        previewBg = SageCanvas,
        previewCard = SageCard,
        previewPrimary = DeepSage,
        previewSecondary = TerracottaClay,
        previewTertiary = HoneyOat
    ),
    SANCTUARY_GOLD(
        displayName = "Library Gold",
        subtitle = "Cream parchment, ochre & burgundy",
        isDark = false,
        previewBg = SanctuaryCanvas,
        previewCard = SanctuaryCard,
        previewPrimary = BurnishedGold,
        previewSecondary = SanctuaryBurgundy,
        previewTertiary = OliveBronze
    );

    companion object {
        fun fromRaw(raw: String?): AppThemeId =
            entries.firstOrNull { it.name == raw } ?: EDITORIAL_LIGHT
    }
}

private val EditorialLightScheme = lightColorScheme(
    primary = ElectricVermilion,
    onPrimary = StudioCard,
    primaryContainer = ElectricVermilionSoft,
    onPrimaryContainer = OnVermilionSoft,
    secondary = StudioCobalt,
    onSecondary = StudioCard,
    secondaryContainer = StudioCobaltSoft,
    onSecondaryContainer = OnCobaltSoft,
    tertiary = SunlitMarigold,
    onTertiary = EditorialInk,
    tertiaryContainer = SunlitMarigoldSoft,
    onTertiaryContainer = OnMarigoldSoft,
    background = StudioPaper,
    onBackground = EditorialInk,
    surface = StudioCard,
    onSurface = EditorialInk,
    surfaceVariant = StudioSurfaceMuted,
    onSurfaceVariant = EditorialSlate,
    surfaceContainerLowest = StudioCard,
    surfaceContainerLow = StudioPaper,
    surfaceContainer = StudioSurfaceMuted,
    surfaceContainerHigh = StudioSurfaceHigh,
    surfaceContainerHighest = StudioHairline,
    outline = StudioHairlineStrong,
    outlineVariant = StudioHairline,
    error = StudioError,
    onError = StudioCard,
    errorContainer = StudioErrorSoft,
    onErrorContainer = StudioError
)

private val MidnightDarkScheme = darkColorScheme(
    primary = CoralGlow,
    onPrimary = DarkCanvas,
    primaryContainer = CoralSoftDark,
    onPrimaryContainer = OnCoralSoftDark,
    secondary = SkyCobalt,
    onSecondary = DarkCanvas,
    secondaryContainer = SkyCobaltSoftDark,
    onSecondaryContainer = OnSkyCobaltSoftDark,
    tertiary = WarmAmber,
    onTertiary = DarkCanvas,
    tertiaryContainer = WarmAmberSoftDark,
    onTertiaryContainer = OnWarmAmberSoftDark,
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkCard,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceMuted,
    onSurfaceVariant = DarkSlate,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkCard,
    surfaceContainer = DarkSurfaceMuted,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkHairline,
    outline = DarkHairlineStrong,
    outlineVariant = DarkHairline,
    error = DarkError,
    onError = DarkCanvas,
    errorContainer = DarkErrorSoft,
    onErrorContainer = DarkError
)

private val SoftSageScheme = lightColorScheme(
    primary = DeepSage,
    onPrimary = SageCard,
    primaryContainer = DeepSageSoft,
    onPrimaryContainer = OnDeepSageSoft,
    secondary = TerracottaClay,
    onSecondary = SageCard,
    secondaryContainer = TerracottaSoft,
    onSecondaryContainer = OnTerracottaSoft,
    tertiary = HoneyOat,
    onTertiary = ForestInk,
    tertiaryContainer = HoneyOatSoft,
    onTertiaryContainer = OnHoneyOatSoft,
    background = SageCanvas,
    onBackground = ForestInk,
    surface = SageCard,
    onSurface = ForestInk,
    surfaceVariant = SageSurfaceMuted,
    onSurfaceVariant = ForestSlate,
    surfaceContainerLowest = SageCard,
    surfaceContainerLow = SageCanvas,
    surfaceContainer = SageSurfaceMuted,
    surfaceContainerHigh = SageSurfaceHigh,
    surfaceContainerHighest = SageHairline,
    outline = SageHairlineStrong,
    outlineVariant = SageHairline,
    error = StudioError,
    onError = SageCard,
    errorContainer = StudioErrorSoft,
    onErrorContainer = StudioError
)

private val SanctuaryGoldScheme = lightColorScheme(
    primary = BurnishedGold,
    onPrimary = SanctuaryCard,
    primaryContainer = BurnishedGoldSoft,
    onPrimaryContainer = OnGoldSoft,
    secondary = SanctuaryBurgundy,
    onSecondary = SanctuaryCard,
    secondaryContainer = BurgundySoft,
    onSecondaryContainer = OnBurgundySoft,
    tertiary = OliveBronze,
    onTertiary = SanctuaryCard,
    tertiaryContainer = OliveBronzeSoft,
    onTertiaryContainer = OnOliveBronzeSoft,
    background = SanctuaryCanvas,
    onBackground = EspressoInk,
    surface = SanctuaryCard,
    onSurface = EspressoInk,
    surfaceVariant = SanctuarySurfaceMuted,
    onSurfaceVariant = EspressoSlate,
    surfaceContainerLowest = SanctuaryCard,
    surfaceContainerLow = SanctuaryCanvas,
    surfaceContainer = SanctuarySurfaceMuted,
    surfaceContainerHigh = SanctuarySurfaceHigh,
    surfaceContainerHighest = SanctuaryHairline,
    outline = SanctuaryHairlineStrong,
    outlineVariant = SanctuaryHairline,
    error = StudioError,
    onError = SanctuaryCard,
    errorContainer = StudioErrorSoft,
    onErrorContainer = StudioError
)

private fun schemeFor(themeId: AppThemeId): ColorScheme = when (themeId) {
    AppThemeId.EDITORIAL_LIGHT -> EditorialLightScheme
    AppThemeId.MIDNIGHT_DARK -> MidnightDarkScheme
    AppThemeId.SOFT_SAGE -> SoftSageScheme
    AppThemeId.SANCTUARY_GOLD -> SanctuaryGoldScheme
}

@Composable
fun CaptionierTheme(
    themeId: AppThemeId = AppThemeId.EDITORIAL_LIGHT,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !themeId.isDark
                isAppearanceLightNavigationBars = !themeId.isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = schemeFor(themeId),
        typography = CaptionierTypography,
        shapes = CaptionierShapes,
        content = content
    )
}
