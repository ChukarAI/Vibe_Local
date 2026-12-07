package com.vibelocal.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.GenerationSettings
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.theme.TextSecondary
import com.vibelocal.app.ui.theme.DangerRed
import com.vibelocal.app.ui.common.SectionCard

import com.vibelocal.app.ui.chat.GenerationSettingsSheet

/**
 * Settings: model defaults (GPU layers, context, draft model), generation
 * preset, Hugging Face token, idle auto-unload, remote model host, app
 * display options, storage info, and the local API server (the LAN worker:
 * OpenAI-compatible, same port as Chat's LAN line).
 */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var genSheet by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            SectionCard(title = stringResource(R.string.settings_model_title)) {
                NumberField(
                    label = stringResource(R.string.settings_ngl),
                    value = state.defaultNgl.toString(),
                    onChange = { it.toIntOrNull()?.let(viewModel::setDefaultNgl) },
                )
                NumberField(
                    label = stringResource(R.string.settings_ctx),
                    value = state.defaultCtx.toString(),
                    onChange = { it.toIntOrNull()?.let(viewModel::setDefaultCtx) },
                )
                var draftExpanded by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_draft),
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        TextButton(onClick = { draftExpanded = true }) {
                            Text(
                                state.models.firstOrNull { it.path == state.draftModelPath }?.name
                                    ?: stringResource(R.string.settings_draft_none),
                            )
                        }
                        DropdownMenu(
                            expanded = draftExpanded,
                            onDismissRequest = { draftExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_draft_none)) },
                                onClick = { draftExpanded = false; viewModel.setDraftModel(null) },
                            )
                            state.models.forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model.name) },
                                    onClick = { draftExpanded = false; viewModel.setDraftModel(model.path) },
                                )
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.settings_draft_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_generation_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.chat_strip_think),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.stripThink,
                        onCheckedChange = viewModel::setStripThink,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.settings_generation_preset,
                        state.generationPreset.temperature?.let { "%.2f".format(it) }
                            ?: stringResource(R.string.settings_generation_default),
                        state.generationPreset.maxTokens?.toString()
                            ?: stringResource(R.string.settings_generation_default),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Button(onClick = { genSheet = true }) {
                    Text(stringResource(R.string.settings_generation_edit))
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_hf_title)) {
                var token by remember(state.hfToken) { mutableStateOf(state.hfToken) }
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.settings_hf_token)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { viewModel.setHfToken(token) }) {
                    Text(stringResource(R.string.common_save))
                }
                Text(
                    text = stringResource(R.string.settings_hf_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_idle_title)) {
                Text(stringResource(R.string.settings_idle_body, state.idleTimeoutSecs / 60))
                Slider(
                    value = state.idleTimeoutSecs.toFloat(),
                    onValueChange = { viewModel.setIdleTimeout(it.toInt()) },
                    valueRange = 60f..1800f,
                    steps = 28,
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_remote_title)) {
                var host by remember(state.remoteHost) { mutableStateOf(state.remoteHost) }
                var hostError by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it; hostError = false },
                    label = { Text(stringResource(R.string.settings_remote_host)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = hostError,
                    modifier = Modifier.fillMaxWidth(),
                )
                var token by remember(state.remoteToken) { mutableStateOf(state.remoteToken) }
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.settings_remote_token)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    if (viewModel.setRemoteHost(host)) {
                        viewModel.setRemoteToken(token)
                    } else {
                        hostError = true
                    }
                }) { Text(stringResource(R.string.common_save)) }
                Text(
                    text = stringResource(R.string.settings_remote_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_api_title)) {
                val lan = state.lanState
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_api_body),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = lan.enabled,
                        onCheckedChange = viewModel::setLanEnabled,
                    )
                }
                if (lan.enabled) {
                    val base = "http://${lan.ip ?: "127.0.0.1"}:${lan.port}"
                    Text(
                        text = stringResource(R.string.settings_api_url, base),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(R.string.settings_api_endpoints),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    lan.token?.let { token ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_api_token, token),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(token))
                            }) { Text(stringResource(R.string.common_copy)) }
                        }
                    }
                }
                lan.error?.let { error ->
                    Text(error, color = DangerRed)
                    TextButton(onClick = viewModel::clearLanError) {
                        Text(stringResource(R.string.common_dismiss))
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_app_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_show_memory),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.showMemoryUsage,
                        onCheckedChange = viewModel::setShowMemoryUsage,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.settings_storage_title)) {
                Text(
                    text = stringResource(R.string.settings_storage_data, state.dataDirPath),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(R.string.settings_storage_models, state.modelsDirPath),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    if (genSheet) {
        GenerationSettingsSheet(
            initial = state.generationPreset,
            onApply = { settings ->
                viewModel.setGenerationPreset(settings)
                genSheet = false
            },
            onSavePreset = { settings ->
                viewModel.setGenerationPreset(settings)
                genSheet = false
            },
            onDismiss = { genSheet = false },
        )
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(0.35f),
        )
    }
}
