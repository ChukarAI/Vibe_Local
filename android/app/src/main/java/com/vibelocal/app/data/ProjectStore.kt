package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Projects: named workspaces that group chat threads and file
 * associations (parity spec §2.4, routes `/project` and
 * `/project/$projectId`). Everything is stored on this device at
 * `<dataDir>/projects.json`; threads stay in [ChatHistoryStore] and a
 * project only holds their ids, so deleting a project never deletes a
 * chat. Files are stored as content URIs the user picked (with a
 * persistable permission); only the display name is shown in the UI.
 */
data class ProjectFile(
    val name: String,
    val uri: String,
)

data class Project(
    val id: String,
    val name: String,
    val description: String,
    val threadIds: List<String>,
    val files: List<ProjectFile>,
)

class ProjectStore(private val dataDirs: DataDirManager) {

    private fun file(): File = File(dataDirs.dataDirPath, "projects.json")

    fun newId(): String = UUID.randomUUID().toString()

    suspend fun list(): List<Project> = withContext(Dispatchers.IO) {
        val f = file()
        if (!f.isFile) return@withContext emptyList()
        runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("projects") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun save(project: Project) = withContext(Dispatchers.IO) {
        val all = list().filter { it.id != project.id } + project
        saveAll(all)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
    }

    private fun saveAll(projects: List<Project>) {
        val arr = JSONArray()
        for (p in projects) {
            val o = JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("description", p.description)
            val threads = JSONArray()
            p.threadIds.forEach { threads.put(it) }
            o.put("thread_ids", threads)
            val files = JSONArray()
            p.files.forEach { files.put(JSONObject().put("name", it.name).put("uri", it.uri)) }
            o.put("files", files)
            arr.put(o)
        }
        runCatching { file().writeText(JSONObject().put("projects", arr).toString()) }
    }

    private fun parse(o: JSONObject?): Project? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
        val threads = mutableListOf<String>()
        val tArr = o.optJSONArray("thread_ids") ?: JSONArray()
        for (i in 0 until tArr.length()) {
            tArr.optString(i).takeIf { it.isNotBlank() }?.let { threads += it }
        }
        val files = mutableListOf<ProjectFile>()
        val fArr = o.optJSONArray("files") ?: JSONArray()
        for (i in 0 until fArr.length()) {
            val fo = fArr.optJSONObject(i) ?: continue
            val fname = fo.optString("name").takeIf { it.isNotBlank() } ?: continue
            val uri = fo.optString("uri").takeIf { it.isNotBlank() } ?: continue
            files += ProjectFile(fname, uri)
        }
        return Project(
            id = id,
            name = name,
            description = o.optString("description"),
            threadIds = threads,
            files = files,
        )
    }
}
