package com.vibelocal.app.data

/**
 * Light/dark theme selection (parity spec §3.4). AUTO is the default and
 * follows the OS — the reference's default. Stored as the enum name in
 * [AppPrefs.themeMode].
 */
enum class ThemeMode {
    AUTO,
    LIGHT,
    DARK,
}
