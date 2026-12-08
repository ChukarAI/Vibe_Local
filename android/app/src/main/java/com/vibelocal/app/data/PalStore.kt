package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Named assistants ("pals"): a system prompt plus a default model, an
 * optional greeting with suggested-prompt chips, and a colour.
 *
 * Stored as one JSON document at `<dataDir>/pals.json`. Two built-in
 * assistants are seeded on first launch; they are ordinary rows afterwards
 * (editable and deletable like any other).
 */
data class Pal(
    val id: String,
    val name: String,
    val description: String,
    val systemPrompt: String,
    val defaultModelPath: String?,
    val greeting: String?,
    val suggestedPrompts: List<String>,
    val colorHex: String,
)

class PalStore(private val dataDirs: DataDirManager) {

    private fun file(): File = File(dataDirs.dataDirPath, "pals.json")

    fun newId(): String = UUID.randomUUID().toString()

    suspend fun list(): List<Pal> = withContext(Dispatchers.IO) {
        val f = file()
        if (!f.isFile) {
            val seeded = BUILT_INS
            runCatching { saveAll(seeded) }
            return@withContext seeded
        }
        runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("pals") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun save(pal: Pal) = withContext(Dispatchers.IO) {
        val all = list().filter { it.id != pal.id } + pal
        saveAll(all)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
    }

    private fun saveAll(pals: List<Pal>) {
        val arr = JSONArray()
        for (p in pals) {
            val o = JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("description", p.description)
                .put("system_prompt", p.systemPrompt)
                .put("greeting", p.greeting ?: JSONObject.NULL)
                .put("color_hex", p.colorHex)
            p.defaultModelPath?.let { o.put("default_model_path", it) }
            val prompts = JSONArray()
            p.suggestedPrompts.forEach { prompts.put(it) }
            o.put("suggested_prompts", prompts)
            arr.put(o)
        }
        runCatching { file().writeText(JSONObject().put("pals", arr).toString()) }
    }

    private fun parse(o: JSONObject?): Pal? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
        val prompts = mutableListOf<String>()
        val arr = o.optJSONArray("suggested_prompts") ?: JSONArray()
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let { prompts += it }
        }
        return Pal(
            id = id,
            name = name,
            description = o.optString("description"),
            systemPrompt = o.optString("system_prompt"),
            defaultModelPath = o.optString("default_model_path").takeIf { it.isNotBlank() },
            greeting = o.optString("greeting").takeIf { it.isNotBlank() },
            suggestedPrompts = prompts,
            colorHex = o.optString("color_hex").takeIf { it.isNotBlank() } ?: PALETTE.first(),
        )
    }

    companion object {
        /** Small fixed palette for pal colours (hex, no alpha). */
        val PALETTE = listOf(
            "#DB2777", "#22D3EE", "#3DDC97", "#FFB454",
            "#F472B6", "#60A5FA", "#A3E635", "#FF5470",
        )

        private val BUILT_INS = listOf(
            Pal(
                id = "pal-assistant",
                name = "Assistant",
                description = "A general-purpose local assistant.",
                systemPrompt = "You are a helpful, concise assistant running locally on the user's phone. Answer directly and say when you do not know something.",
                defaultModelPath = null,
                greeting = "Hello — I'm your on-device assistant. What can I do for you?",
                suggestedPrompts = listOf(
                    "Summarise this text for me",
                    "Explain a difficult idea simply",
                    "Write a short draft",
                ),
                colorHex = "#DB2777",
            ),
            Pal(
                id = "pal-code",
                name = "Code Helper",
                description = "Short, practical help with code.",
                systemPrompt = "You are a pragmatic coding assistant. Give short, working answers with small code examples. Prefer the simplest correct solution and note trade-offs briefly.",
                defaultModelPath = null,
                greeting = "Paste some code or describe what you want to build.",
                suggestedPrompts = listOf(
                    "Explain this function",
                    "Find the bug in this code",
                    "Write a small example",
                ),
                colorHex = "#22D3EE",
            ),
        )
    }
}
