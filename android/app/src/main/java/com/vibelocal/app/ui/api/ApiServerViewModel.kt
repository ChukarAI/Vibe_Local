package com.vibelocal.app.ui.api

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.LanWorkerController
import com.vibelocal.app.core.ServerStatus
import com.vibelocal.app.data.VibeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class ApiServerUiState(
    val lanState: LanWorkerController.LanWorkerState = LanWorkerController.LanWorkerState(),
    val serverStatus: ServerStatus? = null,
    val testRunning: Boolean = false,
    val testResult: String? = null,
    val testError: String? = null,
)

/**
 * Local API server (parity spec §2.9, routes `/api/`, `/api/activity`,
 * `/api/connections`, `/api/model`, `/local-api-server/logs`): the
 * OpenAI-compatible server on Vibe Local's own port 20129 (deliberate
 * difference from the reference's 1337). Start/stop goes through the
 * same LAN worker the Settings card uses; "Try a request" hits the
 * live `GET /v1/models` endpoint.
 */
class ApiServerViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ApiServerUiState())
    val state: StateFlow<ApiServerUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.lanWorker.state.collect { lan ->
                _state.update { it.copy(lanState = lan) }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val status = container.repository.status().getOrNull()
            _state.update { it.copy(serverStatus = status) }
        }
    }

    fun setLanEnabled(enabled: Boolean) {
        if (enabled) container.lanWorker.enable() else container.lanWorker.disable()
    }

    fun clearLanError() {
        container.lanWorker.clearError()
    }

    /** Sends a live GET /v1/models to the loopback server and times it. */
    fun tryRequest() {
        viewModelScope.launch {
            _state.update { it.copy(testRunning = true, testResult = null, testError = null) }
            val ensured = container.repository.ensureLocalServer()
            if (ensured.isFailure) {
                _state.update {
                    it.copy(
                        testRunning = false,
                        testError = ensured.exceptionOrNull()?.message,
                    )
                }
                return@launch
            }
            val start = System.currentTimeMillis()
            val result = container.http.getJson(VibeRepository.LOCAL_BASE, "/v1/models")
            val ms = System.currentTimeMillis() - start
            result.fold(
                onSuccess = { data ->
                    val count = (data as? JSONObject)?.optJSONArray("data")?.length() ?: 0
                    _state.update {
                        it.copy(testRunning = false, testResult = "200 OK · ${ms} ms · $count model(s)")
                    }
                },
                onFailure = { e ->
                    _state.update { it.copy(testRunning = false, testError = e.message) }
                },
            )
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                ApiServerViewModel(app.container)
            }
        }
    }
}

enum class ApiTab { OVERVIEW, ACTIVITY, CONNECTIONS, MODEL, LOGS }
