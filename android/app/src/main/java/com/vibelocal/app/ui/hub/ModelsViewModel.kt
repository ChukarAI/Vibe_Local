package com.vibelocal.app.ui.hub

import android.app.ActivityManager
import android.content.Context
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
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.HfApi
import com.vibelocal.app.data.HfFile
import com.vibelocal.app.data.HfModel
import com.vibelocal.app.data.HfSort
import com.vibelocal.app.ui.onboarding.MobileCatalogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ModelsUiState(
    val models: List<ModelFile> = emptyList(),
    /** Current models folder: path, where it came from, usable or not. */
    val folderInfo: DataDirManager.ModelsFolderInfo? = null,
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
    val remoteToken: String = "",
    /** A local import that found a model with the same name already. */
    val importConflict: ImportConflict? = null,
    /** Curated-catalog search text (local filter, no network). */
    val catalogQuery: String = "",
    /** Hide catalog entries that need more RAM than the phone has free. */
    val catalogFitOnly: Boolean = false,
    /** Free RAM in MB, read from ActivityManager (the fit check input). */
    val freeRamMb: Long = 0L,
    /** "Load a model from a file…" status: message + 0..1 copy progress,
     * null when idle. Shown while a USB/SD file loads or copies. */
    val fileLoadMessage: String? = null,
    val fileLoadProgress: Float? = null,
)

/** A picked file whose name collides with an existing model. */
data class ImportConflict(val uri: Uri, val filename: String)

enum class ImportChoice { REPLACE, KEEP_BOTH, CANCEL }

class ModelsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        ModelsUiState(
            remoteHost = container.prefs.remoteHost,
            folderInfo = container.dataDirs.modelsFolderInfo(),
        ),
    )
    val state: StateFlow<ModelsUiState> = _state.asStateFlow()

    private val hf = container.hfApi

    /** The in-flight search / detail request; a new one cancels the old so
     *  a slow earlier response can never overwrite fresher results. */
    private var searchJob: Job? = null
    private var detailJob: Job? = null

    init {
        refreshModels()
        refreshFreeRam()
        viewModelScope.launch {
            container.downloads.states.collect { states ->
                _state.update {
                    it.copy(downloads = states.values.sortedBy { d -> d.filename.lowercase() })
                }
            }
        }
    }

    /** Free RAM for the catalog fit check (spec §2.3 "Only show models
     * that fit"). Read on entry and on refresh; a download does not
     * change it, but a model load does. */
    fun refreshFreeRam() {
        val am = container.appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        _state.update { it.copy(freeRamMb = info.availMem / (1024L * 1024L)) }
    }

    fun setCatalogQuery(query: String) {
        _state.update { it.copy(catalogQuery = query) }
    }

    fun setCatalogFitOnly(fitOnly: Boolean) {
        _state.update { it.copy(catalogFitOnly = fitOnly) }
    }

    /** True when the catalog entry's estimated RAM need fits in free RAM. */
    fun entryFits(entry: MobileCatalogEntry): Boolean =
        entry.toCandidate().estRamMb <= _state.value.freeRamMb

    /**
     * Downloads a curated-catalog entry (and its mmproj when
     * [withVision] and one exists). The candidate URL is the Hugging
     * Face resolve URL for the catalog file, so the DownloadController's
     * https://huggingface.co/ trust check passes.
     */
    fun downloadCatalogEntry(entry: MobileCatalogEntry, withVision: Boolean) {
        val error = container.downloads.start(entry.toCandidate())
        if (error != null) {
            _state.update { it.copy(message = error) }
            return
        }
        if (withVision) {
            entry.toMmprojCandidate()?.let { mmproj ->
                container.downloads.start(mmproj)
            }
        }
    }

    fun refreshModels() {
        // Re-read the remote host/token too: they can change in the
        // Settings screen or in this screen's remote-server dialog while
        // this ViewModel lives. The folder is re-resolved as well: the
        // permission can change in system Settings and a drive can be
        // unplugged at any time — and a .gguf dropped into the folder
        // by hand appears here, because listModels() re-reads the
        // folder on every call.
        _state.update {
            it.copy(
                models = container.repository.listModels(),
                folderInfo = container.dataDirs.modelsFolderInfo(),
                remoteHost = container.prefs.remoteHost,
                remoteToken = container.prefs.remoteToken,
            )
        }
    }

    /** Persists a folder picked with the SAF folder picker. */
    fun useModelsFolder(uri: Uri) {
        val ok = container.dataDirs.useModelsFolder(uri)
        refreshModels()
        if (!ok) {
            _state.update {
                it.copy(message = container.appContext.getString(R.string.models_folder_pick_failed))
            }
        }
    }

    /** Drops the custom models folder; the default precedence applies. */
    fun clearModelsFolder() {
        container.dataDirs.clearModelsFolder()
        refreshModels()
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
        val sort = _state.value.searchSort
        _state.update { it.copy(searching = true, searchError = null, searchNeedsToken = false) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val result = hf.searchModels(query, sort, token = hfToken())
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
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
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
            // The HF API file list reports the real file size, so a
            // known size is measured, not a bits-per-weight estimate
            // (Wave G). An unknown size (null) is not measured either.
            sizeBytes = file.sizeBytes ?: 0L,
            downloadUrl = "https://huggingface.co/$repoId/resolve/main/${file.filename}",
            estRamMb = 0L,
            fit = "ram",
            ngl = 0,
            reasons = emptyList(),
            estSpeedupVsDense7b = 0.0,
            sizeSource = if (file.sizeBytes != null) "measured" else "estimated",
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

    /**
     * Pause: stops the system download but keeps the pinned plan,
     * so Resume restarts the same revision (the existing
     * interrupted-download mechanism — DownloadManager has no true
     * byte-level pause, and this does not pretend otherwise).
     */
    fun pauseDownload(filename: String) {
        container.downloads.cancel(filename)
    }

    /**
     * Re-enqueues a failed download. The candidate lives in the
     * [DownloadController] (the detail sheet that started it is closed by
     * the time a download fails), so this works from the downloads list.
     */
    fun retryDownload(filename: String) {
        val error = container.downloads.retry(filename)
        if (error != null) {
            _state.update { it.copy(message = error) }
        }
    }

    fun resumeDownload(filename: String) {
        container.downloads.resume(filename)
    }

    fun clearFinishedDownloads() {
        container.downloads.clearFinished()
    }

    // ------------------------------------------------------------ local add

    /**
     * Imports a GGUF picked with the system file picker: copies the picked
     * content to a temp file, then hands it to DataDirManager (internal
     * storage or the SAF USB root). Only .gguf files are accepted; the
     * manager also verifies the GGUF magic header. The temp file is
     * deleted in all cases (success or failure).
     *
     * When a model with the same name already exists, nothing is
     * overwritten: the screen shows a Replace / Keep both / Cancel
     * dialog and the import continues in [resolveImportConflict].
     */
    fun importLocal(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val rawName = displayNameOf(uri)
                ?: uri.lastPathSegment?.substringAfterLast("/")?.takeIf { it.isNotBlank() }
            val filename = rawName
                ?.takeIf { it.endsWith(".gguf", ignoreCase = true) }
                ?.let { DataDirManager.sanitizeModelFilename(it) }
            if (filename == null) {
                _state.update {
                    it.copy(message = container.appContext.getString(R.string.models_import_failed))
                }
                onDone(false)
                return@launch
            }
            if (container.repository.listModels().any { it.name.equals(filename, ignoreCase = true) }) {
                _state.update { it.copy(importConflict = ImportConflict(uri, filename)) }
                return@launch // onDone is called by resolveImportConflict
            }
            val failureReason = doImport(uri, filename)
            val ok = failureReason == null
            if (ok) refreshModels()
            _state.update { it.copy(message = if (ok) null else failureReason) }
            onDone(ok)
        }
    }

    /** Continues a conflicted import with the user's choice. */
    fun resolveImportConflict(choice: ImportChoice, onDone: (Boolean) -> Unit) {
        val conflict = _state.value.importConflict ?: run { onDone(false); return }
        _state.update { it.copy(importConflict = null) }
        if (choice == ImportChoice.CANCEL) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            val filename = when (choice) {
                ImportChoice.REPLACE -> conflict.filename
                ImportChoice.KEEP_BOTH -> {
                    // name_1.gguf, name_2.gguf, ... until the name is free.
                    val base = conflict.filename.substringBeforeLast(".")
                    var n = 1
                    var candidate: String
                    do {
                        candidate = "${base}_$n.gguf"
                        n++
                    } while (container.repository.listModels().any {
                        it.name.equals(candidate, ignoreCase = true)
                    })
                    candidate
                }
                ImportChoice.CANCEL -> conflict.filename // unreachable
            }
            val failureReason = doImport(conflict.uri, filename)
            val ok = failureReason == null
            if (ok) refreshModels()
            _state.update { it.copy(message = if (ok) null else failureReason) }
            onDone(ok)
        }
    }

    /**
     * Copies the picked content to a temp file and imports it. Returns
     * null on success, or the failure reason. The temp file is deleted
     * in all cases. When [onProgress] is given, the copy reports 0..1
     * (null while the size is unknown) — used by load-from-file so a
     * multi-gigabyte copy is never silent.
     */
    private suspend fun doImport(
        uri: Uri,
        filename: String,
        onProgress: ((Float?) -> Unit)? = null,
    ): String? {
        var temp: File? = null
        var failureReason: String? = null
        val ok = runCatching {
            temp = withContext(Dispatchers.IO) {
                val f = File(container.appContext.cacheDir, "import-$filename")
                val total = sizeOf(uri)
                container.appContext.contentResolver.openInputStream(uri)?.use { input ->
                    f.outputStream().use { output ->
                        if (onProgress == null) {
                            input.copyTo(output)
                        } else {
                            val buffer = ByteArray(256 * 1024)
                            var done = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                done += n
                                if (total != null && total > 0) {
                                    onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                            onProgress(1f)
                        }
                    }
                } ?: return@withContext null
                f
            } ?: return@runCatching false
            val imported = withContext(Dispatchers.IO) {
                container.dataDirs.importModel(temp!!, filename)
            }
            imported.exceptionOrNull()?.let { failureReason = it.message }
            imported.isSuccess
        }.getOrDefault(false)
        withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
        return if (ok) null else failureReason
            ?: container.appContext.getString(R.string.models_import_failed)
    }

    /** Size of a picked file, when the provider reports one. */
    private fun sizeOf(uri: Uri): Long? {
        return runCatching {
            container.appContext.contentResolver.query(
                uri, arrayOf(OpenableColumns.SIZE), null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE))
                        .takeIf { it > 0 }
                } else {
                    null
                }
            }
        }.getOrNull()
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
        loadModelAt(path, model.sizeBytes, onDone)
    }

    /**
     * Loads a .gguf picked with the system file picker — "Load a model
     * from a file…". Three cases, always stated honestly in the UI:
     *  - already in the models folder: load that copy, no re-copy;
     *  - a plain filesystem path exists (file://, or an external-storage
     *    document whose id parses to a volume path — USB drive, SD card,
     *    shared storage): load DIRECTLY from that path, no copy;
     *  - no plain path (content URI from another provider): copy it
     *    into the models folder first, WITH visible progress
     *    ("Copying model to device…"), then load the copy. Never
     *    silently copy gigabytes, never claim direct loading when a
     *    copy happened.
     */
    fun loadFromFile(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val rawName = displayNameOf(uri)
                ?: uri.lastPathSegment?.substringAfterLast("/")?.takeIf { it.isNotBlank() }
            val filename = rawName
                ?.takeIf { it.endsWith(".gguf", ignoreCase = true) }
                ?.let { DataDirManager.sanitizeModelFilename(it) }
            if (filename == null) {
                _state.update {
                    it.copy(message = container.appContext.getString(R.string.models_import_failed))
                }
                onDone(false)
                return@launch
            }
            container.repository.listModels()
                .firstOrNull { it.name.equals(filename, ignoreCase = true) }
                ?.let { existing ->
                    _state.update {
                        it.copy(fileLoadMessage = container.appContext.getString(R.string.models_load_already_here))
                    }
                    loadModelAt(existing.path, existing.sizeBytes) { ok ->
                        _state.update { it.copy(fileLoadMessage = null, fileLoadProgress = null) }
                        onDone(ok)
                    }
                    return@launch
                }
            val directPath = DataDirManager.resolvePickedFilePath(uri)
            if (directPath != null) {
                val size = File(directPath).length()
                _state.update {
                    it.copy(
                        fileLoadMessage = container.appContext.getString(
                            R.string.models_load_direct,
                            DataDirManager.friendlyPath(directPath),
                        ),
                    )
                }
                loadModelAt(directPath, size) { ok ->
                    _state.update { it.copy(fileLoadMessage = null, fileLoadProgress = null) }
                    onDone(ok)
                }
                return@launch
            }
            _state.update {
                it.copy(
                    fileLoadMessage = container.appContext.getString(R.string.models_load_copying),
                    // Null until the first chunk reports a real fraction:
                    // the screen shows a spinner, not a stuck 0% bar,
                    // when the provider reports no size.
                    fileLoadProgress = null,
                )
            }
            val failureReason = doImport(uri, filename) { progress ->
                _state.update { it.copy(fileLoadProgress = progress) }
            }
            if (failureReason != null) {
                _state.update {
                    it.copy(fileLoadMessage = null, fileLoadProgress = null, message = failureReason)
                }
                onDone(false)
                return@launch
            }
            refreshModels()
            val imported = _state.value.models
                .firstOrNull { it.name.equals(filename, ignoreCase = true) }
            if (imported == null) {
                _state.update {
                    it.copy(
                        fileLoadMessage = null,
                        fileLoadProgress = null,
                        message = container.appContext.getString(R.string.models_load_copy_failed),
                    )
                }
                onDone(false)
                return@launch
            }
            loadModelAt(imported.path, imported.sizeBytes) { ok ->
                _state.update { it.copy(fileLoadMessage = null, fileLoadProgress = null) }
                onDone(ok)
            }
        }
    }

    /**
     * Loads the model at [path] with the defaults from Settings. The
     * memory and thermal guards apply to every load, including files
     * loaded directly from a USB drive or SD card. [sizeBytes] is the
     * file's size (the memory guard's input) — the caller reads it
     * from the file, since an external file is not in the models list.
     */
    private fun loadModelAt(path: String, sizeBytes: Long, onDone: (Boolean) -> Unit) {
        if (!container.memoryGuard.canLoadModel(sizeBytes)) {
            _state.update {
                it.copy(
                    message = container.appContext.getString(
                        R.string.chat_load_blocked_memory,
                        container.memoryGuard.state.value.availMb,
                        sizeBytes / (1024L * 1024L),
                    ),
                )
            }
            onDone(false)
            return
        }
        // Guard #2, same as ChatViewModel.loadSelected: don't load while
        // the thermal governor has inference paused.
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
        _state.update {
            it.copy(
                remoteHost = container.prefs.remoteHost,
                remoteToken = container.prefs.remoteToken,
            )
        }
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
