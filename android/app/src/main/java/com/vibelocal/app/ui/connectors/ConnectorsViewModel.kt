package com.vibelocal.app.ui.connectors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.data.ConnectorServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ConnectorsUiState(
    val servers: List<ConnectorServer> = emptyList(),
)

class ConnectorsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ConnectorsUiState())
    val state: StateFlow<ConnectorsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(servers = container.connectors.list()) }
        }
    }

    fun saveServer(server: ConnectorServer) {
        viewModelScope.launch {
            container.connectors.save(server)
            refresh()
        }
    }

    fun newServerId(): String = container.connectors.newId()

    fun setEnabledForNewChats(server: ConnectorServer, enabled: Boolean) {
        saveServer(server.copy(enabledForNewChats = enabled))
    }

    fun deleteServer(server: ConnectorServer) {
        viewModelScope.launch {
            container.connectors.delete(server.id)
            refresh()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                ConnectorsViewModel(app.container)
            }
        }
    }
}
