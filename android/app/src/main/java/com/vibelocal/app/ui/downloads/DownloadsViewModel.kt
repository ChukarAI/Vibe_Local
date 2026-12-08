package com.vibelocal.app.ui.downloads

import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.InterruptedDownload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DownloadsFilter { ALL, LOCAL, ACTIVE }

data class DownloadsUiState(
    val models: List<ModelFile> = emptyList(),
    val downloads: List<DownloadController.DownloadState> = emptyList(),
    /** Interrupted downloads restored from disk (paused, with Resume). */
    val interrupted: List<InterruptedDownload> = emptyList(),
    val searchQuery: String = "",
    val filter: DownloadsFilter = DownloadsFilter.ALL,
    /** Total bytes of the data partition (StatFs). */
    val totalBytes: Long = 0L,
    /** Free bytes of the data partition (StatFs). */
    val freeBytes: Long = 0L,
    val message: String? = null,
)

/**
 * Downloads (parity spec §2.6): an INSTALLED-INVENTORY page, not a live
 * progress list — live progress lives in the download panel (Hub rows
 * + the system DownloadManager notification). Storage summary, search,
 * category filter, per-item Load / Delete / Copy model ID.
 */
class DownloadsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(DownloadsUiState())
    val state: StateFlow<DownloadsUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            container.downloads.states.collect { states ->
                _state.update {
                    it.copy(downloads = states.values.sortedBy { d -> d.filename.lowercase() })
                }
            }
        }
        viewModelScope.launch {
            container.downloads.interrupted.collect { interrupted ->
                _state.update { it.copy(interrupted = interrupted) }
            }
        }
    }

    fun refresh() {
        val stat = runCatching { StatFs(container.dataDirs.dataDirPath) }.getOrNull()
        _state.update {
            it.copy(
                models = container.repository.listModels(),
                totalBytes = stat?.let { s -> s.blockCountLong * s.blockSizeLong } ?: 0L,
                freeBytes = stat?.let { s -> s.availableBlocksLong * s.blockSizeLong } ?: 0L,
            )
        }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun setFilter(filter: DownloadsFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun cancelDownload(filename: String) {
        container.downloads.cancel(filename)
    }

    fun retryDownload(filename: String) {
        val error = container.downloads.retry(filename)
        if (error != null) _state.update { it.copy(message = error) }
    }

    fun resumeDownload(filename: String) {
        container.downloads.resume(filename)
    }

    fun clearFinishedDownloads() {
        container.downloads.clearFinished()
    }

    /** True while a download for this model is queued or running. */
    fun isDownloading(name: String): Boolean =
        _state.value.downloads.any {
            it.filename == name &&
                (it.status == DownloadController.Status.QUEUED ||
                    it.status == DownloadController.Status.RUNNING ||
                    it.status == DownloadController.Status.IMPORTING)
        }

    fun deleteModel(model: ModelFile) {
        viewModelScope.launch {
            runCatching { container.dataDirs.deleteModel(model.name) }
            refresh()
            _state.update {
                it.copy(
                    message = container.appContext.getString(R.string.downloads_removed, model.name),
                )
            }
        }
    }

    /**
     * Loads a local model with the defaults from Settings. Same guards
     * as Hub/Chat: memory guard, then the thermal governor.
     */
    fun loadModel(path: String, onDone: (Boolean) -> Unit) {
        val model = _state.value.models.firstOrNull { it.path == path }
        if (model == null) {
            onDone(false)
            return
        }
        if (!container.memoryGuard.canLoadModel(model.sizeBytes)) {
            _state.update {
                it.copy(
                    message = container.appContext.getString(
                        R.string.chat_load_blocked_memory,
                        container.memoryGuard.state.value.availMb,
                        model.sizeBytes / (1024L * 1024L),
                    ),
                )
            }
            onDone(false)
            return
        }
        if (container.thermalGovernor.state.value.inferencePaused) {
            _state.update {
                it.copy(message = container.appContext.getString(R.string.chat_paused_thermal))
            }
            onDone(false)
            return
        }
        viewModelScope.launch {
            val result = container.repository.loadModelWithDefaults(
                path,
                backend = null,
                ngl = container.prefs.defaultNgl,
                ctx = container.prefs.defaultCtx,
                draftModelPath = container.prefs.draftModelPath,
                mmprojPath = null,
                embedding = false,
            )
            result.fold(
                onSuccess = {
                    container.idleTimer.arm()
                    container.idleTimer.touch()
                    container.prefs.lastLoadedModelPath = path
                    onDone(true)
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            message = container.appContext.getString(
                                R.string.chat_load_failed,
                                e.message ?: "?",
                            ),
                        )
                    }
                    onDone(false)
                },
            )
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                DownloadsViewModel(app.container)
            }
        }
    }
}
