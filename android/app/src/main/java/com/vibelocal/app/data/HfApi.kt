package com.vibelocal.app.data

import com.vibelocal.app.util.double
import com.vibelocal.app.util.long
import com.vibelocal.app.util.str
import com.vibelocal.app.util.stringList
import com.vibelocal.app.util.toObjectList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Minimal read-only client for the public Hugging Face Hub API
 * (HttpURLConnection + org.json, same style as [VibeHttpClient]).
 *
 * Used by the Models screen to search models and list their GGUF files.
 * An optional user token (Settings) is sent as a Bearer header so gated
 * models can be listed; without it, gated models answer 401 and are shown
 * with a "requires token" hint instead of failing the whole search.
 *
 * NOTE: this client only *lists* files. The actual download still goes
 * through [DownloadController], which can only fetch public
 * https://huggingface.co/ URLs (DownloadManager cannot carry an auth
 * header), so a gated model's files will fail to download even when they
 * list fine — the UI says so instead of pretending otherwise.
 */
enum class HfSort(val param: String) {
    DOWNLOADS("downloads"),
    LIKES("likes"),
    LAST_MODIFIED("lastModified"),
    /** Newest first (verified live against the Hub API: sort=createdAt). */
    NEWEST("createdAt"),
}

data class HfModel(
    val id: String,
    val downloads: Long,
    val likes: Int,
    val lastModified: String?,
    val pipelineTag: String?,
    val tags: List<String>,
)

data class HfFile(
    val filename: String,
    val sizeBytes: Long?,
) {
    /** True for a vision projection (mmproj) file. */
    val isMmproj: Boolean get() = filename.contains("mmproj", ignoreCase = true)
    val isGguf: Boolean get() = filename.endsWith(".gguf", ignoreCase = true)
}

data class HfModelDetail(
    val id: String,
    val files: List<HfFile>,
) {
    val ggufFiles: List<HfFile> get() = files.filter { it.isGguf && !it.isMmproj }
    val mmprojFiles: List<HfFile> get() = files.filter { it.isMmproj }
}

/** A resolved file for a saved download plan: pinned commit + size + SHA-256. */
data class ResolvedFile(
    /** 40-hex commit the download URL is pinned to. */
    val commit: String,
    val sizeBytes: Long,
    /** LFS SHA-256 (`oid`), lowercase hex. */
    val sha256: String,
)

class HfApi {

    /**
     * Resolves one repo file for a saved download plan (design doc §4
     * step 2): pins the repo's current commit, and reads the file's
     * size + LFS SHA-256 from the Hub API. A file with no LFS record
     * (not a large file) cannot be pinned and fails — a plan without a
     * hash is unverifiable, so no plan is better than a bad one.
     */
    suspend fun resolveFile(
        repoId: String,
        filename: String,
        token: String?,
    ): Result<ResolvedFile> = withContext(Dispatchers.IO) {
        val encoded = repoId.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
        val url = "$BASE/models/$encoded?blobs=true"
        get(url, token).mapCatching { parsed ->
            val obj = parsed as? JSONObject ?: JSONObject()
            parseResolveResponse(obj, filename).getOrThrow()
        }
    }

    /** Pure half of [resolveFile], for the standalone check harness. */
    internal fun parseResolveResponse(obj: JSONObject, filename: String): Result<ResolvedFile> {
        val commit = obj.optString("sha")
        if (!Regex("[0-9a-f]{40}").matches(commit)) {
            return Result.failure(IllegalStateException("Hub did not pin a model commit"))
        }
        val siblings = obj.optJSONArray("siblings") ?: JSONArray()
        for (i in 0 until siblings.length()) {
            val s = siblings.optJSONObject(i) ?: continue
            if (s.str("rfilename") != filename) continue
            val lfs = s.optJSONObject("lfs") ?: return Result.failure(
                IllegalStateException("Hub lists no checksum for $filename")
            )
            val size = lfs.optLong("size", -1)
            val oid = lfs.optString("oid")
            if (size <= 0 || !Regex("[0-9a-f]{64}").matches(oid)) {
                return Result.failure(
                    IllegalStateException("Hub lists no usable checksum for $filename")
                )
            }
            return Result.success(ResolvedFile(commit, size, oid.lowercase()))
        }
        return Result.failure(IllegalStateException("Hub lists no file named $filename"))
    }

    suspend fun searchModels(
        query: String,
        sort: HfSort,
        limit: Int = 20,
        token: String? = null,
    ): Result<List<HfModel>> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        // filter=gguf: only repos tagged GGUF are returned, so the user
        // never opens a model that has no GGUF files to download.
        val url = "$BASE/models?search=$q&filter=gguf&sort=${sort.param}&limit=$limit"
        get(url, token).mapCatching { parsed ->
            val arr = parsed as? JSONArray ?: JSONArray()
            arr.toObjectList().mapNotNull { o ->
                val id = o.str("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                HfModel(
                    id = id,
                    downloads = o.long("downloads"),
                    likes = o.optInt("likes"),
                    lastModified = o.optString("lastModified").takeIf { it.isNotBlank() },
                    pipelineTag = o.optString("pipeline_tag").takeIf { it.isNotBlank() },
                    tags = o.stringList("tags"),
                )
            }
        }
    }

    /** Lists a model's files (with sizes when the Hub reports them). */
    suspend fun modelFiles(repoId: String, token: String?): Result<HfModelDetail> =
        withContext(Dispatchers.IO) {
            val encoded = repoId.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
            val url = "$BASE/models/$encoded?blobs=true"
            get(url, token).mapCatching { parsed ->
                val obj = parsed as? JSONObject ?: JSONObject()
                val files = mutableListOf<HfFile>()
                val siblings = obj.optJSONArray("siblings") ?: JSONArray()
                for (i in 0 until siblings.length()) {
                    val s = siblings.optJSONObject(i) ?: continue
                    val name = s.str("rfilename").takeIf { it.isNotBlank() } ?: continue
                    val lfs = s.optJSONObject("lfs")
                    val size = if (lfs != null && !lfs.isNull("size")) lfs.optLong("size") else null
                    files += HfFile(name, size)
                }
                HfModelDetail(repoId, files)
            }
        }

    private fun get(url: String, token: String?): Result<Any> {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/json")
            token?.takeIf { it.isNotBlank() }?.let {
                conn.setRequestProperty("Authorization", "Bearer $it")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code == 401) {
                return Result.failure(IOException("HF_TOKEN_REQUIRED"))
            }
            if (code !in 200..299) {
                return Result.failure(IOException("HTTP $code"))
            }
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return Result.success(JSONArray())
            val parsed: Any =
                if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val BASE = "https://huggingface.co/api"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000

        /** Quant tag parsed from a GGUF filename, "" when unknown. */
        fun quantFromFilename(filename: String): String {
            val upper = filename.uppercase()
            return KNOWN_QUANTS.firstOrNull { upper.contains("-$it.") || upper.contains("_$it.") }
                ?: KNOWN_QUANTS.firstOrNull { upper.contains(it) }
                ?: ""
        }

        private val KNOWN_QUANTS = listOf(
            "Q8_0", "Q6_K", "Q5_K_M", "Q5_K_S", "Q4_K_M", "Q4_K_S",
            "Q3_K_M", "Q3_K_S", "Q2_K", "TQ2_0", "TQ1_0",
            "IQ4_XS", "IQ4_NL", "IQ3_M", "IQ2_M", "IQ1_M", "IQ1_S",
            "F16", "BF16",
        )
    }
}
