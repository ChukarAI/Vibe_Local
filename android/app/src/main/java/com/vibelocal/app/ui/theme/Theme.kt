package com.vibelocal.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.vibelocal.app.data.ThemeMode

/**
 * Reference theme (parity spec §3.2–§3.4): neutral-grayscale light + dark
 * schemes built from the exact token hexes in [Color.kt]. Default is
 * [ThemeMode.AUTO] — follow the OS — as the reference does; the user can
 * pick light or dark explicitly once a switcher ships (Settings →
 * Interface wave; the preference exists now, the UI does not yet).
 *
 * Radius: 10 dp base (sm 6, md 8, lg 10, xl 14 per §3.2); components use
 * those values at their call sites. Elevation: the reference defines no
 * shadow tokens — Material 3 defaults apply.
 */
private val RefLightScheme = lightColorScheme(
    primary = RefPrimaryLight,
    onPrimary = RefPrimaryForegroundLight,
    primaryContainer = RefSecondaryLight,
    onPrimaryContainer = RefSecondaryForegroundLight,
    secondary = RefSecondaryLight,
    onSecondary = RefSecondaryForegroundLight,
    secondaryContainer = RefMutedLight,
    onSecondaryContainer = RefSecondaryForegroundLight,
    tertiary = RefAppPrimaryLight,
    onTertiary = RefPrimaryForegroundLight,
    tertiaryContainer = RefMutedLight,
    onTertiaryContainer = RefAccentForegroundLight,
    background = RefBackgroundLight,
    onBackground = RefForegroundLight,
    surface = RefCardLight,
    onSurface = RefCardForegroundLight,
    surfaceVariant = RefMutedLight,
    onSurfaceVariant = RefMutedForegroundLight,
    surfaceTint = RefPrimaryLight,
    inverseSurface = RefPrimaryLight,
    inverseOnSurface = RefPrimaryForegroundLight,
    inversePrimary = RefPrimaryDark,
    surfaceContainerLowest = RefBackgroundLight,
    surfaceContainerLow = RefCardLight,
    surfaceContainer = RefSecondaryLight,
    surfaceContainerHigh = RefSecondaryLight,
    surfaceContainerHighest = RefBorderLight,
    outline = RefBorderLight,
    outlineVariant = RefSecondaryLight,
    scrim = Color.Black,
    error = RefDestructiveLight,
    onError = RefDestructiveForegroundLight,
    errorContainer = RefCardLight,
    onErrorContainer = RefDestructiveLight,
)

private val RefDarkScheme = darkColorScheme(
    primary = RefPrimaryDark,
    onPrimary = RefPrimaryForegroundDark,
    primaryContainer = RefSecondaryDark,
    onPrimaryContainer = RefSecondaryForegroundDark,
    secondary = RefSecondaryDark,
    onSecondary = RefSecondaryForegroundDark,
    secondaryContainer = RefMutedDark,
    onSecondaryContainer = RefSecondaryForegroundDark,
    tertiary = RefAppPrimaryDark,
    onTertiary = RefBackgroundDark,
    tertiaryContainer = RefMutedDark,
    onTertiaryContainer = RefAccentForegroundDark,
    background = RefBackgroundDark,
    onBackground = RefForegroundDark,
    surface = RefCardDark,
    onSurface = RefCardForegroundDark,
    surfaceVariant = RefMutedDark,
    onSurfaceVariant = RefMutedForegroundDark,
    surfaceTint = RefPrimaryDark,
    inverseSurface = RefPrimaryDark,
    inverseOnSurface = RefPrimaryForegroundDark,
    inversePrimary = RefPrimaryLight,
    surfaceContainerLowest = RefBackgroundDark,
    surfaceContainerLow = RefCardDark,
    surfaceContainer = RefSidebarBackgroundDark,
    surfaceContainerHigh = RefSidebarPrimaryDark,
    surfaceContainerHighest = RefMutedDark,
    outline = RefBorderDark,
    outlineVariant = Color.White.copy(alpha = 0.10f),
    scrim = Color.Black,
    error = RefDestructiveDark,
    onError = RefDestructiveForegroundDark,
    errorContainer = RefCardDark,
    onErrorContainer = RefDestructiveDark,
)

@Composable
fun VibeLocalTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (darkTheme) RefDarkScheme else RefLightScheme,
        typography = VibeTypography,
        content = content,
    )
}

/** The same AUTO/LIGHT/DARK resolution, for the framework theme + status bars. */
fun resolveDarkTheme(themeMode: ThemeMode, systemDark: Boolean): Boolean =
    when (themeMode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
