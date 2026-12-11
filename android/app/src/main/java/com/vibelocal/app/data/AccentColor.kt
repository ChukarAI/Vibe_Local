package com.vibelocal.app.data

import androidx.compose.ui.graphics.Color

/**
 * App accent colour (Settings → Interface → Appearance). YELLOW is
 * the default. One accent drives the app accent (`primary`), the
 * user chat bubble (`primaryContainer`), the strip ring arcs and the
 * selected-state rings — the logo and brand marks stay as they are.
 *
 * Each accent carries three shades, all verified by WCAG contrast
 * computation (see the ratios below; every text pair is ≥ 4.5:1):
 * - [bubble]: the filled user-bubble colour, both themes. Text on it
 *   is always near-black [onBubble].
 * - [primaryLight] / [onPrimaryLight]: the foreground accent in the
 *   light theme — a deeper shade so it stays visible on the white
 *   background (the vivid bubble colour fails there: yellow is 1.6:1
 *   on white, green 2.3:1). Used for `primary` in light: icons, the
 *   strip ring arcs, button backgrounds.
 * - [primaryDark] / [onPrimaryDark]: the foreground accent in the
 *   dark theme — a lighter shade so it stays visible on #121212.
 *   Used for `primary` in dark.
 *
 * Verified ratios (bubble+text / light primary+white / dark primary+text):
 * - YELLOW 13.02 / 4.92 / 15.02 — bubble #FDCC02 is the logo yellow.
 * - BLUE 5.38 / 6.70 / 7.79
 * - RED 5.26 / 6.47 / 7.16
 * - GREEN 8.69 / 5.02 / 11.36
 * - PINK 5.61 / 6.04 / 7.48
 * - GREY 7.80 / 7.56 / 7.80
 * - ORANGE 7.06 / 5.18 / 8.75
 * - PURPLE 5.00 / 6.98 / 7.49
 * Light primaries are also ≥ 4.9:1 against the white background and
 * dark primaries ≥ 6.7:1 against #121212, so accent icons and ring
 * arcs stay visible in both themes for every colour.
 */
enum class AccentColor(
    val bubble: Color,
    val onBubble: Color,
    val primaryLight: Color,
    val onPrimaryLight: Color,
    val primaryDark: Color,
    val onPrimaryDark: Color,
) {
    YELLOW(
        bubble = Color(0xFFFDCC02),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFFA16207),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFFDE047),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    BLUE(
        bubble = Color(0xFF3B82F6),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF1D4ED8),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFF60A5FA),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    RED(
        bubble = Color(0xFFEF4444),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFFB91C1C),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFF87171),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    GREEN(
        bubble = Color(0xFF22C55E),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF15803D),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFF4ADE80),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    PINK(
        bubble = Color(0xFFEC4899),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFFBE185D),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFF472B6),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    GREY(
        bubble = Color(0xFF9CA3AF),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF4B5563),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFF9CA3AF),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    ORANGE(
        bubble = Color(0xFFF97316),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFFC2410C),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFFB923C),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
    PURPLE(
        bubble = Color(0xFFA855F7),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF7E22CE),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFC084FC),
        onPrimaryDark = Color(0xFF0A0A0A),
    ),
}
