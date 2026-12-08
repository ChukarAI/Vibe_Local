package com.vibelocal.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.ui.theme.vibeSwitchColors

/**
 * Per-chat model settings: the load parameters for the selected model
 * (GPU layers, context, backend, vision projector, embedding mode).
 * These apply to the next load in this chat; the defaults come from
 * Settings. The projector picker lists the .gguf files in the models
 * folder whose name contains "mmproj".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSettingsSheet(
    ngl: Int,
    ctx: Int,
    backendOverride: String,
    mmprojPath: String?,
    embedding: Boolean,
    models: List<ModelFile>,
    onApply: (ngl: Int, ctx: Int, backend: String, mmproj: String?, embedding: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var nglValue by remember { mutableStateOf(ngl) }
    var ctxValue by remember { mutableStateOf(ctx) }
    var backend by remember { mutableStateOf(backendOverride) }
    var mmproj by remember { mutableStateOf(mmprojPath) }
    var embeddingValue by remember { mutableStateOf(embedding) }
    var mmprojExpanded by remember { mutableStateOf(false) }

    val mmprojFiles = remember(models) {
        models.filter { it.name.contains("mmproj", ignoreCase = true) }
    }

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
                text = stringResource(R.string.model_settings_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.model_settings_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            NumberRow(
                label = stringResource(R.string.model_settings_ngl),
                value = nglValue.toString(),
                onChange = { nglValue = it.toIntOrNull()?.coerceIn(0, 999) ?: nglValue },
            )
            NumberRow(
                label = stringResource(R.string.model_settings_ctx),
                value = ctxValue.toString(),
                onChange = { ctxValue = it.toIntOrNull()?.coerceIn(512, 131072) ?: ctxValue },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.model_settings_backend),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = backend,
                    onValueChange = { backend = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(0.5f),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.model_settings_mmproj),
                    modifier = Modifier.weight(1f),
                )
                Box {
                    TextButton(onClick = { mmprojExpanded = true }) {
                        Text(
                            models.firstOrNull { it.path == mmproj }?.name
                                ?: stringResource(R.string.model_settings_mmproj_none),
                        )
                    }
                    DropdownMenu(
                        expanded = mmprojExpanded,
                        onDismissRequest = { mmprojExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.model_settings_mmproj_none)) },
                            onClick = { mmprojExpanded = false; mmproj = null },
                        )
                        mmprojFiles.forEach { file ->
                            DropdownMenuItem(
                                text = { Text(file.name) },
                                onClick = { mmprojExpanded = false; mmproj = file.path },
                            )
                        }
                    }
                }
            }
            if (mmprojFiles.isEmpty()) {
                Text(
                    text = stringResource(R.string.model_settings_mmproj_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.model_settings_embedding),
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = embeddingValue, onCheckedChange = { embeddingValue = it }, colors = vibeSwitchColors())
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onApply(nglValue, ctxValue, backend, mmproj, embeddingValue)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.model_settings_apply)) }
        }
    }
}

@Composable
private fun NumberRow(label: String, value: String, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(0.35f),
        )
    }
}
