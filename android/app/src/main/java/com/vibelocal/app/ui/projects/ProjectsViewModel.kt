package com.vibelocal.app.ui.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.data.Project
import com.vibelocal.app.data.ProjectFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProjectsUiState(
    val projects: List<Project> = emptyList(),
    /** All chat sessions, for the add-to-project picker. */
    val sessions: List<ChatSessionMeta> = emptyList(),
)

class ProjectsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ProjectsUiState())
    val state: StateFlow<ProjectsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val projects = container.projects.list()
            val sessions = container.chatHistory.listMetas()
            _state.update { it.copy(projects = projects, sessions = sessions) }
        }
    }

    fun createProject(name: String, description: String) {
        viewModelScope.launch {
            container.projects.save(
                Project(
                    id = container.projects.newId(),
                    name = name,
                    description = description,
                    threadIds = emptyList(),
                    files = emptyList(),
                ),
            )
            refresh()
        }
    }

    fun renameProject(project: Project, name: String, description: String) {
        viewModelScope.launch {
            container.projects.save(project.copy(name = name, description = description))
            refresh()
        }
    }

    fun deleteProject(project: Project) {
        viewModelScope.launch {
            container.projects.delete(project.id)
            refresh()
        }
    }

    fun addThread(project: Project, sessionId: String) {
        if (sessionId in project.threadIds) return
        viewModelScope.launch {
            container.projects.save(project.copy(threadIds = project.threadIds + sessionId))
            refresh()
        }
    }

    fun removeThread(project: Project, sessionId: String) {
        viewModelScope.launch {
            container.projects.save(project.copy(threadIds = project.threadIds - sessionId))
            refresh()
        }
    }

    fun addFile(project: Project, file: ProjectFile) {
        viewModelScope.launch {
            container.projects.save(project.copy(files = project.files + file))
            refresh()
        }
    }

    fun removeFile(project: Project, file: ProjectFile) {
        viewModelScope.launch {
            container.projects.save(project.copy(files = project.files - file))
            refresh()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                ProjectsViewModel(app.container)
            }
        }
    }
}
