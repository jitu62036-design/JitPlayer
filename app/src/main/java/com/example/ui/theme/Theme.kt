package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.data.model.AccentPreset
import com.example.data.model.ThemeMode
import com.example.util.findActivity

private fun accentTriple(preset: AccentPreset, isDark: Boolean): Triple<Color, Color, Color> = when (preset) {
    AccentPreset.CYAN -> Triple(if (isDark) CyanPrimary else CyanPrimaryDark, CyanSecondary, CyanTertiary)
    AccentPreset.AMBER -> Triple(if (isDark) AmberPrimary else AmberPrimaryDark, AmberSecondary, AmberTertiary)
    AccentPreset.CRIMSON -> Triple(if (isDark) CrimsonPrimary else CrimsonPrimaryDark, CrimsonSecondary, CrimsonTertiary)
    AccentPreset.EMERALD -> Triple(if (isDark) EmeraldPrimary else EmeraldPrimaryDark, EmeraldSecondary, EmeraldTertiary)
    AccentPreset.VIOLET -> Triple(if (isDark) VioletPrimary else VioletPrimaryDark, VioletSecondary, VioletTertiary)
}

@Composable
fun AuraPlayTheme(
    themeMode: ThemeMode = ThemeMode.AMOLED,
    accentPreset: AccentPreset = AccentPreset.CYAN,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isDark = themeMode != ThemeMode.LIGHT

    val colorScheme: ColorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val visualContext = context.findActivity() ?: context
            val dynamicBase = runCatching {
                if (isDark) dynamicDarkColorScheme(visualContext) else dynamicLightColorScheme(visualContext)
            }.getOrNull()
            if (dynamicBase != null) {
                if (themeMode == ThemeMode.AMOLED) {
                    dynamicBase.copy(
                        background = AmoledBlack,
                        surface = AmoledBlack,
                        surfaceContainerLowest = AmoledBlack,
                        surfaceContainerLow = AmoledSurface,
                        surfaceContainer = AmoledSurface,
                        surfaceContainerHigh = AmoledSurfaceHigh,
                        surfaceContainerHighest = AmoledSurfaceHighest
                    )
                } else dynamicBase
            } else {
                val (primary, secondary, tertiary) = accentTriple(accentPreset, isDark)
                if (themeMode == ThemeMode.AMOLED) {
                    darkColorScheme(
                        primary = primary,
                        onPrimary = Color(0xFF041016),
                        primaryContainer = primary.copy(alpha = 0.18f),
                        onPrimaryContainer = primary,
                        secondary = secondary,
                        onSecondary = Color(0xFF060A18),
                        secondaryContainer = secondary.copy(alpha = 0.18f),
                        onSecondaryContainer = secondary,
                        tertiary = tertiary,
                        onTertiary = Color(0xFF041410),
                        background = AmoledBlack,
                        onBackground = Color(0xFFF2F5FA),
                        surface = AmoledBlack,
                        onSurface = Color(0xFFF2F5FA),
                        surfaceVariant = AmoledSurfaceHigh,
                        onSurfaceVariant = Color(0xFF9BA5BA),
                        surfaceContainerLowest = AmoledBlack,
                        surfaceContainerLow = AmoledSurface,
                        surfaceContainer = AmoledSurface,
                        surfaceContainerHigh = AmoledSurfaceHigh,
                        surfaceContainerHighest = AmoledSurfaceHighest,
                        outline = Color(0xFF283044),
                        outlineVariant = Color(0xFF1A202E),
                        error = ErrorRed,
                        onError = Color.Black
                    )
                } else if (isDark) {
                    darkColorScheme(
                        primary = primary,
                        onPrimary = Color(0xFF041016),
                        primaryContainer = primary.copy(alpha = 0.20f),
                        onPrimaryContainer = primary,
                        secondary = secondary,
                        onSecondary = Color(0xFF060A18),
                        secondaryContainer = secondary.copy(alpha = 0.20f),
                        onSecondaryContainer = secondary,
                        tertiary = tertiary,
                        onTertiary = Color(0xFF041410),
                        background = DarkBackground,
                        onBackground = Color(0xFFF1F4FA),
                        surface = DarkBackground,
                        onSurface = Color(0xFFF1F4FA),
                        surfaceVariant = DarkSurfaceHigh,
                        onSurfaceVariant = Color(0xFFA2ACC0),
                        surfaceContainerLowest = Color(0xFF090C12),
                        surfaceContainerLow = DarkSurface,
                        surfaceContainer = DarkSurface,
                        surfaceContainerHigh = DarkSurfaceHigh,
                        surfaceContainerHighest = DarkSurfaceHighest,
                        outline = Color(0xFF313B52),
                        outlineVariant = Color(0xFF222A3C),
                        error = ErrorRed,
                        onError = Color.Black
                    )
                } else {
                    lightColorScheme(
                        primary = primary,
                        onPrimary = Color.White,
                        primaryContainer = primary.copy(alpha = 0.14f),
                        onPrimaryContainer = primary,
                        secondary = secondary,
                        onSecondary = Color.White,
                        secondaryContainer = secondary.copy(alpha = 0.14f),
                        onSecondaryContainer = secondary,
                        tertiary = tertiary,
                        onTertiary = Color.White,
                        background = LightBackground,
                        onBackground = Color(0xFF101420),
                        surface = LightBackground,
                        onSurface = Color(0xFF101420),
                        surfaceVariant = LightSurfaceHigh,
                        onSurfaceVariant = Color(0xFF566075),
                        surfaceContainerLowest = LightSurface,
                        surfaceContainerLow = LightSurface,
                        surfaceContainer = LightSurface,
                        surfaceContainerHigh = LightSurfaceHigh,
                        surfaceContainerHighest = LightSurfaceHighest,
                        outline = Color(0xFFC9D1E2),
                        outlineVariant = Color(0xFFE0E5F0),
                        error = ErrorRedLight,
                        onError = Color.White
                    )
                }
            }
        }

        themeMode == ThemeMode.AMOLED -> {
            val (primary, secondary, tertiary) = accentTriple(accentPreset, true)
            darkColorScheme(
                primary = primary,
                onPrimary = Color(0xFF041016),
                primaryContainer = primary.copy(alpha = 0.18f),
                onPrimaryContainer = primary,
                secondary = secondary,
                onSecondary = Color(0xFF060A18),
                secondaryContainer = secondary.copy(alpha = 0.18f),
                onSecondaryContainer = secondary,
                tertiary = tertiary,
                onTertiary = Color(0xFF041410),
                background = AmoledBlack,
                onBackground = Color(0xFFF2F5FA),
                surface = AmoledBlack,
                onSurface = Color(0xFFF2F5FA),
                surfaceVariant = AmoledSurfaceHigh,
                onSurfaceVariant = Color(0xFF9BA5BA),
                surfaceContainerLowest = AmoledBlack,
                surfaceContainerLow = AmoledSurface,
                surfaceContainer = AmoledSurface,
                surfaceContainerHigh = AmoledSurfaceHigh,
                surfaceContainerHighest = AmoledSurfaceHighest,
                outline = Color(0xFF283044),
                outlineVariant = Color(0xFF1A202E),
                error = ErrorRed,
                onError = Color.Black
            )
        }

        themeMode == ThemeMode.DARK -> {
            val (primary, secondary, tertiary) = accentTriple(accentPreset, true)
            darkColorScheme(
                primary = primary,
                onPrimary = Color(0xFF041016),
                primaryContainer = primary.copy(alpha = 0.20f),
                onPrimaryContainer = primary,
                secondary = secondary,
                onSecondary = Color(0xFF060A18),
                secondaryContainer = secondary.copy(alpha = 0.20f),
                onSecondaryContainer = secondary,
                tertiary = tertiary,
                onTertiary = Color(0xFF041410),
                background = DarkBackground,
                onBackground = Color(0xFFF1F4FA),
                surface = DarkBackground,
                onSurface = Color(0xFFF1F4FA),
                surfaceVariant = DarkSurfaceHigh,
                onSurfaceVariant = Color(0xFFA2ACC0),
                surfaceContainerLowest = Color(0xFF090C12),
                surfaceContainerLow = DarkSurface,
                surfaceContainer = DarkSurface,
                surfaceContainerHigh = DarkSurfaceHigh,
                surfaceContainerHighest = DarkSurfaceHighest,
                outline = Color(0xFF313B52),
                outlineVariant = Color(0xFF222A3C),
                error = ErrorRed,
                onError = Color.Black
            )
        }

        else -> {
            val (primary, secondary, tertiary) = accentTriple(accentPreset, false)
            lightColorScheme(
                primary = primary,
                onPrimary = Color.White,
                primaryContainer = primary.copy(alpha = 0.14f),
                onPrimaryContainer = primary,
                secondary = secondary,
                onSecondary = Color.White,
                secondaryContainer = secondary.copy(alpha = 0.14f),
                onSecondaryContainer = secondary,
                tertiary = tertiary,
                onTertiary = Color.White,
                background = LightBackground,
                onBackground = Color(0xFF101420),
                surface = LightBackground,
                onSurface = Color(0xFF101420),
                surfaceVariant = LightSurfaceHigh,
                onSurfaceVariant = Color(0xFF566075),
                surfaceContainerLowest = LightSurface,
                surfaceContainerLow = LightSurface,
                surfaceContainer = LightSurface,
                surfaceContainerHigh = LightSurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
                outline = Color(0xFFC9D1E2),
                outlineVariant = Color(0xFFE0E5F0),
                error = ErrorRedLight,
                onError = Color.White
            )
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AuraTypography,
        content = content
    )
}
