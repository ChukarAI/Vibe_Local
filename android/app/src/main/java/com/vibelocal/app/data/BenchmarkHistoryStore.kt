package com.vibelocal.app.data

import com.vibelocal.app.core.VibeBenchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Saved Vibe Bench runs (benchmark history), newest first, capped at 50.
 * Stored as one JSON document at `<dataDir>/vibemark_history.json`
 * (kept filename: renaming would orphan existing saved runs).
 * Only measured numbers are stored — nothing here invents scores.
 */
data class VibeBenchRecord(
    val id: String,
    val model: String,
    val prefillTps: Double,
    val decodeTps: Double,
    val ttftMs: Double,
    val peakRamMb: Long,
    val durationS: Double,
    val backend: String,
    val engine: String,
    val provenance: String,
    val savedAtMs: Long,
) {
    fun toShareText(): String = buildString {
        append("Vibe Bench: ").append(model).append("\n")
        append("Prefill ").append("%.1f".format(prefillTps)).append(" tok/s · ")
        append("Decode ").append("%.1f".format(decodeTps)).append(" tok/s\n")
        append("Time to first token ").append("%.0f".format(ttftMs)).append(" ms · ")
        append("Peak RAM ").append(peakRamMb).append(" MB\n")
        append("Backend ").append(backend).append(" · Engine ").append(engine)
        append(" · ").append(provenance)
    }
}

class BenchmarkHistoryStore(private val dataDirs: DataDirManager) {

    private fun file(): File = File(dataDirs.dataDirPath, "vibemark_history.json")

    suspend fun list(): List<VibeBenchRecord> = withContext(Dispatchers.IO) {
        val f = file()
        if (!f.isFile) return@withContext emptyList()
        runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("records") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun add(result: VibeBenchResult): VibeBenchRecord = withContext(Dispatchers.IO) {
        val record = VibeBenchRecord(
            id = UUID.randomUUID().toString(),
            model = result.model,
            prefillTps = result.prefillTps,
            decodeTps = result.decodeTps,
            ttftMs = result.ttftMs,
            peakRamMb = result.peakRamMb,
            durationS = result.durationS,
            backend = result.backend,
            engine = result.engine,
            provenance = result.provenance,
            savedAtMs = System.currentTimeMillis(),
        )
        val all = (listOf(record) + list()).take(MAX_RECORDS)
        saveAll(all)
        record
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { file().delete() }
    }

    private fun saveAll(records: List<VibeBenchRecord>) {
        val arr = JSONArray()
        for (r in records) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("model", r.model)
                    .put("prefill_tps", r.prefillTps)
                    .put("decode_tps", r.decodeTps)
                    .put("ttft_ms", r.ttftMs)
                    .put("peak_ram_mb", r.peakRamMb)
                    .put("duration_s", r.durationS)
                    .put("backend", r.backend)
                    .put("engine", r.engine)
                    .put("provenance", r.provenance)
                    .put("saved_at_ms", r.savedAtMs),
            )
        }
        runCatching { file().writeText(JSONObject().put("records", arr).toString()) }
    }

    private fun parse(o: JSONObject?): VibeBenchRecord? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        return VibeBenchRecord(
            id = id,
            model = o.optString("model"),
            prefillTps = o.optDouble("prefill_tps"),
            decodeTps = o.optDouble("decode_tps"),
            ttftMs = o.optDouble("ttft_ms"),
            peakRamMb = o.optLong("peak_ram_mb"),
            durationS = o.optDouble("duration_s"),
            backend = o.optString("backend"),
            engine = o.optString("engine"),
            provenance = o.optString("provenance", "measured"),
            savedAtMs = o.optLong("saved_at_ms"),
        )
    }

    companion object {
        private const val MAX_RECORDS = 50
    }
}
