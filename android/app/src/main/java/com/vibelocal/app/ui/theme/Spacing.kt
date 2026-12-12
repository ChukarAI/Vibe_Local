package com.vibelocal.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Shared spacing tokens — the breathing-space step (user,
 * 2026-12-12: "in the whole app you can give a bit more spacing,
 * let there be breathing space; respect the margins").
 *
 * One coherent step up in VERTICAL rhythm only. Side margins are
 * deliberately unchanged: they are measured from the references
 * and equal on both sides everywhere (16 dp page margin, 24 dp
 * drawer/picker padding, 12 dp chat list), and widening them
 * would shrink content (palette dots, bubbles) instead of
 * adding air. Row pitches that are measured/approved (drawer
 * 44 dp) also stay; the air goes into the gaps BETWEEN blocks.
 *
 * Old -> new: section gap 12/14 -> 16, header-to-content
 * 12 -> 16, card padding 16 -> 18, card inner gap 8 -> 10,
 * option-row vertical padding 6 -> 8, settings row 10 -> 12,
 * group label 10/4 -> 14/6, drawer section break 10 -> 14,
 * drawer stats air 20/28 -> 24/32, picker row 11 -> 13,
 * picker card top/bottom 20/24 -> 24/28, chat message groups
 * 8 -> 12 between groups (2 -> 3 inside a group).
 */
object VibeSpacing {
    /** Gap between sections/cards in a scrolling page. */
    val sectionGap = 16.dp

    /** Gap between a page header row and the content below it. */
    val headerGap = 16.dp

    /** Inner padding of a content card (all sides, equal). */
    val cardPadding = 18.dp

    /** Gap between stacked elements inside a card. */
    val cardContentGap = 10.dp

    /** Vertical padding of an option/radio row inside a card. */
    val rowVertical = 8.dp

    /** Extra air above a section header inside a list (drawer). */
    val sectionBreak = 14.dp
}
