package com.shreecast.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.shreecast.app.data.local.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = MirrorBlue,
    onPrimary = TextPrimary,
    primaryContainer = ShreeSubtleBlue,
    onPrimaryContainer = ShreePrimaryBlue,
    secondary = ConnectPink,
    onSecondary = TextPrimary,
    secondaryContainer = ShreeSubtleTeal,
    onSecondaryContainer = ShreePrimaryText,
    background = ShreeBackground,
    onBackground = ShreePrimaryText,
    surface = ShreeSurface,
    onSurface = ShreePrimaryText,
    surfaceVariant = ShreeBackground,
    onSurfaceVariant = ShreeSecondaryText,
    outline = ShreeBorder,
    error = RemoteRed,
    onError = TextPrimary
)

private val DarkColorScheme = darkColorScheme(
    primary = ConnectPink,
    onPrimary = TextPrimary,
    primaryContainer = SurfaceElevated,
    onPrimaryContainer = TextPrimary,
    secondary = MirrorBlue,
    onSecondary = TextPrimary,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusGreen,
    onTertiary = TextPrimary,
    background = SurfaceBlack,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    outline = BorderSubtle,
    error = RemoteRed,
    onError = TextPrimary
)

@Composable
fun ShreeCastTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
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
