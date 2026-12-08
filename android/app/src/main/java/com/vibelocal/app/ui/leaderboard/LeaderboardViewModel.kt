package com.vibelocal.app.ui.leaderboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.LeaderboardData
import com.vibelocal.app.core.LeaderboardEntry
import com.vibelocal.app.util.DeviceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LbSortKey { QUALITY, POWER, PARAMS, NAME }

data class LeaderboardUiState(
    val loading: Boolean = false,
    val data: LeaderboardData? = null,
    val error: String? = null,
    val sortKey: LbSortKey = LbSortKey.QUALITY,
    val descending: Boolean = true,
    val expandedIds: Set<String> = emptySet(),
)

/**
 * Leaderboard for the real device only (HF-1.2). There is no profile
 * picker: the profile is [DeviceProfile.profileId], measured from
 * `android.os.Build`. The screen loads every entry and splits it into
 * this device's runs and remote/peer runs (labelled with each run's own
 * measured device string). Seed estimates are not runs, so they never
 * appear here — an empty board is the honest empty state (HF-1.6).
 */
class LeaderboardViewModel(private val container: AppContainer) : ViewModel() {

    /** Stable profile id of the real device running this app. */
    val deviceProfileId: String = DeviceProfile.profileId

    /** Measured device string shown in the header, e.g. "Nothing A065". */
    val deviceLabel: String = DeviceProfile.deviceLabel

    private val _state = MutableStateFlow(LeaderboardUiState())
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun refresh() {
        load()
    }

    private fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            // Empty profile = all entries; the split into this device vs
            // remote happens below, never via a selectable profile.
            val result = container.repository.leaderboard("")
            _state.update {
                it.copy(
                    loading = false,
                    data = result.getOrNull() ?: it.data,
                    error = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun setSortKey(key: LbSortKey) {
        _state.update {
            if (it.sortKey == key) {
                it.copy(descending = !it.descending)
            } else {
                it.copy(sortKey = key, descending = true)
            }
        }
    }

    fun toggleExpanded(id: String) {
        _state.update {
            val expanded = it.expandedIds.toMutableSet()
            if (!expanded.add(id)) expanded.remove(id)
            it.copy(expandedIds = expanded)
        }
    }

    /** Real runs only — seed estimates are not benchmark results. */
    private fun runEntries(): List<LeaderboardEntry> =
        (_state.value.data?.entries ?: emptyList())
            .filter { it.provenance != "seed_estimate" }

    /** Runs measured on this device, sorted per the current sort key. */
    fun thisDeviceEntries(): List<LeaderboardEntry> =
        sort(runEntries().filter { it.profile == deviceProfileId })

    /** Runs from other devices, each labelled with its own device string. */
    fun remoteEntries(): List<LeaderboardEntry> =
        sort(runEntries().filter { it.profile != deviceProfileId })

    private fun sort(entries: List<LeaderboardEntry>): List<LeaderboardEntry> {
        val comparator: Comparator<LeaderboardEntry> = when (_state.value.sortKey) {
            LbSortKey.QUALITY -> compareBy { it.vibeQualityScore }
            LbSortKey.POWER -> compareBy { it.powerPerParameter }
            LbSortKey.PARAMS -> compareBy { it.activeParamsB }
            LbSortKey.NAME -> compareBy { it.modelName.lowercase() }
        }
        val ordered = entries.sortedWith(comparator)
        return if (_state.value.descending) ordered.reversed() else ordered
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                LeaderboardViewModel(app.container)
            }
        }
    }
}
