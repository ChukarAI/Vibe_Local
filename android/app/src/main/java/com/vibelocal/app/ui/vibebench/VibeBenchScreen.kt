package com.vibelocal.app.ui.vibebench

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.statusOkColor
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.core.VibeBenchResult
import com.vibelocal.app.data.VibeBenchRecord
import com.vibelocal.app.util.DeviceProfile
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.ErrorBanner
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.util.formatBytes
import java.text.DateFormat
import java.util.Date
import com.vibelocal.app.ui.common.VibePrimaryButton

@Composable
fun VibeBenchScreen(vm: VibeBenchViewModel, onBack: () -> Unit, onShareText: (String) -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackTopBar(
                title = stringResource(R.string.tab_vibebench),
                onBack = onBack,
            )
        }
        item {
            SectionCard(title = stringResource(R.string.vb_pick_model)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    androidx.compose.material3.TextButton(onClick = vm::refreshModels) {
                        Icon(painter = painterResource(R.drawable.ic_keyline_refresh_cw), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.common_refresh))
                    }
                }
                if (state.models.isEmpty()) {
                    EmptyHint(stringResource(R.string.vb_no_models))
                } else {
                    state.models.forEach { model ->
                        ModelRow(
                            model = model,
                            selected = model.path == state.selectedPath,
                            enabled = !state.running,
                            onSelect = { vm.select(model.path) },
                        )
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.vb_budget_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { seconds ->
                        FilterChip(
                            selected = state.budgetSecs == seconds,
                            onClick = { vm.setBudgetSecs(seconds) },
                            enabled = !state.running,
                            label = { Text(stringResource(R.string.vb_budget_secs, seconds)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
        }

        item {
            VibePrimaryButton(
                onClick = vm::run,
                enabled = !state.running && state.selectedPath != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(painter = painterResource(R.drawable.ic_keyline_play), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.vb_run))
            }
        }

        if (state.running) {
            item {
                SectionCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 1.5.dp)
                        Column {
                            Text(
                                text = stringResource(R.string.vb_running),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.vb_elapsed, state.elapsedSecs),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        state.error?.let { error ->
            item { ErrorBanner(error) }
        }

        state.result?.let { result ->
            item { ResultCard(result) }

            item {
                SectionCard(title = stringResource(R.string.vb_profile_label)) {
                    // Real device only (HF-1.3): no profile picker. The run
                    // is submitted under the device that ran it, measured
                    // from Build.
                    Text(
                        text = DeviceProfile.deviceLabel,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    VibePrimaryButton(
                        onClick = vm::submit,
                        enabled = !state.submitting && !state.submitted,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.vb_submitting))
                        } else {
                            Text(stringResource(R.string.vb_submit))
                        }
                    }
                    if (state.submitted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_keyline_circle_check),
                                contentDescription = null,
                                tint = statusOkColor(),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(stringResource(R.string.vb_submitted), color = statusOkColor())
                        }
                    }
                }
            }
        }

        if (state.result == null && !state.running && state.selectedPath == null) {
            item { InfoBanner(stringResource(R.string.vb_select_model_first)) }
        }

        state.hardwareSummary?.let { summary ->
            item {
                SectionCard(title = stringResource(R.string.vb_device_title)) {
                    Text(summary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (state.history.isNotEmpty()) {
            item {
                var confirmClear by remember { mutableStateOf(false) }
                SectionCard(title = stringResource(R.string.vb_history_title)) {
                    state.history.forEach { record ->
                        HistoryRow(
                            record = record,
                            onShare = { onShareText(record.toShareText()) },
                            onDelete = { vm.deleteHistory(record.id) },
                        )
                    }
                    TextButton(onClick = { confirmClear = true }) {
                        Text(stringResource(R.string.vb_history_clear))
                    }
                    if (confirmClear) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.vb_history_clear_confirm),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                vm.clearHistory()
                                confirmClear = false
                            }) { Text(stringResource(R.string.common_yes)) }
                            TextButton(onClick = { confirmClear = false }) {
                                Text(stringResource(R.string.common_no))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    record: VibeBenchRecord,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(record.model, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = stringResource(
                R.string.vb_history_line,
                record.decodeTps,
                record.prefillTps,
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(record.savedAtMs)),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onShare) { Text(stringResource(R.string.common_share)) }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.common_delete)) }
        }
    }
}

@Composable
private fun ModelRow(model: ModelFile, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(modifier = Modifier.weight(1f)) {
            Text(model.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = formatBytes(model.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ResultCard(result: VibeBenchResult) {
    SectionCard(title = stringResource(R.string.vb_results_title)) {
        Text(
            text = result.model,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        KeyValueRow(stringResource(R.string.vb_prefill), stringResource(R.string.units_tok_s, result.prefillTps))
        KeyValueRow(stringResource(R.string.vb_decode), stringResource(R.string.units_tok_s, result.decodeTps))
        KeyValueRow(stringResource(R.string.vb_ttft), stringResource(R.string.units_ms, result.ttftMs))
        KeyValueRow(stringResource(R.string.vb_peak_ram), stringResource(R.string.units_mb, result.peakRamMb))
        KeyValueRow(stringResource(R.string.vb_duration), stringResource(R.string.units_seconds, result.durationS))
        KeyValueRow(stringResource(R.string.vb_backend), result.backend)
        KeyValueRow(stringResource(R.string.vb_engine), result.engine)
        KeyValueRow(stringResource(R.string.vb_provenance), result.provenance)
    }
}