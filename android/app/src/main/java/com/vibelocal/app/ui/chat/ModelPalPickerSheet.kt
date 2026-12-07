package com.vibelocal.app.ui.chat
import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.data.Pal


/**
 * Bottom sheet to pick what the chat uses: a model (Models tab) or an
 * assistant (Pals tab). Assistants steer the chat with a system prompt and
 * can carry a default model.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPalPickerSheet(
    state: ChatUiState,
    pals: List<Pal>,
    onSelectModel: (String) -> Unit,
    onSelectPal: (Pal?) -> Unit,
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
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}
