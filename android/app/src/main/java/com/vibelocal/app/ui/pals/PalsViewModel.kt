package com.vibelocal.app.ui.pals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.Pal
import com.vibelocal.app.data.PalStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PalsUiState(
    val pals: List<Pal> = emptyList(),
    val models: List<ModelFile> = emptyList(),
    val editing: Pal? = null,
)

class PalsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(PalsUiState())
    val state: StateFlow<PalsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val pals = container.pals.list()
            _state.update {
                it.copy(pals = pals, models = container.repository.listModels())
            }
        }
    }

    /** Template for a new assistant: blank, or a roleplay partner. */
    enum class PalTemplate { ASSISTANT, ROLEPLAY }

    fun startCreate(template: PalTemplate = PalTemplate.ASSISTANT) {
        _state.update {
            it.copy(
                editing = Pal(
                    id = container.pals.newId(),
                    name = "",
                    description = "",
                    systemPrompt = when (template) {
                        PalTemplate.ASSISTANT -> ""
                        PalTemplate.ROLEPLAY -> ROLEPLAY_SYSTEM_PROMPT
                    },
                    defaultModelPath = null,
                    greeting = when (template) {
                        PalTemplate.ASSISTANT -> null
                        PalTemplate.ROLEPLAY -> ROLEPLAY_GREETING
                    },
                    suggestedPrompts = when (template) {
                        PalTemplate.ASSISTANT -> emptyList()
                        PalTemplate.ROLEPLAY -> ROLEPLAY_PROMPTS
                    },
                    colorHex = PalStore.PALETTE.first(),
                ),
            )
        }
    }

    fun startEdit(pal: Pal) {
        _state.update { it.copy(editing = pal) }
    }

    fun cancelEdit() {
        _state.update { it.copy(editing = null) }
    }

    fun save(pal: Pal) {
        if (pal.name.isBlank()) return
        viewModelScope.launch {
            container.pals.save(pal)
            _state.update { it.copy(editing = null) }
            refresh()
        }
    }

    fun delete(pal: Pal) {
        viewModelScope.launch {
            container.pals.delete(pal.id)
            refresh()
        }
    }

    companion object {
        /** Seeded system prompt for a roleplay partner. */
        const val ROLEPLAY_SYSTEM_PROMPT =
            "You are a roleplay partner. Stay in character as the character the user " +
                "describes, keep replies vivid and in the moment, and never break " +
                "character unless the user asks you to."
        const val ROLEPLAY_GREETING = "Who shall I be today? Describe a character or a scene."
        val ROLEPLAY_PROMPTS = listOf(
            "Be a pirate captain",
            "A detective in 1940s Paris",
            "A wise mentor in a fantasy tavern",
        )

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                PalsViewModel(app.container)
            }
        }
    }
}
