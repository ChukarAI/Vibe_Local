package com.vibelocal.app.core

import com.vibelocal.app.util.bool
import com.vibelocal.app.util.double
import com.vibelocal.app.util.doubleMap
import com.vibelocal.app.util.firstDouble
import com.vibelocal.app.util.firstString
import com.vibelocal.app.util.int
import com.vibelocal.app.util.long
import com.vibelocal.app.util.str
import com.vibelocal.app.util.stringList
import com.vibelocal.app.util.stringMap
import com.vibelocal.app.util.strOrNull
import com.vibelocal.app.util.toObjectList
import org.json.JSONArray
import org.json.JSONObject

/**
 * Typed mirrors of the Vibe-Link HTTP/JNI payloads. Every value originates
 * from the engine (bridge or HTTP) — nothing here invents hardware numbers.
 * Parsing is defensive: unknown fields are ignored, missing fields get
 * neutral defaults so schema evolution cannot crash the UI.
 */

data class GpuInfo(
    val name: String,
    val vendor: String,
    val vramMb: Long,
    val backend: String,
) {
    companion object {
        fun fromJson(o: JSONObject): GpuInfo = GpuInfo(
            name = o.str("name", "Unknown GPU"),
            vendor = o.str("vendor"),
            vramMb = o.long("vram_mb"),
            backend = o.str("backend"),
        )
    }
}

data class PortableInfo(
    val available: Boolean,
    val root: String?,
) {
    companion object {
        fun fromJson(o: JSONObject): PortableInfo = PortableInfo(
            available = o.bool("available"),
            root = o.strOrNull("root"),
        )
    }
}

data class HardwareInfo(
    val os: String,
    val arch: String,
    val cpuModel: String,
    val cpuCores: Int,
    val cpuFlags: List<String>,
    val ramTotalMb: Long,
    val ramFreeMb: Long,
    val gpus: List<GpuInfo>,
    val preferredBackend: String,
    val tier: String,
    val portable: PortableInfo?,
) {
    companion object {
        fun fromJson(o: JSONObject): HardwareInfo = HardwareInfo(
            os = o.str("os"),
            arch = o.str("arch"),
            cpuModel = o.str("cpu_model"),
            cpuCores = o.int("cpu_cores"),
            cpuFlags = o.stringList("cpu_flags"),
            ramTotalMb = o.long("ram_total_mb"),
            ramFreeMb = o.long("ram_free_mb"),
            gpus = o.optJSONArray("gpus")?.toObjectList()?.map(GpuInfo::fromJson) ?: emptyList(),
            preferredBackend = o.str("preferred_backend"),
            tier = o.str("tier"),
            portable = o.optJSONObject("portable")?.let(PortableInfo::fromJson),
        )
    }
}

data class ModelCandidate(
    val modelId: String,
    val hfRepo: String,
    val filename: String,
    val quant: String,
    /** "moe" or "dense". */
    val family: String,
    val totalParamsB: Double,
    val activeParamsB: Double,
    val sizeBytes: Long,
    val downloadUrl: String,
    val estRamMb: Long,
    /** "vram" or "ram". */
    val fit: String,
    val ngl: Int,
    val reasons: List<String>,
    val estSpeedupVsDense7b: Double,
    /**
     * "measured" when [sizeBytes] is a catalog file size, "estimated"
     * when it is derived from bits-per-weight (Wave G registry
     * refresh). Older payloads omit it and read as estimated.
     */
    val sizeSource: String = "estimated",
    /** Vision projector file from the catalog, null when text-only. */
    val mmprojFilename: String? = null,
    val mmprojSizeBytes: Long = 0L,
    /** Catalog badges (`vision`, `fast`, `thinking`, …); empty for PC-era entries. */
    val badges: List<String> = emptyList(),
    /** The catalog forces this model onto CPU (mobile QAT builds). */
    val forceCpu: Boolean = false,
) {
    val isMoe: Boolean get() = family.equals("moe", ignoreCase = true)

    /** Only Hugging Face HTTPS URLs are ever handed to DownloadManager. */
    val isDownloadUrlTrusted: Boolean
        get() = downloadUrl.startsWith("https://huggingface.co/")

    companion object {
        fun fromJson(o: JSONObject): ModelCandidate = ModelCandidate(
            modelId = o.str("model_id"),
            hfRepo = o.str("hf_repo"),
            filename = o.str("filename"),
            quant = o.str("quant"),
            family = o.str("family", "dense"),
            totalParamsB = o.double("total_params_b"),
            activeParamsB = o.double("active_params_b"),
            sizeBytes = o.long("size_bytes"),
            downloadUrl = o.str("download_url"),
            estRamMb = o.long("est_ram_mb"),
            fit = o.str("fit", "ram"),
            ngl = o.int("ngl"),
            reasons = o.stringList("reasons"),
            estSpeedupVsDense7b = o.double("est_speedup_vs_dense_7b"),
            sizeSource = o.str("size_source", "estimated"),
            mmprojFilename = o.strOrNull("mmproj_filename"),
            mmprojSizeBytes = o.long("mmproj_size_bytes"),
            badges = o.stringList("badges"),
            forceCpu = o.bool("force_cpu"),
        )
    }
}

data class Recommendations(
    val tier: String,
    val rationale: String,
    val candidates: List<ModelCandidate>,
) {
    companion object {
        fun fromJson(o: JSONObject): Recommendations = Recommendations(
            tier = o.str("tier"),
            rationale = o.str("rationale"),
            candidates = o.optJSONArray("candidates")?.toObjectList()
                ?.map(ModelCandidate::fromJson) ?: emptyList(),
        )
    }
}

data class LeaderboardEntry(
    val id: String,
    val modelName: String,
    val modelId: String,
    val hfRepo: String?,
    val downloadUrl: String?,
    val quant: String?,
    val family: String?,
    val backend: String?,
    val device: String?,
    val profile: String?,
    val totalParamsB: Double,
    val activeParamsB: Double,
    val vibeQualityScore: Double,
    val powerPerParameter: Double,
    val paretoOptimal: Boolean,
    val pillarScores: Map<String, Double>,
    val provenance: String?,
) {
    companion object {
        fun fromJson(o: JSONObject): LeaderboardEntry {
            val modelId = o.firstString("model_id", "model", "id") ?: ""
            // Per-pillar scores may arrive as "pillar_scores" or "pillars" object.
            val pillars = o.doubleMap("pillar_scores").ifEmpty { o.doubleMap("pillars") }
            // The server/DB key is "hardware_profile"; older payloads used
            // "profile". Either way this is the profile the entry was
            // measured under — never a selectable list on the phone.
            val profile = o.strOrNull("hardware_profile") ?: o.strOrNull("profile")
            return LeaderboardEntry(
                id = o.firstString("id")
                    ?: (modelId + "|" + (profile ?: "") + "|" + o.str("backend")),
                modelName = o.firstString("model_name", "name", "model", "model_id") ?: modelId,
                modelId = modelId,
                hfRepo = o.strOrNull("hf_repo"),
                downloadUrl = o.firstString("download_url", "hf_url"),
                quant = o.strOrNull("quant"),
                family = o.strOrNull("family"),
                backend = o.strOrNull("backend"),
                device = o.strOrNull("device"),
                profile = profile,
                totalParamsB = o.firstDouble("total_params_b") ?: 0.0,
                activeParamsB = o.firstDouble("active_params_b") ?: 0.0,
                vibeQualityScore = o.firstDouble("vibe_quality_score", "quality_score") ?: 0.0,
                powerPerParameter = o.firstDouble("power_per_parameter") ?: 0.0,
                paretoOptimal = o.bool("pareto_optimal"),
                pillarScores = pillars,
                provenance = o.strOrNull("provenance"),
            )
        }
    }
}

data class LeaderboardData(
    val pillars: List<String>,
    val pillarLabels: Map<String, String>,
    val entries: List<LeaderboardEntry>,
) {
    companion object {
        /** The canonical 10 pillar ids, used when the payload omits the list. */
        val DEFAULT_PILLARS = listOf(
            "code_generation",
            "systems_polyglot",
            "math_reasoning",
            "hard_science_gpqa",
            "instruction_schema",
            "long_context_needle",
            "truthfulness_anti_sycophancy",
            "quant_retention_kl",
            "hardware_throughput",
            "latency_thermal_efficiency",
        )

        fun fromJson(o: JSONObject): LeaderboardData {
            val pillars = o.stringList("pillars").ifEmpty { DEFAULT_PILLARS }
            // The server payload still carries a "profiles" map for the web
            // leaderboard; the phone never reads it (HF-1.2: no picker, the
            // profile is the real device only).
            return LeaderboardData(
                pillars = pillars,
                pillarLabels = o.stringMap("pillar_labels"),
                entries = o.optJSONArray("entries")?.toObjectList()
                    ?.map(LeaderboardEntry::fromJson) ?: emptyList(),
            )
        }
    }
}

data class ThermalInfo(
    val celsius: Double?,
    val state: String,
) {
    companion object {
        fun fromJson(o: JSONObject): ThermalInfo = ThermalInfo(
            celsius = if (o.isNull("celsius")) null else o.optDouble("celsius").takeIf { !it.isNaN() },
            state = o.str("state", "unknown"),
        )
    }
}

data class ServerStatus(
    val ok: Boolean,
    val loadedModel: String?,
    val backend: String?,
    val engine: String?,
    val idleTimeoutSecs: Int,
    val thermal: ThermalInfo?,
    val lan: Boolean,
    val port: Int,
    /** PID of the `llama-server` child process, or null when no
     * model is loaded / the fallback engine runs in-process. */
    val serverPid: Int? = null,
    /** Context window the loaded model runs with, in tokens
     * (auto-picked at load); null when no model is loaded or the
     * server does not report it. */
    val contextTokens: Int? = null,
    /** Compute device: "HTP0" (Snapdragon Hexagon NPU) or "CPU". */
    val device: String? = null,
    /** Why the NPU was not used although Hexagon was detected. */
    val deviceNote: String? = null,
) {
    companion object {
        fun fromJson(o: JSONObject): ServerStatus = ServerStatus(
            ok = o.bool("ok", true),
            loadedModel = o.strOrNull("loaded_model"),
            backend = o.strOrNull("backend"),
            engine = o.strOrNull("engine"),
            idleTimeoutSecs = o.int("idle_timeout_secs"),
            thermal = o.optJSONObject("thermal")?.let(ThermalInfo::fromJson),
            lan = o.bool("lan"),
            port = o.int("port"),
            serverPid = if (o.has("server_pid") && !o.isNull("server_pid")) {
                o.optInt("server_pid")
            } else {
                null
            },
            device = o.strOrNull("device"),
            deviceNote = o.strOrNull("device_note"),
            contextTokens = if (o.has("context_tokens") && !o.isNull("context_tokens")) {
                o.optInt("context_tokens").takeIf { it > 0 }
            } else {
                null
            },
        )
    }
}

data class VibeBenchResult(
    val model: String,
    val backend: String,
    val engine: String,
    val prefillTps: Double,
    val decodeTps: Double,
    val ttftMs: Double,
    val peakRamMb: Long,
    val durationS: Double,
    val provenance: String,
) {
    companion object {
        fun fromJson(o: JSONObject): VibeBenchResult = VibeBenchResult(
            model = o.str("model"),
            backend = o.str("backend"),
            engine = o.str("engine"),
            prefillTps = o.double("prefill_tps"),
            decodeTps = o.double("decode_tps"),
            ttftMs = o.double("ttft_ms"),
            peakRamMb = o.long("peak_ram_mb"),
            durationS = o.double("duration_s"),
            provenance = o.str("provenance", "measured"),
        )
    }
}

/** A .gguf file discovered in the models directory (internal storage or SAF). */
data class ModelFile(
    val name: String,
    /** Filesystem path when known; content URI string for SAF-only files. */
    val path: String,
    val sizeBytes: Long,
    val saf: Boolean,
)

/** The engine's answer for one chat turn, beyond the text: usage and
 * timing for the message-details line. One parser handles both
 * shapes — the native ChatReply JSON and the raw llama-server
 * /v1/chat/completions JSON (usage + timings). Anything the shape
 * does not carry stays null; thinking tokens only exist on the
 * native shape (the server strips think blocks before returning). */
data class ChatReplyStats(
    val content: String,
    val promptTokens: Long?,
    val completionTokens: Long?,
    val tokensPerSec: Double?,
    val elapsedSecs: Double?,
    val thinkingTokens: Long?,
    val model: String?,
)

fun parseChatReply(data: Any?): ChatReplyStats? {
    val o = data as? JSONObject ?: return null
    val content = extractChatContent(o) ?: return null
    val usage = o.optJSONObject("usage")
    val timings = o.optJSONObject("timings")
    val promptTokens = if (!o.isNull("prompt_tokens")) {
        o.optLong("prompt_tokens")
    } else {
        usage?.takeUnless { it.isNull("prompt_tokens") }?.optLong("prompt_tokens")
    }
    val completionTokens = if (!o.isNull("tokens_generated")) {
        o.optLong("tokens_generated")
    } else {
        usage?.takeUnless { it.isNull("completion_tokens") }?.optLong("completion_tokens")
    }
    val tokensPerSec = if (!o.isNull("tok_per_sec")) {
        o.optDouble("tok_per_sec").takeIf { it > 0.0 }
    } else if (timings != null && !timings.isNull("predicted_n") && !timings.isNull("predicted_ms")) {
        val n = timings.optLong("predicted_n")
        val ms = timings.optDouble("predicted_ms")
        if (n > 0 && ms > 0.0) n * 1000.0 / ms else null
    } else {
        null
    }
    val elapsedSecs = if (!o.isNull("elapsed_secs")) {
        o.optDouble("elapsed_secs").takeIf { it > 0.0 }
    } else if (timings != null && !timings.isNull("predicted_ms")) {
        (timings.optDouble("predicted_ms") / 1000.0).takeIf { it > 0.0 }
    } else {
        null
    }
    val thinkingTokens = if (!o.isNull("thinking_tokens")) {
        o.optLong("thinking_tokens").takeIf { it > 0 }
    } else {
        null
    }
    val model = o.strOrNull("model")
    return ChatReplyStats(
        content = content,
        promptTokens = promptTokens,
        completionTokens = completionTokens,
        tokensPerSec = tokensPerSec,
        elapsedSecs = elapsedSecs,
        thinkingTokens = thinkingTokens,
        model = model,
    )
}

/**
 * One chat turn kept in the UI transcript. Per-message details
 * ([createdAtMs] and below) are recorded when the turn is made and
 * shown on tap under the bubble; they are all optional — messages
 * saved before details existed load with nulls, and the detail line
 * shows only what is actually known, never a fabricated number.
 * Token counts and speeds exist only for assistant replies: the
 * engine reports usage per turn, and there is no per-user-message
 * token count in the data, so user messages show date/time + model
 * only. First-token latency is absent on purpose (non-streaming
 * chat has no first token) and is never shown as 0.
 */
data class ChatMessage(
    val role: String,
    val content: String,
    val isError: Boolean = false,
    /** When this message was recorded, epoch ms. */
    val createdAtMs: Long? = null,
    /** Model that generated this reply (assistant) or was loaded when
     * sent (user). Null when unknown. */
    val modelName: String? = null,
    /** Prompt tokens for the turn — the whole context (assistant only). */
    val promptTokens: Long? = null,
    /** Tokens generated for this reply, visible text only (assistant only). */
    val completionTokens: Long? = null,
    /** Decode speed in tokens/sec (assistant only; null/0 = unknown). */
    val tokensPerSec: Double? = null,
    /** How long the reply took, seconds (assistant only). */
    val elapsedSecs: Double? = null,
    /** Tokens spent thinking, for thinking models (assistant only;
     * shown only when > 0). */
    val thinkingTokens: Long? = null,
    /** Sampling settings the reply was generated with (assistant only). */
    val temperature: Double? = null,
    val topP: Double? = null,
    val topK: Int? = null,
    val repeatPenalty: Double? = null,
    /** True when this user message was sent with a file attached
     * (image or text file — videos are shown, not sent, so they can
     * never be part of a sent message). Recorded at send time: the
     * file contents ride in [content] as quoted blocks, so the fact
     * would otherwise be lost. Drives the bubble form — a message
     * sent with a file gets the sharper sender-side corner. False
     * for messages saved before this field existed. */
    val hasAttachments: Boolean = false,
    /** Which message this message replies to, if it is a reply.
     * Stored so the bubble can render the "You replied to …" header
     * and the nested quote card from it, instead of showing the raw
     * `> quote` block that is prepended to [content] for the model.
     * Null for messages saved before this field existed (their quote
     * still shows as raw `> quote` text, as before). */
    val replyTo: ReplyReference? = null,
    /**
     * The user's reaction to THIS message (assistant messages only,
     * set from the long-press quick row / double-tap). One reaction
     * per message: tapping another emoji replaces it, tapping the
     * same one removes it. Always the BASE emoji (see
     * [normalizeReaction]) — a skin tone or heart colour is display
     * only and is never stored here. Persisted as `reaction` in
     * session JSON, so it survives export/import and edit. It is
     * metadata, not content: it never appears in the message text,
     * in copy, or in markdown export. The model learns about it
     * only through the plain-text note [reactionNote] inserts into
     * the payload of the NEXT user turn — a reaction alone sends
     * nothing.
     */
    val reaction: String? = null,
    /**
     * The AI's reaction to THIS message (user messages only). Set
     * only by parsing a well-formed trailing `[react:<emoji>]`
     * marker off the model's reply (see [parseAiReactionMarker]);
     * a missing or malformed marker leaves this null — never a
     * guessed reaction. Persisted as `ai_reaction`. The marker
     * itself is never stored, exported, copied, or sent back to
     * the model as content.
     */
    val aiReaction: String? = null,
)

/**
 * Which message a user message replies to. [role] is the quoted
 * message's sender ([ChatRoles.USER] or [ChatRoles.ASSISTANT]);
 * [text] is its full text (the bubble truncates it for display);
 * [modelName] is the quoted assistant message's model file name,
 * shortened for display with [parseModelDisplayName] — null for
 * replies to the user's own messages.
 */
data class ReplyReference(
    val role: String,
    val text: String,
    val modelName: String? = null,
    /** True when [text] is a selected excerpt (Telegram-style
     * quote) rather than the whole message. The send payload
     * labels it as a partial quote so the model knows the user
     * is pointing at that part specifically. */
    val isExcerpt: Boolean = false,
)

object ChatRoles {
    const val USER = "user"
    const val ASSISTANT = "assistant"
    const val SYSTEM = "system"
}

/**
 * Extracts assistant text from a chat payload. Handles the OpenAI shape
 * (choices[0].message.content) as well as simpler {"content": "..."} /
 * {"response": "..."} / plain-string envelopes the bridge may return.
 */
fun extractChatContent(data: Any?): String? = when (data) {
    is String -> data.takeIf { it.isNotBlank() }
    is JSONObject -> {
        val choices = data.optJSONArray("choices")
        val first = choices?.optJSONObject(0)
        val message = first?.optJSONObject("message")
        message?.strOrNull("content")
            ?: first?.strOrNull("text")
            ?: data.firstString("content", "response", "text", "output")
    }
    else -> null
}

/** Builds the OpenAI-style messages array for POST /v1/chat/completions. */
fun buildMessagesArray(history: List<ChatMessage>): JSONArray {
    val arr = JSONArray()
    for (m in history) {
        if (m.isError) continue
        arr.put(JSONObject().put("role", m.role).put("content", m.content))
    }
    return arr
}