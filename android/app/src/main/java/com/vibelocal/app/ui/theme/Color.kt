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
/**
 * Muted foreground, light. The parity spec's #737373 fails 4.5:1 on
 * the container surfaces muted text actually sits on (4.35:1 on
 * #F5F5F5 surfaceContainerHigh — bottom sheets, assistant bubbles —
 * 3.76:1 on #E5E5E5 surfaceContainerHighest), so the UI audit round
 * darkened it to #616161: 6.19:1 on white, 5.68:1 on #F5F5F5,
 * 4.92:1 on #E5E5E5. Still visibly muted against onSurface #0A0A0A.
 * The dark token #B7B7B7 already passes everywhere (worst 6.30:1
 * on #333333) and is unchanged.
 */
val RefMutedForegroundLight = Color(0xFF616161)
val RefAccentLight = Color(0xFFF5F5F5)
val RefAccentForegroundLight = Color(0xFF171717)
/** oklch(0.577 0.245 27.325), gamut-mapped. */
val RefDestructiveLight = Color(0xFFE40016)
val RefDestructiveForegroundLight = Color(0xFFFFFFFF)
/**
 * Border / outline, light. This token is the TEXT-INPUT boundary
 * only (WCAG 1.4.11 needs 3:1 for input boundaries): the parity
 * spec's #E5E5E5 is 1.26:1 against white, so the UI audit round
 * reuses the old muted value #737373 here: 4.74:1 on white, 4.35:1
 * on #F5F5F5. It must NOT be used for decorative borders — the
 * audit's mistake was wiring this one token into every border in
 * the app, which turned the top bar, cards and dividers heavy dark
 * grey (user complaint 2026-12-11). Decorative lines use
 * [RefHairlineLight] instead; surfaces use `surfaceContainerHighest`.
 */
val RefBorderLight = Color(0xFF737373)
val RefInputLight = Color(0xFFE5E5E5)
val RefRingLight = Color(0xFFA1A1A1)
/**
 * Decorative hairline, light. The parity spec's `--border` #E5E5E5,
 * measured from the Kimi reference screenshot (pill/circle edges
 * #E5E5E5, darkest anti-aliased edge pixel #DBDBDB): a barely-there
 * 1 dp line, 1.26:1 on white — deliberately below the input-boundary
 * rule, because these lines decorate, they do not bound a field.
 * Kimi pairs the hairline with a soft 2 dp shadow, not a darker line.
 */
val RefHairlineLight = Color(0xFFE5E5E5)
/**
 * Status-ring track, light. The ring reference measured ~#C6C6C6;
 * lightened #DCDCDC, then #E3E3E3 in the 2026-12-12 drawer
 * lightening round (user, third time: everything still thick).
 * Decorative track — the arc carries the value.
 */
val RefRingTrackLight = Color(0xFFE3E3E3)
/**
 * Status-ring arc, light. The ring reference measured #2D2D2D (dark
 * monochrome, not the theme accent — the user rejected the purple
 * arc); lightened #555555, then #6B6B6B (4.89:1 on the #F5F5F5
 * sheet, passes the 3:1 UI rule with room).
 */
val RefRingArcLight = Color(0xFF6B6B6B)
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
/** Dark `--border`: white at 38% over the surface. This token is the
 * TEXT-INPUT boundary only (see [RefBorderLight]): the spec's 14% is
 * 1.51:1 against #171717 — invisible as a text-field boundary (WCAG
 * 1.4.11 needs 3:1); 38% measures 3.57:1 on #171717, 3.57:1 on
 * #121212, 3.43:1 on #262626 and 3.24:1 on #333333, so the outline
 * stays visible on every dark surface. Decorative lines use
 * [RefHairlineDark] instead. */
val RefBorderDark = Color.White.copy(alpha = 0.38f)
/** Dark `--input`: white at 18% over the surface. */
val RefInputDark = Color.White.copy(alpha = 0.18f)
/** Decorative hairline, dark: the spec's `--border`, white at 14%
 * over the surface (~#333333 on #121212) — the Kimi-light equivalent
 * for dark, a barely-there 1 dp line. */
val RefHairlineDark = Color.White.copy(alpha = 0.14f)
/** Status-ring track, dark: #262626 against the #171717 sheet —
 * the dark equivalent of [RefRingTrackLight], same softness. */
val RefRingTrackDark = Color(0xFF262626)
/** Status-ring arc, dark: #9A9A9A (6.37:1 on the #171717 sheet),
 * the dark equivalent of the lightened [RefRingArcLight]. */
val RefRingArcDark = Color(0xFF9A9A9A)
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
// Drawer sheet, light: #F5F5F5 measured from the user's Kimi drawer
// reference (1000058171_4_hply.png, sampled across the sheet) —
// near-white, not the old #F2F2F2 grey sheet. Dark: #171717, one
// quiet step above the #121212 background, same softness.
val RefSidebarBackgroundLight = Color(0xFFF5F5F5)
val RefSidebarForegroundLight = Color(0xFF0A0A0A)
val RefSidebarPrimaryLight = Color(0xFF171717)
val RefSidebarPrimaryForegroundLight = Color(0xFFFAFAFA)
val RefSidebarAccentLight = Color(0xFFF5F5F5)
val RefSidebarAccentForegroundLight = Color(0xFF171717)
val RefSidebarBorderLight = Color(0xFFE5E5E5)
val RefSidebarRingLight = Color(0xFFA1A1A1)

val RefSidebarBackgroundDark = Color(0xFF171717)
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

// ------------------------------------------------- grid shard identity
/** Categorical shard colours (Grid node identity, not the theme).
 * The old violet entry is replaced by pink — the six banned hexes
 * appear nowhere. Data-series colours, like the chart palette above:
 * they identify nodes, never UI chrome, so they live here as named
 * tokens instead of hex literals in the screen. */
val ShardPalette = listOf(
    Color(0xFFDB2777), Color(0xFF22D3EE), Color(0xFF3DDC97), Color(0xFFFFB454),
    Color(0xFFF472B6), Color(0xFF60A5FA), Color(0xFFFF5470), Color(0xFFA3E635),
)

// ------------------------------------------------- Kimi copy (2026-12-12)
/**
 * Values copied directly from the Kimi reference screenshots
 * (920x2048, 2.236 px/dp; the user asked for that exact design —
 * font sizes, styles, button positions, margins and shadows).
 * Dedicated tokens so the copy does not ride on shared container
 * steps: the shortcut chips and composer discs measured #F7F7F7
 * (not the #E5E5E5 container step), the picker divider #F3F3F3,
 * and the chip icons #868686. Kimi's muted text greys (#7F7F7F
 * description 4.00:1, #7C7C7C value 4.17:1, #7E7E7E hint 4.06:1
 * on white) fail 4.5:1, so muted text uses the closest step that
 * passes, #767676 (4.54:1 on white; #777777 is 4.48:1) — visibly
 * Kimi's grey, not our old #616161 (6.19:1). Dark equivalents keep
 * the same softness: soft surface one quiet step above the
 * background, muted text #9A9A9A (6.37:1 on the #171717 card,
 * 6.66:1 on the #121212 background), divider white at 8%.
 */
val KimiSoftSurfaceLight = Color(0xFFF7F7F7)
val KimiSoftSurfaceDark = Color(0xFF222222)
val KimiMutedTextLight = Color(0xFF767676)
val KimiMutedTextDark = Color(0xFF9A9A9A)
val KimiIconGreyLight = Color(0xFF868686)
val KimiIconGreyDark = Color(0xFF9A9A9A)
val KimiDividerLight = Color(0xFFF3F3F3)
val KimiDividerDark = Color.White.copy(alpha = 0.08f)

/** Gemini-capsule send disc, measured from the user's screenshots
 * (1084 px wide, ~2.64 px/dp): the disabled disc is #E0E0E0 with a
 * #8E8E8E up-arrow; dark keeps the same step above the #171717
 * capsule (#333333 disc, #9A9A9A arrow). The active disc uses the
 * theme accent instead (SILVER by default). */
/** Kimi drawer bottom discs + search pill: white on the #F5F5F5 sheet
 * (measured pill/disc fill ~#F2F2F2 with a hairline edge and soft
 * shadow; white keeps the same read with the shadow doing the
 * separation). Dark #222222, one step above the #171717 sheet. */
val KimiDrawerSurfaceLight = Color(0xFFFFFFFF)
val KimiDrawerSurfaceDark = Color(0xFF222222)

/**
 * Drawer muted text (section headers, stats icon/label), light:
 * #6E6E6E. Kimi's section headers measure a ~#505050 core read
 * through 2 px stems (visually grey); the old drawer muted
 * #767676 measured only 4.17:1 on the #F5F5F5 sheet — below the
 * 4.5:1 text rule — so this is the lightest step that passes
 * there (4.68:1). Dark #9A9A9A (6.37:1 on the #171717 sheet).
 */
val KimiDrawerMutedLight = Color(0xFF6E6E6E)
val KimiDrawerMutedDark = Color(0xFF9A9A9A)

val GeminiSendDiscLight = Color(0xFFE0E0E0)
val GeminiSendDiscDark = Color(0xFF333333)
val GeminiSendArrowLight = Color(0xFF8E8E8E)
val GeminiSendArrowDark = Color(0xFF9A9A9A)

// ------------------------------------------------------------ brand
/** Vibe Local brand yellow — logo / brand moments only, never a button. */
val BrandYellow = Color(0xFFFDCC02)
