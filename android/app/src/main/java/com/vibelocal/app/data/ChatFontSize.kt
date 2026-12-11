package com.vibelocal.app.data

import com.vibelocal.app.R

/**
 * Chat font size, as five named stops on a stepped slider (XS / S /
 * M / L / XL). The value is the BODY text size in sp; every other
 * size in the chat (greeting, headers, code, composer input) scales
 * by the same factor, so the type hierarchy keeps its proportions —
 * the setting scales the base size, it does not flatten it. Stored
 * as the sp value in [AppPrefs.chatFontSizeSp]; the default is
 * MEDIUM (16 sp, the current body size).
 */
enum class ChatFontSize(val bodySp: Float, val labelRes: Int, val shortLabel: String) {
    EXTRA_SMALL(13f, R.string.font_size_extra_small, "XS"),
    SMALL(14.5f, R.string.font_size_small, "S"),
    MEDIUM(16f, R.string.font_size_medium, "M"),
    LARGE(18f, R.string.font_size_large, "L"),
    EXTRA_LARGE(20f, R.string.font_size_extra_large, "XL"),
    ;

    companion object {
        val STOPS: List<ChatFontSize> = entries

        /** The stop nearest to [bodySp], for a stored value. */
        fun nearest(bodySp: Float): ChatFontSize =
            STOPS.minByOrNull { kotlin.math.abs(it.bodySp - bodySp) } ?: MEDIUM
    }
}
