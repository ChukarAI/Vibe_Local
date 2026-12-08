package com.vibelocal.app.ui.monitor

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ThermalGovernor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

data class MonitorUiState(
    /** CPU usage %, 2 decimals, null until the second sample. */
    val cpuPercent: Double? = null,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    /** RAM usage %, 2 decimals. */
    val ramPercent: Double = 0.0,
    val batteryPercent: Int? = null,
    val batteryCharging: Boolean = false,
    val thermalCelsius: Double? = null,
    /** PowerManager.THERMAL_STATUS_* value. */
    val thermalStatus: Int = 0,
)

/**
 * System Monitor (parity spec §2.12, route `/system-monitor`): real
 * device CPU / RAM / battery / thermal values only, polled every 5 s.
 * CPU comes from /proc/stat deltas; RAM from ActivityManager; battery
 * from the sticky battery broadcast; thermal from the governor.
 * GPU usage is not reported by this device (no public Android API for
 * it) — the screen says so instead of showing a fabricated number.
 */
class SystemMonitorViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MonitorUiState())
    val state: StateFlow<MonitorUiState> = _state.asStateFlow()

    private var prevCpu: CpuSample? = null

    init {
        viewModelScope.launch {
            container.thermalGovernor.state.collect { thermal ->
                _state.update {
                    it.copy(
                        thermalCelsius = thermal.effectiveCelsius,
                        thermalStatus = thermal.powerStatus,
                    )
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                sample()
                delay(REFRESH_MS)
            }
        }
    }

    private suspend fun sample() {
        val snapshot = withContext(Dispatchers.IO) {
            val cpu = readCpuSample()
            val am = container.appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mem = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mem)
            val battery = container.appContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            )
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            MonitorSample(
                cpu = cpu,
                ramUsedMb = (mem.totalMem - mem.availMem) / (1024L * 1024L),
                ramTotalMb = mem.totalMem / (1024L * 1024L),
                batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL,
            )
        }
        val prev = prevCpu
        val cpuPercent = if (prev != null && snapshot.cpu != null) {
            val totalDelta = snapshot.cpu.total - prev.total
            val idleDelta = snapshot.cpu.idle - prev.idle
            if (totalDelta > 0) {
                ((totalDelta - idleDelta).toDouble() / totalDelta * 100.0)
            } else {
                null
            }
        } else {
            null
        }
        prevCpu = snapshot.cpu
        val ramPercent = if (snapshot.ramTotalMb > 0) {
            snapshot.ramUsedMb.toDouble() / snapshot.ramTotalMb * 100.0
        } else {
            0.0
        }
        _state.update {
            it.copy(
                cpuPercent = cpuPercent ?: it.cpuPercent,
                ramUsedMb = snapshot.ramUsedMb,
                ramTotalMb = snapshot.ramTotalMb,
                ramPercent = ramPercent,
                batteryPercent = snapshot.batteryPercent,
                batteryCharging = snapshot.charging,
            )
        }
    }

    private fun readCpuSample(): CpuSample? {
        return runCatching {
            val line = java.io.File("/proc/stat").bufferedReader().use { it.readLine() }
                ?: return null
            // "cpu  user nice system idle iowait irq softirq steal ..."
            val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return null
            val idle = parts[3] + parts.getOrNull(4).orZero()
            val total = parts.sum()
            CpuSample(total = total, idle = idle)
        }.getOrNull()
    }

    private fun Long?.orZero(): Long = this ?: 0L

    companion object {
        private const val REFRESH_MS = 5000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                SystemMonitorViewModel(app.container)
            }
        }
    }
}

private data class CpuSample(val total: Long, val idle: Long)

private data class MonitorSample(
    val cpu: CpuSample?,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val batteryPercent: Int?,
    val charging: Boolean,
)

/** Thermal status name, mirroring MainScreen's mapping. */
fun thermalStatusName(status: Int): String = when (status) {
    android.os.PowerManager.THERMAL_STATUS_NONE -> "none"
    android.os.PowerManager.THERMAL_STATUS_LIGHT -> "light"
    android.os.PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
    android.os.PowerManager.THERMAL_STATUS_SEVERE -> "severe"
    android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
    android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
    android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
    else -> "none"
}
