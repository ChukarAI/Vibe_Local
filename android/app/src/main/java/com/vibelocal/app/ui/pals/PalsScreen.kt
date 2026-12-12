package com.vibelocal.app.ui.pals

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.Pal
import com.vibelocal.app.data.PalStore
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.common.PalColorDot
import com.vibelocal.app.ui.common.VibeDropdownMenu
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.common.VibePrimaryButton


/**
 * Assistants ("pals"): named personas with a system prompt, an optional
 * default model, a greeting and suggested prompts. Pick one in the chat
 * picker to steer the conversation; "Start chat" opens a fresh chat with
 * that pal applied.
 */
@Composable
fun PalsScreen(
    onStartChat: (Pal) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PalsViewModel = viewModel(factory = PalsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deletePal by remember { mutableStateOf<Pal?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackTopBar(
                title = stringResource(R.string.pals_title),
                onBack = onBack,
            )
            Text(
                text = stringResource(R.string.pals_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        items(state.pals, key = { it.id }) { pal ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PalColorDot(colorHex = pal.colorHex)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = pal.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (pal.description.isNotBlank()) {
                    Text(pal.description)
                }
                if (pal.greeting != null) {
                    Text(
                        text = stringResource(R.string.pals_greeting, pal.greeting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    VibePrimaryButton(onClick = { onStartChat(pal) }) {
                        Text(stringResource(R.string.pals_start_chat))
                    }
                    TextButton(onClick = { viewModel.startEdit(pal) }) {
                        Text(stringResource(R.string.pals_edit))
                    }
                    TextButton(onClick = { deletePal = pal }) {
                        Text(stringResource(R.string.pals_delete))
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VibePrimaryButton(onClick = { viewModel.startCreate(PalsViewModel.PalTemplate.ASSISTANT) }) {
                    Text(stringResource(R.string.pals_create))
                }
                VibePrimaryButton(onClick = { viewModel.startCreate(PalsViewModel.PalTemplate.ROLEPLAY) }) {
                    Text(stringResource(R.string.pals_create_roleplay))
                }
            }
        }
    }

    state.editing?.let { pal ->
        PalEditorSheet(
            pal = pal,
            models = state.models,
            onSave = viewModel::save,
            onDismiss = viewModel::cancelEdit,
        )
    }

    deletePal?.let { pal ->
        AlertDialog(
            onDismissRequest = { deletePal = null },
            title = { Text(stringResource(R.string.pals_delete_title)) },
            text = { Text(stringResource(R.string.pals_delete_body, pal.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(pal)
                    deletePal = null
                }) { Text(stringResource(R.string.pals_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deletePal = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun PalEditorSheet(
    pal: Pal,
    models: List<com.vibelocal.app.core.ModelFile>,
    onSave: (Pal) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(pal.name) }
    var description by rememberSaveable { mutableStateOf(pal.description) }
    var systemPrompt by rememberSaveable { mutableStateOf(pal.systemPrompt) }
    var greeting by rememberSaveable { mutableStateOf(pal.greeting ?: "") }
    var promptsText by rememberSaveable { mutableStateOf(pal.suggestedPrompts.joinToString("\n")) }
    var defaultModelPath by rememberSaveable { mutableStateOf(pal.defaultModelPath) }
    var colorHex by rememberSaveable { mutableStateOf(pal.colorHex) }
    var modelExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (pal.name.isBlank()) stringResource(R.string.pals_create_title)
                else stringResource(R.string.pals_edit_title),
            )
        },
        text = {
            // Scrollable: name + description + system prompt + greeting +
            // prompts + model + colour do not fit a 390px phone otherwise,
            // and the Save/Cancel buttons would clip off-screen.
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.pals_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.pals_field_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text(stringResource(R.string.pals_field_system)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = greeting,
                    onValueChange = { greeting = it },
                    label = { Text(stringResource(R.string.pals_field_greeting)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = promptsText,
                    onValueChange = { promptsText = it },
                    label = { Text(stringResource(R.string.pals_field_prompts)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.pals_field_model),
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.foundation.layout.Box {
                        TextButton(onClick = { modelExpanded = true }) {
                            Text(
                                models.firstOrNull { it.path == defaultModelPath }?.name
                                    ?: stringResource(R.string.pals_model_none),
                            )
                        }
                        VibeDropdownMenu(
                            expanded = modelExpanded,
                            onDismissRequest = { modelExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pals_model_none)) },
                                onClick = { modelExpanded = false; defaultModelPath = null },
                            )
                            models.forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model.name) },
                                    onClick = { modelExpanded = false; defaultModelPath = model.path },
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    // Eight colour buttons do not fit a 390px row; scroll
                    // horizontally instead of overflowing off-screen.
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.pals_field_color))
                    PalStore.PALETTE.forEach { hex ->
                        FilledTonalButton(
                            onClick = { colorHex = hex },
                            modifier = Modifier.height(36.dp),
                        ) {
                            PalColorDot(colorHex = hex)
                            Spacer(Modifier.width(4.dp))
                            // Stroke check icon, not the "✓" text glyph:
                            // one icon set (Keyline) for all UI chrome.
                            // The spacer keeps the button width stable
                            // when this colour is not the selected one.
                            if (hex == colorHex) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_keyline_check),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Spacer(Modifier.width(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        pal.copy(
                            name = name.trim(),
                            description = description.trim(),
                            systemPrompt = systemPrompt.trim(),
                            defaultModelPath = defaultModelPath,
                            greeting = greeting.trim().takeIf { it.isNotBlank() },
                            suggestedPrompts = promptsText.lines()
                                .map { it.trim() }
                                .filter { it.isNotBlank() },
                            colorHex = colorHex,
                        ),
                    )
                },
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
