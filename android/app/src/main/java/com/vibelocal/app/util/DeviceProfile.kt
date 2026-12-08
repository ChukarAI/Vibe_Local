package com.vibelocal.app.util

import android.os.Build

/**
 * The real device this phone is — measured from [android.os.Build], never
 * a hard-coded hardware profile (HF-1.2/HF-1.3). The leaderboard profile
 * and the Vibe Bench submission identity both come from here, so a run is
 * always recorded under the device that actually ran it.
 *
 * On a Nothing Phone (2a) this is profile id "nothing_a065" and label
 * "Nothing A065" — the label is the measured model string, not a
 * selectable profile name (HF-1.5).
 */
object DeviceProfile {

    /** Stable profile id, e.g. "nothing_a065". */
    val profileId: String = slug("${Build.MANUFACTURER} ${Build.MODEL}")

    /** Human-readable measured device string, e.g. "Nothing A065". */
    val deviceLabel: String =
        "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android device" }

    private fun slug(raw: String): String {
        val slug = raw.lowercase()
            .map { c -> if (c.isLetterOrDigit()) c else '_' }
            .joinToString("")
            .trim('_')
            .replace(Regex("_+"), "_")
        return slug.ifBlank { "android_device" }
    }
}
