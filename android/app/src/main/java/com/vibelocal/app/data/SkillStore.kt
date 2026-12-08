package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Agent skills (parity spec §2.11, route `/skills/`). Stored at
 * `<dataDir>/skills.json`. A skill is a name, a description and its
 * instructions text; an uploaded `.md` file becomes a skill whose
 * instructions are the file's text.
 *
 * Honest limit: there is no agent mode on the phone yet, so an enabled
 * skill is stored intent only — enabling one does not change chat
 * behaviour. The list, enable/disable, create, upload and delete
 * surfaces are real and persistent.
 */
data class Skill(
    val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    val enabled: Boolean,
    /** True when the skill came from an uploaded file. */
    val uploaded: Boolean,
)

class SkillStore(private val dataDirs: DataDirManager) {

    private fun file(): File = File(dataDirs.dataDirPath, "skills.json")

    fun newId(): String = UUID.randomUUID().toString()

    suspend fun list(): List<Skill> = withContext(Dispatchers.IO) {
        val f = file()
        if (!f.isFile) return@withContext emptyList()
        runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("skills") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun save(skill: Skill) = withContext(Dispatchers.IO) {
        val all = list().filter { it.id != skill.id } + skill
        saveAll(all)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
    }

    private fun saveAll(skills: List<Skill>) {
        val arr = JSONArray()
        for (s in skills) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("description", s.description)
                    .put("instructions", s.instructions)
                    .put("enabled", s.enabled)
                    .put("uploaded", s.uploaded),
            )
        }
        runCatching { file().writeText(JSONObject().put("skills", arr).toString()) }
    }

    private fun parse(o: JSONObject?): Skill? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
        return Skill(
            id = id,
            name = name,
            description = o.optString("description"),
            instructions = o.optString("instructions"),
            enabled = o.optBoolean("enabled", false),
            uploaded = o.optBoolean("uploaded", false),
        )
    }
}
