package com.vibelocal.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * MCP connector servers (parity spec §2.11, routes `/connectors/` and
 * `/settings/mcp-servers`). Stored at `<dataDir>/connectors.json`.
 *
 * Honest limit: Vibe Local has no MCP runtime on the phone, so a stored
 * server is configuration only — it is always shown as off with zero
 * tools, never as connected. The add/edit form matches the reference's
 * fields (name, command, arguments, environment variables) so the
 * configuration can move to a machine with a runtime.
 */
data class ConnectorServer(
    val id: String,
    val name: String,
    val command: String,
    val arguments: String,
    /** Environment variables as "KEY=value" lines. */
    val envText: String,
    /** Per-chat enablement; kept for the reference's chat toggle. */
    val enabledForNewChats: Boolean,
)

class ConnectorStore(private val dataDirs: DataDirManager) {

    private fun file(): File = File(dataDirs.dataDirPath, "connectors.json")

    fun newId(): String = UUID.randomUUID().toString()

    suspend fun list(): List<ConnectorServer> = withContext(Dispatchers.IO) {
        val f = file()
        if (!f.isFile) return@withContext emptyList()
        runCatching {
            val arr = JSONObject(f.readText()).optJSONArray("servers") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun save(server: ConnectorServer) = withContext(Dispatchers.IO) {
        val all = list().filter { it.id != server.id } + server
        saveAll(all)
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        saveAll(list().filter { it.id != id })
    }

    private fun saveAll(servers: List<ConnectorServer>) {
        val arr = JSONArray()
        for (s in servers) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("command", s.command)
                    .put("arguments", s.arguments)
                    .put("env_text", s.envText)
                    .put("enabled_for_new_chats", s.enabledForNewChats),
            )
        }
        runCatching { file().writeText(JSONObject().put("servers", arr).toString()) }
    }

    private fun parse(o: JSONObject?): ConnectorServer? {
        if (o == null) return null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
        return ConnectorServer(
            id = id,
            name = name,
            command = o.optString("command"),
            arguments = o.optString("arguments"),
            envText = o.optString("env_text"),
            enabledForNewChats = o.optBoolean("enabled_for_new_chats", true),
        )
    }
}
