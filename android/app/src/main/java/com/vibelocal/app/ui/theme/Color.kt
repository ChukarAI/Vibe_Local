package com.vibelocal.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Reference design tokens (parity spec §3.2), derived EXACTLY from the
 * OKLCH values in `web-app/src/index.css` (`:root` light, `.dark` dark)
 * with a tool — never from memory. The spec's `~hex` values are loose
 * approximations; these hexes are the exact sRGB conversions (gamut-mapped
 * by chroma reduction for the two destructive tokens, which are out of
 * sRGB gamut at their stated chroma).
 *
 * Where the spec differs from its own `~hex`: dark background is #121212
 * (not ~#1C1C1C), dark secondary #383838 (not ~#454545), dark
 * muted-foreground #B7B7B7 (not ~#BFBFBF), light destructive #E40016 (not
 * ~#DC2626), dark destructive #FF6568 (not ~#F87171). The conversion
 * script lives at `workspace/.scratch/u1/oklch.py`.
 *
 * The palette is the shadcn "neutral" scale: achromatic except
 * `--destructive`. Vibe Local yellow #FDCC02 stays a brand-mark colour
 * only (logo, App Info, onboarding mark) — never a button colour.
 */

// ---------------------------------------------------------------- light
val RefBackgroundLight = Color(0xFFFFFFFF)
val RefForegroundLight = Color(0xFF0A0A0A)
val RefCardLight = Color(0xFFFFFFFF)
val RefCardForegroundLight = Color(0xFF0A0A0A)
val RefPopoverLight = Color(0xFFFFFFFF)
val RefPopoverForegroundLight = Color(0xFF0A0A0A)
val RefPrimaryLight = Color(0xFF171717)
val RefPrimaryForegroundLight = Color(0xFFFAFAFA)
val RefSecondaryLight = Color(0xFFF5F5F5)
val RefSecondaryForegroundLight = Color(0xFF171717)
val RefMutedLight = Color(0xFFF5F5F5)
val RefMutedForegroundLight = Color(0xFF737373)
val RefAccentLight = Color(0xFFF5F5F5)
val RefAccentForegroundLight = Color(0xFF171717)
/** oklch(0.577 0.245 27.325), gamut-mapped. */
val RefDestructiveLight = Color(0xFFE40016)
val RefDestructiveForegroundLight = Color(0xFFFFFFFF)
val RefBorderLight = Color(0xFFE5E5E5)
val RefInputLight = Color(0xFFE5E5E5)
val RefRingLight = Color(0xFFA1A1A1)
/** Custom `--app-primary` token: oklch(0.55 0 0). */
val RefAppPrimaryLight = Color(0xFF717171)

// ----------------------------------------------------------------- dark
val RefBackgroundDark = Color(0xFF121212)
val RefForegroundDark = Color(0xFFFAFAFA)
val RefCardDark = Color(0xFF171717)
val RefCardForegroundDark = Color(0xFFFAFAFA)
val RefPopoverDark = Color(0xFF171717)
val RefPopoverForegroundDark = Color(0xFFFAFAFA)
val RefPrimaryDark = Color(0xFFE5E5E5)
val RefPrimaryForegroundDark = Color(0xFF171717)
val RefSecondaryDark = Color(0xFF383838)
val RefSecondaryForegroundDark = Color(0xFFFAFAFA)
val RefMutedDark = Color(0xFF333333)
val RefMutedForegroundDark = Color(0xFFB7B7B7)
val RefAccentDark = Color(0xFF333333)
val RefAccentForegroundDark = Color(0xFFFAFAFA)
/** oklch(0.704 0.191 22.216), gamut-mapped. */
val RefDestructiveDark = Color(0xFFFF6568)
val RefDestructiveForegroundDark = Color(0xFF171717)
/** Dark `--border` / `--sidebar-border`: white at 14% over the surface. */
val RefBorderDark = Color.White.copy(alpha = 0.14f)
/** Dark `--input`: white at 18% over the surface. */
val RefInputDark = Color.White.copy(alpha = 0.18f)
val RefRingDark = Color(0xFFA4A4A4)
/** Custom `--app-primary` token: oklch(0.62 0 0). */
val RefAppPrimaryDark = Color(0xFF868686)

// ------------------------------------------------------- charts (§3.2)
// Achromatic L steps; light 0.45/0.55/0.35/0.65/0.5, dark 0.65/0.55/0.75/0.45/0.6.
val RefChartsLight = listOf(
    Color(0xFF555555),
    Color(0xFF717171),
    Color(0xFF3A3A3A),
    Color(0xFF8F8F8F),
    Color(0xFF636363),
)
val RefChartsDark = listOf(
    Color(0xFF8F8F8F),
    Color(0xFF717171),
    Color(0xFFAEAEAE),
    Color(0xFF555555),
    Color(0xFF808080),
)

// ------------------------------------------------------ sidebar (§3.2)
val RefSidebarBackgroundLight = Color(0xFFF2F2F2)
val RefSidebarForegroundLight = Color(0xFF0A0A0A)
val RefSidebarPrimaryLight = Color(0xFF171717)
val RefSidebarPrimaryForegroundLight = Color(0xFFFAFAFA)
val RefSidebarAccentLight = Color(0xFFF5F5F5)
val RefSidebarAccentForegroundLight = Color(0xFF171717)
val RefSidebarBorderLight = Color(0xFFE5E5E5)
val RefSidebarRingLight = Color(0xFFA1A1A1)

val RefSidebarBackgroundDark = Color(0xFF1B1B1B)
val RefSidebarForegroundDark = Color(0xFFFAFAFA)
val RefSidebarPrimaryDark = Color(0xFF262626)
val RefSidebarPrimaryForegroundDark = Color(0xFFFAFAFA)
val RefSidebarAccentDark = Color(0xFF262626)
val RefSidebarAccentForegroundDark = Color(0xFFFAFAFA)
val RefSidebarBorderDark = Color.White.copy(alpha = 0.14f)
val RefSidebarRingDark = Color(0xFFA4A4A4)

// ------------------------------------------------- functional status
// Vibe Local extras (the reference table defines no success/warning/info
// tokens). Each pair is measured ≥ 4.5:1 on both themes' background and
// card surfaces — see the contrast table in the Wave U1 report.
val StatusOkLight = Color(0xFF15803D)
val StatusOkDark = Color(0xFF4ADE80)
val StatusWarningLight = Color(0xFF92400E)
val StatusWarningDark = Color(0xFFFBBF24)

// ------------------------------------------------------------ brand
/** Vibe Local brand yellow — logo / brand moments only, never a button. */
val BrandYellow = Color(0xFFFDCC02)
