package com.vibelocal.app.data

import org.json.JSONObject

/**
 * Sampling controls for a chat session.
 *
 * Every field is nullable: null means "use the model/server default".
 * The preset (stored in [AppPrefs]) is the default for new chats; a session
 * may override any field, and the override is stored with the session.
 *
 * NOTE (engine): the inference engine does not apply sampling controls yet
 * — the worker currently sends a fixed temperature to llama-server. These
 * settings are saved faithfully and the UI states that plainly; applying
 * them needs an engine change (a sampling payload on the chat path), it is
 * not something the UI can fake by itself.
 */
data class GenerationSettings(
    /** 0.0..2.0, null = default. */
    val temperature: Float? = null,
    /** 1..100, null = default. */
    val topK: Int? = null,
    /** 0.0..1.0, null = default. */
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
        return o
    }

    companion object {
        val DEFAULT = GenerationSettings()

        fun fromJson(o: JSONObject?): GenerationSettings {
            if (o == null) return DEFAULT
            return GenerationSettings(
                temperature = if (o.isNull("temperature")) null else o.optDouble("temperature").toFloat().takeIf { !it.isNaN() },
                topK = if (o.isNull("top_k")) null else o.optInt("top_k").takeIf { it > 0 },
                topP = if (o.isNull("top_p")) null else o.optDouble("top_p").toFloat().takeIf { !it.isNaN() },
                minP = if (o.isNull("min_p")) null else o.optDouble("min_p").toFloat().takeIf { !it.isNaN() },
                maxTokens = if (o.isNull("max_tokens")) null else o.optInt("max_tokens").takeIf { it > 0 },
                seed = if (o.isNull("seed")) null else o.optInt("seed"),
                repeatPenalty = if (o.isNull("repeat_penalty")) null else o.optDouble("repeat_penalty").toFloat().takeIf { !it.isNaN() },
                frequencyPenalty = if (o.isNull("frequency_penalty")) null else o.optDouble("frequency_penalty").toFloat().takeIf { !it.isNaN() },
                presencePenalty = if (o.isNull("presence_penalty")) null else o.optDouble("presence_penalty").toFloat().takeIf { !it.isNaN() },
                includeThinkingInContext = o.optBoolean("include_thinking", false),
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
