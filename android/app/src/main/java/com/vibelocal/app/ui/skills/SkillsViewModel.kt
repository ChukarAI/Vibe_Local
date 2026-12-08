package com.vibelocal.app.ui.skills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.data.AgentWorkspaceEntry
import com.vibelocal.app.data.AgentWorkspaceRequest
import com.vibelocal.app.data.AgentWorkspaceText
import com.vibelocal.app.data.Skill
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SkillsUiState(
    val skills: List<Skill> = emptyList(),
    /** The agent workspace status (Task 1 surface); null while loading. */
    val workspace: AgentWorkspaceStatus? = null,
    /** The workspace file browser (Wave G): dirs-first listing + file read. */
    val workspaceBrowser: WorkspaceBrowserState = WorkspaceBrowserState(),
)

/**
 * Browser state for the agent workspace (Wave G).
 *
 * The reference's workspace file browser (`AgentWorkspaceFiles.tsx`) is
 * a side panel inside desktop agent mode — its `/agent/` route
 * redirects to `/` off-desktop — so there is no standalone workspace
 * destination and no agent mode on the phone. The workspace therefore
 * lives here in Skills as a browser, with no new drawer entry.
 * `relativePath` is "" at the root; `openFile` is the last file read.
 */
data class WorkspaceBrowserState(
    val rootPath: String = "",
    val relativePath: String = "",
    val entries: List<AgentWorkspaceEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val openFile: AgentWorkspaceText? = null,
)

/** Read-only status of the agent workspace (no agent mode on-device yet). */
data class AgentWorkspaceStatus(
    /** Absolute path of the default workspace directory. */
    val rootPath: String,
    /** False when the directory has never been created. */
    val exists: Boolean,
    /** Top-level entries in the workspace root (0 when not created). */
    val entryCount: Int,
)

class SkillsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SkillsUiState())
    val state: StateFlow<SkillsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(skills = container.skills.list()) }
        }
        viewModelScope.launch {
            val status = loadWorkspaceStatus()
            _state.update { it.copy(workspace = status) }
            // The browser opens at the root when the workspace exists;
            // browsing never creates the directory (only resolving a
            // root for real work does).
            if (status.exists) openWorkspaceDir("")
        }
    }

    /**
     * Lists the workspace directory at [relativePath] ("" = the root),
     * dirs-first via [AgentWorkspace.list]. The root path comes from the
     * loaded status; browsing is a no-op until the status is known.
     */
    fun openWorkspaceDir(relativePath: String) {
        val rootPath = _state.value.workspace?.rootPath ?: return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    workspaceBrowser = it.workspaceBrowser.copy(
                        loading = true,
                        error = null,
                    ),
                )
            }
            val result = container.agentWorkspace.list(
                AgentWorkspaceRequest(rootPath = rootPath, relativePath = relativePath),
            )
            _state.update { state ->
                result.fold(
                    onSuccess = { entries ->
                        state.copy(
                            workspaceBrowser = state.workspaceBrowser.copy(
                                rootPath = rootPath,
                                relativePath = relativePath,
                                entries = entries,
                                loading = false,
                                error = null,
                                openFile = null,
                            ),
                        )
                    },
                    onFailure = { e ->
                        state.copy(
                            workspaceBrowser = state.workspaceBrowser.copy(
                                loading = false,
                                error = e.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    /** Reads one file (truncation-aware UTF-8 read) for the file dialog. */
    fun openWorkspaceFile(entry: AgentWorkspaceEntry) {
        if (entry.kind != "file") return
        val rootPath = _state.value.workspace?.rootPath ?: return
        viewModelScope.launch {
            val result = container.agentWorkspace.readText(
                AgentWorkspaceRequest(rootPath = rootPath, relativePath = entry.path),
            )
            _state.update { state ->
                result.fold(
                    onSuccess = { text ->
                        state.copy(
                            workspaceBrowser = state.workspaceBrowser.copy(
                                openFile = text,
                                error = null,
                            ),
                        )
                    },
                    onFailure = { e ->
                        state.copy(
                            workspaceBrowser = state.workspaceBrowser.copy(error = e.message),
                        )
                    },
                )
            }
        }
    }

    fun closeWorkspaceFile() {
        _state.update { it.copy(workspaceBrowser = it.workspaceBrowser.copy(openFile = null)) }
    }

    /** One level up from the current browser directory; no-op at the root. */
    fun workspaceUp() {
        val relative = _state.value.workspaceBrowser.relativePath
        if (relative.isEmpty()) return
        openWorkspaceDir(relative.substringBeforeLast('/', ""))
    }

    /**
     * The agent workspace has no agent mode behind it yet, so this is
     * status only: the default root path and how many top-level entries
     * it holds, or "not created yet". Reading the status never creates
     * the directory (only resolving a root for real work does).
     */
    private suspend fun loadWorkspaceStatus(): AgentWorkspaceStatus {
        val dir = container.agentWorkspace.defaultWorkspaceDir()
        if (!dir.exists()) {
            return AgentWorkspaceStatus(dir.absolutePath, exists = false, entryCount = 0)
        }
        val root = container.agentWorkspace.resolveRoot(dir.absolutePath, null).getOrNull()
        val entries = root?.let {
            container.agentWorkspace
                .list(com.vibelocal.app.data.AgentWorkspaceRequest(rootPath = it.path))
                .getOrNull()
        }
        return AgentWorkspaceStatus(
            rootPath = root?.path ?: dir.absolutePath,
            exists = true,
            entryCount = entries?.size ?: 0,
        )
    }

    fun saveSkill(skill: Skill) {
        viewModelScope.launch {
            container.skills.save(skill)
            refresh()
        }
    }

    fun newSkillId(): String = container.skills.newId()

    /**
     * Imports a skill file (`.md` / `.zip` / `.skill`) from a local
     * path through the store's importer, so archives with supporting
     * files and frontmatter land with their metadata. Returns the
     * failure to the caller for display; success refreshes the list.
     */
    suspend fun importSkillFile(path: String): Result<Skill> {
        val result = container.skills.importSkill(path)
        if (result.isSuccess) refresh()
        return result
    }

    /** The toggle path: flips `enabled` only, without moving `modifiedAtMs`. */
    fun setEnabled(skill: Skill, enabled: Boolean) {
        viewModelScope.launch {
            container.skills.setEnabled(skill.id, enabled)
            refresh()
        }
    }

    fun deleteSkill(skill: Skill) {
        viewModelScope.launch {
            container.skills.delete(skill.id)
            refresh()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                SkillsViewModel(app.container)
            }
        }
    }
}
