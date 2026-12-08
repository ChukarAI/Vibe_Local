package com.vibelocal.app.ui.launch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.data.VibeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LaunchUiState(
    val loadedModel: String? = null,
    val serverRunning: Boolean = false,
    val lanToken: String? = null,
)

/**
 * Launch (parity spec §2.10): the agent catalog against the local API.
 * Phone scope is copy-config-only — no agent is installable on-device
 * (the reference catalog has no mobile install path: detection is a
 * shell binary probe, install runs through a desktop Rust command).
 * The config a computer needs (base URL + model + API key) is copied
 * to the clipboard; install is an honest "install on your computer"
 * note.
 */
class LaunchViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(LaunchUiState())
    val state: StateFlow<LaunchUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.lanWorker.state.collect { lan ->
                _state.update {
                    it.copy(serverRunning = lan.enabled, lanToken = lan.token)
                }
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val status = container.repository.status().getOrNull()
            _state.update { it.copy(loadedModel = status?.loadedModel) }
        }
    }

    companion object {
        /** The local API base URL (Vibe Local port 20129, not the
         * reference's 1337 — deliberate, see spec §2.9). */
        const val BASE_URL = "http://127.0.0.1:${VibeRepository.DEFAULT_PORT}/v1"

        /** Bare host:port, for agents that take no /v1 prefix. */
        const val BASE_HOST = "http://127.0.0.1:${VibeRepository.DEFAULT_PORT}"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                LaunchViewModel(app.container)
            }
        }
    }
}

/** One Launch catalog entry (spec §2.10, `integrations.ts`, 23 entries). */
data class LaunchAgent(
    val name: String,
    val kind: LaunchKind,
    /** False for ZCode (desktop app, no CLI) and the editors. */
    val installable: Boolean,
    /** False for Claude Code, VS Code, JetBrains, Xcode. */
    val requiresModel: Boolean,
    /** False for Claude Code and Goose (bare host:port). */
    val endpointWithPrefix: Boolean,
    /** 32768, except Hermes Agent (65536). */
    val minContextLength: Int,
)

enum class LaunchKind { CODING, ASSISTANT, EDITOR }

/** Server order from the catalog: Claude Code, Codex, Atomic Agent,
 * Hermes first, then the rest. */
val LAUNCH_AGENTS: List<LaunchAgent> = listOf(
    LaunchAgent("Claude Code", LaunchKind.CODING, true, false, false, 32768),
    LaunchAgent("Codex CLI", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Atomic Agent", LaunchKind.ASSISTANT, true, true, true, 32768),
    LaunchAgent("Hermes Agent", LaunchKind.ASSISTANT, true, true, true, 65536),
    LaunchAgent("Kilo Code", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("pi", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("OpenCode", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("OpenClaude", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Cline CLI", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("DeepSeek Harness (dsh)", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Zed", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("ZCode", LaunchKind.CODING, false, true, true, 32768),
    LaunchAgent("MiMo Code", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Droid", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Copilot CLI", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("OpenHands", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Poolside", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("Goose", LaunchKind.CODING, true, true, false, 32768),
    LaunchAgent("Muse Code", LaunchKind.CODING, true, true, true, 32768),
    LaunchAgent("OpenClaw", LaunchKind.ASSISTANT, true, true, true, 32768),
    LaunchAgent("VS Code", LaunchKind.EDITOR, false, false, true, 32768),
    LaunchAgent("JetBrains", LaunchKind.EDITOR, false, false, true, 32768),
    LaunchAgent("Xcode", LaunchKind.EDITOR, false, false, true, 32768),
)
