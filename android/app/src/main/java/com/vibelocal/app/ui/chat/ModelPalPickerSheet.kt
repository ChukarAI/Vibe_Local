package com.vibelocal.app.ui.chat
import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R
import com.vibelocal.app.core.parseModelDisplayName
import com.vibelocal.app.core.splitQuantHeadTail
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.ui.theme.statusOkColor
import com.vibelocal.app.ui.theme.statusWarningColor
import com.vibelocal.app.ui.theme.vibeSwitchColors


/**
 * Bottom sheet to pick what the chat uses: a model, plus the one
 * first-glance mode — "Think harder". It also holds what used to sit
 * on the chat page itself: the model status line (loaded model /
 * backend / engine), the LAN indicator, and load / unload — the chat
 * top bar has no ⋮ menu any more. Assistants, strip-think, and the
 * generation / model settings live in Settings now; no context limit,
 * temperature, or thinking-level control is shown here on purpose.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPalPickerSheet(
    state: ChatUiState,
    lanEnabled: Boolean,
    lanPort: Int,
    onSelectModel: (String) -> Unit,
    onLoadModel: () -> Unit,
    onUnloadModel: () -> Unit,
    onToggleThinkHarder: (Boolean) -> Unit,
    onManageModels: () -> Unit,
    onAllowAccess: () -> Unit,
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
                    state.loadedDisplayName ?: stringResource(R.string.chat_no_model_loaded),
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
                        text = stringResource(R.string.chat_loaded, state.loadedDisplayName ?: ""),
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

            // "Think harder": the one first-glance mode. It is real, not
            // a label — ON raises the per-reply token budget from the
            // engine default 1024 to 4096 (see GenerationSettings),
            // which thinking models spend reasoning first. Per chat;
            // a new chat starts in auto (off).
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.picker_think_harder))
                    Text(
                        text = stringResource(R.string.picker_think_harder_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.generation.thinkHarder,
                    onCheckedChange = onToggleThinkHarder,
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
                // Which folder was actually read — without this, a model
                // dropped into the shared folder while all-files access
                // is still off looks like a silent miss: the list was
                // read from the app-private folder instead.
                state.modelsFolder?.let { folder ->
                    Text(
                        text = folder.displayPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val statusRes = when (folder.state) {
                        DataDirManager.ModelsFolderState.IN_USE -> R.string.models_folder_in_use
                        DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> R.string.models_folder_permission_needed
                        DataDirManager.ModelsFolderState.UNAVAILABLE -> R.string.models_folder_unavailable
                    }
                    val statusColor = when (folder.state) {
                        DataDirManager.ModelsFolderState.IN_USE -> MaterialTheme.colorScheme.primary
                        DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> statusWarningColor()
                        DataDirManager.ModelsFolderState.UNAVAILABLE -> MaterialTheme.colorScheme.error
                    }
                    Text(
                        text = stringResource(statusRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
                    )
                    when (folder.state) {
                        DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> {
                            Text(
                                text = stringResource(R.string.models_folder_permission_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(onClick = onAllowAccess) {
                                Text(stringResource(R.string.models_folder_allow))
                            }
                        }
                        DataDirManager.ModelsFolderState.UNAVAILABLE -> {
                            Text(
                                text = stringResource(R.string.models_folder_unavailable_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        DataDirManager.ModelsFolderState.IN_USE -> Unit
                    }
                }
            } else {
                state.models.forEach { model ->
                    ModelPickerRow(
                        modelName = model.name,
                        maker = state.makers[model.path],
                        selected = model.path == state.selectedPath,
                        onClick = { onSelectModel(model.path) },
                    )
                }
            }
            TextButton(onClick = onManageModels) {
                Text(stringResource(R.string.picker_manage_models))
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}

/**
 * One model in the picker: the short name on top, and underneath the
 * size and quant (`1.7B · Q4_K_M`) — the quant's tail (`_K_M`) is
 * fainter and smaller than its head (`Q4`). The maker (`LiquidAI`)
 * leads the detail line when the GGUF `general.organization`
 * metadata knows it; when it is unknown the line is omitted, never
 * invented. A filename with no size or quant token shows its bare
 * stem as the short name and no detail line. The selected model
 * carries the check mark.
 */
@Composable
private fun ModelPickerRow(
    modelName: String,
    maker: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val parsed = parseModelDisplayName(modelName)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
        } else {
            Spacer(Modifier.width(32.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = parsed.short,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = modelDetailLine(maker, parsed.size, parsed.quant)
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Detail line for a picker row, or null when nothing is known. */
private fun modelDetailLine(
    maker: String?,
    size: String?,
    quant: String?,
): AnnotatedString? {
    if (maker == null && size == null && quant == null) return null
    return buildAnnotatedString {
        var first = true
        fun separator() {
            if (!first) append(" · ")
            first = false
        }
        maker?.let {
            separator()
            append(it)
        }
        size?.let {
            separator()
            append(it)
        }
        quant?.let {
            separator()
            val (head, tail) = splitQuantHeadTail(it)
            append(head)
            // The tail is smaller, not fainter: dropping its colour
            // would push it below 4.5:1 on the light theme.
            tail?.let { t ->
                withStyle(SpanStyle(fontSize = 11.sp)) { append(t) }
            }
        }
    }
}
