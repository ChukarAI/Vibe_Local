package com.vibelocal.app.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.vibelocal.app.R
import com.vibelocal.app.core.ModelCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Downloads candidate models with the system DownloadManager.
 *
 * DownloadManager can only write to external/app-external locations, so files
 * land in getExternalFilesDir("vibe_downloads") first and are then moved into
 * "<dataDir>/models" (internal storage or SAF USB OTG root) by [DataDirManager].
 *
 * Security: only URLs starting with https://huggingface.co/ are accepted.
 */
class DownloadController(
    private val context: Context,
    private val dataDirs: DataDirManager,
    private val scope: CoroutineScope,
    /**
     * The configured Hugging Face token, read fresh on every download so a
     * token change applies without restart. `null` when none is set.
     * Sent only to Hugging Face hosts, per [DownloadAuth]: never leak it
     * to another host (a foreign host answers 401 to an HF token).
     */
    private val hfToken: () -> String? = { null },
    private val hfApi: HfApi = HfApi(),
) {

    enum class Status { QUEUED, RUNNING, IMPORTING, DONE, FAILED, PAUSED }

    data class DownloadState(
        val filename: String,
        val status: Status,
        /** 0..1 when the total size is known, null while indeterminate. */
        val progress: Float?,
        val message: String? = null,
        val modelPath: String? = null,
    )

    private val manager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val plans = DownloadPlanStore(dataDirs)
    private val downloader = ResumableDownloader()

    /** Interrupted downloads restored from disk (paused, with Resume). */
    private val _interrupted = MutableStateFlow<List<InterruptedDownload>>(emptyList())
    val interrupted: StateFlow<List<InterruptedDownload>> = _interrupted.asStateFlow()

    init {
        scope.launch { refreshInterrupted() }
    }

    private val activeIds = ConcurrentHashMap<String, Long>()
    private val jobs = ConcurrentHashMap<String, Job>()

    /**
     * The candidate that started each download, kept so a failed download
     * can be retried after the detail sheet that started it is closed.
     * Keyed by the sanitized filename, same as [_states].
     */
    private val meta = ConcurrentHashMap<String, ModelCandidate>()

    /**
     * Enqueues a download. Returns null on success, or a user-facing error
     * string when the request was refused.
     */
    fun start(candidate: ModelCandidate): String? {
        if (!candidate.isDownloadUrlTrusted) {
            return context.getString(R.string.download_invalid_url)
        }
        // No models folder, no download: importing at the end would
        // fail after gigabytes — refuse up front instead (drive
        // unplugged). The saved folder is kept, so replugging restores it.
        if (dataDirs.modelsFolderInfo().state == DataDirManager.ModelsFolderState.UNAVAILABLE) {
            return context.getString(R.string.models_folder_unavailable_short)
        }
        // The filename comes from the HF API (a repo sibling name) and may
        // carry a directory component; flatten it to a bare name so neither
        // the staging path nor the DownloadManager destination can escape.
        val filename = DataDirManager.sanitizeModelFilename(candidate.filename)
            ?: return context.getString(R.string.common_unknown_error)
        if (activeIds.containsKey(filename)) return null
        if (dataDirs.listModels().any { it.name == filename }) {
            return context.getString(R.string.download_already_exists)
        }
        return try {
            // Clear any stale partial file from a previous attempt.
            stagingDir().resolve(filename).delete()
            val request = DownloadManager.Request(Uri.parse(candidate.downloadUrl))
                .setTitle(filename)
                .setDescription(context.getString(R.string.app_name))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalFilesDir(context, STAGING_DIR, filename)
            // Gated models need the HF token; attach it only when the URL
            // is a Hugging Face URL (DownloadAuth.buildAuthHeaders).
            // Caveat (unverified on-device): DownloadManager follows the
            // resolve-URL redirect to the file CDN itself; whether the
            // header survives that redirect needs a device check against
            // a gated model.
            for ((name, value) in DownloadAuth.buildAuthHeaders(
                listOf(candidate.downloadUrl),
                hfToken(),
            )) {
                request.addRequestHeader(name, value)
            }
            val id = manager.enqueue(request)
            activeIds[filename] = id
            meta[filename] = candidate
            put(filename, DownloadState(filename, Status.QUEUED, 0f))
            jobs[filename] = scope.launch { poll(filename, id) }
            // Save the plan in the background: pin the repo commit and
            // the file's size/hash so a later interruption can resume
            // onto exactly this revision. A failed resolve leaves no
            // plan — resume then falls back to a fresh download.
            scope.launch { resolveAndSavePlan(candidate, filename) }
            null
        } catch (e: Exception) {
            e.message ?: context.getString(R.string.common_unknown_error)
        }
    }

    /**
     * Resolves one file for its saved plan (design doc §4 step 2).
     * Refuses to save a plan when the Hub will not pin the file —
     * a plan without a commit + hash is unverifiable.
     */
    private suspend fun resolveAndSavePlan(candidate: ModelCandidate, filename: String) {
        val resolved = hfApi.resolveFile(candidate.hfRepo, candidate.filename, hfToken())
            .getOrNull() ?: return
        val file = PlannedFile(
            url = "https://huggingface.co/${candidate.hfRepo}/resolve/${resolved.commit}/${candidate.filename}",
            savePath = filename,
            size = resolved.sizeBytes,
            sha256 = resolved.sha256,
            source = PlanSource(candidate.hfRepo, resolved.commit, candidate.filename),
            purpose = if (candidate.filename.contains("mmproj", ignoreCase = true)) "mmproj" else "model",
            resumeKey = null,
            modelId = candidate.hfRepo,
        )
        runCatching { plans.savePlan(filename, DownloadPlan(files = listOf(file))) }
    }

    /**
     * Resumes an interrupted download from its saved plan (design doc
     * §4). No plan → a fresh `DownloadManager` download when the
     * candidate is still remembered, else an honest failure. A saved
     * plan is used verbatim — never re-resolved — so the resumed bytes
     * belong to the same pinned revision. Restored downloads never
     * auto-start: this only runs from an explicit Resume action.
     */
    fun resume(filename: String) {
        if (jobs.containsKey(filename)) return // already running
        jobs[filename] = scope.launch {
            try {
                resumeInternal(filename)
            } finally {
                jobs.remove(filename)
            }
        }
    }

    private suspend fun resumeInternal(filename: String) {
        val plan = plans.loadPlan(filename)
        val file = plan?.files?.find { it.savePath == filename } ?: plan?.files?.firstOrNull()
        if (file == null) {
            // No plan: the unpinned-revision refusal applies to
            // re-resolution, so fall back to a fresh download when the
            // candidate is still remembered — never guess a revision.
            val candidate = meta[filename]
            if (candidate != null) {
                start(candidate)
            } else {
                put(
                    filename,
                    DownloadState(
                        filename, Status.FAILED, null,
                        context.getString(R.string.download_resume_no_plan),
                    ),
                )
            }
            return
        }
        put(filename, DownloadState(filename, Status.RUNNING, 0f, context.getString(R.string.download_resume_starting)))
        val partial = stagingDir().resolve(filename)
        val headers = DownloadAuth.buildAuthHeaders(listOf(file.url), hfToken())
        val result = downloader.download(
            planned = file,
            partial = partial,
            authHeaders = headers,
            onProgress = { done, total ->
                val progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
                put(filename, DownloadState(filename, Status.RUNNING, progress))
            },
            onStage = { stage, attempt ->
                val message = when (stage) {
                    ResumeStage.CONNECTING -> context.getString(R.string.download_resume_connecting)
                    ResumeStage.RETRYING -> context.getString(
                        R.string.download_resume_retrying,
                        attempt + 1, 5,
                    )
                    ResumeStage.STALLED -> context.getString(R.string.download_resume_stalled)
                }
                val current = _states.value[filename]
                put(filename, DownloadState(filename, Status.RUNNING, current?.progress, message))
            },
        )
        result.fold(
            onSuccess = { completed ->
                put(filename, DownloadState(filename, Status.IMPORTING, 1f))
                val imported = dataDirs.importModel(completed, filename)
                imported.fold(
                    onSuccess = { model ->
                        put(
                            filename,
                            DownloadState(
                                filename, Status.DONE, 1f,
                                context.getString(R.string.download_complete),
                                model.path,
                            ),
                        )
                        plans.deletePlan(filename)
                        plans.removeInterrupted(filename)
                        refreshInterrupted()
                    },
                    onFailure = { e ->
                        // A hash-verified file that is not a GGUF cannot
                        // be fixed by resuming: drop the plan, fail.
                        plans.deletePlan(filename)
                        plans.removeInterrupted(filename)
                        refreshInterrupted()
                        fail(
                            filename,
                            context.getString(R.string.download_import_failed, e.message ?: "?"),
                        )
                    },
                )
            },
            onFailure = { e ->
                val failed = e as? ResumeFailed
                if (failed?.hashMismatch == true) {
                    plans.deletePlan(filename)
                    plans.removeInterrupted(filename)
                    refreshInterrupted()
                    fail(filename, e.message ?: context.getString(R.string.common_unknown_error))
                } else {
                    // The partial + plan are kept: pause with Resume.
                    recordInterruptedFor(filename)
                    val current = _states.value[filename]
                    put(
                        filename,
                        DownloadState(
                            filename, Status.PAUSED, current?.progress,
                            e.message ?: context.getString(R.string.common_unknown_error),
                        ),
                    )
                }
            },
        )
    }

    /** Reloads the interrupted list, dropping records whose plan is gone. */
    private suspend fun refreshInterrupted() {
        val records = plans.loadInterrupted()
        val kept = mutableListOf<InterruptedDownload>()
        for (record in records) {
            if (plans.loadPlan(record.id) != null) {
                kept += record
            } else {
                plans.removeInterrupted(record.id)
            }
        }
        _interrupted.value = kept
    }

    /**
     * Writes (or refreshes) the interrupted record for a download
     * whose plan exists, from its current progress. No plan → no
     * record: a bare partial is unverifiable and never resumes.
     */
    private suspend fun recordInterruptedFor(filename: String) {
        val plan = plans.loadPlan(filename) ?: return
        val file = plan.files.find { it.savePath == filename } ?: plan.files.firstOrNull() ?: return
        val current = _states.value[filename]
        val done = ((current?.progress ?: 0f) * file.size).toLong().coerceIn(0, file.size)
        plans.recordInterrupted(
            InterruptedDownload(
                id = filename,
                name = filename,
                current = done,
                total = file.size,
                progress = if (file.size > 0) (done.toFloat() / file.size).coerceIn(0f, 1f) else 0f,
                resume = ResumeInfo(
                    modelPath = filename,
                    mmprojPath = null,
                    modelSha256 = file.sha256,
                    mmprojSha256 = null,
                    modelSize = file.size,
                    mmprojSize = null,
                ),
            ),
        )
        refreshInterrupted()
    }

    /**
     * Re-starts a failed download from the candidate remembered in [start].
     * Returns null on success, or a user-facing error string. Without this
     * the Retry button could never work: the detail sheet that held the
     * candidate is closed when a download fails.
     */
    fun retry(filename: String): String? {
        val candidate = meta[filename] ?: return context.getString(R.string.common_unknown_error)
        return start(candidate)
    }

    fun cancel(filename: String) {
        activeIds[filename]?.let { manager.remove(it) }
        jobs[filename]?.cancel()
        activeIds.remove(filename)
        jobs.remove(filename)
        scope.launch {
            // DownloadManager.remove deletes the DM partial, but the
            // plan pins the revision + hash, so resume restarts from 0
            // onto the same revision — the record keeps that alive.
            recordInterruptedFor(filename)
            if (plans.loadPlan(filename) != null) {
                val current = _states.value[filename]
                put(
                    filename,
                    DownloadState(
                        filename, Status.PAUSED, current?.progress,
                        context.getString(R.string.download_paused),
                    ),
                )
            } else {
                meta.remove(filename)
                put(filename, DownloadState(filename, Status.FAILED, null, context.getString(R.string.download_canceled)))
            }
        }
    }

    fun clearFinished() {
        _states.update { current ->
            current.filterValues { it.status == Status.RUNNING || it.status == Status.QUEUED || it.status == Status.IMPORTING }
        }
    }

    private fun stagingDir(): File =
        (context.getExternalFilesDir(STAGING_DIR) ?: File(context.filesDir, STAGING_DIR))
            .apply { mkdirs() }

    private suspend fun poll(filename: String, id: Long) {
        var terminal = false
        try {
            while (!terminal) {
                delay(POLL_INTERVAL_MS)
                val cursor = manager.query(DownloadManager.Query().setFilterById(id))
                if (cursor == null) {
                    fail(filename, "Download entry disappeared")
                    terminal = true
                    continue
                }
                cursor.use { c ->
                    if (!c.moveToFirst()) {
                        fail(filename, "Download entry disappeared")
                        terminal = true
                        return@use
                    }
                    val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val soFar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    when (status) {
                        DownloadManager.STATUS_PENDING,
                        DownloadManager.STATUS_PAUSED,
                        DownloadManager.STATUS_RUNNING,
                        -> {
                            val progress = if (total > 0) (soFar.toFloat() / total).coerceIn(0f, 1f) else null
                            put(filename, DownloadState(filename, Status.RUNNING, progress))
                        }

                        DownloadManager.STATUS_SUCCESSFUL -> {
                            terminal = true
                            put(filename, DownloadState(filename, Status.IMPORTING, 1f))
                            val staged = stagingDir().resolve(filename)
                            if (!staged.exists() || staged.length() == 0L) {
                                fail(filename, "Downloaded file is missing or empty")
                            } else {
                                val imported = dataDirs.importModel(staged, filename)
                                imported.fold(
                                    onSuccess = { model ->
                                        put(
                                            filename,
                                            DownloadState(
                                                filename, Status.DONE, 1f,
                                                context.getString(R.string.download_complete),
                                                model.path,
                                            ),
                                        )
                                        plans.deletePlan(filename)
                                        plans.removeInterrupted(filename)
                                        refreshInterrupted()
                                    },
                                    onFailure = { e ->
                                        // The file arrived but is not a
                                        // usable GGUF: no resume can fix
                                        // it — drop the plan, fail.
                                        plans.deletePlan(filename)
                                        plans.removeInterrupted(filename)
                                        refreshInterrupted()
                                        fail(
                                            filename,
                                            context.getString(R.string.download_import_failed, e.message ?: "?"),
                                        )
                                    },
                                )
                            }
                        }

                        DownloadManager.STATUS_FAILED -> {
                            terminal = true
                            val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                            val current = _states.value[filename]
                            recordInterruptedFor(filename)
                            if (plans.loadPlan(filename) != null) {
                                put(
                                    filename,
                                    DownloadState(
                                        filename, Status.PAUSED, current?.progress,
                                        context.getString(R.string.download_failed, reasonText(reason)),
                                    ),
                                )
                            } else {
                                fail(filename, context.getString(R.string.download_failed, reasonText(reason)))
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(filename, e.message ?: "Download error")
        } finally {
            activeIds.remove(filename)
            jobs.remove(filename)
        }
    }

    private fun fail(filename: String, message: String) {
        put(filename, DownloadState(filename, Status.FAILED, null, message))
    }

    private fun put(filename: String, state: DownloadState) {
        _states.update { it + (filename to state) }
    }

    private fun reasonText(reason: Int): String = when (reason) {
        DownloadManager.ERROR_FILE_ERROR -> "storage error"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "unhandled HTTP code"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "HTTP data error"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "too many redirects"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "insufficient space"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "storage not found (USB unplugged?)"
        DownloadManager.ERROR_CANNOT_RESUME -> "cannot resume"
        else -> "code $reason"
    }

    companion object {
        private const val STAGING_DIR = "vibe_downloads"
        private const val POLL_INTERVAL_MS = 500L
    }
}