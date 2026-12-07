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

    fun startCreate() {
        _state.update {
            it.copy(
                editing = Pal(
                    id = container.pals.newId(),
                    name = "",
                    description = "",
                    systemPrompt = "",
                    defaultModelPath = null,
                    greeting = null,
                    suggestedPrompts = emptyList(),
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
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                PalsViewModel(app.container)
            }
        }
    }
}
