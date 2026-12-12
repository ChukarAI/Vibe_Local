package com.vibelocal.app.ui.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.vibelocal.app.data.format
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.util.formatBytes

/**
 * System Monitor (parity spec §2.12, route `/system-monitor`): the
 * phone's own info — device, CPU, memory, battery, connectivity,
 * Bluetooth, USB. Every value is real and measured on-device (see
 * SystemMonitorViewModel); anything the device does not report stays
 * an honest n/a. Live values refresh every 5 s; static values are
 * read once. The column scrolls: the full screen is far taller than
 * one phone viewport.
 */
@Composable
fun SystemMonitorScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SystemMonitorViewModel = viewModel(factory = SystemMonitorViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val na = stringResource(R.string.common_not_available)
    val permissionNeeded = stringResource(R.string.monitor_permission_needed)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BackTopBar(
            title = stringResource(R.string.monitor_title),
            onBack = onBack,
        )
        SectionCard(
            title = stringResource(R.string.monitor_device_title),
            iconRes = R.drawable.ic_keyline_smartphone,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_device_name),
                state.deviceName,
            )
            KeyValueRow(
                stringResource(R.string.monitor_android),
                state.androidVersion,
            )
            KeyValueRow(
                stringResource(R.string.monitor_chipset),
                state.chipset,
            )
            KeyValueRow(
                stringResource(R.string.monitor_cpu_model),
                state.cpuModel ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_cores),
                state.cpuCores.toString(),
            )
            KeyValueRow(
                stringResource(R.string.monitor_display),
                state.displaySize ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_refresh),
                state.refreshRateHz?.let { "%.0f Hz".format(it) } ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_thermal),
                thermalStatusName(state.thermalStatus) +
                    (state.thermalCelsius?.let { " · " + state.temperatureUnit.format(it) } ?: ""),
            )
        }
        SectionCard(
            title = stringResource(R.string.monitor_cpu_title),
            iconRes = R.drawable.ic_keyline_cpu,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_cpu_app),
                state.cpuPercent?.let { "%.2f%%".format(it) } ?: na,
            )
            Text(
                text = stringResource(R.string.monitor_cpu_app_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            KeyValueRow(
                stringResource(R.string.monitor_gpu_model),
                when (state.gpuModel) {
                    null -> na
                    "" -> stringResource(R.string.monitor_gpu_unavailable)
                    else -> state.gpuModel ?: na
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_gpu),
                stringResource(R.string.monitor_gpu_unavailable),
            )
        }
        SectionCard(
            title = stringResource(R.string.monitor_engine_title),
            iconRes = R.drawable.ic_keyline_cpu,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_engine_name),
                state.engineName ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_engine_device),
                state.engineDevice ?: na,
            )
            state.engineDeviceNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SectionCard(
            title = stringResource(R.string.monitor_ram_title),
            iconRes = R.drawable.ic_keyline_circuit_board,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_ram_used),
                stringResource(R.string.units_mb, state.ramUsedMb.toInt()) +
                    " / " + stringResource(R.string.units_mb, state.ramTotalMb.toInt()),
            )
            KeyValueRow(
                stringResource(R.string.monitor_ram_percent),
                "%.2f%%".format(state.ramPercent),
            )
            KeyValueRow(
                stringResource(R.string.monitor_storage),
                if (state.storageTotalBytes > 0) {
                    stringResource(
                        R.string.monitor_storage_value,
                        formatBytes(state.storageFreeBytes),
                        formatBytes(state.storageTotalBytes),
                    )
                } else {
                    na
                },
            )
        }
        SectionCard(
            title = stringResource(R.string.monitor_battery_title),
            iconRes = R.drawable.ic_keyline_battery_medium,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_battery),
                state.batteryPercent?.let { "$it%" } ?: na,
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
                stringResource(R.string.monitor_battery_temp),
                state.batteryTempCelsius?.let {
                    state.temperatureUnit.format(it)
                } ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_battery_health),
                state.batteryHealth ?: na,
            )
        }
        SectionCard(
            title = stringResource(R.string.monitor_connectivity_title),
            iconRes = R.drawable.ic_keyline_wifi,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_wifi),
                if (state.wifiEnabled) {
                    stringResource(R.string.settings_option_on)
                } else {
                    stringResource(R.string.settings_option_off)
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_wifi_ssid),
                when {
                    !state.wifiEnabled -> na
                    state.wifiSsidPermissionNeeded -> permissionNeeded
                    state.wifiSsid != null -> state.wifiSsid ?: na
                    else -> na
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_wifi_ip),
                state.wifiIp ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_wifi_signal),
                state.wifiRssiDbm?.let { "%d dBm".format(it) } ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_wifi_speed),
                state.wifiLinkSpeedMbps?.let { "%d Mbps".format(it) } ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_wifi_band),
                state.wifiBand ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_grid_coordinator),
                state.gridCoordinator,
            )
        }
        SectionCard(
            title = stringResource(R.string.monitor_bluetooth_title),
            iconRes = R.drawable.ic_keyline_bluetooth,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_bt),
                when {
                    !state.btPermitted -> permissionNeeded
                    state.btEnabled == true -> stringResource(R.string.settings_option_on)
                    state.btEnabled == false -> stringResource(R.string.settings_option_off)
                    else -> na
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_bt_name),
                when {
                    !state.btPermitted -> permissionNeeded
                    state.btName != null -> state.btName ?: na
                    else -> na
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_bt_paired),
                when {
                    !state.btPermitted -> permissionNeeded
                    state.btPairedCount != null -> state.btPairedCount.toString()
                    else -> na
                },
            )
        }
        SectionCard(
            title = stringResource(R.string.monitor_usb_title),
            iconRes = R.drawable.ic_keyline_plug,
        ) {
            KeyValueRow(
                stringResource(R.string.monitor_usb_connected),
                if (state.usbConnected) {
                    stringResource(R.string.common_yes)
                } else {
                    stringResource(R.string.common_no)
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_usb_mode),
                if (state.usbConnected) usbModeName(state.usbFunction) else na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_usb_voltage),
                state.usbVoltageVolts?.let { "%.2f V".format(it) } ?: na,
            )
            KeyValueRow(
                stringResource(R.string.monitor_usb_current),
                when {
                    !state.batteryCharging -> stringResource(R.string.monitor_not_charging)
                    state.usbCurrentMa != null -> "%d mA".format(state.usbCurrentMa)
                    else -> na
                },
            )
            KeyValueRow(
                stringResource(R.string.monitor_usb_devices),
                state.usbDeviceCount.toString(),
            )
            if (state.usbDeviceNames.isNotEmpty()) {
                KeyValueRow(
                    stringResource(R.string.monitor_usb_device_names),
                    state.usbDeviceNames.joinToString(", "),
                )
            }
        }
        Text(
            text = stringResource(R.string.monitor_poll_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * USB mode from the raw USB_STATE function string. The function can
 * be a comma list (e.g. "mtp,adb"), so each case is a contains-check.
 * Null means the device reported no function: charging only.
 */
@Composable
private fun usbModeName(function: String?): String = when {
    function == null -> stringResource(R.string.monitor_usb_mode_charging)
    "mtp" in function -> stringResource(R.string.monitor_usb_mode_mtp)
    "ptp" in function -> stringResource(R.string.monitor_usb_mode_ptp)
    "midi" in function -> stringResource(R.string.monitor_usb_mode_midi)
    "rndis" in function -> stringResource(R.string.monitor_usb_mode_tether)
    "accessory" in function -> stringResource(R.string.monitor_usb_mode_accessory)
    else -> stringResource(R.string.monitor_usb_mode_unknown)
}
