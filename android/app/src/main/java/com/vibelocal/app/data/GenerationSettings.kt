package com.vibelocal.app.data

import org.json.JSONObject

/**
 * Sampling controls for a chat session.
 *
 * Every field is nullable: null means "use the model/server default".
 * The preset (stored in [AppPrefs]) is the default for new chats; a session
 * may override any field, and the override is stored with the session.
 *
 * The engine applies these: native mode forwards them through JNI to the
 * engine, which puts them in the llama-server `/v1/chat/completions`
 * body; the HTTP mode forwards them to the remote Vibe-Link server the
 * same way. The builtin-microeval fallback applies only `maxTokens`
 * (it truncates its deterministic reply) and ignores the rest — it
 * cannot sample. `includeThinkingInContext` is a UI-level flag, not a
 * server field, so it is not part of [toSamplingJson].
 *
 * `thinkHarder` is also UI-level, translated by [forSend] into a
 * `maxTokens` override — never sent as its own field. The engine
 * default generation budget is 1024 tokens (JNI `parse_chat_sampling`:
 * absent `max_tokens` means 1024); a reasoning model spends that
 * budget on its `<think>` blocks first, so a bigger budget is the
 * only honest client-side "think harder" lever llama-server honors —
 * there is no thinking-effort parameter in the server API. ON means
 * at least 4096 tokens: thinking models get 4x room to reason before
 * the reply is cut off, other models simply get longer, more complete
 * answers. OFF (auto, the default) leaves the budget at 1024. */
data class GenerationSettings(
    /** 0.0..2.0, null = default. */
    val temperature: Float? = null,
    /** 0..1000, 0 = disabled, null = default. */
    val topK: Int? = null,
    /** 0.0..1.0, null = default. The engine rejects exactly 0.0. */
    val topP: Float? = null,
    /** 0.0..1.0, null = default. */
    val minP: Float? = null,
    /** Max new tokens, null = unlimited (engine cap applies). */
    val maxTokens: Int? = null,
    /** -1 = random, null = default. */
    val seed: Int? = null,
    /** 0.0..2.0, null = default. */
    val repeatPenalty: Float? = null,
    /** -2.0..2.0, null = default. */
    val frequencyPenalty: Float? = null,
    /** -2.0..2.0, null = default. */
    val presencePenalty: Float? = null,
    /** Keep the model's thinking blocks in context. */
    val includeThinkingInContext: Boolean = false,
    /** "Think harder": OFF = engine default budget (1024 tokens);
     * ON = [THINK_HARDER_MAX_TOKENS]. See the class KDoc. */
    val thinkHarder: Boolean = false,
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        temperature?.let { o.put("temperature", it.toDouble()) }
        topK?.let { o.put("top_k", it) }
        topP?.let { o.put("top_p", it.toDouble()) }
        minP?.let { o.put("min_p", it.toDouble()) }
        maxTokens?.let { o.put("max_tokens", it) }
        seed?.let { o.put("seed", it) }
        repeatPenalty?.let { o.put("repeat_penalty", it.toDouble()) }
        frequencyPenalty?.let { o.put("frequency_penalty", it.toDouble()) }
        presencePenalty?.let { o.put("presence_penalty", it.toDouble()) }
        o.put("include_thinking", includeThinkingInContext)
        o.put("think_harder", thinkHarder)
        return o
    }

    /**
     * The wire form sent to the engine: the sampling fields only, without
     * `include_thinking` (a UI-level flag, not a server field). Absent
     * fields are omitted, and the engine treats omission as its default.
     */
    fun toSamplingJson(): JSONObject {
        val o = JSONObject()
        temperature?.let { o.put("temperature", it.toDouble()) }
        topK?.let { o.put("top_k", it) }
        topP?.let { o.put("top_p", it.toDouble()) }
        minP?.let { o.put("min_p", it.toDouble()) }
        maxTokens?.let { o.put("max_tokens", it) }
        seed?.let { o.put("seed", it) }
        repeatPenalty?.let { o.put("repeat_penalty", it.toDouble()) }
        frequencyPenalty?.let { o.put("frequency_penalty", it.toDouble()) }
        presencePenalty?.let { o.put("presence_penalty", it.toDouble()) }
        return o
    }

    /** The settings actually sent to the engine: when "think harder"
     * is on, the generation token budget becomes at least
     * [THINK_HARDER_MAX_TOKENS] (an explicitly larger session budget
     * is kept); otherwise the session's own `maxTokens` (or the engine
     * default 1024 when null) stands. The `thinkHarder` flag itself
     * is never sent — the server has no such field. */
    fun forSend(): GenerationSettings =
        if (thinkHarder) copy(maxTokens = maxOf(maxTokens ?: 0, THINK_HARDER_MAX_TOKENS)) else this

    companion object {
        /** Generation token budget while "think harder" is on: 4x the
         * engine default of 1024, inside the JNI 1..=8192 range. */
        const val THINK_HARDER_MAX_TOKENS = 4096

        /**
         * The app's generation defaults: the reference's verified built-in
         * assistant parameters (parity spec §2.2, `useAssistant.ts:61-66`):
         * temperature 0.7, top_p 0.8, top_k 20, repeat_penalty 1.12.
         * Everything else stays null (= the engine's own default).
         * The Vibe Bench probe keeps its own fixed temperature 0.0
         * (deterministic benchmark) and does not use this.
         */
        val DEFAULT = GenerationSettings(
            temperature = 0.7f,
            topK = 20,
            topP = 0.8f,
            repeatPenalty = 1.12f,
        )

        fun fromJson(o: JSONObject?): GenerationSettings {
            if (o == null) return DEFAULT
            return GenerationSettings(
                temperature = if (o.isNull("temperature")) null else o.optDouble("temperature").toFloat().takeIf { !it.isNaN() },
                topK = if (o.isNull("top_k")) null else o.optInt("top_k", -1).takeIf { it >= 0 }?.coerceIn(0, 1000),
                topP = if (o.isNull("top_p")) null else o.optDouble("top_p").toFloat().takeIf { !it.isNaN() },
                minP = if (o.isNull("min_p")) null else o.optDouble("min_p").toFloat().takeIf { !it.isNaN() },
                maxTokens = if (o.isNull("max_tokens")) null else o.optInt("max_tokens", -1).takeIf { it > 0 },
                seed = if (o.isNull("seed")) null else o.optInt("seed"),
                repeatPenalty = if (o.isNull("repeat_penalty")) null else o.optDouble("repeat_penalty").toFloat().takeIf { !it.isNaN() },
                frequencyPenalty = if (o.isNull("frequency_penalty")) null else o.optDouble("frequency_penalty").toFloat().takeIf { !it.isNaN() },
                presencePenalty = if (o.isNull("presence_penalty")) null else o.optDouble("presence_penalty").toFloat().takeIf { !it.isNaN() },
                includeThinkingInContext = o.optBoolean("include_thinking", false),
                thinkHarder = o.optBoolean("think_harder", false),
            )
        }

        fun fromJsonString(raw: String?): GenerationSettings {
            if (raw.isNullOrBlank()) return DEFAULT
            return try {
                fromJson(JSONObject(raw))
            } catch (e: Exception) {
                DEFAULT
            }
        }
    }
}
