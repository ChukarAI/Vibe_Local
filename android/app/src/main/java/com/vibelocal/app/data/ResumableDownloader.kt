package com.vibelocal.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest

/**
 * Manual Range downloader for resuming interrupted downloads
 * (Wave F, implementing `docs/download-resume-design.md` §4).
 *
 * `DownloadManager` has no Range API — a new request restarts from
 * byte 0 — so resumed downloads go through here while fresh downloads
 * keep using `DownloadManager`. The saved plan is the only source of
 * the expected size/hash; a bare partial without a plan is never
 * resumed (the controller falls back to a fresh download).
 *
 * Rules, mirroring the reference (`modelDownloads.ts`,
 * `src-tauri/src/core/downloads/helpers.rs`):
 * * Resolve, don't re-resolve: the plan's pinned URL is used verbatim
 *   (only the current token is re-attached, via [DownloadAuth]).
 * * `206` + a matching `Content-Range` appends to the partial; a
 *   start/total mismatch is a hard error (never append onto the wrong
 *   file); `200` (Range ignored) restarts from 0; `416` counts as
 *   complete when the partial is whole, and fails when it is short
 *   (the server's file is shorter than the plan); `401`/`403` fail
 * * Read idle timeout 30 s (mirroring the reference's idle timeout):
 *   a stalled connection is dropped and re-issued from the new
 *   durable offset, max 5 attempts, then the partial is kept and the
 *   failure reported.
 * * Redirects are followed manually (max 5) so the token rule stays
 *   in force: the `Authorization` header is re-attached only when the
 *   redirect target is still a Hugging Face host (the CDN
 *   `cdn-lfs.huggingface.co` counts — `DownloadAuth` covers
 *   subdomains). This is also the device-check fix the design doc
 *   §7 anticipates if `DownloadManager` drops the header: this path
 *   controls its own redirect handling.
 * * On completion the file is SHA-256-verified against the plan
 *   before anything imports it; a mismatch deletes the file and the
 *   caller deletes the plan — a mixed-revision or truncated file must
 *   not reach the models folder.
 * * Progress events carry bytes only; stage events (connecting /
 *   retrying / stalled) are separate and never publish
 *   transferred=0/total=0.
 */
enum class ResumeStage { CONNECTING, RETRYING, STALLED }

/** A resume failure. [hashMismatch] tells the caller to delete the plan too. */
class ResumeFailed(message: String, val hashMismatch: Boolean = false) : Exception(message)

private class RetrySignal : Exception()

class ResumableDownloader(
    /**
     * Idle-read timeout per attempt (30 s in production). Exposed for
     * the standalone check harness, which stalls the server briefly
     * instead of waiting out the production timeout.
     */
    private val readTimeoutMs: Int = READ_IDLE_TIMEOUT_MS,
    /**
     * Opens the connection for a URL (default: a real
     * [HttpURLConnection]). The standalone check harness passes a
     * scripted fake here — this sandbox blocks JVM TCP outright
     * (`other_tcp` denied), so the downloader cannot be tested
     * against a live local server here; the fake exercises the same
     * Range / redirect / Content-Range / hash logic.
     */
    private val openConnection: (String) -> HttpURLConnection = {
        URL(it).openConnection() as HttpURLConnection
    },
) {

    /**
     * Resumes [planned] into [partial] (append-only; created when
     * missing). Returns the completed file on success. Progress and
     * stage callbacks run on the IO dispatcher. Cancellation is never
     * swallowed: a cancelled attempt leaves the partial + plan in
     * place for the next resume.
     */
    suspend fun download(
        planned: PlannedFile,
        partial: File,
        authHeaders: Map<String, String>,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onStage: (stage: ResumeStage, attempt: Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            Result.success(downloadInternal(planned, partial, authHeaders, onProgress, onStage))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun downloadInternal(
    planned: PlannedFile,
    partial: File,
    authHeaders: Map<String, String>,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    onStage: (stage: ResumeStage, attempt: Int) -> Unit,
): File {
        if (partial.exists() && !partial.isFile) {
            throw ResumeFailed("Partial download is not a file: ${partial.name}")
        }
        partial.parentFile?.mkdirs()
        var have = if (partial.exists()) partial.length() else 0L
        if (have > planned.size) {
            // A longer partial cannot belong to this plan (mixed
            // revision or corruption): discard it, restart from 0.
            partial.delete()
            have = 0
        }
        if (have == planned.size) {
            verifyHash(partial, planned)
            return partial
        }
        onProgress(have, planned.size)
        var lastError: Exception? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            onStage(if (attempt == 0) ResumeStage.CONNECTING else ResumeStage.RETRYING, attempt)
            have = if (partial.exists()) partial.length() else 0L
            if (have == planned.size) {
                verifyHash(partial, planned)
                return partial
            }
            try {
                have = fetchRange(planned, partial, have, authHeaders, onProgress, onStage, attempt)
            } catch (e: RetrySignal) {
                lastError = e
                continue
            } catch (e: ResumeFailed) {
                throw e
            } catch (e: SocketTimeoutException) {
                onStage(ResumeStage.STALLED, attempt)
                lastError = e
                continue
            } catch (e: Exception) {
                lastError = e
                continue
            }
            if (have >= planned.size) {
                verifyHash(partial, planned)
                return partial
            }
            // The server answered without an error but short of the
            // plan (e.g. a truncated 200): retry from the new offset.
            lastError = ResumeFailed("Download ended early at $have of ${planned.size} bytes")
        }
        throw lastError ?: ResumeFailed("Download interrupted; partial file kept")
    }

    /**
     * One Range attempt. Returns the bytes held afterwards. Throws
     * [RetrySignal] when the connection stalls mid-body (the caller
     * retries from the new offset), [ResumeFailed] for hard errors.
     */
    private fun fetchRange(
        planned: PlannedFile,
        partial: File,
        have: Long,
        authHeaders: Map<String, String>,
        onProgress: (Long, Long) -> Unit,
        onStage: (ResumeStage, Int) -> Unit,
        attempt: Int,
    ): Long {
        var url = planned.url
        var headers = authHeaders
        var redirects = 0
        while (true) {
            val conn = openConnection(url).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", "*/*")
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
                for ((name, value) in headers) setRequestProperty(name, value)
            }
            val code = try {
                conn.responseCode
            } catch (e: SocketTimeoutException) {
                conn.disconnect()
                throw RetrySignal()
            }
            when (code) {
                301, 302, 303, 307, 308 -> {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank() || ++redirects > MAX_REDIRECTS) {
                        throw ResumeFailed("Too many redirects while resuming ${planned.savePath}")
                    }
                    url = URL(URL(url), location).toString()
                    // The token rule is re-evaluated per hop: only a
                    // Hugging Face target keeps the Authorization header.
                    headers = if (DownloadAuth.isHuggingFaceUrl(url)) authHeaders else emptyMap()
                }
                206 -> {
                    val range = conn.getHeaderField("Content-Range")
                    val parsed = CONTENT_RANGE.matchEntire(range ?: "")
                    if (parsed == null) {
                        conn.disconnect()
                        throw ResumeFailed("Server sent no usable Content-Range while resuming")
                    }
                    val start = parsed.groupValues[1].toLong()
                    val total = parsed.groupValues[3].toLong()
                    if (start != have || total != planned.size) {
                        conn.disconnect()
                        throw ResumeFailed(
                            "Content-Range mismatch while resuming (got bytes $start-/${total}, " +
                                "expected start $have of ${planned.size})"
                        )
                    }
                    return streamToPartial(conn, partial, have, planned.size, onProgress, onStage, attempt)
                }
                200 -> {
                    // The server ignored Range: restart from 0 and take
                    // the full body (a 200 is a complete answer, just
                    // not a resumed one).
                    if (have > 0) {
                        partial.delete()
                    }
                    return streamToPartial(conn, partial, 0, planned.size, onProgress, onStage, attempt)
                }
                416 -> {
                    conn.disconnect()
                    // Range not satisfiable. If the partial is already
                    // complete, that is the answer; if it is short, the
                    // server's file is shorter than the plan — retrying
                    // cannot help.
                    if (partial.length() >= planned.size) partial.length()
                    else throw ResumeFailed(
                        "Server reports this revision is shorter than the saved plan (416)"
                    )
                }
                401, 403 -> {
                    conn.disconnect()
                    throw ResumeFailed(
                        "This model needs a Hugging Face token, or the token was rejected. " +
                            "The partial download was kept."
                    )
                }
                404 -> {
                    conn.disconnect()
                    throw ResumeFailed(
                        "The file moved on Hugging Face (404). The partial download was kept."
                    )
                }
                else -> {
                    conn.disconnect()
                    throw ResumeFailed("Resume failed with HTTP $code")
                }
            }
        }
    }

    /** Streams one response body onto the partial; returns the bytes held. */
    private fun streamToPartial(
        conn: HttpURLConnection,
        partial: File,
        startHave: Long,
        total: Long,
        onProgress: (Long, Long) -> Unit,
        onStage: (ResumeStage, Int) -> Unit,
        attempt: Int,
    ): Long {
        var have = startHave
        try {
            conn.inputStream.buffered().use { input ->
                FileOutputStream(partial, true).buffered().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = try {
                            input.read(buffer)
                        } catch (e: SocketTimeoutException) {
                            onStage(ResumeStage.STALLED, attempt)
                            throw RetrySignal()
                        }
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        have += n
                        onProgress(have, total)
                        if (have > total) {
                            throw ResumeFailed(
                                "Server sent more bytes than the plan ($have of $total)"
                            )
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        return have
    }

    /** SHA-256-verifies the completed file; a mismatch deletes it. */
    private fun verifyHash(partial: File, planned: PlannedFile) {
        val digest = MessageDigest.getInstance("SHA-256")
        partial.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != planned.sha256.lowercase()) {
            partial.delete()
            throw ResumeFailed(
                "Downloaded file failed its integrity check and was deleted.",
                hashMismatch = true,
            )
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_IDLE_TIMEOUT_MS = 30_000
        private const val MAX_ATTEMPTS = 5
        private const val MAX_REDIRECTS = 5
        private val CONTENT_RANGE = Regex("bytes (\\d+)-(\\d+)/(\\d+)")
    }
}
