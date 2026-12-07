package com.vibelocal.app.ui.models

import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ModelCandidate
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.HfApi
import com.vibelocal.app.data.HfFile
import com.vibelocal.app.data.HfModel
import com.vibelocal.app.data.HfSort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ModelsUiState(
    val models: List<ModelFile> = emptyList(),
    val downloads: List<DownloadController.DownloadState> = emptyList(),
    val searchQuery: String = "",
    val searchSort: HfSort = HfSort.DOWNLOADS,
    val searchResults: List<HfModel> = emptyList(),
    val searching: Boolean = false,
    val searchError: String? = null,
    val searchNeedsToken: Boolean = false,
    val detailRepoId: String? = null,
    val detailFiles: List<HfFile> = emptyList(),
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val detailNeedsToken: Boolean = false,
    val inspectJson: String? = null,
    val inspectError: String? = null,
    val message: String? = null,
    val remoteHost: String = "",
)

class ModelsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        ModelsUiState(remoteHost = container.prefs.remoteHost),
    )
    val state: StateFlow<ModelsUiState> = _state.asStateFlow()

    private val hf = container.hfApi

    init {
        refreshModels()
        viewModelScope.launch {
            container.downloads.states.collect { states ->
                _state.update {
                    it.copy(downloads = states.values.sortedBy { d -> d.filename.lowercase() })
                }
            }
        }
    }

    fun refreshModels() {
        _state.update { it.copy(models = container.repository.listModels()) }
    }

    // ---------------------------------------------------------------- search

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun setSearchSort(sort: HfSort) {
        _state.update { it.copy(searchSort = sort) }
        search()
    }

    fun search() {
        val query = _state.value.searchQuery.trim()
        if (query.isEmpty()) return
        _state.update { it.copy(searching = true, searchError = null, searchNeedsToken = false) }
        viewModelScope.launch {
            val result = hf.searchModels(query, _state.value.searchSort, token = hfToken())
            result.fold(
                onSuccess = { models ->
                    _state.update { it.copy(searching = false, searchResults = models) }
                },
                onFailure = { e ->
                    val needsToken = e.message == "HF_TOKEN_REQUIRED"
                    _state.update {
                        it.copy(
                            searching = false,
                            searchResults = emptyList(),
                            searchNeedsToken = needsToken,
                            searchError = if (needsToken) null else e.message,
                        )
                    }
                },
            )
        }
    }

    // ---------------------------------------------------------------- detail

    fun openDetail(repoId: String) {
        _state.update {
            it.copy(detailRepoId = repoId, detailFiles = emptyList(), detailError = null, detailNeedsToken = false, detailLoading = true)
        }
        viewModelScope.launch {
            val result = hf.modelFiles(repoId, hfToken())
            result.fold(
                onSuccess = { detail ->
                    _state.update { it.copy(detailLoading = false, detailFiles = detail.files) }
                },
                onFailure = { e ->
                    val needsToken = e.message == "HF_TOKEN_REQUIRED"
                    _state.update {
                        it.copy(
                            detailLoading = false,
                            detailNeedsToken = needsToken,
                            detailError = if (needsToken) null else e.message,
                        )
                    }
                },
            )
        }
    }

    fun closeDetail() {
        _state.update { it.copy(detailRepoId = null, detailFiles = emptyList(), detailError = null) }
    }

    // -------------------------------------------------------------- downloads

    /**
     * Starts a DownloadManager download of a GGUF file. Only public
     * https://huggingface.co/ URLs are accepted (the controller enforces
     * this); gated files therefore fail here with a plain message.
     */
    fun downloadFile(repoId: String, file: HfFile) {
        val candidate = ModelCandidate(
            modelId = repoId,
            hfRepo = repoId,
            filename = file.filename,
            quant = HfApi.quantFromFilename(file.filename),
            family = "dense",
            totalParamsB = 0.0,
            activeParamsB = 0.0,
            sizeBytes = file.sizeBytes ?: 0L,
            downloadUrl = "https://huggingface.co/$repoId/resolve/main/${file.filename}",
            estRamMb = 0L,
            fit = "ram",
            ngl = 0,
            reasons = emptyList(),
            estSpeedupVsDense7b = 0.0,
        )
        val error = container.downloads.start(candidate)
        if (error != null) {
            _state.update { it.copy(message = error) }
        } else {
            closeDetail()
        }
    }

    fun cancelDownload(filename: String) {
        container.downloads.cancel(filename)
    }

    /** Re-enqueues a failed download (same repo/file as the detail sheet). */
    fun retryDownload(filename: String) {
        val repoId = _state.value.detailRepoId ?: return
        val file = _state.value.detailFiles.firstOrNull { it.filename == filename } ?: return
        downloadFile(repoId, file)
    }

    fun clearFinishedDownloads() {
        container.downloads.clearFinished()
    }

    // ------------------------------------------------------------ local add

    /**
     * Imports a GGUF picked with the system file picker: copies the picked
     * content to a temp file, then hands it to DataDirManager (internal
     * storage or the SAF USB root). Only .gguf files are accepted.
     */
    fun importLocal(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching {
                val filename = displayNameOf(uri)
                    ?: uri.lastPathSegment?.substringAfterLast("/")?.takeIf { it.isNotBlank() }
                    ?: return@runCatching false
                if (!filename.endsWith(".gguf", ignoreCase = true)) return@runCatching false
                val temp = withContext(Dispatchers.IO) {
                    val f = File(container.appContext.cacheDir, "import-$filename")
                    container.appContext.contentResolver.openInputStream(uri)?.use { input ->
                        f.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@withContext null
                    f
                } ?: return@runCatching false
                val imported = withContext(Dispatchers.IO) {
                    container.dataDirs.importModel(temp, filename)
                }
                imported.isSuccess
            }.getOrDefault(false)
            if (ok) refreshModels()
            _state.update {
                it.copy(
                    message = if (ok) null else container.appContext.getString(R.string.models_import_failed),
                )
            }
            onDone(ok)
        }
    }

    private fun displayNameOf(uri: Uri): String? {
        return runCatching {
            container.appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                    } else {
                        null
                    }
                }
        }.getOrNull()
    }

    // -------------------------------------------------------------- inspect

    fun inspect(path: String) {
        viewModelScope.launch {
            val result = container.repository.inspectGguf(path)
            result.fold(
                onSuccess = { json ->
                    _state.update { it.copy(inspectJson = json.toString(2), inspectError = null) }
                },
                onFailure = { e ->
                    _state.update { it.copy(inspectJson = null, inspectError = e.message) }
                },
            )
        }
    }

    fun clearInspect() {
        _state.update { it.copy(inspectJson = null, inspectError = null) }
    }

    fun deleteModel(model: ModelFile) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.dataDirs.deleteModel(model.name) }
            refreshModels()
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    /**
     * Loads a local model with the defaults from Settings (GPU layers,
     * context, draft model). The memory guard still applies.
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
        viewModelScope.launch {
            val result = container.repository.loadModel(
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

    /**
     * Configures the single remote model server (URL + optional API key).
     * The engine keeps exactly one remote host: it is the HTTP fallback
     * used when the native library is unavailable. The name/timeout of a
     * per-server entry have no slot in this engine and are not stored.
     */
    fun setRemoteHost(url: String, apiKey: String?): Boolean {
        val ok = container.repository.setRemoteHost(url)
        if (!ok) {
            _state.update { it.copy(message = container.appContext.getString(R.string.models_remote_invalid_url)) }
            return false
        }
        container.repository.setRemoteToken(apiKey?.trim() ?: "")
        _state.update { it.copy(remoteHost = container.prefs.remoteHost) }
        return true
    }

    private fun hfToken(): String? = container.prefs.hfToken.takeIf { it.isNotBlank() }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                ModelsViewModel(app.container)
            }
        }
    }
}
