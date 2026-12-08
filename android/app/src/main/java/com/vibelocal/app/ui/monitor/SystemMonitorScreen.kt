package com.vibelocal.app.ui.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.ScreenTopBar
import com.vibelocal.app.ui.common.SectionCard

/**
 * System Monitor (parity spec §2.12, route `/system-monitor`): real
 * device CPU / RAM / battery / thermal, polled every 5 s, percentages
 * to 2 decimals. GPU usage is not reported by this device — the row
 * says so instead of showing a fabricated number.
 */
@Composable
fun SystemMonitorScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SystemMonitorViewModel = viewModel(factory = SystemMonitorViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTopBar(
            title = stringResource(R.string.monitor_title),
            onOpenDrawer = onOpenDrawer,
        )
        SectionCard(title = stringResource(R.string.monitor_cpu_title)) {
            KeyValueRow(
                stringResource(R.string.monitor_cpu),
                state.cpuPercent?.let { "%.2f%%".format(it) }
                    ?: stringResource(R.string.common_not_available),
            )
            KeyValueRow(
                stringResource(R.string.monitor_gpu),
                stringResource(R.string.monitor_gpu_unavailable),
            )
        }
        SectionCard(title = stringResource(R.string.monitor_ram_title)) {
            KeyValueRow(
                stringResource(R.string.monitor_ram_used),
                stringResource(R.string.units_mb, state.ramUsedMb.toInt()) +
                    " / " + stringResource(R.string.units_mb, state.ramTotalMb.toInt()),
            )
            KeyValueRow(
                stringResource(R.string.monitor_ram_percent),
                "%.2f%%".format(state.ramPercent),
            )
        }
        SectionCard(title = stringResource(R.string.monitor_device_title)) {
            KeyValueRow(
                stringResource(R.string.monitor_battery),
                state.batteryPercent?.let { "$it%" } ?: stringResource(R.string.common_not_available),
            )
            KeyValueRow(
                stringResource(R.string.monitor_charging),
                if (state.batteryCharging) {
                    stringResource(R.string.common_yes)
                } else {
                    stringResource(R.string.common_no)
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_thermal),
                thermalStatusName(state.thermalStatus) +
                    (state.thermalCelsius?.let { " · %.1f°C".format(it) } ?: ""),
            )
        }
        Text(
            text = stringResource(R.string.monitor_poll_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
