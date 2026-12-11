package com.vibelocal.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.vibelocal.app.data.AccentColor
import com.vibelocal.app.data.ThemeMode

/** The theme VibeLocalTheme resolved (AUTO → system). Screens read it for
 * colours the Material 3 scheme has no slot for (status, charts, drawer).
 * `isSystemInDarkTheme()` would be wrong here when the user picks LIGHT or
 * DARK explicitly, so this local is the single source of truth. */
val LocalVibeDark = staticCompositionLocalOf { false }

/** Functional status colours (measured ≥ 4.5:1 on bg and card, both themes). */
@Composable
fun statusOkColor(): Color =
    if (LocalVibeDark.current) StatusOkDark else StatusOkLight

@Composable
fun statusWarningColor(): Color =
    if (LocalVibeDark.current) StatusWarningDark else StatusWarningLight

/** Achromatic chart palette (§3.2), in order. */
@Composable
fun chartColors(): List<Color> =
    if (LocalVibeDark.current) RefChartsDark else RefChartsLight

/** Decorative hairline colour (1 dp, barely-there): top-bar circles,
 * model pill, cards, dividers, chart grid. Light #E5E5E5, dark white
 * 14% — the parity spec's `--border`, measured from the Kimi
 * reference. Never use it for a text-input boundary: that is what
 * `outline` (#737373 / white 38%) is for. */
@Composable
fun hairlineColor(): Color =
    if (LocalVibeDark.current) RefHairlineDark else RefHairlineLight

/** Status-ring track colour: the light-grey full circle under the
 * fill arc. Light #CCCCCC, dark #333333 — measured from the ring
 * reference image (~#C6C6C6). */
@Composable
fun ringTrackColor(): Color =
    if (LocalVibeDark.current) RefRingTrackDark else RefRingTrackLight

/** Status-ring arc colour: the reference's dark monochrome arc, not
 * the theme accent. Light #2D2D2D, dark its exact inversion #D2D2D2. */
@Composable
fun ringArcColor(): Color =
    if (LocalVibeDark.current) RefRingArcDark else RefRingArcLight

/** Drawer (sidebar) tokens (§3.2). */
@Composable
fun sidebarBackground(): Color =
    if (LocalVibeDark.current) RefSidebarBackgroundDark else RefSidebarBackgroundLight

/**
 * Switch colours with a readable OFF state. The Material 3 defaults
 * fail in this theme: the unchecked track is surfaceContainerHighest
 * (#E5E5E5 in light; #333333 in dark) and the default unchecked thumb
 * is `outline`, which reads against the track only by luck — the Hub
 * "Only show models that fit" toggle read as a bare grey pill with no
 * thumb at all. The unchecked thumb is onSurfaceVariant instead
 * (#737373 on #E5E5E5 = 4.74:1 light; #B7B7B7 on #333333 = 9.34:1
 * dark). Checked colours are the defaults — clearly visible in both
 * themes — and are left alone. Every Switch in the app uses this.
 */
@Composable
fun vibeSwitchColors(): SwitchColors = SwitchDefaults.colors(
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun sidebarForeground(): Color =
    if (LocalVibeDark.current) RefSidebarForegroundDark else RefSidebarForegroundLight

@Composable
fun sidebarPrimary(): Color =
    if (LocalVibeDark.current) RefSidebarPrimaryDark else RefSidebarPrimaryLight

@Composable
fun sidebarPrimaryForeground(): Color =
    if (LocalVibeDark.current) RefSidebarPrimaryForegroundDark else RefSidebarPrimaryForegroundLight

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
    // Highest container step: the spec's #E5E5E5. This slot was
    // aliased to the input outline (#737373) by the UI audit round,
    // which turned every surface that uses it mid-grey in light —
    // code blocks, attachment thumbs, the context track, the composer
    // circles (dark grey discs), the ring track and the drawer search
    // pill (unreadable, 1.31:1). Restored 2026-12-11; the input
    // boundary stays on `outline` and is unaffected.
    surfaceContainerHighest = RefHairlineLight,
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
    accent: AccentColor = AccentColor.PEACH,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // The accent recolors only the primary slots — everything else
    // stays the neutral reference palette, and the yellow-bird logo
    // and brand marks are drawables, untouched by the theme:
    // - primary: the accent foreground (deep in light so it reads
    //   on white, light in dark so it reads on #121212). Icons,
    //   highlights, buttons and the strip ring arcs.
    // - primaryContainer: the accent bubble fill. The user chat
    //   bubble (and only that surface) takes this colour.
    // - onPrimary / onPrimaryContainer: the matching readable text.
    val colorScheme = (if (darkTheme) RefDarkScheme else RefLightScheme).copy(
        primary = if (darkTheme) accent.primaryDark else accent.primaryLight,
        onPrimary = if (darkTheme) accent.onPrimaryDark else accent.onPrimaryLight,
        primaryContainer = accent.bubble,
        onPrimaryContainer = accent.onBubble,
    )
    CompositionLocalProvider(LocalVibeDark provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VibeTypography,
            content = content,
        )
    }
}

/** The same AUTO/LIGHT/DARK resolution, for the framework theme + status bars. */
fun resolveDarkTheme(themeMode: ThemeMode, systemDark: Boolean): Boolean =
    when (themeMode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
