package com.zafar.ichatai.ui.theme

import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private fun darkScheme(accent: AccentColor): ColorScheme {
    val primary = accent.darkColor
    return darkColorScheme(
        primary = primary,
        onPrimary = if (primary.luminance() > 0.45f) Color(0xFF111114) else Color.White,
        primaryContainer = primary.copy(alpha = 0.18f).compositeOver(DarkCardContainer),
        onPrimaryContainer = DarkPrimaryText,
        secondary = DarkSecondaryAccent,
        onSecondary = DarkBaseBackground,
        secondaryContainer = DarkElevatedSurface,
        onSecondaryContainer = DarkPrimaryText,
        tertiary = DarkSuccess,
        background = DarkBaseBackground,
        onBackground = DarkPrimaryText,
        surface = DarkCardContainer,
        onSurface = DarkPrimaryText,
        surfaceVariant = DarkElevatedSurface,
        onSurfaceVariant = DarkSecondaryText,
        surfaceContainerLowest = Color(0xFF0A0A0C),
        surfaceContainerLow = Color(0xFF131316),
        surfaceContainer = DarkCardContainer,
        surfaceContainerHigh = DarkElevatedSurface,
        surfaceContainerHighest = DarkHighestSurface,
        surfaceBright = DarkHighestSurface,
        surfaceDim = DarkBaseBackground,
        inverseSurface = DarkPrimaryText,
        inverseOnSurface = DarkBaseBackground,
        outline = DarkBorder,
        outlineVariant = DarkOutlineVariant,
        error = DarkError,
        onError = Color(0xFF1A0606),
        errorContainer = DarkError.copy(alpha = 0.16f).compositeOver(DarkCardContainer),
        onErrorContainer = Color(0xFFFECACA),
        scrim = Color.Black
    )
}

private fun lightScheme(accent: AccentColor): ColorScheme {
    val primary = accent.color
    return lightColorScheme(
        primary = primary,
        onPrimary = if (primary.luminance() > 0.55f) Color(0xFF111114) else Color.White,
        primaryContainer = primary.copy(alpha = 0.12f).compositeOver(Color.White),
        onPrimaryContainer = LightPrimaryText,
        secondary = LightSecondaryAccent,
        onSecondary = Color.White,
        secondaryContainer = LightElevatedSurface,
        onSecondaryContainer = LightPrimaryText,
        tertiary = LightSuccess,
        background = LightBaseBackground,
        onBackground = LightPrimaryText,
        surface = LightCardContainer,
        onSurface = LightPrimaryText,
        surfaceVariant = LightElevatedSurface,
        onSurfaceVariant = LightSecondaryText,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF6F6F8),
        surfaceContainer = LightCardContainer,
        surfaceContainerHigh = LightElevatedSurface,
        surfaceContainerHighest = LightHighestSurface,
        surfaceBright = Color.White,
        surfaceDim = Color(0xFFEDEDF1),
        inverseSurface = Color(0xFF26262C),
        inverseOnSurface = Color(0xFFF4F4F5),
        outline = LightBorder,
        outlineVariant = LightOutlineVariant,
        error = LightError,
        onError = Color.White,
        errorContainer = Color(0xFFFDECEC),
        onErrorContainer = Color(0xFF7A1212),
        scrim = Color.Black
    )
}

/**
 * App theme. Colours come from [themeMode]; AppearanceViewModel also sets AppCompat's night mode so
 * XML-themed windows (splash, system dialogs) and "System" mode stay consistent. Chat state survives
 * the resulting Activity recreation through SavedStateHandle.
 */
@Composable
fun IChatAITheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentColor: AccentColor = AccentColor.PURPLE,
    darkTheme: Boolean = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    },
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = remember(darkTheme, accentColor) {
        when {
            accentColor == AccentColor.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            darkTheme -> darkScheme(accentColor)
            else -> lightScheme(accentColor)
        }
    }
    // Read once per Activity: with "Remove animations" on, decorative motion (slides, staggers) is skipped.
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalReducedMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}

/** True when the user turned animations off (Settings → Accessibility → Remove animations). */
val LocalReducedMotion = staticCompositionLocalOf { false }
