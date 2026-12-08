package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Saved download plans + interrupted-download records (Wave F,
 * implementing `docs/download-resume-design.md` §2–§3).
 *
 * A plan is the reference's `{version: 1, files: [...]}` for one
 * download id (the sanitized filename), stored as one JSON file per
 * id under `<dataDir>/download_plans/<id>.json` — the file analogue
 * of the reference's localStorage key
 * `vibe_local_model_download_plan_v1:<id>` (renamed Wave I from the
 * reference's `atomic_model_download_plan_v1:<id>`; the key string
 * itself is only ever named in this comment — Android storage is
 * file-based, so no stored data is keyed by it and there is nothing
 * to migrate: plans written by a debug build keep working as-is).
 * It keeps ONLY `url, save_path,
 * size, sha256, source, purpose, resume_key, model_id` per file — no
 * headers, tokens or proxy credentials; the token is read fresh from
 * `AppPrefs` on every attempt.
 *
 * Interrupted records live in one JSON file,
 * `<dataDir>/interrupted_downloads.json`, mirroring the reference's
 * relaunch list: restored downloads come back paused with a Resume
 * action, never auto-started.
 *
 * Both stores validate strictly on read, mirroring the reference's
 * `readDownloadPlan`: version must be 1, `files` non-empty,
 * sizes positive integers, sha256 a 64-hex string, HF items fully
 * planned (url + size + sha256 + a pinned 40-hex commit revision).
 * Anything else is discarded and treated as "no plan" — never
 * repaired in place. A record with no resume info is dropped on
 * read, and progress is clamped to 0..1.
 */
data class PlanSource(val repo: String, val revision: String, val path: String)

/** One file in a saved download plan (the reference's kept fields). */
data class PlannedFile(
    /** Pinned resolve URL: https://huggingface.co/<repo>/resolve/<40-hex commit>/<path>. */
    val url: String,
    /** Filename inside the staging dir. */
    val savePath: String,
    /** Expected total bytes, > 0. */
    val size: Long,
    /** Expected lowercase hex SHA-256. */
    val sha256: String,
    val source: PlanSource,
    /** "model" | "mmproj". */
    val purpose: String,
    val resumeKey: String?,
    /** Repo id, e.g. "Qwen/Qwen3-0.6B-GGUF". */
    val modelId: String,
)

/** The saved plan for one download id. */
data class DownloadPlan(val version: Int = 1, val files: List<PlannedFile>)

/** The relaunch record for one interrupted download. */
data class InterruptedDownload(
    val id: String,
    val name: String,
    val current: Long,
    val total: Long,
    /** 0..1, clamped. */
    val progress: Float,
    val resume: ResumeInfo?,
)

data class ResumeInfo(
    val modelPath: String,
    val mmprojPath: String?,
    val modelSha256: String?,
    val mmprojSha256: String?,
    val modelSize: Long?,
    val mmprojSize: Long?,
)

class DownloadPlanStore(private val dataDirs: DataDirManager) {

    private fun plansDir(): File =
        File(dataDirs.dataDirPath, "download_plans").apply { mkdirs() }

    private fun interruptedFile(): File =
        File(dataDirs.dataDirPath, "interrupted_downloads.json")

    /** Plan file for a download id, or null when the id is not already a safe bare filename. */
    internal fun planFile(id: String): File? {
        val safe = DataDirManager.sanitizeModelFilename(id) ?: return null
        // Sanitizing must be a no-op: a traversal id ("../x") would
        // otherwise silently collide with the bare file's plan.
        if (safe != id) return null
        return File(plansDir(), "$safe.json")
    }

    suspend fun savePlan(id: String, plan: DownloadPlan) = withContext(Dispatchers.IO) {
        val f = planFile(id)
            ?: throw IllegalArgumentException("Unsafe download plan id: $id")
        f.writeText(planToJson(plan).toString())
    }

    suspend fun loadPlan(id: String): DownloadPlan? = withContext(Dispatchers.IO) {
        val f = planFile(id) ?: return@withContext null
        if (!f.isFile) return@withContext null
        runCatching { readDownloadPlan(JSONObject(f.readText())) }.getOrNull()
    }

    suspend fun deletePlan(id: String) = withContext(Dispatchers.IO) {
        planFile(id)?.delete()
    }

    suspend fun loadInterrupted(): List<InterruptedDownload> = withContext(Dispatchers.IO) {
        val f = interruptedFile()
        if (!f.isFile) return@withContext emptyList()
        runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("interrupted") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> parseInterrupted(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun saveInterrupted(records: List<InterruptedDownload>) =
        withContext(Dispatchers.IO) {
            val arr = JSONArray()
            for (r in records) {
                if (r.resume == null) continue // no resume info: not restorable
                arr.put(interruptedToJson(r))
            }
            interruptedFile().writeText(JSONObject().put("interrupted", arr).toString())
        }

    /** Upserts one record (by id), keeping the list newest-first. */
    suspend fun recordInterrupted(record: InterruptedDownload) {
        val kept = loadInterrupted().filter { it.id != record.id }
        saveInterrupted(listOf(record) + kept)
    }

    suspend fun removeInterrupted(id: String) {
        saveInterrupted(loadInterrupted().filter { it.id != id })
    }

    // -- JSON ----------------------------------------------------------------

    internal fun planToJson(plan: DownloadPlan): JSONObject {
        val files = JSONArray()
        for (f in plan.files) {
            val obj = JSONObject()
                .put("url", f.url)
                .put("save_path", f.savePath)
                .put("size", f.size)
                .put("sha256", f.sha256)
                .put(
                    "source",
                    JSONObject()
                        .put("repo", f.source.repo)
                        .put("revision", f.source.revision)
                        .put("path", f.source.path),
                )
                .put("purpose", f.purpose)
                .put("model_id", f.modelId)
            if (f.resumeKey != null) obj.put("resume_key", f.resumeKey)
            files.put(obj)
        }
        return JSONObject().put("version", plan.version).put("files", files)
    }

    /**
     * Strict parse (mirrors `readDownloadPlan`): any deviation
     * returns null — the caller treats it as "no plan".
     */
    internal fun readDownloadPlan(o: JSONObject?): DownloadPlan? {
        if (o == null) return null
        if (o.optInt("version", -1) != 1) return null
        val arr = o.optJSONArray("files") ?: return null
        if (arr.length() == 0) return null
        val files = mutableListOf<PlannedFile>()
        for (i in 0 until arr.length()) {
            files += parsePlannedFile(arr.optJSONObject(i)) ?: return null
        }
        return DownloadPlan(version = 1, files = files)
    }

    private fun parsePlannedFile(o: JSONObject?): PlannedFile? {
        if (o == null) return null
        val url = o.optString("url").takeIf { it.isNotBlank() } ?: return null
        if (!DownloadAuth.isHuggingFaceUrl(url)) return null
        val savePath = o.optString("save_path").takeIf { it.isNotBlank() } ?: return null
        if (savePath.contains('/') || savePath.contains('\\')) return null
        val size = o.optLong("size", -1)
        if (size <= 0) return null
        val sha256 = o.optString("sha256")
        if (!SHA256_HEX.matches(sha256)) return null
        val source = o.optJSONObject("source") ?: return null
        val repo = source.optString("repo").takeIf { it.isNotBlank() } ?: return null
        val revision = source.optString("revision")
        if (!PINNED_REVISION.matches(revision)) return null
        val path = source.optString("path").takeIf { it.isNotBlank() } ?: return null
        // The URL itself must be the pinned form — a plan whose URL
        // points at `resolve/main/...` while `source.revision` is
        // pinned would resume onto a moving revision.
        val pinned = PINNED_URL.matchEntire(url) ?: return null
        if (pinned.groupValues[1] != repo ||
            pinned.groupValues[2] != revision ||
            pinned.groupValues[3] != path
        ) return null
        val purpose = o.optString("purpose").takeIf { it.isNotBlank() } ?: return null
        val modelId = o.optString("model_id").takeIf { it.isNotBlank() } ?: return null
        return PlannedFile(
            url = url,
            savePath = savePath,
            size = size,
            sha256 = sha256.lowercase(),
            source = PlanSource(repo, revision, path),
            purpose = purpose,
            resumeKey = if (o.isNull("resume_key")) null else o.optString("resume_key"),
            modelId = modelId,
        )
    }

    private fun interruptedToJson(r: InterruptedDownload): JSONObject {
        val resume = r.resume!!
        val resumeObj = JSONObject().put("modelPath", resume.modelPath)
        if (resume.mmprojPath != null) resumeObj.put("mmprojPath", resume.mmprojPath)
        if (resume.modelSha256 != null) resumeObj.put("modelSha256", resume.modelSha256)
        if (resume.mmprojSha256 != null) resumeObj.put("mmprojSha256", resume.mmprojSha256)
        if (resume.modelSize != null) resumeObj.put("modelSize", resume.modelSize)
        if (resume.mmprojSize != null) resumeObj.put("mmprojSize", resume.mmprojSize)
        return JSONObject()
            .put("id", r.id)
            .put("name", r.name)
            .put("current", r.current)
            .put("total", r.total)
            .put("progress", r.progress.toDouble())
            .put("resume", resumeObj)
    }

    /** Malformed records and records with no resume info are dropped; progress is clamped. */
    internal fun parseInterrupted(o: JSONObject?): InterruptedDownload? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
        val resumeObj = o.optJSONObject("resume") ?: return null
        val modelPath = resumeObj.optString("modelPath").takeIf { it.isNotBlank() } ?: return null
        val current = o.optLong("current", 0).coerceAtLeast(0)
        val total = o.optLong("total", 0).coerceAtLeast(0)
        val progress = o.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f)
        // Keep the record self-consistent: a current past the total
        // (e.g. written by an older build) clamps to the total.
        val clampedCurrent = if (total > 0) current.coerceAtMost(total) else current
        return InterruptedDownload(
            id = id,
            name = name,
            current = clampedCurrent,
            total = total,
            progress = progress,
            resume = ResumeInfo(
                modelPath = modelPath,
                mmprojPath = resumeObj.optString("mmprojPath").takeIf { it.isNotBlank() },
                modelSha256 = resumeObj.optString("modelSha256").takeIf { it.isNotBlank() },
                mmprojSha256 = resumeObj.optString("mmprojSha256").takeIf { it.isNotBlank() },
                modelSize = if (resumeObj.isNull("modelSize")) null else resumeObj.optLong("modelSize"),
                mmprojSize = if (resumeObj.isNull("mmprojSize")) null else resumeObj.optLong("mmprojSize"),
            ),
        )
    }

    companion object {
        private val SHA256_HEX = Regex("[0-9a-f]{64}")
        private val PINNED_REVISION = Regex("[0-9a-f]{40}")
        /** `https://<host>/<repo>/resolve/<40-hex commit>/<path>` — the only URL a plan may hold. */
        private val PINNED_URL = Regex("^https://[^/]+/(.+)/resolve/([0-9a-f]{40})/(.+)$")
    }
}
