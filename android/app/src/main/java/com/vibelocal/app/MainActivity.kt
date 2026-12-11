package com.vibelocal.app

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import com.vibelocal.app.data.ThemeMode
import com.vibelocal.app.ui.MainScreen
import com.vibelocal.app.ui.theme.VibeLocalTheme
import com.vibelocal.app.ui.theme.resolveDarkTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Framework theme must match the resolved Compose theme before the
        // window is created, or the launch background flashes the wrong
        // colour. AUTO follows the OS night flag.
        val container = (application as VibeLocalApp).container
        val themeMode = container.prefs.themeMode
        val systemDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val darkTheme = resolveDarkTheme(themeMode, systemDark)
        setTheme(if (darkTheme) R.style.Theme_VibeLocal_Dark else R.style.Theme_VibeLocal)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
        setContent {
            // The accent is collected as state: picking a colour in
            // Settings re-themes the running app immediately, no
            // restart. (themeMode still needs the restart, as before.)
            val accent by container.accentColorFlow.collectAsState()
            VibeLocalTheme(themeMode = themeMode, accent = accent) {
                MainScreen()
            }
        }
    }
}
