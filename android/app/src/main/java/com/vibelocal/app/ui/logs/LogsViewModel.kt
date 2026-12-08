package com.vibelocal.app.ui.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

enum class LogFilter { ALL, APP, CORE }

data class LogsUiState(
    val lines: List<String> = emptyList(),
    val filter: LogFilter = LogFilter.ALL,
    val following: Boolean = true,
    val error: String? = null,
)

/**
 * Logs (parity spec §2.12, route `/logs`): the app's own log lines,
 * read with `logcat -d` (on modern Android an app can only read its
 * own UID's logs without READ_LOGS, so this is the app + core log by
 * construction). Polls every 3 s like the reference; source filter
 * all / app / core; follows the tail; export shares the text.
 *
 * Filter meanings here: APP = every line from this app; CORE = lines
 * mentioning the inference core (llama-server, VibeLink, native);
 * ALL = both (identical to APP when the core runs in-process, which
 * it does — the distinction is kept for parity with the reference's
 * filter, not because two files exist).
 */
class LogsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(LogsUiState())
    val state: StateFlow<LogsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                load()
                delay(REFRESH_MS)
            }
        }
    }

    fun setFilter(filter: LogFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun setFollowing(following: Boolean) {
        _state.update { it.copy(following = following) }
    }

    fun refreshNow() {
        viewModelScope.launch { load() }
    }

    /** The visible lines after the source filter. */
    fun visibleLines(state: LogsUiState): List<String> = when (state.filter) {
        LogFilter.ALL -> state.lines
        LogFilter.APP -> state.lines
        LogFilter.CORE -> state.lines.filter { isCoreLine(it) }
    }

    private suspend fun load() {
        val result = withContext(Dispatchers.IO) { readLogcat() }
        result.fold(
            onSuccess = { lines -> _state.update { it.copy(lines = lines, error = null) } },
            onFailure = { e -> _state.update { it.copy(error = e.message) } },
        )
    }

    private fun readLogcat(): Result<List<String>> = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "500")
            .redirectErrorStream(true)
            .start()
        val lines = process.inputStream.bufferedReader().readLines()
        process.waitFor()
        lines
    }

    companion object {
        private const val REFRESH_MS = 3000L

        fun isCoreLine(line: String): Boolean {
            val lower = line.lowercase()
            return "llama" in lower || "vibelink" in lower || "vibe-local" in lower ||
                "native" in lower || "jni" in lower || "server" in lower
        }

        /** ERROR / WARN / INFO from a `logcat -v time` line, by level letter. */
        fun levelOf(line: String): LogLevel {
            // "01-01 12:00:00.000  1234  1234 E Tag: message"
            val parts = line.trim().split(Regex("\\s+"))
            val level = parts.getOrNull(4) ?: return LogLevel.INFO
            return when (level) {
                "E", "F" -> LogLevel.ERROR
                "W" -> LogLevel.WARN
                else -> LogLevel.INFO
            }
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                LogsViewModel(app.container)
            }
        }
    }
}

enum class LogLevel { INFO, WARN, ERROR }
