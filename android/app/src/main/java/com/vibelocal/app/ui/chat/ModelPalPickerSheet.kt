package com.vibelocal.app.ui.chat
import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.data.Pal
import com.vibelocal.app.ui.theme.statusOkColor
import com.vibelocal.app.ui.theme.vibeSwitchColors


/**
 * Bottom sheet to pick what the chat uses: a model (Models tab) or an
 * assistant (Pals tab). Assistants steer the chat with a system prompt and
 * can carry a default model.
 *
 * It also holds what used to sit on the chat page itself: the model
 * status line (loaded model / backend / engine), the LAN indicator,
 * load / unload, the strip-think toggle, and the generation and model
 * settings rows — the chat top bar has no ⋮ menu any more.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPalPickerSheet(
    state: ChatUiState,
    pals: List<Pal>,
    lanEnabled: Boolean,
    lanPort: Int,
    onSelectModel: (String) -> Unit,
    onSelectPal: (Pal?) -> Unit,
    onLoadModel: () -> Unit,
    onUnloadModel: () -> Unit,
    onToggleStripThink: () -> Unit,
    onOpenGenerationSettings: () -> Unit,
    onOpenModelSettings: () -> Unit,
    onManagePals: () -> Unit,
    onManageModels: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Model status (moved off the chat page): what is loaded,
            // on which backend / engine, and whether the LAN worker is
            // online — plus load / unload and the think toggle.
            Text(
                text = stringResource(R.string.chat_model_title),
                style = MaterialTheme.typography.titleMedium,
            )
            val status = state.status
            Text(
                text = stringResource(
                    R.string.chat_status_line,
                    status?.loadedModel ?: stringResource(R.string.chat_no_model_loaded),
                    status?.backend ?: stringResource(R.string.common_not_available),
                    status?.engine ?: stringResource(R.string.common_not_available),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (lanEnabled) {
                Text(
                    text = stringResource(R.string.chat_lan_on, lanPort),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.loadingModel) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                } else {
                    Button(
                        onClick = onLoadModel,
                        enabled = state.selectedPath != null,
                    ) { Text(stringResource(R.string.chat_load)) }
                }
                if (status?.loadedModel != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.chat_loaded, status.loadedModel),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusOkColor(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onUnloadModel) {
                        Text(stringResource(R.string.chat_unload))
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.chat_strip_think),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.stripThink,
                    onCheckedChange = { onToggleStripThink() },
                    colors = vibeSwitchColors(),
                )
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.picker_models_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.models.isEmpty()) {
                Text(stringResource(R.string.picker_no_models))
            } else {
                state.models.forEach { model ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = { onSelectModel(model.path) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (model.path == state.selectedPath) {
                                    "✓ ${model.name}"
                                } else {
                                    model.name
                                },
                            )
                        }
                    }
                }
            }
            TextButton(onClick = onManageModels) {
                Text(stringResource(R.string.picker_manage_models))
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.picker_pals_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (pals.isEmpty()) {
                Text(stringResource(R.string.picker_no_pals))
            } else {
                pals.forEach { pal ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = { onSelectPal(pal) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (pal.id == state.activePal?.id) {
                                    "✓ ${pal.name}"
                                } else {
                                    pal.name
                                },
                            )
                        }
                    }
                }
                if (state.activePal != null) {
                    TextButton(onClick = { onSelectPal(null) }) {
                        Text(stringResource(R.string.picker_no_pal))
                    }
                }
            }
            TextButton(onClick = onManagePals) {
                Text(stringResource(R.string.picker_manage_pals))
            }
            // Settings (moved here from the chat ⋮ menu, which no
            // longer exists): generation first, then model settings.
            TextButton(onClick = onOpenGenerationSettings) {
                Text(stringResource(R.string.chat_menu_generation))
            }
            TextButton(onClick = onOpenModelSettings) {
                Text(stringResource(R.string.chat_menu_model_settings))
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}
