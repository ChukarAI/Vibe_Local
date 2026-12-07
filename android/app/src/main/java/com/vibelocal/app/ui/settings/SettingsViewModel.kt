package com.vibelocal.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.LanWorkerController
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.AppPrefs
import com.vibelocal.app.data.GenerationSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val defaultNgl: Int = 0,
    val defaultCtx: Int = AppPrefs.DEFAULT_CTX,
    val draftModelPath: String? = null,
    val models: List<ModelFile> = emptyList(),
    val generationPreset: GenerationSettings = GenerationSettings.DEFAULT,
    val stripThink: Boolean = true,
    val hfToken: String = "",
    val idleTimeoutSecs: Int = AppPrefs.DEFAULT_IDLE_TIMEOUT,
    val remoteHost: String = AppPrefs.DEFAULT_REMOTE_HOST,
    val remoteToken: String = "",
    val showMemoryUsage: Boolean = false,
    val lanState: LanWorkerController.LanWorkerState = LanWorkerController.LanWorkerState(),
    val dataDirPath: String = "",
    val modelsDirPath: String = "",
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            defaultNgl = container.prefs.defaultNgl,
            defaultCtx = container.prefs.defaultCtx,
            draftModelPath = container.prefs.draftModelPath,
            generationPreset = GenerationSettings.fromJsonString(container.prefs.generationPresetJson),
            stripThink = container.prefs.stripThink,
            hfToken = container.prefs.hfToken,
            idleTimeoutSecs = container.prefs.idleTimeoutSecs,
            remoteHost = container.prefs.remoteHost,
            remoteToken = container.prefs.remoteToken,
            showMemoryUsage = container.prefs.showMemoryUsage,
            dataDirPath = container.dataDirs.dataDirPath,
            modelsDirPath = container.dataDirs.modelsDirFile()?.absolutePath ?: "",
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.lanWorker.state.collect { lan ->
                _state.update { it.copy(lanState = lan) }
            }
        }
        refreshModels()
    }

    fun refreshModels() {
        _state.update { it.copy(models = container.repository.listModels()) }
    }

    // ------------------------------------------------------------ model init

    fun setDefaultNgl(value: Int) {
        val clamped = value.coerceIn(0, 999)
        container.prefs.defaultNgl = clamped
        _state.update { it.copy(defaultNgl = clamped) }
    }

    fun setDefaultCtx(value: Int) {
        val clamped = value.coerceIn(512, 131072)
        container.prefs.defaultCtx = clamped
        _state.update { it.copy(defaultCtx = clamped) }
    }

    fun setDraftModel(path: String?) {
        container.prefs.draftModelPath = path
        _state.update { it.copy(draftModelPath = path) }
    }

    // ------------------------------------------------------------- generation

    fun setStripThink(value: Boolean) {
        container.prefs.stripThink = value
        _state.update { it.copy(stripThink = value) }
    }

    fun setGenerationPreset(settings: GenerationSettings) {
        container.prefs.generationPresetJson = settings.toJson().toString()
        _state.update { it.copy(generationPreset = settings) }
    }

    // ------------------------------------------------------------------- hf

    fun setHfToken(token: String) {
        container.prefs.hfToken = token
        _state.update { it.copy(hfToken = token) }
    }

    // ------------------------------------------------------------------ idle

    fun setIdleTimeout(seconds: Int) {
        container.idleTimer.setTimeout(seconds)
        _state.update { it.copy(idleTimeoutSecs = container.prefs.idleTimeoutSecs) }
    }

    // ---------------------------------------------------------------- remote

    fun setRemoteHost(url: String): Boolean {
        val ok = container.repository.setRemoteHost(url)
        if (ok) _state.update { it.copy(remoteHost = container.prefs.remoteHost) }
        return ok
    }

    fun setRemoteToken(token: String) {
        container.repository.setRemoteToken(token)
        _state.update { it.copy(remoteToken = token) }
    }

    // ------------------------------------------------------------------ app

    fun setShowMemoryUsage(value: Boolean) {
        container.prefs.showMemoryUsage = value
        _state.update { it.copy(showMemoryUsage = value) }
    }

    // ------------------------------------------------------- local api server

    fun setLanEnabled(enabled: Boolean) {
        if (enabled) container.lanWorker.enable() else container.lanWorker.disable()
    }

    fun clearLanError() {
        container.lanWorker.clearError()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                SettingsViewModel(app.container)
            }
        }
    }
}
