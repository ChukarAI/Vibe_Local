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
    }

    fun saveSkill(skill: Skill) {
        viewModelScope.launch {
            container.skills.save(skill)
            refresh()
        }
    }

    fun newSkillId(): String = container.skills.newId()

    fun setEnabled(skill: Skill, enabled: Boolean) {
        saveSkill(skill.copy(enabled = enabled))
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
