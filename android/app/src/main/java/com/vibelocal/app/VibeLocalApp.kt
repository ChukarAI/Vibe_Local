package com.vibelocal.app

import android.app.Application
import android.content.Context
import com.vibelocal.app.core.AutoUnloadIdleTimer
import com.vibelocal.app.core.LanWorkerController
import com.vibelocal.app.core.LmkdMemoryGuard
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.data.AgentWorkspace
import com.vibelocal.app.data.AppPrefs
import com.vibelocal.app.data.BenchmarkHistoryStore
import com.vibelocal.app.data.ChatHistoryStore
import com.vibelocal.app.data.ConnectorStore
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.HfApi
import com.vibelocal.app.data.PalStore
import com.vibelocal.app.data.ProjectStore
import com.vibelocal.app.data.SkillStore
import com.vibelocal.app.data.VibeHttpClient
import com.vibelocal.app.data.VibeRepository
import com.vibelocal.app.data.VoiceReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Manual dependency container (no DI framework needed at this size).
 * Owns the repository, the download pipeline and the four safety guards.
 */
class AppContainer(val appContext: Context) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val prefs = AppPrefs(appContext)

    /** App accent colour, reactive: Settings writes prefs + this
     * flow, MainActivity collects it, so picking a colour re-themes
     * the running app with no restart. */
    val accentColorFlow = MutableStateFlow(prefs.accentColor)
    val dataDirs = DataDirManager(appContext, prefs)
    val http = VibeHttpClient()
    val repository = VibeRepository(appContext, prefs, dataDirs, http)

    /** Guard #1: lmkd-aware memory policy. Critical trim unloads the model. */
    val memoryGuard = LmkdMemoryGuard(appContext, appScope) {
        appScope.launch { repository.unloadModel() }
    }

    /** Guard #2: OS + native thermal policy. */
    val thermalGovernor = ThermalGovernor(appContext, repository, appScope)

    /** Guard #4: idle auto-unload countdown. */
    val idleTimer = AutoUnloadIdleTimer(repository, appScope, prefs)

    /** LAN worker lifecycle (uses Guard #3, the foreground service). */
    val lanWorker = LanWorkerController(appContext, repository, prefs, appScope)

    val downloads = DownloadController(appContext, dataDirs, appScope, hfToken = { prefs.hfToken.takeIf { it.isNotBlank() } })

    /** Persistent chat sessions (drawer history). */
    val chatHistory = ChatHistoryStore(dataDirs)

    /** Named assistants (pals). */
    val pals = PalStore(dataDirs)

    /** Projects grouping chat threads and file associations. */
    val projects = ProjectStore(dataDirs)

    /** MCP connector server configurations (no runtime on-device yet). */
    val connectors = ConnectorStore(dataDirs)

    /** Agent skills (stored intent; no agent mode on-device yet). */
    val skills = SkillStore(dataDirs)

    /** Agent workspace files (no agent mode on-device yet). */
    val agentWorkspace = AgentWorkspace(dataDirs)

    /** Saved Vibe Bench runs (benchmark history). */
    val benchmarkHistory = BenchmarkHistoryStore(dataDirs)

    /** Read-aloud for chat replies (Android system voice for now;
     * the local Piper engine is not wired yet — see VoiceReader). */
    val voiceReader = VoiceReader(appContext)

    /** Read-only Hugging Face Hub API client (model search + file lists). */
    val hfApi = HfApi()

    init {
        memoryGuard.start()
        thermalGovernor.start()
    }
}

class VibeLocalApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Before anything touches the bridge: tell the native engine where
        // the packaged llama-server lives (`nativeLibraryDir`, holding
        // `libllama_server.so`). The engine captures this at first start;
        // a later call cannot change a running engine. Ignored when the
        // native library failed to load (SafeBridge reports it, and the
        // app keeps working in HTTP-fallback mode).
        com.vibelocal.app.core.SafeBridge.setNativeLibraryDir(
            applicationInfo.nativeLibraryDir
        )
        container = AppContainer(this)
    }
}