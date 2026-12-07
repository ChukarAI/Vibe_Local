package com.vibelocal.app.ui.chat

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.core.ChatMessage
import com.vibelocal.app.core.ChatRoles
import com.vibelocal.app.data.Pal
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.theme.TextSecondary
import com.vibelocal.app.ui.theme.OkGreen
import com.vibelocal.app.ui.theme.DangerRed
import com.vibelocal.app.ui.theme.AccentViolet
import com.vibelocal.app.ui.common.SectionCard

import kotlinx.coroutines.launch

/**
 * Chat: model loading, a pal header, the message list, and the composer.
 *
 * Long-press a message for copy / regenerate (assistant) / edit / delete.
 * The ⋮ menu holds generation settings, rename, duplicate, export and
 * delete for the current session. Image attach (up to 5) sends the images
 * as content parts to a vision-capable model (mmproj loaded); without one
 * the engine answers from text only.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    onOpenDrawer: () -> Unit,
    onNavigateModels: () -> Unit,
    onNavigatePals: () -> Unit,
    onNavigateSettings: () -> Unit,
    onShareText: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lanState by viewModel.lanState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var menuExpanded by remember { mutableStateOf(false) }
    var pickerSheet by remember { mutableStateOf(false) }
    var settingsSheet by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var exportDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }
    var exportText by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachImages(uris)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    BackHandler(enabled = menuExpanded) { menuExpanded = false }

    Column(modifier = modifier.fillMaxSize().imePadding().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    imageVector = Icons.Outlined.Menu,
                    contentDescription = stringResource(R.string.chat_open_menu),
                )
            }
            Text(
                text = state.sessionTitle,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { pickerSheet = true }) {
                Icon(
                    imageVector = Icons.Outlined.SmartToy,
                    contentDescription = stringResource(R.string.chat_pick_model_pal),
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = stringResource(R.string.chat_more),
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_generation)) },
                        onClick = { menuExpanded = false; settingsSheet = true },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_rename)) },
                        onClick = { menuExpanded = false; renameDialog = true },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_duplicate)) },
                        onClick = {
                            menuExpanded = false
                            state.currentSessionId?.let { viewModel.duplicateSession(it) }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_export_markdown)) },
                        onClick = { menuExpanded = false; exportDialog = true },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_delete)) },
                        onClick = { menuExpanded = false; deleteDialog = true },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_settings)) },
                        onClick = { menuExpanded = false; onNavigateSettings() },
                    )
                }
            }
        }

        state.activePal?.let { pal ->
            PalChip(
                pal = pal,
                onClear = { viewModel.setPal(null) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }

        if (state.models.isEmpty()) {
            SectionCard(title = stringResource(R.string.chat_no_models_title)) {
                Text(stringResource(R.string.chat_no_models_body))
                Spacer(Modifier.height(8.dp))
                Button(onClick = onNavigateModels) {
                    Text(stringResource(R.string.chat_no_models_browse))
                }
            }
        } else {
            ModelBar(
                state = state,
                onSelect = viewModel::selectModel,
                onLoad = viewModel::loadSelected,
                onUnload = viewModel::unload,
                onToggleStripThink = viewModel::toggleStripThink,
                onNavigateModels = onNavigateModels,
            )
        }

        if (state.loadError != null) {
            Text(
                text = state.loadError!!,
                color = DangerRed,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.messages.isEmpty()) {
                item {
                    EmptyChatHint(
                        pal = state.activePal,
                        onSuggestion = { input = it },
                        onBrowseModels = onNavigateModels,
                        hasModels = state.models.isNotEmpty(),
                    )
                }
            }
            itemsIndexed(state.messages) { index, message ->
                val isEditing = editingIndex == index
                MessageBubble(
                    message = message,
                    isEditing = isEditing,
                    editingText = editingText,
                    onEditingTextChange = { editingText = it },
                    onEditSave = {
                        viewModel.editMessage(index, editingText)
                        editingIndex = null
                    },
                    onEditCancel = { editingIndex = null },
                    onCopy = { clipboard.setText(AnnotatedString(message.content)) },
                    onRegenerate = viewModel::regenerate,
                    onEdit = {
                        editingIndex = index
                        editingText = message.content
                    },
                    onDelete = { viewModel.deleteMessage(index) },
                )
            }
            if (state.sending) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.chat_thinking))
                    }
                }
            }
        }

        if (state.attachedImages.isNotEmpty()) {
            AttachmentRow(
                images = state.attachedImages,
                onRemove = viewModel::removeAttachment,
            )
        }

        Composer(
            input = input,
            onInputChange = { input = it },
            sending = state.sending,
            onSend = {
                viewModel.send(input)
                input = ""
            },
            onStop = viewModel::stop,
            onAttach = {
                photoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
        )

        val status = state.status
        if (status != null) {
            Text(
                text = stringResource(
                    R.string.chat_status_line,
                    status.loadedModel ?: stringResource(R.string.chat_no_model_loaded),
                    status.backend ?: stringResource(R.string.common_not_available),
                    status.engine ?: stringResource(R.string.common_not_available),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (lanState.enabled) {
            Text(
                text = stringResource(R.string.chat_lan_on, lanState.port),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }

    if (pickerSheet) {
        ModelPalPickerSheet(
            state = state,
            pals = state.pals,
            onSelectModel = { path ->
                viewModel.selectModel(path)
                pickerSheet = false
            },
            onSelectPal = { pal ->
                viewModel.setPal(pal)
                pickerSheet = false
            },
            onManagePals = {
                pickerSheet = false
                onNavigatePals()
            },
            onManageModels = {
                pickerSheet = false
                onNavigateModels()
            },
            onDismiss = { pickerSheet = false },
        )
    }

    if (settingsSheet) {
        GenerationSettingsSheet(
            initial = state.generation,
            onApply = { settings ->
                viewModel.updateGeneration(settings)
                settingsSheet = false
            },
            onSavePreset = { settings ->
                viewModel.saveGenerationPreset(settings)
                settingsSheet = false
            },
            onDismiss = { settingsSheet = false },
        )
    }

    if (renameDialog) {
        var title by remember { mutableStateOf(state.sessionTitle) }
        AlertDialog(
            onDismissRequest = { renameDialog = false },
            title = { Text(stringResource(R.string.chat_rename_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    state.currentSessionId?.let { viewModel.renameSession(it, title) }
                    renameDialog = false
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (exportDialog) {
        AlertDialog(
            onDismissRequest = { exportDialog = false },
            title = { Text(stringResource(R.string.chat_export_title)) },
            text = { Text(stringResource(R.string.chat_export_body)) },
            confirmButton = {
                TextButton(onClick = {
                    exportDialog = false
                    scope.launch {
                        val id = state.currentSessionId ?: return@launch
                        exportText = viewModel.exportSessionMarkdown(id)
                    }
                }) { Text(stringResource(R.string.common_export)) }
            },
            dismissButton = {
                TextButton(onClick = { exportDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (deleteDialog) {
        AlertDialog(
            onDismissRequest = { deleteDialog = false },
            title = { Text(stringResource(R.string.chat_delete_title)) },
            text = { Text(stringResource(R.string.chat_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteDialog = false
                    state.currentSessionId?.let { viewModel.deleteSession(it) }
                }) { Text(stringResource(R.string.chat_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    exportText?.let { text ->
        AlertDialog(
            onDismissRequest = { exportText = null },
            title = { Text(stringResource(R.string.chat_export_title)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().height(240.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onShareText(text)
                    exportText = null
                }) { Text(stringResource(R.string.common_share)) }
            },
            dismissButton = {
                TextButton(onClick = { exportText = null }) {
                    Text(stringResource(R.string.common_close))
                }
            },
        )
    }
}

@Composable
private fun PalChip(pal: Pal, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.chat_pal_active, pal.name),
            style = MaterialTheme.typography.bodySmall,
            color = AccentViolet,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear) { Text(stringResource(R.string.chat_pal_clear)) }
    }
}

@Composable
private fun EmptyChatHint(
    pal: Pal?,
    onSuggestion: (String) -> Unit,
    onBrowseModels: () -> Unit,
    hasModels: Boolean,
) {
    SectionCard(title = pal?.name ?: stringResource(R.string.chat_empty_title)) {
        Text(pal?.greeting ?: stringResource(R.string.chat_empty_body))
        val suggestions = pal?.suggestedPrompts ?: listOf(
            stringResource(R.string.chat_empty_suggest_1),
            stringResource(R.string.chat_empty_suggest_2),
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            suggestions.forEach { suggestion ->
                FilledTonalButton(onClick = { onSuggestion(suggestion) }) {
                    Text(suggestion)
                }
            }
        }
        if (!hasModels) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = onBrowseModels) {
                Text(stringResource(R.string.chat_empty_browse))
            }
        }
    }
}

@Composable
private fun ModelBar(
    state: ChatUiState,
    onSelect: (String) -> Unit,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onToggleStripThink: () -> Unit,
    onNavigateModels: () -> Unit,
) {
    // A compact inline model picker (full management lives on Models).
    var expanded by remember { mutableStateOf(false) }
    val selected = state.models.firstOrNull { it.path == state.selectedPath }
    SectionCard(title = stringResource(R.string.chat_model_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                TextButton(onClick = { expanded = true }) {
                    Text(selected?.name ?: stringResource(R.string.chat_pick_model))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    state.models.forEach { model ->
                        DropdownMenuItem(
                            text = { Text(model.name) },
                            onClick = { expanded = false; onSelect(model.path) },
                        )
                    }
                }
            }
            if (state.loadingModel) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
            } else {
                Button(onClick = onLoad) { Text(stringResource(R.string.chat_load)) }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onNavigateModels) {
                    Text(stringResource(R.string.chat_manage))
                }
            }
        }
        val status = state.status
        if (status?.loadedModel != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.chat_loaded, status.loadedModel),
                    style = MaterialTheme.typography.bodySmall,
                    color = OkGreen,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onUnload) { Text(stringResource(R.string.chat_unload)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.chat_strip_think),
                modifier = Modifier.weight(1f),
            )
            Switch(checked = state.stripThink, onCheckedChange = { onToggleStripThink() })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isEditing: Boolean,
    editingText: String,
    onEditingTextChange: (String) -> Unit,
    onEditSave: () -> Unit,
    onEditCancel: () -> Unit,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isUser = message.role == ChatRoles.USER
    val label = when {
        message.isError -> stringResource(R.string.chat_role_error)
        isUser -> stringResource(R.string.chat_role_you)
        else -> stringResource(R.string.chat_role_assistant)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {},
                onLongClick = { if (!isEditing) menuExpanded = true },
            ),
    ) {
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (message.isError) DangerRed
                else TextSecondary,
            )
            if (isEditing) {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = onEditingTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 6,
                )
                Row {
                    TextButton(onClick = onEditSave) { Text(stringResource(R.string.common_save)) }
                    TextButton(onClick = onEditCancel) { Text(stringResource(R.string.common_cancel)) }
                }
            } else {
                MessageContent(text = message.content)
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_msg_copy)) },
                onClick = { menuExpanded = false; onCopy() },
            )
            if (!isUser && !message.isError) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_msg_regenerate)) },
                    onClick = { menuExpanded = false; onRegenerate() },
                )
            }
            if (isUser) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_msg_edit)) },
                    onClick = { menuExpanded = false; onEdit() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_msg_delete)) },
                onClick = { menuExpanded = false; onDelete() },
            )
        }
    }
}

/** Renders plain text with ``` fenced code blocks kept as monospace blocks. */
@Composable
private fun MessageContent(text: String) {
    val segments = remember(text) { splitCodeFences(text) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((isCode, content) in segments) {
            if (isCode) {
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                )
            } else {
                Text(text = content)
            }
        }
    }
}

private fun splitCodeFences(text: String): List<Pair<Boolean, String>> {
    val out = mutableListOf<Pair<Boolean, String>>()
    var rest = text
    while (true) {
        val start = rest.indexOf("```")
        if (start < 0) {
            if (rest.isNotEmpty()) out += false to rest
            break
        }
        if (start > 0) out += false to rest.substring(0, start)
        val afterOpen = rest.substring(start + 3)
        val nl = afterOpen.indexOf('\n')
        val body = if (nl >= 0) afterOpen.substring(nl + 1) else afterOpen
        val end = body.indexOf("```")
        if (end < 0) {
            out += true to body
            break
        }
        out += true to body.substring(0, end)
        rest = body.substring(end + 3)
    }
    return out
}

@Composable
private fun AttachmentRow(images: List<AttachedImage>, onRemove: (Int) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        images.forEachIndexed { index, image ->
            FilledTonalButton(onClick = { onRemove(index) }) {
                Text(stringResource(R.string.chat_attachment, index + 1))
            }
        }
    }
}

@Composable
private fun Composer(
    input: String,
    onInputChange: (String) -> Unit,
    sending: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttach: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onAttach) {
            Icon(
                imageVector = Icons.Outlined.AttachFile,
                contentDescription = stringResource(R.string.chat_attach),
            )
        }
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            maxLines = 5,
        )
        Spacer(Modifier.width(8.dp))
        if (sending) {
            Button(onClick = onStop) { Text(stringResource(R.string.chat_stop)) }
        } else {
            Button(onClick = onSend, enabled = input.isNotBlank()) {
                Text(stringResource(R.string.chat_send))
            }
        }
    }
}
