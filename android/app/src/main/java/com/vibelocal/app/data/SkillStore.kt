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

/** Maximum entries in an imported archive (reference `authoring.rs`). */
private const val MAX_ARCHIVE_ENTRIES = 512

/** Maximum files in an imported archive or directory (reference `authoring.rs`). */
private const val MAX_ARCHIVE_FILES = 256

/**
 * The reference's accepted tool names (`src-tauri/src/core/skills/
 * mod.rs`, `available_tool_names`, 48 names). A skill's
 * `requires_tools` entry outside this set is reported as unavailable
 * (reference `registry.rs`); the phone has no agent runtime, so no
 * required tool can run here yet — the list is the "known tool" set,
 * not the "runnable here" set, and the Skills screen already says
 * agent mode is not on this phone.
 */
internal val KNOWN_TOOL_NAMES: Set<String> = setOf(
    "tool.view", "skill.view", "skill.run_script", "os.shell.run",
    "os.fs.read", "os.fs.write", "os.fs.mkdir", "os.fs.trash",
    "os.fs.list", "os.fs.glob", "os.fs.grep", "os.fs.edit",
    "os.fs.read_document", "os.fs.archive.list", "os.fs.archive.read_entry",
    "os.fs.archive.extract", "os.fs.hash", "os.fs.diff", "os.fs.patch",
    "os.git.status", "os.git.log", "os.git.diff", "os.git.show",
    "os.git.blame", "os.git.branch", "os.proc.list", "os.proc.kill",
    "os.code.symbols", "os.code.find", "os.code.refs", "os.proc.spawn",
    "os.proc.read", "os.proc.write", "os.proc.stop", "os.http.request",
    "os.web.search", "os.web.fetch", "docs.list", "docs.retrieve",
    "docs.chunks", "os.media.transcribe", "os.media.youtube",
    "vision.describe", "os.clipboard.read", "os.clipboard.write",
    "os.notify", "reply", "finish",
)

/**
 * Agent skills (parity spec §2.11, route `/skills/`). Stored at
 * `<dataDir>/skills.json`. A skill is a name, a description and its
 * instructions text; an uploaded `.md` file becomes a skill whose
 * instructions are the file's text. Supporting files (a skill
 * directory's extra files, or an archive's entries beside `SKILL.md`)
 * live under `<dataDir>/skill-files/<skill id>/`, mirroring the
 * reference's per-skill directory.
 *
 * Frontmatter fields with a home here are stored and surfaced:
 * `version`, `requires_tools`, `requires_scripts`, `dangerous`,
 * `platforms` (all parsed on import, kept on update, written on
 * export) and `modifiedAtMs` (the manifest's mtime at import, the
 * edit time after a create/update). `compatible` and
 * `unavailableReasons` are derived on read, exactly as the reference
 * registry derives them at list time.
 *
 * Two registry fields have deliberately NO home here: `reserved`
 * (Vibe Local has no bundled skills — every skill is editable and
 * deletable, so `reserved` is always false and there is nothing to
 * store) and `error` (a per-read diagnostic for a broken skill; this
 * store holds only valid skills, and a broken import fails at import
 * time with the error surfaced to the caller, not persisted).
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
    /** Manifest `version` (`0.0.0` when the file omits it). */
    val version: String = "0.0.0",
    /** Manifest `requires_tools` (deduped, in file order). */
    val requiresTools: List<String> = emptyList(),
    /** Manifest `requires_scripts` (deduped, in file order). */
    val requiresScripts: List<String> = emptyList(),
    /** Manifest `dangerous` flag. */
    val dangerous: Boolean = false,
    /** Manifest `platforms`; null when omitted (compatible everywhere). */
    val platforms: List<String>? = null,
    /** Manifest mtime in ms at import, edit time after create/update; null for pre-existing entries. */
    val modifiedAtMs: Long? = null,
    /** Files beside the manifest, under `skill-files/<id>/`; derived from disk on read, never stored. */
    val supportingFiles: Int = 0,
) {
    /**
     * The reference's platform check (`registry.rs`): a missing list
     * means compatible everywhere. The reference's platforms are
     * `darwin` / `linux` / `win32` — Android is none of them, so this
     * maps Android to `linux` (the kernel it runs on): a skill for
     * `linux` counts as compatible here, a `darwin`- or `win32`-only
     * skill does not.
     */
    val compatible: Boolean get() = platforms == null || "linux" in platforms

    /** One `Required tool \`X\` is unavailable` per required tool outside the reference's known set. */
    val unavailableReasons: List<String> get() = requiresTools
        .filter { it !in KNOWN_TOOL_NAMES }
        .map { "Required tool `$it` is unavailable" }
}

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
        val all = list().filter { it.id != skill.id } +
            skill.copy(modifiedAtMs = System.currentTimeMillis())
        saveAll(all)
        AgentSkillRevision.bump()
    }

    /**
     * The UI toggle path: flips `enabled` only. Unlike [save] it does
     * not touch `modifiedAtMs` — the reference's `modifiedAtMs` is the
     * `SKILL.md` mtime, and toggling does not rewrite the file.
     */
    suspend fun setEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        saveAll(list().map { if (it.id == id) it.copy(enabled = enabled) else it })
        AgentSkillRevision.bump()
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
        deleteSkillFiles(id)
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
    // * The reference's registry fields with no home here (`reserved`,
    //   `error`) are not stored: there are no bundled/reserved skills,
    //   and a broken skill is rejected at import instead of listed as
    //   a diagnostic. Everything else the registry reports (`version`,
    //   `requiresTools`, `requiresScripts`, `dangerous`, `platforms`,
    //   `modifiedAtMs`, `compatible`, `unavailableReasons`) is stored
    //   or derived on read — see [Skill].
    // * `refresh()` is `list()`, as in the reference.
    // * Archive import (`.zip`/`.skill`) reads the `SKILL.md` plus its
    //   supporting files into `skill-files/<id>/` (reference
    //   `authoring.rs`: at most 512 entries, 256 files, 10 MiB total);
    //   export writes the same shape back. Directory import copies the
    //   directory's extra files the same way.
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
            modifiedAtMs = System.currentTimeMillis(),
        )
        saveAll(all + skill)
        AgentSkillRevision.bump()
        Result.success(skill)
    }

    /**
     * Mirrors `agent_update_skill`: the skill must exist, only the
     * description and instructions change (id, enabled, uploaded,
     * version, tools, scripts, danger flag and platforms are
     * preserved; `modifiedAtMs` moves to now, as a rewritten
     * manifest's mtime would), and the same validation as create applies.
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
        val all = list()
        val skill = all.find { it.name == name }
            ?: return@withContext Result.failure(
                IllegalArgumentException("Skill `$name` was not found or is invalid")
            )
        renderAndValidate(
            name, cleanDescription, cleanInstructions,
            version = skill.version,
            requiresTools = skill.requiresTools,
            requiresScripts = skill.requiresScripts,
            dangerous = skill.dangerous,
            platforms = skill.platforms,
        ).onFailure { return@withContext Result.failure(it) }
        val updated = skill.copy(
            description = cleanDescription,
            instructions = cleanInstructions,
            // The manifest is rewritten, so its mtime moves; version,
            // tools, scripts, danger flag and platforms are preserved,
            // exactly as the reference's update keeps them.
            modifiedAtMs = System.currentTimeMillis(),
        )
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
        deleteSkillFiles(skill.id)
        AgentSkillRevision.bump()
        Result.success(Unit)
    }

    /**
     * Mirrors `agent_import_skill` for `.md` files and skill
     * directories (a directory must contain a `SKILL.md`; its other
     * files are stored beside the skill, see [installDirectoryFiles]).
     * `.zip` / `.skill` archives are read for their `SKILL.md` plus
     * supporting files; see [importSkillArchive]. Any other source
     * fails with the reference's `Upload a .md, .zip, or .skill file`.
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
                return@withContext storeImported(parsed, manifest.lastModified()) { id ->
                    installDirectoryFiles(source, id)
                }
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
                    storeImported(parsed, source.lastModified())
                }
                "zip", "skill" -> importSkillArchive(source)
                else -> Result.failure(
                    IllegalArgumentException("Upload a .md, .zip, or .skill file")
                )
            }
        }

    /**
     * Mirrors `agent_export_skill`: writes a `.skill` ZIP archive
     * holding the skill's `SKILL.md` plus its supporting files (the
     * reference's export format is a ZIP of the skill directory).
     * The target must end in `.skill` and its parent directory must
     * exist. A symlinked supporting file fails the export instead of
     * being followed out of the skill directory.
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
            renderAndValidate(
                skill.name, skill.description, skill.instructions,
                version = skill.version,
                requiresTools = skill.requiresTools,
                requiresScripts = skill.requiresScripts,
                dangerous = skill.dangerous,
                platforms = skill.platforms,
            ).onFailure { return@withContext Result.failure(it) }
            val temp = File(parent, ".${target.name}.tmp-${UUID.randomUUID()}")
            try {
                ZipOutputStream(temp.outputStream().buffered()).use { zip ->
                    zip.putNextEntry(java.util.zip.ZipEntry("SKILL.md"))
                    zip.write(
                        renderSkillMarkdown(
                            skill.name, skill.description, skill.instructions,
                            version = skill.version,
                            requiresTools = skill.requiresTools,
                            requiresScripts = skill.requiresScripts,
                            dangerous = skill.dangerous,
                            platforms = skill.platforms,
                        ).toByteArray(Charsets.UTF_8)
                    )
                    zip.closeEntry()
                    val dir = skillFilesDir(skill.id)
                    if (dir.isDirectory) {
                        val files = dir.walkTopDown()
                            .filter { it.isFile }
                            .sortedBy { it.relativeTo(dir).path }
                            .toList()
                        for (f in files) {
                            if (f.isSymlink()) {
                                return@withContext Result.failure(
                                    IllegalArgumentException(
                                        "Skill file `${f.name}` is a symbolic link and cannot be exported"
                                    )
                                )
                            }
                            val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
                            zip.putNextEntry(java.util.zip.ZipEntry(rel))
                            f.inputStream().buffered().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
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

    /**
     * Stores an imported skill; fails on a duplicate name. The
     * manifest's frontmatter is stored, not dropped (see [Skill]).
     * [installFiles] runs before the record is written: it populates
     * `skill-files/<new id>/` with the supporting files, and a failure
     * there leaves neither a record nor a directory behind.
     */
    private suspend fun storeImported(
        parsed: ParsedSkillFile,
        modifiedAtMs: Long,
        installFiles: ((String) -> Result<Unit>)? = null,
    ): Result<Skill> {
        val all = list()
        if (all.any { it.name == parsed.name }) {
            return Result.failure(
                IllegalArgumentException("A skill named `${parsed.name}` already exists")
            )
        }
        val id = newId()
        installFiles?.invoke(id)?.onFailure {
            deleteSkillFiles(id)
            return Result.failure(it)
        }
        val skill = Skill(
            id = id,
            name = parsed.name,
            description = parsed.description,
            instructions = parsed.body,
            enabled = true,
            uploaded = true,
            version = parsed.version,
            requiresTools = parsed.requiresTools,
            requiresScripts = parsed.requiresScripts,
            dangerous = parsed.dangerous,
            platforms = parsed.platforms,
            modifiedAtMs = modifiedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
            supportingFiles = supportingFileCount(id),
        )
        saveAll(all + skill)
        AgentSkillRevision.bump()
        return Result.success(skill)
    }

    /**
     * Reads a `.zip`/`.skill` archive: exactly one `SKILL.md` plus
     * its supporting files, which are stored under
     * `skill-files/<id>/` (reference `authoring.rs`: at most 512
     * entries, 256 files, 10 MiB total). Entry names must stay inside
     * the skill directory (zip-slip rejected); directory entries
     * create directories, everything else is a file.
     *
     * Deviation, recorded: the reference also rejects symlinked
     * entries, which it can see in the archive's Unix mode bits.
     * `java.util.zip` does not surface those bits, so this extractor
     * cannot tell a symlink entry from a regular one — but it never
     * creates a symlink either (every entry is written as a regular
     * file), so a symlink entry degrades to a regular file holding
     * the link-target text, and no path can escape the skill
     * directory. The scripts cannot execute on this phone anyway
     * (no agent mode).
     */
    private suspend fun importSkillArchive(source: File): Result<Skill> {
        val manifestName: String
        val manifestBytes: ByteArray
        val manifestTime: Long
        try {
            ZipFile(source).use { zip ->
                val entries = java.util.Collections.list(zip.entries())
                if (entries.size > MAX_ARCHIVE_ENTRIES) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Imported skill exceeds the limit of $MAX_ARCHIVE_ENTRIES archive entries"
                        )
                    )
                }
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
                val manifest = manifests.single()
                manifestName = manifest.name
                manifestTime = manifest.time
                manifestBytes = zip.getInputStream(manifest).readCapped(MAX_IMPORTED_BYTES)
                    ?: return Result.failure(
                        IllegalArgumentException(
                            "Uploaded skill exceeds the limit of ${MAX_IMPORTED_BYTES / 1024 / 1024} MiB"
                        )
                    )
            }
        } catch (e: Exception) {
            return Result.failure(
                IllegalArgumentException("Uploaded skill is not a valid ZIP archive: ${e.message}")
            )
        }
        val parsed = parseSkillMarkdown(String(manifestBytes, Charsets.UTF_8))
            .getOrElse { return Result.failure(it) }
        return storeImported(parsed, manifestTime) { id ->
            installArchiveFiles(source, manifestName, id)
        }
    }

    /** Supporting-file directory for one skill id. */
    private fun skillFilesDir(id: String): File =
        File(File(dataDirs.dataDirPath, "skill-files"), id)

    /** Files beside the manifest for one skill id (0 when none). */
    private fun supportingFileCount(id: String): Int {
        val dir = skillFilesDir(id)
        if (!dir.isDirectory) return 0
        return dir.walkTopDown().count { it.isFile }
    }

    /** Deletes a skill's supporting-file directory, if any. */
    private fun deleteSkillFiles(id: String) {
        skillFilesDir(id).deleteRecursively()
    }

    /**
     * Copies a skill directory's files beside `SKILL.md` into
     * `skill-files/<id>/`, preserving relative paths. Rejects a
     * second `SKILL.md` anywhere (the archive rule is exactly one),
     * symlinks, and anything over the import budget (256 files,
     * 10 MiB total).
     */
    private fun installDirectoryFiles(sourceDir: File, id: String): Result<Unit> {
        return runCatching {
            val root = sourceDir.canonicalFile
            val files = root.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.relativeTo(root).path }
                .toList()
            if (files.size > MAX_ARCHIVE_FILES) {
                throw IllegalArgumentException(
                    "Imported skill exceeds the limit of $MAX_ARCHIVE_FILES files"
                )
            }
            var total = 0L
            for (f in files) {
                if (f.isSymlink()) {
                    throw IllegalArgumentException(
                        "Skill file `${f.name}` is a symbolic link and cannot be imported"
                    )
                }
                val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                if (rel == "SKILL.md") continue // the manifest itself
                if (f.name == "SKILL.md") {
                    throw IllegalArgumentException("Archive must contain exactly one SKILL.md file")
                }
                total += f.length()
                if (total > MAX_IMPORTED_BYTES) {
                    throw IllegalArgumentException(
                        "Uploaded skill exceeds the limit of ${MAX_IMPORTED_BYTES / 1024 / 1024} MiB"
                    )
                }
            }
            val dest = skillFilesDir(id)
            for (f in files) {
                val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                if (rel == "SKILL.md") continue
                val target = File(dest, rel)
                target.parentFile?.mkdirs()
                f.inputStream().buffered().use { input ->
                    target.outputStream().buffered().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    /**
     * Extracts an archive's non-manifest entries into
     * `skill-files/<id>/`, preserving archive-relative paths. Rejects
     * zip-slip (an entry whose canonical path escapes the skill
     * directory) and anything over the import budget (256 files,
     * 10 MiB total, counted from bytes actually read — a lying
     * `ZipEntry.size` cannot smuggle a bigger file in).
     */
    private fun installArchiveFiles(source: File, manifestName: String, id: String): Result<Unit> {
        return runCatching {
            val dest = skillFilesDir(id).canonicalFile
            var fileCount = 0
            var total = 0L
            ZipFile(source).use { zip ->
                val entries = java.util.Collections.list(zip.entries())
                for (entry in entries) {
                    if (entry.isDirectory) {
                        val dir = containedChild(dest, entry.name)
                        dir.mkdirs()
                        continue
                    }
                    if (entry.name == manifestName) continue
                    fileCount++
                    if (fileCount > MAX_ARCHIVE_FILES) {
                        throw IllegalArgumentException(
                            "Imported skill exceeds the limit of $MAX_ARCHIVE_FILES files"
                        )
                    }
                    val target = containedChild(dest, entry.name)
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).buffered().use { input ->
                        target.outputStream().buffered().use { output ->
                            total += copyCapped(input, output, MAX_IMPORTED_BYTES - total)
                        }
                    }
                }
            }
        }.onFailure { deleteSkillFiles(id) }
    }

    /** Resolves [name] inside [dir], rejecting absolute names and `..` escapes. */
    private fun containedChild(dir: File, name: String): File {
        if (name.startsWith("/") || name.startsWith("\\") || name.contains(":")) {
            throw IllegalArgumentException("Archive entry `$name` is not a relative path")
        }
        val target = File(dir, name).canonicalFile
        if (!target.path.startsWith(dir.path + File.separator) && target != dir) {
            throw IllegalArgumentException("Archive entry `$name` escapes the skill directory")
        }
        return target
    }

    /**
     * Copies at most [remaining] bytes; returns the bytes copied and
     * throws when the stream holds more (so a file over the remaining
     * budget fails instead of being silently truncated).
     */
    private fun copyCapped(input: java.io.InputStream, output: java.io.OutputStream, remaining: Long): Long {
        val buffer = ByteArray(8192)
        var copied = 0L
        while (copied < remaining) {
            val want = minOf(buffer.size.toLong(), remaining - copied).toInt()
            val n = input.read(buffer, 0, want)
            if (n < 0) break
            output.write(buffer, 0, n)
            copied += n
        }
        if (copied >= remaining && input.read() >= 0) {
            throw IllegalArgumentException(
                "Uploaded skill exceeds the limit of ${MAX_IMPORTED_BYTES / 1024 / 1024} MiB"
            )
        }
        return copied
    }

    /** Reads at most [cap] bytes, or null when the stream holds more. */
    private fun java.io.InputStream.readCapped(cap: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        return try {
            copyCapped(this, out, cap)
            out.toByteArray()
        } catch (_: IllegalArgumentException) {
            null
        }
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
        version: String = "0.0.0",
        requiresTools: List<String> = emptyList(),
        requiresScripts: List<String> = emptyList(),
        dangerous: Boolean = false,
        platforms: List<String>? = null,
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
        parseSkillMarkdown(
            renderSkillMarkdown(
                name, description, instructions,
                version = version,
                requiresTools = requiresTools,
                requiresScripts = requiresScripts,
                dangerous = dangerous,
                platforms = platforms,
            )
        ).onFailure { return Result.failure(it) }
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
            val obj = JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("description", s.description)
                .put("instructions", s.instructions)
                .put("enabled", s.enabled)
                .put("uploaded", s.uploaded)
                .put("version", s.version)
                .put("requires_tools", JSONArray(s.requiresTools))
                .put("requires_scripts", JSONArray(s.requiresScripts))
                .put("dangerous", s.dangerous)
            if (s.platforms != null) obj.put("platforms", JSONArray(s.platforms))
            if (s.modifiedAtMs != null) obj.put("modified_at_ms", s.modifiedAtMs)
            arr.put(obj)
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
            version = o.optString("version").takeIf { it.isNotBlank() } ?: "0.0.0",
            requiresTools = o.optJSONArray("requires_tools")?.stringList() ?: emptyList(),
            requiresScripts = o.optJSONArray("requires_scripts")?.stringList() ?: emptyList(),
            dangerous = o.optBoolean("dangerous", false),
            platforms = o.optJSONArray("platforms")?.stringList(),
            modifiedAtMs = if (o.isNull("modified_at_ms")) null else o.optLong("modified_at_ms"),
            supportingFiles = supportingFileCount(id),
        )
    }

    private fun JSONArray.stringList(): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until length()) {
            val s = optString(i)
            if (s.isNotBlank() && s !in out) out += s
        }
        return out
    }
}
