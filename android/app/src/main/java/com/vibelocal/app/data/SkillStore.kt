package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Maximum instructions size, in characters (reference `authoring.rs`). */
private const val MAX_INSTRUCTIONS_CHARS = 100_000

/** Maximum imported skill size: 10 MiB (reference `authoring.rs`). */
private const val MAX_IMPORTED_BYTES = 10L * 1024 * 1024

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
        AgentSkillRevision.bump()
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
        AgentSkillRevision.bump()
    }

    // -- Agent commands (Wave E) -------------------------------------------
    //
    // Native implementation of the reference's `agent_*_skill` Tauri
    // commands (`src-tauri/src/core/skills/commands.rs`) against this
    // store's own model (`skills.json`). The IPC contracts (command
    // names + args shapes) are pinned by `crates/vibe-local-agent`
    // (`ipc`); the backend rules and error strings below mirror the
    // reference. Differences from the reference, all deliberate:
    // * No `SKILL.md` files: skills live in `skills.json`, so the
    //   reference's registry fields with no home here (`version`,
    //   `requiresTools`, `requiresScripts`, `dangerous`, `platforms`,
    //   `compatible`, `reserved`, `unavailableReasons`, `error`,
    //   `modifiedAtMs`) are not stored. Import parses them and drops
    //   them; export writes `version: 0.0.0` and no requirements.
    //   There are no bundled/reserved skills: every skill is editable
    //   and deletable.
    // * `refresh()` is `list()`, as in the reference.
    // * Archive import (`.zip`/`.skill`) reads the single `SKILL.md`
    //   only; an archive with supporting files fails — this store
    //   cannot hold them — instead of silently dropping them.
    // Every successful mutation bumps [AgentSkillRevision]; read-only
    // calls do not.

    /** The skill with this name, or null. Mirrors `registry.get`. */
    suspend fun getByName(name: String): Skill? = withContext(Dispatchers.IO) {
        list().find { it.name == name }
    }

    /** Mirrors `agent_refresh_skills`: exactly the list, re-read. */
    suspend fun refresh(): List<Skill> = list()

    /**
     * Mirrors `agent_set_skill_enabled`: unknown name fails with the
     * reference's `Skill \`{name}\` was not found`.
     */
    suspend fun setEnabledByName(name: String, enabled: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val all = list()
            val skill = all.find { it.name == name }
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Skill `$name` was not found")
                )
            saveAll(all.map { if (it.id == skill.id) it.copy(enabled = enabled) else it })
            AgentSkillRevision.bump()
            Result.success(Unit)
        }

    /**
     * Mirrors `agent_create_skill`: validates like the reference
     * (kebab-case name, non-empty instructions ≤ 100,000 chars, the
     * rendered file re-parsed for the description rules) and fails on
     * a duplicate name. Returns the created skill.
     */
    suspend fun createSkill(
        name: String,
        description: String,
        instructions: String,
    ): Result<Skill> = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanDescription = description.trim()
        val cleanInstructions = instructions.trim()
        renderAndValidate(cleanName, cleanDescription, cleanInstructions)
            .onFailure { return@withContext Result.failure(it) }
        val all = list()
        if (all.any { it.name == cleanName }) {
            return@withContext Result.failure(
                IllegalArgumentException("A skill named `$cleanName` already exists")
            )
        }
        val skill = Skill(
            id = newId(),
            name = cleanName,
            description = cleanDescription,
            instructions = cleanInstructions,
            enabled = true,
            uploaded = false,
        )
        saveAll(all + skill)
        AgentSkillRevision.bump()
        Result.success(skill)
    }

    /**
     * Mirrors `agent_update_skill`: the skill must exist, only the
     * description and instructions change (id, enabled and uploaded
     * are preserved), and the same validation as create applies.
     */
    suspend fun updateSkill(
        name: String,
        description: String,
        instructions: String,
    ): Result<Skill> = withContext(Dispatchers.IO) {
        val cleanDescription = description.trim()
        val cleanInstructions = instructions.trim()
        if (cleanDescription.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Skill description must not be empty")
            )
        }
        if (cleanInstructions.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Skill instructions must not be empty")
            )
        }
        if (cleanInstructions.codePointCount(0, cleanInstructions.length) > MAX_INSTRUCTIONS_CHARS) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "Skill instructions must be at most $MAX_INSTRUCTIONS_CHARS characters"
                )
            )
        }
        renderAndValidate(name, cleanDescription, cleanInstructions)
            .onFailure { return@withContext Result.failure(it) }
        val all = list()
        val skill = all.find { it.name == name }
            ?: return@withContext Result.failure(
                IllegalArgumentException("Skill `$name` was not found or is invalid")
            )
        val updated = skill.copy(description = cleanDescription, instructions = cleanInstructions)
        saveAll(all.map { if (it.id == skill.id) updated else it })
        AgentSkillRevision.bump()
        Result.success(updated)
    }

    /**
     * Mirrors `agent_delete_skill` (minus the reserved check: this
     * store has no bundled skills). The name must be a direct child
     * name; unknown names fail with the reference's message.
     */
    suspend fun deleteByName(name: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isDirectChildName(name)) {
            return@withContext Result.failure(
                IllegalArgumentException("Skill deletion target must be a direct child name")
            )
        }
        val all = list()
        val skill = all.find { it.name == name }
            ?: return@withContext Result.failure(
                IllegalArgumentException("Skill `$name` was not found")
            )
        saveAll(all.filter { it.id != skill.id })
        AgentSkillRevision.bump()
        Result.success(Unit)
    }

    /**
     * Mirrors `agent_import_skill` for `.md` files and skill
     * directories (a directory must contain a `SKILL.md`). `.zip` /
     * `.skill` archives are read for their single `SKILL.md`; see
     * [importSkillArchive]. Any other source fails with the
     * reference's `Upload a .md, .zip, or .skill file`.
     */
    suspend fun importSkill(sourcePath: String): Result<Skill> =
        withContext(Dispatchers.IO) {
            val source = runCatching { File(sourcePath).canonicalFile }.getOrElse {
                return@withContext Result.failure(
                    IllegalArgumentException("Failed to resolve the selected skill: ${it.message}")
                )
            }
            // Unlike Rust's `canonicalize`, `canonicalFile` does not fail
            // for a missing file: check existence explicitly.
            if (!source.exists()) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "Failed to resolve the selected skill: No such file or directory"
                    )
                )
            }
            if (source.isDirectory) {
                val manifest = File(source, "SKILL.md")
                if (!manifest.isFile || manifest.isSymlink()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("The selected folder must contain a SKILL.md file")
                    )
                }
                val parsed = parseSkillMarkdown(manifest.readText())
                    .getOrElse { return@withContext Result.failure(it) }
                return@withContext storeImported(parsed)
            }
            if (!source.isFile || source.isSymlink()) {
                return@withContext Result.failure(
                    IllegalArgumentException("The selected skill must be a regular file or directory")
                )
            }
            val extension = source.extension.lowercase()
            when (extension) {
                "md" -> {
                    if (source.length() > MAX_IMPORTED_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException(
                                "Uploaded skill exceeds the limit of ${MAX_IMPORTED_BYTES / 1024 / 1024} MiB"
                            )
                        )
                    }
                    val parsed = parseSkillMarkdown(source.readText())
                        .getOrElse { return@withContext Result.failure(it) }
                    storeImported(parsed)
                }
                "zip", "skill" -> importSkillArchive(source)
                else -> Result.failure(
                    IllegalArgumentException("Upload a .md, .zip, or .skill file")
                )
            }
        }

    /**
     * Mirrors `agent_export_skill`: writes a `.skill` ZIP archive
     * holding the skill's `SKILL.md` (the reference's export format
     * for a single-file skill). The target must end in `.skill` and
     * its parent directory must exist.
     */
    suspend fun exportSkill(name: String, targetPath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val skill = list().find { it.name == name }
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Skill `$name` was not found or is invalid")
                )
            val target = File(targetPath)
            if (!target.extension.equals("skill", ignoreCase = true)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Exported skills must use the .skill extension")
                )
            }
            val parent = target.parentFile ?: File(".")
            if (!parent.isDirectory) {
                return@withContext Result.failure(
                    IllegalArgumentException("Skill export destination directory does not exist")
                )
            }
            renderAndValidate(skill.name, skill.description, skill.instructions)
                .onFailure { return@withContext Result.failure(it) }
            val temp = File(parent, ".${target.name}.tmp-${UUID.randomUUID()}")
            try {
                ZipOutputStream(temp.outputStream().buffered()).use { zip ->
                    zip.putNextEntry(java.util.zip.ZipEntry("SKILL.md"))
                    zip.write(
                        renderSkillMarkdown(skill.name, skill.description, skill.instructions)
                            .toByteArray(Charsets.UTF_8)
                    )
                    zip.closeEntry()
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Failed to finalize skill archive")
                    )
                }
            } catch (e: Exception) {
                temp.delete()
                return@withContext Result.failure(e)
            }
            Result.success(Unit)
        }

    /** Stores an imported skill; fails on a duplicate name. */
    private suspend fun storeImported(parsed: ParsedSkillFile): Result<Skill> {
        val all = list()
        if (all.any { it.name == parsed.name }) {
            return Result.failure(
                IllegalArgumentException("A skill named `${parsed.name}` already exists")
            )
        }
        val skill = Skill(
            id = newId(),
            name = parsed.name,
            description = parsed.description,
            instructions = parsed.body,
            enabled = true,
            uploaded = true,
        )
        saveAll(all + skill)
        AgentSkillRevision.bump()
        return Result.success(skill)
    }

    /**
     * Reads the single `SKILL.md` out of a `.zip`/`.skill` archive.
     * Any other file in the archive fails: this store cannot hold
     * supporting files, and silently dropping them would break the
     * skill (dangling `requires_scripts` / references).
     */
    private suspend fun importSkillArchive(source: File): Result<Skill> {
        val manifestBytes: ByteArray
        try {
            ZipFile(source).use { zip ->
                val entries = java.util.Collections.list(zip.entries())
                val manifests = entries.filter { !it.isDirectory && it.name.substringAfterLast('/').substringAfterLast('\\') == "SKILL.md" }
                if (manifests.isEmpty()) {
                    return Result.failure(
                        IllegalArgumentException("Archive must include a SKILL.md file")
                    )
                }
                if (manifests.size > 1) {
                    return Result.failure(
                        IllegalArgumentException("Archive must contain exactly one SKILL.md file")
                    )
                }
                val others = entries.filter { !it.isDirectory && it != manifests.single() }
                if (others.isNotEmpty()) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Imported skill contains supporting files, which are not stored on this device: ${others.first().name}"
                        )
                    )
                }
                val manifest = manifests.single()
                if (manifest.size > MAX_IMPORTED_BYTES) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Uploaded skill exceeds the limit of ${MAX_IMPORTED_BYTES / 1024 / 1024} MiB"
                        )
                    )
                }
                manifestBytes = zip.getInputStream(manifest).readBytes()
            }
        } catch (e: Exception) {
            return Result.failure(
                IllegalArgumentException("Uploaded skill is not a valid ZIP archive: ${e.message}")
            )
        }
        val parsed = parseSkillMarkdown(String(manifestBytes, Charsets.UTF_8))
            .getOrElse { return Result.failure(it) }
        return storeImported(parsed)
    }

    /**
     * The reference's create path, in miniature: render the file the
     * skill would be stored as and re-parse it, so the manifest rules
     * (non-empty description, ≤512 chars, single line) apply with the
     * reference's messages. Also enforces the name rule and the
     * instructions size rule the render alone cannot catch.
     */
    private fun renderAndValidate(
        name: String,
        description: String,
        instructions: String,
    ): Result<Unit> {
        if (!isValidSkillName(name)) {
            return Result.failure(
                IllegalArgumentException(
                    "Skill name must be kebab-case (a-z, 0-9, '-'), 2-64 chars, not start/end with '-'"
                )
            )
        }
        if (instructions.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Skill instructions must not be empty")
            )
        }
        if (instructions.codePointCount(0, instructions.length) > MAX_INSTRUCTIONS_CHARS) {
            return Result.failure(
                IllegalArgumentException(
                    "Skill instructions must be at most $MAX_INSTRUCTIONS_CHARS characters"
                )
            )
        }
        parseSkillMarkdown(renderSkillMarkdown(name, description, instructions))
            .onFailure { return Result.failure(it) }
        return Result.success(Unit)
    }

    private fun File.isSymlink(): Boolean {
        return try {
            java.nio.file.Files.isSymbolicLink(toPath())
        } catch (_: Exception) {
            false
        }
    }

    /** One `Normal` path component, as the reference's delete guard. */
    internal fun isDirectChildName(name: String): Boolean {
        if (name.isEmpty()) return false
        if ('/' in name || '\\' in name) return false
        if (name == "." || name == "..") return false
        return true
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
