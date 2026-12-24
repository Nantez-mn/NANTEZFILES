package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

private val VioletDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError
)

private val VioletLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError
)

val VioletShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VioletFilesTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    customAccentArgb: Int? = null,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val colorScheme = if (customAccentArgb != null) {
        buildCustomAccentColorScheme(customAccentArgb, darkTheme)
    } else {
        if (darkTheme) VioletDarkColorScheme else VioletLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VioletTypography,
        shapes = VioletShapes,
        content = content
    )
}

internal fun buildCustomAccentColorScheme(accentArgb: Int, darkTheme: Boolean): androidx.compose.material3.ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accentArgb, hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.25f, 1f)
    val base = if (darkTheme) VioletDarkColorScheme else VioletLightColorScheme

    fun hsvColor(hue: Float, sat: Float, value: Float): androidx.compose.ui.graphics.Color {
        val normH = ((hue % 360f) + 360f) % 360f
        return androidx.compose.ui.graphics.Color(
            android.graphics.Color.HSVToColor(floatArrayOf(normH, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))
        )
    }

    val primary = if (darkTheme) {
        hsvColor(h, (s * 0.72f).coerceIn(0.25f, 0.85f), hsv[2].coerceIn(0.76f, 0.98f))
    } else {
        hsvColor(h, s.coerceIn(0.45f, 1f), hsv[2].coerceIn(0.42f, 0.74f))
    }
    val onPrimary = if (androidx.core.graphics.ColorUtils.calculateLuminance(
            android.graphics.Color.argb(
                255,
                (primary.red * 255).toInt(),
                (primary.green * 255).toInt(),
                (primary.blue * 255).toInt()
            )
        ) > 0.45
    ) androidx.compose.ui.graphics.Color(0xFF14121A) else androidx.compose.ui.graphics.Color.White

    val primaryContainer = if (darkTheme) {
        hsvColor(h, (s * 0.78f).coerceIn(0.28f, 0.9f), 0.30f)
    } else {
        hsvColor(h, (s * 0.30f).coerceIn(0.12f, 0.42f), 0.95f)
    }
    val onPrimaryContainer = if (darkTheme) {
        hsvColor(h, (s * 0.28f).coerceIn(0.08f, 0.35f), 0.96f)
    } else {
        hsvColor(h, (s * 0.85f).coerceIn(0.45f, 0.95f), 0.22f)
    }
    val secondary = hsvColor(h + 24f, (s * 0.55f).coerceIn(0.2f, 0.75f), if (darkTheme) 0.82f else 0.48f)
    val tertiary = hsvColor(h - 32f, (s * 0.62f).coerceIn(0.22f, 0.8f), if (darkTheme) 0.84f else 0.52f)

    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        tertiary = tertiary
    )
}

