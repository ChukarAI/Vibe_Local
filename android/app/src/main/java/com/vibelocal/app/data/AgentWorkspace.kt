package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

/**
 * Agent workspace files (port of the reference
 * `src-tauri/src/core/workspace_files/mod.rs`,
 * `src-tauri/src/core/workspace.rs` and
 * `src-tauri/src/core/chat_exec/workdir.rs`).
 *
 * The agent's working directory on this device: by default
 * `<data>/agent-workspace` (created on demand), or a chat workdir
 * `<data>/agent-workspace/chat/<threadId>` when a root is resolved by
 * thread id. Every path a command touches must resolve inside the
 * chosen root — `..` and symlinks that escape it are rejected, as in
 * the reference.
 *
 * The IPC contracts (command names + args shapes) are pinned by
 * `crates/vibe-local-agent` (`ipc`); the backend rules and error
 * strings below mirror the reference. Differences from the reference,
 * all deliberate:
 * * There is no desktop process working directory on Android: a
 *   relative working-dir path resolves against the JVM's `user.dir`
 *   (the closest mapping of "process cwd").
 * * `~` expands against the JVM's `user.home`, which may be unset on
 *   Android — then it fails with the reference's
 *   `Could not resolve home directory`.
 * * `maxBytes` is a `Long` (the reference uses `usize`); it is
 *   clamped to 1..1 MiB before use either way.
 */
class AgentWorkspace(private val dataDirs: DataDirManager) {

    /** Default workspace directory name (reference `workspace.rs`). */
    fun defaultWorkspaceDir(): File = File(dataDirs.dataDirPath, DEFAULT_AGENT_WORKSPACE_DIR)

    /**
     * Mirrors `agent_workspace_root`: resolves the root for an explicit
     * path, a thread id, or neither (the default workspace). A given
     * path wins over a thread id.
     */
    suspend fun resolveRoot(path: String?, threadId: String?): Result<AgentWorkspaceRoot> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = if (path == null && threadId != null) {
                    ensureChatWorkdir(threadId)
                } else {
                    resolveWorkingDir(path)
                }
                val canonical = root.canonicalFile
                AgentWorkspaceRoot(
                    rootId = rootIdForPath(canonical),
                    path = canonical.path,
                    name = canonical.name.ifEmpty { canonical.path },
                )
            }
        }

    /**
     * Mirrors `agent_workspace_list`: entries of the directory at the
     * request's relative path (the root itself when omitted), sorted
     * directories-first, then by lowercased name.
     */
    suspend fun list(request: AgentWorkspaceRequest): Result<List<AgentWorkspaceEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (root, path) = resolveWorkspacePath(request, request.effectiveRelativePath() ?: "")
                listWorkspaceDirectory(root, path)
            }
        }

    /** Mirrors `agent_workspace_stat`: metadata for one file. */
    suspend fun stat(request: AgentWorkspaceRequest): Result<AgentWorkspaceFile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val relative = request.effectiveRelativePath()
                    ?: throw IllegalArgumentException("Workspace file path is required")
                val (root, path) = resolveWorkspacePath(request, relative)
                val attributes = workspaceFileAttributes(path)
                AgentWorkspaceFile(
                    path = workspaceRelativePath(root, path),
                    absolutePath = path.path,
                    size = attributes.size(),
                    modifiedMs = attributes.lastModifiedTime().toMillis(),
                    extension = asciiLowercase(path.extension),
                )
            }
        }

    /** Mirrors `agent_workspace_resolve_path`: the absolute path. */
    suspend fun resolvePath(request: AgentWorkspaceRequest): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val relative = request.effectiveRelativePath()
                    ?: throw IllegalArgumentException("Workspace path is required")
                val (_, path) = resolveWorkspacePath(request, relative)
                path.path
            }
        }

    /** Mirrors `agent_workspace_read_text`: file text, possibly truncated. */
    suspend fun readText(request: AgentWorkspaceRequest): Result<AgentWorkspaceText> =
        withContext(Dispatchers.IO) {
            runCatching {
                val relative = request.effectiveRelativePath()
                    ?: throw IllegalArgumentException("Workspace file path is required")
                val (root, path) = resolveWorkspacePath(request, relative)
                workspaceFileAttributes(path)
                val limit = (request.maxBytes ?: DEFAULT_WORKSPACE_TEXT_BYTES)
                    .coerceIn(1, MAX_WORKSPACE_TEXT_BYTES)
                val (content, truncated) = readWorkspaceText(path, limit.toInt())
                AgentWorkspaceText(
                    path = workspaceRelativePath(root, path),
                    content = content,
                    truncated = truncated,
                )
            }
        }

    // -- Resolution ---------------------------------------------------------

    private fun ensureChatWorkdir(threadId: String): File {
        if (!isValidSessionId(threadId)) {
            throw IllegalArgumentException("threadId must be a safe single path component")
        }
        val root = File(File(defaultWorkspaceDir(), CHAT_DIR), threadId)
        // Legacy rename (Wave I): the agent state dir was `.atomic`
        // (the reference app's name); it is now `.vibe-local`. The app
        // was only ever installed as a debug APK, so a best-effort
        // one-time rename of the old dir is enough — if it fails (or
        // the old dir never existed) the new dir is simply created
        // empty and nothing reads the old path afterwards.
        val legacyAtomicDir = File(root, ".atomic")
        val vibeLocalDir = File(root, ".vibe-local")
        if (legacyAtomicDir.isDirectory && !vibeLocalDir.exists()) {
            legacyAtomicDir.renameTo(vibeLocalDir)
        }
        for (dir in listOf(root, File(root, ".tmp"), File(root, ".packages"), File(root, ".bun"), vibeLocalDir)) {
            try {
                dir.mkdirs()
            } catch (e: Exception) {
                throw IllegalStateException("Could not create '${dir.path}': ${e.message}")
            }
            if (!dir.isDirectory) {
                throw IllegalStateException("Could not create '${dir.path}'")
            }
        }
        return root
    }

    /** One non-empty path component of at most 128 chars. */
    internal fun isValidSessionId(sessionId: String): Boolean {
        if (sessionId.isEmpty() || sessionId.length > 128) return false
        if ('/' in sessionId || '\\' in sessionId) return false
        if (sessionId == "." || sessionId == "..") return false
        return true
    }

    private fun resolveWorkingDir(value: String?): File {
        val path = if (value.isNullOrBlank()) {
            val workspace = defaultWorkspaceDir()
            try {
                workspace.mkdirs()
            } catch (e: Exception) {
                throw IllegalStateException(
                    "Failed to create default Agent workspace '${workspace.path}': ${e.message}"
                )
            }
            if (!workspace.isDirectory) {
                throw IllegalStateException(
                    "Failed to create default Agent workspace '${workspace.path}'"
                )
            }
            workspace
        } else {
            val expanded = expandHome(value)
            val normalized = lexicalNormalize(expanded)
            val absolute = if (File(normalized).isAbsolute) {
                normalized
            } else {
                val cwd = System.getProperty("user.dir") ?: "/"
                lexicalNormalize(File(cwd, normalized).path)
            }
            val file = File(absolute)
            if (!file.exists()) {
                val reason = runCatching {
                    Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                }.exceptionOrNull()?.message ?: "No such file or directory"
                throw IllegalArgumentException(
                    "Invalid working directory '$absolute': $reason"
                )
            }
            if (!file.isDirectory) {
                throw IllegalArgumentException("Working directory is not a directory: $absolute")
            }
            file
        }
        return try {
            path.canonicalFile
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not resolve working directory: ${e.message}")
        }
    }

    private fun resolveWorkspacePath(
        request: AgentWorkspaceRequest,
        relative: String,
    ): Pair<File, File> {
        val requestedRoot = request.rootPath ?: request.workingDir
        val root = resolveWorkingDir(requestedRoot)
        val rootId = request.rootId
        if (rootId != null && rootId != rootIdForPath(root)) {
            throw IllegalArgumentException(
                "Workspace root identifier does not match its canonical path"
            )
        }
        val candidate = resolveWorkspaceCandidate(root, relative)
        return root to candidate
    }

    private fun resolveWorkspaceCandidate(root: File, relative: String): File {
        if (relative.startsWith("/")) {
            throw IllegalArgumentException(
                "Workspace path must be relative and stay inside the workspace"
            )
        }
        val components = relative.split('/').filter { it.isNotEmpty() }
        if (components.any { it == ".." }) {
            throw IllegalArgumentException(
                "Workspace path must be relative and stay inside the workspace"
            )
        }
        val candidate = try {
            File(root, relative).canonicalFile
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not resolve workspace path: ${e.message}")
        }
        if (!candidate.toPath().startsWith(root.toPath())) {
            throw IllegalArgumentException(
                "Workspace path escapes the selected Agent workspace"
            )
        }
        return candidate
    }

    private fun listWorkspaceDirectory(root: File, path: File): List<AgentWorkspaceEntry> {
        val attributes = try {
            Files.readAttributes(path.toPath(), BasicFileAttributes::class.java)
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not inspect '${path.path}': ${e.message}")
        }
        if (!attributes.isDirectory) {
            throw IllegalArgumentException("Workspace path is not a directory: ${path.path}")
        }
        val files = path.listFiles()
            ?: throw IllegalArgumentException("Could not list '${path.path}'")
        val entries = files.map { entry ->
            val entryAttributes = runCatching {
                Files.readAttributes(entry.toPath(), BasicFileAttributes::class.java)
            }.getOrNull()
            val kind = when {
                entryAttributes == null -> "unknown"
                entryAttributes.isDirectory -> "directory"
                else -> "file"
            }
            AgentWorkspaceEntry(
                name = entry.name,
                path = workspaceRelativePath(root, entry),
                kind = kind,
                size = if (entryAttributes?.isRegularFile == true) entryAttributes.size() else null,
                modifiedMs = entryAttributes?.lastModifiedTime()?.toMillis(),
            )
        }
        return entries.sortedWith(
            compareBy<AgentWorkspaceEntry> { if (it.kind == "directory") 0 else 1 }
                .thenBy { it.name.lowercase() }
        )
    }

    private fun workspaceFileAttributes(path: File): BasicFileAttributes {
        val attributes = try {
            Files.readAttributes(path.toPath(), BasicFileAttributes::class.java)
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not inspect '${path.path}': ${e.message}")
        }
        if (!attributes.isRegularFile) {
            throw IllegalArgumentException("Workspace path is not a file: ${path.path}")
        }
        return attributes
    }

    private fun readWorkspaceText(path: File, limit: Int): Pair<String, Boolean> {
        val bytes = try {
            path.inputStream().buffered()
        } catch (e: Exception) {
            throw IllegalArgumentException("Could not open '${path.path}': ${e.message}")
        }.use { stream ->
            val buffer = ByteArray(limit + 1)
            var read = 0
            while (read < buffer.size) {
                val n = try {
                    stream.read(buffer, read, buffer.size - read)
                } catch (e: Exception) {
                    throw IllegalArgumentException("Could not read '${path.path}': ${e.message}")
                }
                if (n < 0) break
                read += n
            }
            buffer.copyOf(read)
        }
        val truncated = bytes.size > limit
        val content = bytes.copyOf(minOf(bytes.size, limit))
        val validPrefix = utf8ValidPrefix(content)
        if (validPrefix == content.size) {
            return String(content, StandardCharsets.UTF_8) to truncated
        }
        // The reference keeps a truncated read whose only damage is an
        // incomplete sequence at the cut; any other invalid UTF-8 fails.
        if (truncated && validPrefix >= 0) {
            return String(content.copyOf(validPrefix), StandardCharsets.UTF_8) to true
        }
        throw IllegalArgumentException("Workspace file is not valid UTF-8 text: ${path.path}")
    }

    /**
     * Length of the longest valid UTF-8 prefix of [bytes], or -1 when a
     * byte is invalid in context (not merely cut off at the end).
     */
    internal fun utf8ValidPrefix(bytes: ByteArray): Int {
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val width: Int
            var minSecond = 0x80
            var maxSecond = 0xBF
            when (b0) {
                in 0x00..0x7F -> {
                    i++
                    continue
                }
                in 0xC2..0xDF -> width = 2
                0xE0 -> {
                    width = 3
                    minSecond = 0xA0
                }
                in 0xE1..0xEC -> width = 3
                0xED -> {
                    width = 3
                    maxSecond = 0x9F
                }
                in 0xEE..0xEF -> width = 3
                0xF0 -> {
                    width = 4
                    minSecond = 0x90
                }
                in 0xF1..0xF3 -> width = 4
                0xF4 -> {
                    width = 4
                    maxSecond = 0x8F
                }
                else -> return -1
            }
            if (i + width > bytes.size) return i // incomplete at the end
            val b1 = bytes[i + 1].toInt() and 0xFF
            if (b1 !in minSecond..maxSecond) return -1
            for (j in 2 until width) {
                val bj = bytes[i + j].toInt() and 0xFF
                if (bj !in 0x80..0xBF) return -1
            }
            i += width
        }
        return bytes.size
    }

    private fun workspaceRelativePath(root: File, path: File): String {
        val relative = try {
            root.toPath().relativize(path.toPath())
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException(
                "Workspace path escapes the selected Agent workspace"
            )
        }
        return relative.joinToString("/") { it.toString() }
    }

    /** `root-{sha256 hex of the canonical path string}`. */
    fun rootIdForPath(path: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(path.path.toByteArray(StandardCharsets.UTF_8))
        return "root-" + hash.joinToString("") { "%02x".format(it) }
    }

    private fun expandHome(raw: String): String {
        if (raw == "~") {
            return System.getProperty("user.home")
                ?: throw IllegalArgumentException("Could not resolve home directory")
        }
        val rest = raw.removePrefix("~/").takeIf { it.length != raw.length }
            ?: raw.removePrefix("~\\").takeIf { it.length != raw.length }
        if (rest != null) {
            val home = System.getProperty("user.home")
                ?: throw IllegalArgumentException("Could not resolve home directory")
            return File(home, rest).path
        }
        return raw
    }

    /**
     * Lexical normalization: `.` dropped, `..` pops, as the reference's
     * `lexical_normalize` (no filesystem access, symlinks untouched).
     */
    internal fun lexicalNormalize(path: String): String {
        val absolute = path.startsWith("/")
        val out = ArrayDeque<String>()
        for (component in path.split('/')) {
            when (component) {
                "", "." -> Unit
                ".." -> out.removeLastOrNull()
                else -> out.addLast(component)
            }
        }
        val joined = out.joinToString("/")
        return if (absolute) "/$joined" else joined
    }

    private fun asciiLowercase(value: String): String {
        val chars = value.toCharArray()
        for (i in chars.indices) {
            if (chars[i] in 'A'..'Z') chars[i] = chars[i] + ('a' - 'A')
        }
        return String(chars)
    }

    companion object {
        const val DEFAULT_AGENT_WORKSPACE_DIR = "agent-workspace"
        const val DEFAULT_WORKSPACE_TEXT_BYTES: Long = 512 * 1024
        const val MAX_WORKSPACE_TEXT_BYTES: Long = 1024 * 1024
        private const val CHAT_DIR = "chat"
    }
}

/** `AgentWorkspaceRequest` (`types/agent.ts`): all fields optional. */
data class AgentWorkspaceRequest(
    val workingDir: String? = null,
    val rootId: String? = null,
    val rootPath: String? = null,
    val relativePath: String? = null,
    val path: String? = null,
    val maxBytes: Long? = null,
) {
    /** The relative path addressed: `relativePath`, else the `path` alias. */
    fun effectiveRelativePath(): String? = relativePath ?: path
}

/** `AgentWorkspaceRoot` (`types/agent.ts`). */
data class AgentWorkspaceRoot(
    val rootId: String,
    val path: String,
    val name: String,
)

/** `AgentWorkspaceEntry` (`types/agent.ts`). `kind` is one of `directory`, `file`, `unknown`. */
data class AgentWorkspaceEntry(
    val name: String,
    val path: String,
    val kind: String,
    val size: Long?,
    val modifiedMs: Long?,
)

/** `AgentWorkspaceFile` (`types/agent.ts`). */
data class AgentWorkspaceFile(
    val path: String,
    val absolutePath: String,
    val size: Long,
    val modifiedMs: Long?,
    val extension: String,
)

/** `AgentWorkspaceText` (`types/agent.ts`). */
data class AgentWorkspaceText(
    val path: String,
    val content: String,
    val truncated: Boolean,
)
