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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import com.vibelocal.app.data.GenerationSettings
import com.vibelocal.app.ui.theme.vibeSwitchColors


/**
 * Generation settings for the current chat: sampling controls plus the
 * thinking toggle. Applies to this session only ("Apply"), or becomes the
 * default for new chats ("Save as default").
 *
 * The engine applies these (see [GenerationSettings] KDoc): native mode
 * forwards them through JNI to the engine, which puts them in the
 * llama-server `/v1/chat/completions` body; the HTTP mode forwards them
 * to the remote Vibe-Link server the same way. The builtin-microeval
 * fallback applies only `maxTokens` and ignores the rest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerationSettingsSheet(
    initial: GenerationSettings,
    onApply: (GenerationSettings) -> Unit,
    onSavePreset: (GenerationSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    // The sheet edits concrete values; a stored null ("use default") is
    // shown as the usual default for that control. Values are coerced into
    // the engine's accepted ranges so a preset saved by an older build
    // (which allowed top_p 0.0 or max_tokens 0) can never send a value the
    // engine rejects.
    var temperature by remember { mutableStateOf(initial.temperature ?: 0.7f) }
    var topK by remember { mutableStateOf(initial.topK ?: 20) }
    var topP by remember { mutableStateOf((initial.topP ?: 0.8f).coerceIn(0.01f, 1f)) }
    var minP by remember { mutableStateOf(initial.minP ?: 0.0f) }
    var maxTokens by remember { mutableStateOf((initial.maxTokens ?: 512).coerceIn(1, 8192)) }
    var seed by remember { mutableStateOf(initial.seed ?: -1) }
    var repeatPenalty by remember { mutableStateOf(initial.repeatPenalty ?: 1.12f) }
    var frequencyPenalty by remember { mutableStateOf(initial.frequencyPenalty ?: 0.0f) }
    var presencePenalty by remember { mutableStateOf(initial.presencePenalty ?: 0.0f) }
    var includeThinking by remember { mutableStateOf(initial.includeThinkingInContext) }

    fun build() = GenerationSettings(
        temperature = temperature,
        topK = topK,
        topP = topP,
        minP = minP,
        maxTokens = maxTokens,
        seed = seed,
        repeatPenalty = repeatPenalty,
        frequencyPenalty = frequencyPenalty,
        presencePenalty = presencePenalty,
        includeThinkingInContext = includeThinking,
    )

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
                text = stringResource(R.string.gen_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.gen_engine_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SliderRow(
                label = stringResource(R.string.gen_temperature, temperature),
                value = temperature,
                range = 0f..2f,
                onChange = { temperature = it },
            )
            SliderRow(
                label = stringResource(R.string.gen_top_p, topP),
                value = topP,
                range = 0.01f..1f,
                onChange = { topP = it },
            )
            SliderRow(
                label = stringResource(R.string.gen_min_p, minP),
                value = minP,
                range = 0f..1f,
                onChange = { minP = it },
            )
            SliderRow(
                label = stringResource(R.string.gen_repeat_penalty, repeatPenalty),
                value = repeatPenalty,
                range = 0f..2f,
                onChange = { repeatPenalty = it },
            )
            SliderRow(
                label = stringResource(R.string.gen_frequency_penalty, frequencyPenalty),
                value = frequencyPenalty,
                range = -2f..2f,
                onChange = { frequencyPenalty = it },
            )
            SliderRow(
                label = stringResource(R.string.gen_presence_penalty, presencePenalty),
                value = presencePenalty,
                range = -2f..2f,
                onChange = { presencePenalty = it },
            )

            NumberRow(
                label = stringResource(R.string.gen_top_k),
                value = topK.toString(),
                onChange = { topK = it.toIntOrNull()?.coerceIn(0, 100) ?: topK },
            )
            NumberRow(
                label = stringResource(R.string.gen_max_tokens),
                value = maxTokens.toString(),
                onChange = { maxTokens = it.toIntOrNull()?.coerceIn(1, 8192) ?: maxTokens },
            )
            NumberRow(
                label = stringResource(R.string.gen_seed),
                value = seed.toString(),
                onChange = { seed = it.toIntOrNull()?.coerceAtLeast(-1) ?: seed },
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.gen_include_thinking),
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = includeThinking, onCheckedChange = { includeThinking = it }, colors = vibeSwitchColors())
            }

            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onApply(build()) },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.gen_apply)) }
                TextButton(
                    onClick = { onSavePreset(build()) },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.gen_save_default)) }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(label)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
        )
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
