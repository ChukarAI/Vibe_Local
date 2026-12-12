package com.vibelocal.app.data

import androidx.compose.ui.graphics.Color

/**
 * App accent colour (Settings → Interface → Appearance). SILVER is
 * the main/default theme (user, 2026-12-12: "set the main theme to
 * silver for now"); PEACH and the rest stay pickable. One accent drives the app accent (`primary`), the
 * user chat bubble (`primaryContainer`), the strip ring arcs and the
 * selected-state rings — the logo and brand marks stay as they are.
 *
 * The palette is taken from the Muse app's Appearance page
 * (measured from the reference screenshot 2026-12-11 — no yellow,
 * no saturated brights anywhere in the theme): seven soft pastels
 * in the Muse dots-row order, character dot excluded (we have no
 * avatar), plus SILVER first — our own addition in the same pastel
 * spirit (light silver bubble #D9DDE2, primary the same cool grey
 * darkened to #67707A). The dots show the bubble colour; the selected dot gets a
 * thin ring in a slightly deeper shade of itself ([ring]) with a
 * white gap — no checkmark.
 *
 * Each accent carries four shades, all verified by WCAG contrast
 * computation (see the ratios below; every text pair is ≥ 4.5:1):
 * - [bubble]: the filled user-bubble colour, both themes — the
 *   measured Muse pastel. Text on it is [onBubble] (near-black,
 *   white for BLACK).
 * - [primaryLight] / [onPrimaryLight]: the foreground accent in the
 *   light theme — the pastel darkened (same hue) until it reads
 *   ≥ 5.0:1 on white, so icons, ring arcs and filled buttons stay
 *   visible. Used for `primary` in light. These are deep shades,
 *   not brights: they exist only where contrast demands them.
 * - [primaryDark] / [onPrimaryDark]: the foreground accent in the
 *   dark theme — the pastel itself (already light enough on
 *   #121212), except BLACK, whose dark primary is #E5E5E5. Used
 *   for `primary` in dark.
 * - [ring]: the selected-dot ring — the bubble darkened slightly
 *   (same hue), so the ring reads as the same colour, deeper.
 *
 * Verified ratios (bubble+text / light primary+white / dark primary+#121212):
 * - SILVER 14.51 / 5.03 / 13.73 — icon on fill: white on the light
 *   primary 5.03:1, near-black on the dark primary (= bubble) 14.51:1.
 * - ICE 15.25 / 5.08 / 14.43
 * - BLACK 20.12 / 21.00 / 14.87 — text is white on the black bubble.
 *   Known tradeoff: in the dark theme the black bubble's SHAPE is
 *   barely distinguishable from the #121212 background (1.2:1);
 *   its text still reads 20.12:1. Any near-black has this in dark.
 * - BEIGE 14.48 / 5.05 / 13.70
 * - SKY 13.79 / 5.06 / 13.05
 * - LAVENDER 12.60 / 5.04 / 11.92
 * - PINK 12.46 / 5.03 / 11.79
 * - PEACH 14.96 / 5.06 / 14.16
 * Worst text pair overall is 5.03:1 (PINK light primary on white).
 * Light primaries are also ≥ 5.0:1 against white and dark primaries
 * ≥ 11.8:1 against #121212, so accent icons and ring arcs stay
 * visible in both themes for every colour.
 *
 * Migration: the old saturated set (YELLOW/BLUE/RED/GREEN/GREY/
 * ORANGE/PURPLE) is gone. A stored old name fails `valueOf` and
 * [AppPrefs] falls back to SILVER — no crash, no stale accent.
 * When SILVER became the default, only a never-explicitly-chosen
 * default was filled in as SILVER (the old PEACH default was never
 * persisted, so any stored colour is an explicit Appearance
 * choice and stands) — see [AppPrefs].
 */
enum class AccentColor(
    val bubble: Color,
    val onBubble: Color,
    val primaryLight: Color,
    val onPrimaryLight: Color,
    val primaryDark: Color,
    val onPrimaryDark: Color,
    val ring: Color,
) {
    SILVER(
        bubble = Color(0xFFD9DDE2),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF67707A),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFD9DDE2),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFFB7BFC7),
    ),
    ICE(
        bubble = Color(0xFFCBE5FE),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF046DD3),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFCBE5FE),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFFA8D3FD),
    ),
    BLACK(
        bubble = Color(0xFF000000),
        onBubble = Color(0xFFFAFAFA),
        primaryLight = Color(0xFF000000),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFE5E5E5),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFF000000),
    ),
    BEIGE(
        bubble = Color(0xFFE4DBD2),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF846A4F),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFE4DBD2),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFFD7C9BC),
    ),
    SKY(
        bubble = Color(0xFFB9DBFE),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF036CD9),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFB9DBFE),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFF96C9FD),
    ),
    LAVENDER(
        bubble = Color(0xFFDBC6F1),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFF8F4DD3),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFDBC6F1),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFFC9A9EA),
    ),
    PINK(
        bubble = Color(0xFFFCBADE),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFFD60979),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFFCBADE),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFFFB98CE),
    ),
    PEACH(
        bubble = Color(0xFFFFD9B8),
        onBubble = Color(0xFF0A0A0A),
        primaryLight = Color(0xFFB35300),
        onPrimaryLight = Color(0xFFFFFFFF),
        primaryDark = Color(0xFFFFD9B8),
        onPrimaryDark = Color(0xFF0A0A0A),
        ring = Color(0xFFFFC694),
    ),
}
