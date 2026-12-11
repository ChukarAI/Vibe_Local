package com.vibelocal.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.vibelocal.app.core.ModelFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Resolves the Vibe Local data directory and the models folder.
 *
 * Data dir — default: context.filesDir/vibe_data (internal, always
 * writable). Optional: a user-chosen USB OTG root via Storage Access
 * Framework with a persisted URI permission. Java-side I/O then goes
 * through DocumentFile; the native engine receives the derived
 * /storage/<volume> filesystem path.
 *
 * Models folder — where downloaded and manually added model files
 * live, resolved by [modelsFolderInfo] in this precedence (highest
 * first):
 *   1. A user-picked custom folder (SAF tree, [AppPrefs.modelsFolderUri]).
 *      The picked folder IS the models folder: models live directly in
 *      it. The picker exposes SD cards and USB flash drives as roots.
 *   2. An existing SAF data root's "<root>/models" (preserves the
 *      current OTG behaviour — nobody's models are silently moved).
 *   3. The default shared folder, "/storage/emulated/0/Vibe Local",
 *      when all-files access ([Environment.isExternalStorageManager])
 *      is granted. The app is sideloaded, not via Play, so
 *      MANAGE_EXTERNAL_STORAGE is viable; it is the only way the
 *      default works with zero user navigation (SAF cannot create a
 *      folder in the shared-storage root without the user picking it).
 *   4. The app-private "<dataDir>/models".
 *
 * Inside the models folder, files live in category subfolders
 * ([ModelCategory]): `llm/` for .gguf chat models, `voice/` for
 * Piper .onnx text-to-speech voices, `image-generation/` reserved
 * for a future image engine. Speech-to-text models live one level
 * deeper, in `voice/stt/` (Whisper GGML `.bin` files — see
 * [listSttModels]). LLM models are read from `llm/` AND
 * from the top level (backward compat — a .gguf dropped at the top
 * level before categories existed keeps working); new downloads and
 * imports land in `llm/`. On a name clash the `llm/` file wins.
 * Category folders are created lazily, only when the folder is in
 * use and something is listed or imported into them — an empty
 * category never litters the user's folder.
 *
 * A saved folder whose path is gone (drive unplugged) is UNAVAILABLE,
 * never silently fallen back from: the saved URI is kept so replugging
 * restores it, the models list is empty with an explanation, and new
 * downloads/imports are refused honestly. Note this deliberately does
 * NOT follow [restore]'s internal fallback for the data dir — that
 * fallback exists so chats and settings keep working; the models list
 * must never pretend a different folder's models are the user's.
 *
 * When all-files access is NOT granted, the state is PERMISSION_NEEDED
 * and the app-private folder is used as a fallback — the UI says so
 * instead of pretending the shared folder is in use.
 */
class DataDirManager(
    private val context: Context,
    private val prefs: AppPrefs,
) {

    sealed class Root {
        data class Internal(val dir: File) : Root()
        data class Saf(val treeUri: Uri, val fsPath: String) : Root()
    }

    /** Where the models folder came from. */
    enum class ModelsFolderKind { CUSTOM, SAF_DATA_ROOT, DEFAULT_EXTERNAL, INTERNAL }

    /** Whether the resolved models folder is usable right now. */
    enum class ModelsFolderState { IN_USE, PERMISSION_NEEDED, UNAVAILABLE }

    /**
     * One resolution of the models folder. [dir] is null when the folder
     * is only reachable through SAF (a non-external-storage provider)
     * or when it is unavailable; [fallbackPath] is set only for
     * PERMISSION_NEEDED (the app-private folder actually in use).
     */
    data class ModelsFolderInfo(
        val kind: ModelsFolderKind,
        val state: ModelsFolderState,
        val dir: File?,
        val treeUri: Uri?,
        /** Path shown in the UI, e.g. "Internal storage/Vibe Local". */
        val displayPath: String,
        val fallbackPath: String? = null,
    )

    private val _root = MutableStateFlow<Root>(restore())
    val root: StateFlow<Root> = _root.asStateFlow()

    /** Human readable location for the UI. */
    val rootLabel: String
        get() = when (val r = _root.value) {
            is Root.Internal -> r.dir.absolutePath
            is Root.Saf -> r.fsPath
        }

    /** Filesystem path handed to native startServer()/load/vibebench. */
    val dataDirPath: String
        get() = when (val r = _root.value) {
            is Root.Internal -> r.dir.absolutePath
            is Root.Saf -> r.fsPath
        }

    val isSaf: Boolean get() = _root.value is Root.Saf

    // ------------------------------------------------------------- switching

    fun useInternal() {
        prefs.safTreeUri = null
        _root.value = Root.Internal(internalDir())
    }

    /**
     * Persists access to a tree picked with ACTION_OPEN_DOCUMENT_TREE.
     * Returns false when the permission grant or path derivation fails.
     */
    fun useSafTree(uri: Uri): Boolean {
        return try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            val path = deriveFsPath(uri) ?: return false
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory) return false
            prefs.safTreeUri = uri.toString()
            _root.value = Root.Saf(uri, path)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Persists a user-picked MODELS folder (ACTION_OPEN_DOCUMENT_TREE).
     * The picked folder IS the models folder. Returns false when the
     * permission grant fails or the folder is not a readable directory
     * — nothing is persisted then, so a bad pick cannot strand the
     * models list. Accepts external-storage trees (path-derived) and
     * other providers (reachable only through SAF).
     */
    fun useModelsFolder(uri: Uri): Boolean {
        return try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            val unchecked = deriveFsPathUnchecked(uri)
            if (unchecked != null) {
                if (!File(unchecked).isDirectory) return false
            } else {
                val tree = DocumentFile.fromTreeUri(context, uri)
                if (tree == null || !tree.exists() || !tree.isDirectory) return false
            }
            prefs.modelsFolderUri = uri.toString()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Drops the custom models folder; resolution falls back to the
     * SAF data root, the default shared folder, or app-private, in
     * that order. */
    fun clearModelsFolder() {
        prefs.modelsFolderUri = null
    }

    /**
     * True when the app may read/write shared storage directly
     * (Android 11+ all-files access). Below API 30 there is no
     * all-files toggle and the shared root is reachable as before.
     */
    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    /**
     * Resolves the models folder, highest precedence first (see the
     * class KDoc). Recomputed on every call: the permission can change
     * while the app runs, and a drive can be unplugged at any time.
     */
    fun modelsFolderInfo(): ModelsFolderInfo {
        // (1) User-picked custom folder.
        prefs.modelsFolderUri?.let { saved ->
            runCatching { Uri.parse(saved) }.getOrNull()?.let { uri ->
                val unchecked = deriveFsPathUnchecked(uri)
                if (unchecked != null) {
                    val dir = File(unchecked)
                    return if (dir.isDirectory) {
                        ModelsFolderInfo(
                            ModelsFolderKind.CUSTOM, ModelsFolderState.IN_USE,
                            dir, uri, friendlyPath(unchecked),
                        )
                    } else {
                        ModelsFolderInfo(
                            ModelsFolderKind.CUSTOM, ModelsFolderState.UNAVAILABLE,
                            null, uri, friendlyPath(unchecked),
                        )
                    }
                }
                // Non-external-storage provider: SAF only, no fs path.
                val tree = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
                if (tree != null && tree.exists() && tree.isDirectory) {
                    return ModelsFolderInfo(
                        ModelsFolderKind.CUSTOM, ModelsFolderState.IN_USE,
                        null, uri, tree.name ?: uri.toString(),
                    )
                }
                return ModelsFolderInfo(
                    ModelsFolderKind.CUSTOM, ModelsFolderState.UNAVAILABLE,
                    null, uri, uri.toString(),
                )
            }
        }
        // (2) An existing SAF data root's <root>/models. A saved root
        // whose path is gone is UNAVAILABLE — never silently fall back
        // to another folder and lose the models list.
        prefs.safTreeUri?.let { saved ->
            runCatching { Uri.parse(saved) }.getOrNull()?.let { uri ->
                val unchecked = deriveFsPathUnchecked(uri)
                if (unchecked != null) {
                    val rootDir = File(unchecked)
                    val modelsDir = File(rootDir, "models")
                    return if (rootDir.isDirectory) {
                        ModelsFolderInfo(
                            ModelsFolderKind.SAF_DATA_ROOT, ModelsFolderState.IN_USE,
                            modelsDir, uri, friendlyPath(modelsDir.absolutePath),
                        )
                    } else {
                        ModelsFolderInfo(
                            ModelsFolderKind.SAF_DATA_ROOT, ModelsFolderState.UNAVAILABLE,
                            null, uri, friendlyPath(modelsDir.absolutePath),
                        )
                    }
                }
                val tree = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
                val models = tree?.findFile("models")
                if (models != null && models.exists() && models.isDirectory) {
                    return ModelsFolderInfo(
                        ModelsFolderKind.SAF_DATA_ROOT, ModelsFolderState.IN_USE,
                        null, uri, tree.name ?: uri.toString(),
                    )
                }
                return ModelsFolderInfo(
                    ModelsFolderKind.SAF_DATA_ROOT, ModelsFolderState.UNAVAILABLE,
                    null, uri, uri.toString(),
                )
            }
        }
        // (3) The default shared folder, when all-files access is granted.
        if (hasAllFilesAccess()) {
            val dir = defaultExternalModelsDir()
            val ready = runCatching { dir.mkdirs(); dir.isDirectory }.getOrDefault(false)
            return if (ready) {
                ModelsFolderInfo(
                    ModelsFolderKind.DEFAULT_EXTERNAL, ModelsFolderState.IN_USE,
                    dir, null, friendlyPath(dir.absolutePath),
                )
            } else {
                ModelsFolderInfo(
                    ModelsFolderKind.DEFAULT_EXTERNAL, ModelsFolderState.UNAVAILABLE,
                    null, null, friendlyPath(dir.absolutePath),
                )
            }
        }
        // (4) App-private fallback, stated honestly in the UI.
        val internal = File(internalDir(), "models").apply { mkdirs() }
        return ModelsFolderInfo(
            ModelsFolderKind.INTERNAL, ModelsFolderState.PERMISSION_NEEDED,
            internal, null, friendlyPath(defaultExternalModelsDir().absolutePath),
            fallbackPath = friendlyPath(internal.absolutePath),
        )
    }

    private fun restore(): Root {
        val saved = prefs.safTreeUri
        if (saved != null) {
            try {
                val uri = Uri.parse(saved)
                val path = deriveFsPath(uri)
                if (path != null && File(path).isDirectory) {
                    return Root.Saf(uri, path)
                }
            } catch (e: Exception) {
                // Fall through to internal storage.
            }
        }
        return Root.Internal(internalDir())
    }

    private fun internalDir(): File =
        context.filesDir.resolve("vibe_data").apply { mkdirs() }

    // ---------------------------------------------------------------- models

    /**
     * The models directory as a java File, when the mount allows path
     * access. Null when the folder is unavailable (drive unplugged) or
     * only reachable through SAF — callers must not treat null as
     * "use internal instead".
     */
    fun modelsDirFile(): File? {
        val info = modelsFolderInfo()
        return when (info.state) {
            ModelsFolderState.IN_USE -> info.dir?.apply { mkdirs() }
            ModelsFolderState.PERMISSION_NEEDED -> info.dir
            ModelsFolderState.UNAVAILABLE -> null
        }
    }

    /** Category subfolders inside the models folder. */
    enum class ModelCategory(val folderName: String) {
        /** .gguf chat models. */
        LLM("llm"),
        /** Piper .onnx text-to-speech voices (+ .onnx.json configs). */
        VOICE("voice"),
        /** Reserved for a future image engine; nothing reads it yet. */
        IMAGE_GENERATION("image-generation"),
    }

    /** Display path of a category subfolder, e.g. "Internal storage/Vibe Local/voice". */
    fun categoryDisplayPath(category: ModelCategory): String {
        val info = modelsFolderInfo()
        val base = when (info.state) {
            ModelsFolderState.PERMISSION_NEEDED -> info.fallbackPath ?: info.displayPath
            else -> info.displayPath
        }
        return "$base/${category.folderName}"
    }

    /**
     * The category directory as a java File, creating it when the
     * folder is in use and path-accessible. Null when the folder is
     * unavailable or only reachable through SAF.
     */
    fun categoryDirFile(category: ModelCategory): File? {
        val info = modelsFolderInfo()
        if (info.state == ModelsFolderState.UNAVAILABLE) return null
        val dir = info.dir ?: return null
        return File(dir, category.folderName).apply {
            if (info.state == ModelsFolderState.IN_USE) mkdirs()
        }
    }

    /**
     * Lists .gguf files, preferring fast filesystem access, falling
     * back to SAF. Re-reads the folder on every call, so a .gguf
     * dropped into the folder by hand appears on the next refresh or
     * app start. An unavailable folder lists zero models — never
     * another folder's.
     *
     * Category-aware: LLM models come from the `llm/` subfolder AND
     * from the top level (backward compat — a .gguf placed at the top
     * level before categories existed keeps working). On a name clash
     * the `llm/` file wins.
     */
    fun listModels(): List<ModelFile> {
        val info = modelsFolderInfo()
        if (info.state == ModelsFolderState.UNAVAILABLE) return emptyList()
        val isSafKind = info.kind == ModelsFolderKind.CUSTOM ||
            info.kind == ModelsFolderKind.SAF_DATA_ROOT
        val dir = info.dir
        if (dir != null) {
            val viaFs = runCatching {
                // `llm/` first: on a name clash it wins over the
                // legacy top-level file.
                val llm = listGgufFiles(File(dir, ModelCategory.LLM.folderName), isSafKind)
                val top = listGgufFiles(dir, isSafKind)
                val byName = LinkedHashMap<String, ModelFile>()
                for (m in llm) byName[m.name.lowercase()] = m
                for (m in top) byName.putIfAbsent(m.name.lowercase(), m)
                byName.values.toList()
            }.getOrDefault(emptyList())
            if (viaFs.isNotEmpty()) return viaFs.sortedBy { it.name.lowercase() }
            // An empty fs listing may mean the mount is not
            // path-readable; try SAF below when a tree URI exists.
            if (info.treeUri == null) return emptyList()
        }
        val treeUri = info.treeUri ?: return emptyList()
        return runCatching {
            val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
            // A custom folder IS the models folder; a SAF data root
            // keeps its models in a "models" subfolder.
            val modelsDir = if (info.kind == ModelsFolderKind.CUSTOM) {
                tree
            } else {
                tree.findFile("models") ?: return emptyList()
            }
            // `llm/` first: on a name clash it wins over the legacy
            // top-level file.
            val llm = modelsDir.findFile(ModelCategory.LLM.folderName)
            val byName = LinkedHashMap<String, ModelFile>()
            val llmFsDir = info.dir?.let { File(it, ModelCategory.LLM.folderName) }
            for (m in listGgufDocuments(llm, llmFsDir)) byName[m.name.lowercase()] = m
            for (m in listGgufDocuments(modelsDir, info.dir)) byName.putIfAbsent(m.name.lowercase(), m)
            byName.values.sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** .gguf files directly inside [dir] (no recursion). */
    private fun listGgufFiles(dir: File, saf: Boolean): List<ModelFile> =
        if (!dir.isDirectory) {
            emptyList()
        } else {
            dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) }
                ?.map { ModelFile(it.name, it.absolutePath, it.length(), saf = saf) }
                .orEmpty()
        }

    /**
     * .gguf files directly inside a SAF directory (no recursion).
     * [fsDir] is the filesystem directory the documents live in, when
     * known — used to build a loadable path; null means the path is
     * the SAF document URI (the engine cannot load from it — such
     * files list but load fails honestly).
     */
    private fun listGgufDocuments(dir: DocumentFile?, fsDir: File?): List<ModelFile> {
        if (dir == null || !dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            .filter { it.isFile && (it.name?.endsWith(".gguf", ignoreCase = true) == true) }
            .mapNotNull { doc ->
                val name = doc.name ?: return@mapNotNull null
                ModelFile(
                    name = name,
                    path = fsDir?.let { File(it, name).absolutePath }
                        ?: doc.uri.toString(),
                    sizeBytes = doc.length(),
                    saf = true,
                )
            }
    }

    /** Display path of the `voice/stt/` subfolder (Whisper .bin models). */
    fun sttDisplayPath(): String = "${categoryDisplayPath(ModelCategory.VOICE)}/stt"

    /**
     * Lists Whisper speech-to-text models in the `voice/stt/`
     * subfolder: `<name>.bin` GGML files (e.g. `ggml-tiny.en-q5_0.bin`
     * from ggerganov/whisper.cpp). Unlike a Piper voice there is no
     * config pair — a `.bin` in the folder IS the model. The local
     * whisper.cpp engine is not wired yet, so the selection is stored
     * for it and the mic meanwhile uses the system speech recogniser
     * (see the Voice page). Re-reads the folder on every call.
     */
    fun listSttModels(): List<SttModel> {
        val info = modelsFolderInfo()
        if (info.state == ModelsFolderState.UNAVAILABLE) return emptyList()
        val dir = info.dir
        if (dir != null) {
            val sttDir = File(File(dir, ModelCategory.VOICE.folderName), "stt")
            val viaFs = runCatching { listSttFiles(sttDir) }.getOrDefault(emptyList())
            if (viaFs.isNotEmpty()) return viaFs.sortedBy { it.name.lowercase() }
            if (info.treeUri == null) return emptyList()
        }
        val treeUri = info.treeUri ?: return emptyList()
        return runCatching {
            val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
            val modelsDir = if (info.kind == ModelsFolderKind.CUSTOM) {
                tree
            } else {
                tree.findFile("models") ?: return emptyList()
            }
            val sttDir = modelsDir.findFile(ModelCategory.VOICE.folderName)
                ?.findFile("stt") ?: return emptyList()
            sttDir.listFiles()
                .filter { it.isFile && (it.name?.endsWith(".bin", ignoreCase = true) == true) }
                .mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    SttModel(
                        name = name.substringBeforeLast(".bin"),
                        path = doc.uri.toString(),
                        sizeBytes = doc.length(),
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** .bin STT models directly inside [dir] (no recursion). */
    private fun listSttFiles(dir: File): List<SttModel> {
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".bin", ignoreCase = true) }
            ?.map { file ->
                SttModel(
                    name = file.name.substringBeforeLast(".bin"),
                    path = file.absolutePath,
                    sizeBytes = file.length(),
                )
            }
            .orEmpty()
    }

    /**
     * Lists Piper text-to-speech voices in the `voice/` subfolder:
     * `<name>.onnx` files, each paired with its `<name>.onnx.json`
     * config when present. A voice without its config lists as not
     * ready instead of failing at playback time. Re-reads the folder
     * on every call.
     */
    fun listVoiceModels(): List<VoiceModel> {
        val info = modelsFolderInfo()
        if (info.state == ModelsFolderState.UNAVAILABLE) return emptyList()
        val dir = info.dir
        if (dir != null) {
            val voiceDir = File(dir, ModelCategory.VOICE.folderName)
            val viaFs = runCatching {
                listVoiceFiles(voiceDir)
            }.getOrDefault(emptyList())
            if (viaFs.isNotEmpty()) return viaFs.sortedBy { it.name.lowercase() }
            if (info.treeUri == null) return emptyList()
        }
        val treeUri = info.treeUri ?: return emptyList()
        return runCatching {
            val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
            val modelsDir = if (info.kind == ModelsFolderKind.CUSTOM) {
                tree
            } else {
                tree.findFile("models") ?: return emptyList()
            }
            val voiceDir = modelsDir.findFile(ModelCategory.VOICE.folderName)
                ?: return emptyList()
            voiceDir.listFiles()
                .filter { it.isFile && (it.name?.endsWith(".onnx", ignoreCase = true) == true) }
                .mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    val base = name.substringBeforeLast(".onnx")
                    val config = voiceDir.findFile("$base.onnx.json")
                    VoiceModel(
                        name = base,
                        path = doc.uri.toString(),
                        configPath = config?.uri?.toString(),
                        sizeBytes = doc.length(),
                        ready = config != null,
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** .onnx voices directly inside [dir] (no recursion). */
    private fun listVoiceFiles(dir: File): List<VoiceModel> {
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".onnx", ignoreCase = true) }
            ?.map { file ->
                val base = file.name.substringBeforeLast(".onnx")
                val config = File(dir, "$base.onnx.json")
                VoiceModel(
                    name = base,
                    path = file.absolutePath,
                    configPath = config.takeIf { it.isFile }?.absolutePath,
                    sizeBytes = file.length(),
                    ready = config.isFile,
                )
            }
            .orEmpty()
    }

    /**
     * Moves a finished download into the models folder's `llm/`
     * subfolder. Uses the filesystem when possible and falls back to
     * a DocumentFile stream copy for SAF roots.
     *
     * The filename is sanitized to a bare name and the file must start with
     * the GGUF magic bytes — a download or picked file that is not a GGUF
     * model is refused here with a clear error instead of importing and
     * failing confusingly at load time. An unavailable folder refuses
     * the import instead of writing somewhere else.
     */
    fun importModel(temp: File, filename: String): Result<ModelFile> = runCatching {
        val safeName = sanitizeModelFilename(filename)
            ?: error("Refusing to import model with unsafe filename")
        require(isGgufFile(temp)) { "File is not a GGUF model (bad magic header)" }
        val info = modelsFolderInfo()
        if (info.state == ModelsFolderState.UNAVAILABLE) {
            error("Models folder unavailable — reconnect the drive or choose another folder")
        }
        val isSafKind = info.kind == ModelsFolderKind.CUSTOM ||
            info.kind == ModelsFolderKind.SAF_DATA_ROOT
        // Fast path: direct copy when the volume mount permits it.
        // New imports land in llm/; top-level .gguf files still list
        // (backward compat) but are no longer written here.
        val dir = info.dir?.let { File(it, ModelCategory.LLM.folderName) }
        if (dir != null) {
            val direct = runCatching {
                val targetDir = dir.apply { mkdirs() }
                val target = File(targetDir, safeName)
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                check(target.exists() && target.length() > 0) { "Could not write $safeName" }
                ModelFile(target.name, target.absolutePath, target.length(), saf = isSafKind)
            }.getOrNull()
            if (direct != null) return@runCatching direct
            if (info.treeUri == null) error("Could not write $safeName to the models folder")
            // Otherwise fall through to the SAF stream copy.
        }
        // Slow path: SAF stream copy.
        val treeUri = info.treeUri
            ?: error("Models folder is no longer accessible")
        val tree = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Models folder is no longer accessible")
        // A custom folder IS the models folder; a SAF data root keeps
        // its models in a "models" subfolder. Either way the LLM
        // models live in an "llm" subfolder inside it.
        val modelsDir = if (info.kind == ModelsFolderKind.CUSTOM) {
            tree
        } else {
            tree.findFile("models")
                ?: tree.createDirectory("models")
                ?: error("Could not create models directory on the USB volume")
        }
        val llmDir = modelsDir.findFile(ModelCategory.LLM.folderName)
            ?: modelsDir.createDirectory(ModelCategory.LLM.folderName)
            ?: error("Could not create llm directory on the USB volume")
        llmDir.findFile(safeName)?.delete()
        val doc = llmDir.createFile("application/octet-stream", safeName)
            ?: error("Could not create $safeName on the USB volume")
        context.contentResolver.openOutputStream(doc.uri, "w")?.use { out ->
            temp.inputStream().use { input -> input.copyTo(out) }
        } ?: error("Could not open output stream for $safeName")
        temp.delete()
        ModelFile(
            name = doc.name ?: safeName,
            path = info.dir?.let { File(File(it, ModelCategory.LLM.folderName), safeName).absolutePath } ?: doc.uri.toString(),
            sizeBytes = doc.length(),
            saf = true,
        )
    }

    fun deleteModel(name: String): Boolean {
        val safeName = sanitizeModelFilename(name) ?: return false
        val info = modelsFolderInfo()
        if (info.state == ModelsFolderState.UNAVAILABLE) return false
        val fsDeleted = runCatching {
            val dir = info.dir ?: return@runCatching false
            // llm/ first (the canonical spot), then the legacy
            // top-level file.
            val inLlm = File(File(dir, ModelCategory.LLM.folderName), safeName)
            if (inLlm.exists() && inLlm.delete()) return@runCatching true
            val f = File(dir, safeName)
            f.exists() && f.delete()
        }.getOrDefault(false)
        if (fsDeleted) return true
        val treeUri = info.treeUri ?: return false
        return runCatching {
            val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return false
            val modelsDir = if (info.kind == ModelsFolderKind.CUSTOM) {
                tree
            } else {
                tree.findFile("models") ?: return false
            }
            val llmDir = modelsDir.findFile(ModelCategory.LLM.folderName)
            if (llmDir?.findFile(safeName)?.delete() == true) return true
            modelsDir.findFile(safeName)?.delete() ?: false
        }.getOrDefault(false)
    }

    companion object {
        /** Exact name of the default shared models folder. */
        const val DEFAULT_MODELS_FOLDER_NAME = "Vibe Local"

        /** Default shared models folder: /storage/emulated/0/Vibe Local. */
        fun defaultExternalModelsDir(): File =
            File(Environment.getExternalStorageDirectory(), DEFAULT_MODELS_FOLDER_NAME)

        /**
         * Reduces a model filename (from the HF API or a file picker) to a
         * bare name. Anything with a directory component is flattened to
         * its last segment; ".", ".." and empty names are rejected (null).
         * A repo file such as "subdir/model.gguf" therefore lands flat in
         * the models folder as "model.gguf", and "../evil" can never
         * escape it.
         */
        fun sanitizeModelFilename(name: String): String? {
            val base = name.substringAfterLast('/').substringAfterLast('\\').trim()
            if (base.isEmpty() || base == "." || base == "..") return null
            return base
        }

        /** True when the file starts with the GGUF magic bytes ("GGUF"). */
        private fun isGgufFile(f: File): Boolean = runCatching {
            f.inputStream().use { input ->
                val magic = ByteArray(4)
                var read = 0
                while (read < 4) {
                    val n = input.read(magic, read, 4 - read)
                    if (n < 0) return@runCatching false
                    read += n
                }
                magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))
            }
        }.getOrDefault(false)

        /**
         * Derives a filesystem path from an external-storage tree URI.
         * "1234-ABCD:sub/dir" -> /storage/1234-ABCD/sub/dir
         * "primary:dir"       -> /storage/emulated/0/dir
         * Returns null for non-externalstorage providers or unmounted volumes.
         */
        fun deriveFsPath(treeUri: Uri): String? {
            return deriveFsPathUnchecked(treeUri)
                ?.let { path -> File(path).takeIf { it.exists() }?.absolutePath }
        }

        /**
         * Same as [deriveFsPath] but without the existence check, so the
         * caller can tell "saved folder, drive unplugged" (a path that
         * used to exist) apart from "not an external-storage tree"
         * (null). Never hand the unchecked path to the engine.
         */
        fun deriveFsPathUnchecked(treeUri: Uri): String? {
            return try {
                if (treeUri.authority != "com.android.externalstorage.documents") return null
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                docIdToFsPath(docId)
            } catch (e: Exception) {
                null
            }
        }

        /**
         * Derives a filesystem path from a single-document URI
         * (ACTION_OPEN_DOCUMENT). A document URI carries its own id —
         * [DocumentsContract.getDocumentId], not the tree id:
         * "primary:Download/model.gguf" ->
         * /storage/emulated/0/Download/model.gguf. Returns null for
         * other providers or files that are not on a mounted volume.
         */
        fun deriveFsPathForDocument(docUri: Uri): String? {
            return try {
                if (docUri.authority != "com.android.externalstorage.documents") return null
                val docId = DocumentsContract.getDocumentId(docUri)
                docIdToFsPath(docId)
                    ?.let { path -> File(path).takeIf { it.exists() }?.absolutePath }
            } catch (e: Exception) {
                null
            }
        }

        /**
         * Plain filesystem path for a file picked with the system file
         * picker, or null when the file has no plain path (content URI
         * from another provider) — the caller must copy it first, and
         * say so, instead of claiming to load it in place.
         */
        fun resolvePickedFilePath(uri: Uri): String? {
            if (uri.scheme == "file") {
                return uri.path
                    ?.let { File(it).takeIf { f -> f.isFile }?.absolutePath }
            }
            return deriveFsPathForDocument(uri)
        }

        /** "primary:rel/path" -> /storage/emulated/0/rel/path;
         * "<volume>:rel/path" -> /storage/<volume>/rel/path. */
        private fun docIdToFsPath(docId: String): String? {
            val parts = docId.split(":", limit = 2)
            val volume = parts[0]
            val rel = parts.getOrElse(1) { "" }
            val base = if (volume.equals("primary", ignoreCase = true)) {
                Environment.getExternalStorageDirectory().absolutePath
            } else {
                "/storage/$volume"
            }
            return if (rel.isEmpty()) base else "$base/$rel"
        }

        /**
         * Short display form of a shared-storage path:
         * /storage/emulated/0/Vibe Local -> "Internal storage/Vibe Local";
         * /storage/1234-ABCD/... -> "Storage/1234-ABCD/...".
         * App-private paths pass through unchanged.
         */
        fun friendlyPath(path: String): String {
            val ext = Environment.getExternalStorageDirectory().absolutePath
            return when {
                path == ext -> "Internal storage"
                path.startsWith("$ext/") -> "Internal storage/" + path.removePrefix("$ext/")
                path.startsWith("/storage/") -> "Storage/" + path.removePrefix("/storage/")
                else -> path
            }
        }
    }
}
