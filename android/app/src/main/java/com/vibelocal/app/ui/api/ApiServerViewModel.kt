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

/** Token usage attached to a chat-completion entry by the server's usage hook. */
data class ApiUsage(
    val promptTokens: Long,
    val completionTokens: Long,
    val totalTokens: Long,
    /** Generation speed in tokens/second. */
    val tokPerSec: Double,
    /** Prompt-processing speed in tokens/second; 0.0 when unmeasured. */
    val promptTokPerSec: Double,
) {
    companion object {
        fun fromJson(o: JSONObject): ApiUsage = ApiUsage(
            promptTokens = o.optLong("prompt_tokens"),
            completionTokens = o.optLong("completion_tokens"),
            totalTokens = o.optLong("total_tokens"),
            tokPerSec = o.optDouble("tok_per_sec"),
            promptTokPerSec = o.optDouble("prompt_tok_per_sec"),
        )
    }
}

/** One recorded request in the Vibe-Link activity log (`GET /api/activity`). */
data class ApiActivityEntry(
    val id: Long,
    val startedUnixMs: Long,
    val method: String,
    val path: String,
    /** HTTP status once finished; null while the request is in flight. */
    val status: Int?,
    /** Handler time in ms; null while in flight. */
    val durationMs: Long?,
    /** Token usage for chat completions; null for other routes / in flight. */
    val usage: ApiUsage?,
) {
    companion object {
        fun fromJson(o: JSONObject): ApiActivityEntry = ApiActivityEntry(
            id = o.optLong("id"),
            startedUnixMs = o.optLong("started_unix_ms"),
            method = o.optString("method"),
            path = o.optString("path"),
            status = if (o.isNull("status")) null else o.optInt("status"),
            durationMs = if (o.isNull("duration_ms")) null else o.optLong("duration_ms"),
            usage = o.optJSONObject("usage")?.let { ApiUsage.fromJson(it) },
        )
    }
}

/** The `GET /api/activity` payload: live counters + the request log. */
data class ApiActivityState(
    val inFlight: Int = 0,
    val requests: Long = 0,
    val completed: Long = 0,
    val errors: Long = 0,
    /** Mean handler time of the finished entries kept; null when none. */
    val avgLatencyMs: Long? = null,
    /** In-flight entries first, then finished entries, newest first. */
    val entries: List<ApiActivityEntry> = emptyList(),
) {
    companion object {
        fun fromJson(o: JSONObject): ApiActivityState {
            val entries = mutableListOf<ApiActivityEntry>()
            o.optJSONArray("in_flight_entries")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { entries += ApiActivityEntry.fromJson(it) }
                }
            }
            o.optJSONArray("entries")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { entries += ApiActivityEntry.fromJson(it) }
                }
            }
            return ApiActivityState(
                inFlight = o.optInt("in_flight"),
                requests = o.optLong("requests"),
                completed = o.optLong("completed"),
                errors = o.optLong("errors"),
                avgLatencyMs = if (o.isNull("avg_latency_ms")) null else o.optLong("avg_latency_ms"),
                entries = entries,
            )
        }
    }
}

data class ApiServerUiState(
    val lanState: LanWorkerController.LanWorkerState = LanWorkerController.LanWorkerState(),
    val serverStatus: ServerStatus? = null,
    val activity: ApiActivityState? = null,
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
        refreshActivity()
    }

    /**
     * Reads `GET /api/activity` when the loopback server is up. The
     * server is NOT started for this read: when it is stopped the tab
     * shows the honest empty state instead.
     */
    fun refreshActivity() {
        viewModelScope.launch {
            val status = container.repository.status().getOrNull()
            if (status == null || !status.ok || status.port <= 0) return@launch
            val result = container.http.getJson(VibeRepository.LOCAL_BASE, "/api/activity")
            result.fold(
                onSuccess = { data ->
                    (data as? JSONObject)?.let { json ->
                        _state.update { it.copy(activity = ApiActivityState.fromJson(json)) }
                    }
                },
                onFailure = { /* server went away; keep the previous state */ },
            )
        }
    }

    /** Clears the server-side log (`POST /api/activity/clear`). */
    fun clearActivity() {
        viewModelScope.launch {
            container.http.postJson(
                VibeRepository.LOCAL_BASE,
                "/api/activity/clear",
                JSONObject(),
            ).onSuccess { refreshActivity() }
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
