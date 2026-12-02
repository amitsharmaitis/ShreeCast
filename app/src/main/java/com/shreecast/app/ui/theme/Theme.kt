package com.shreecast.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.shreecast.app.data.local.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = ShreeSecondaryBlue,
    onPrimary = ShreeSurface,
    primaryContainer = ShreeSubtleBlue,
    onPrimaryContainer = ShreePrimaryBlue,
    secondary = ShreeAccentTeal,
    onSecondary = ShreeSurface,
    secondaryContainer = ShreeSubtleTeal,
    onSecondaryContainer = ShreePrimaryText,
    background = ShreeBackground,
    onBackground = ShreePrimaryText,
    surface = ShreeSurface,
    onSurface = ShreePrimaryText,
    surfaceVariant = ShreeBackground,
    onSurfaceVariant = ShreeSecondaryText,
    outline = ShreeBorder,
    error = ShreeError,
    onError = ShreeSurface
)

private val DarkColorScheme = darkColorScheme(
    primary = ShreeSecondaryBlue,
    onPrimary = ShreeDarkText,
    primaryContainer = ShreePrimaryBlue,
    onPrimaryContainer = ShreeDarkText,
    secondary = ShreeAccentTeal,
    onSecondary = ShreeDarkBackground,
    background = ShreeDarkBackground,
    onBackground = ShreeDarkText,
    surface = ShreeDarkSurface,
    onSurface = ShreeDarkText,
    surfaceVariant = ShreeDarkBackground,
    onSurfaceVariant = ShreeDarkSecondaryText,
    outline = ShreeDarkBorder,
    error = ShreeError,
    onError = ShreeDarkText
)

@Composable
fun ShreeCastTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = ShreeTypography,
        content = content
    )
}
