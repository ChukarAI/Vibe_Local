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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/** Kimi-copy soft surface: composer discs + picker pills.
 * Light #F7F7F7 measured from the reference; dark #222222. */
@Composable
fun kimiSoftSurfaceColor(): Color =
    if (LocalVibeDark.current) KimiSoftSurfaceDark else KimiSoftSurfaceLight

/** Kimi-copy muted text grey: descriptions, settings values, the
 * composer hint, the model pill's size. Light #767676 — the closest
 * step to Kimi's #7C7C7C–#7F7F7F that passes 4.5:1 on white
 * (4.54:1; Kimi's own values measure 4.00–4.17:1). Dark #9A9A9A. */
@Composable
fun kimiMutedTextColor(): Color =
    if (LocalVibeDark.current) KimiMutedTextDark else KimiMutedTextLight

/** Kimi-copy divider: #F3F3F3 measured in the picker; dark white 8%. */
@Composable
fun kimiDividerColor(): Color =
    if (LocalVibeDark.current) KimiDividerDark else KimiDividerLight

/** Kimi drawer white surface: search pill + bottom discs on the
 * near-white sheet. Light white, dark #222222. */
@Composable
fun kimiDrawerSurfaceColor(): Color =
    if (LocalVibeDark.current) KimiDrawerSurfaceDark else KimiDrawerSurfaceLight

/**
 * Kimi drawer BOTTOM buttons (search pill + discs), measured
 * 2026-12-12 on 1000058171_4_hply.png: fill #F2F2F2 — a step
 * darker than the #F5F5F5 sheet, not white — hairline edge, soft
 * shadow. Dark #222222 (the existing drawer-surface step on the
 * #171717 sheet; no dark Kimi reference to measure).
 */
@Composable
fun kimiDrawerBottomSurfaceColor(): Color =
    if (LocalVibeDark.current) KimiDrawerSurfaceDark else KimiDrawerBottomSurfaceLight

/** Drawer muted text on the sheet itself (section headers, stats
 * icon/label): light #6E6E6E (4.68:1 on #F5F5F5 — the picker
 * muted #767676 is only 4.17:1 there), dark #9A9A9A (6.37:1 on
 * #171717). */
@Composable
fun kimiDrawerMutedTextColor(): Color =
    if (LocalVibeDark.current) KimiDrawerMutedDark else KimiDrawerMutedLight

/** Gemini-capsule disabled send disc (#E0E0E0 measured; dark #333333). */
@Composable
fun geminiSendDiscColor(): Color =
    if (LocalVibeDark.current) GeminiSendDiscDark else GeminiSendDiscLight

/** Gemini-capsule disabled send arrow (#8E8E8E measured; dark #9A9A9A). */
@Composable
fun geminiSendArrowColor(): Color =
    if (LocalVibeDark.current) GeminiSendArrowDark else GeminiSendArrowLight

/**
 * Kimi-copy shadow. Profiled from the reference: the shadow under
 * the composer pill, top discs and picker card peaks at about
 * #F0F0F0 on white (~6% black) and spreads ~8 dp — a wide, very
 * light shadow, not Material's default elevation shadow. A large
 * elevation (for the blur spread) with low-alpha spot/ambient
 * colours reproduces it; [strength] scales the alpha for smaller
 * elements (discs, pills) vs the card. Dark uses a deeper alpha, since a
 * 6% shadow is invisible on #121212 and the surface step carries
 * the separation there.
 */
@Composable
fun kimiSoftShadow(shape: Shape, elevation: Dp, strength: Float = 1f): Modifier {
    val dark = LocalVibeDark.current
    return Modifier.shadow(
        elevation = elevation,
        shape = shape,
        clip = false,
        // Alphas lightened in the second 2026-12-12 weight round
        // (user: lines still thick/heavy): the measured Kimi
        // shadow peaks at ~6% black, and spot 10% + ambient 4% at
        // 8-16 dp elevation rendered a heavier ring than that.
        ambientColor = Color.Black.copy(alpha = (if (dark) 0.14f else 0.025f) * strength),
        spotColor = Color.Black.copy(alpha = (if (dark) 0.25f else 0.06f) * strength),
    )
}

/** Status-ring track colour: the light-grey ring under the fill
 * arc. Light #E3E3E3, dark #262626 — lightened 2026-12-12 from
 * the ring reference's ~#C6C6C6 (see Color.kt). */
@Composable
fun ringTrackColor(): Color =
    if (LocalVibeDark.current) RefRingTrackDark else RefRingTrackLight

/** Status-ring arc colour: monochrome, not the theme accent.
 * Light #6B6B6B (4.89:1 on the sheet), dark #9A9A9A (6.37:1) —
 * lightened 2026-12-12 from the ring reference's #2D2D2D. */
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
    accent: AccentColor = AccentColor.SILVER,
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
