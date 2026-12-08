package com.vibelocal.app.ui.skills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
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
            _state.update { it.copy(workspace = loadWorkspaceStatus()) }
        }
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
