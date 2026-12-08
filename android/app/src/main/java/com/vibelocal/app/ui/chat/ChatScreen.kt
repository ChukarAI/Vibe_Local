package com.vibelocal.app.ui.chat

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.statusOkColor
import com.vibelocal.app.ui.theme.vibeSwitchColors
import com.vibelocal.app.core.ChatMessage
import com.vibelocal.app.core.ChatRoles
import com.vibelocal.app.data.Pal
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.PalColorDot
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
    val context = LocalContext.current

    var menuExpanded by remember { mutableStateOf(false) }
    var pickerSheet by remember { mutableStateOf(false) }
    var settingsSheet by remember { mutableStateOf(false) }
    var modelSettingsSheet by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var exportDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    // Typed text survives rotation (remember would lose it).
    var editingText by rememberSaveable { mutableStateOf("") }
    var exportText by remember { mutableStateOf<String?>(null) }
    var input by rememberSaveable { mutableStateOf("") }

    // Re-read prefs changed on other screens (Settings, Models) each time
    // this screen is shown; the ViewModel otherwise holds init-time values.
    LaunchedEffect(Unit) { viewModel.refreshPrefs() }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachImages(uris)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            // Follow new messages only when the user is already near the
            // bottom; scrolling up to read history must not yank them down.
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            val atBottom = lastVisible == null || lastVisible >= state.messages.lastIndex - 1
            if (atBottom) {
                listState.animateScrollToItem(state.messages.lastIndex)
            }
        }
    }

    BackHandler(enabled = menuExpanded) { menuExpanded = false }

    Column(modifier = modifier.fillMaxSize().imePadding().padding(12.dp)) {
        // Home top bar (redesign): hamburger left, model-picker pill
        // centre, speaker right. The pill shows the loaded model, the
        // selected model, or "Select Model", and opens the existing
        // model+pal picker sheet. The session title no longer sits here
        // — the session is named in the drawer history and renamed from
        // the ⋮ menu, which stays at the far right: it is the only
        // access to generation / model settings on this screen.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_panel_left),
                    contentDescription = stringResource(R.string.chat_open_menu),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            val loadedName = state.status?.loadedModel
            val selectedName = state.models.firstOrNull { it.path == state.selectedPath }?.name
            ModelPill(
                label = loadedName ?: selectedName ?: stringResource(R.string.chat_select_model),
                onClick = { pickerSheet = true },
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            // Voice output (TTS): no engine yet — an honest toast, never
            // a dead button or a fake working state.
            IconButton(onClick = {
                Toast.makeText(
                    context,
                    R.string.chat_voice_output_unavailable,
                    Toast.LENGTH_SHORT,
                ).show()
            }) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_volume),
                    contentDescription = stringResource(R.string.chat_voice_output),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_more_vertical),
                        contentDescription = stringResource(R.string.chat_more),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_generation)) },
                        onClick = { menuExpanded = false; settingsSheet = true },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_menu_model_settings)) },
                        onClick = { menuExpanded = false; modelSettingsSheet = true },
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

        // Temporary chat (spec §2.2): the transcript is never saved. The
        // banner is the only thing marking the mode — the title alone
        // ("Temporary Chat") is too easy to miss.
        if (state.temporary) {
            InfoBanner(
                text = stringResource(R.string.chat_temporary_desc),
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        state.activePal?.let { pal ->
            PalChip(
                pal = pal,
                onClear = { viewModel.setPal(null) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }

        // Live RAM chip (Settings toggle "Show memory usage"). The memory
        // guard already polls this; the chip only makes it visible.
        if (state.showMemoryUsage) {
            state.availMb?.let { mb ->
                Text(
                    text = stringResource(R.string.chat_ram_free, mb),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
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
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.messages.isEmpty()) {
                // Home empty state: the centered greeting fills the list
                // height. No mascot, no Upgrade Plan pill, no
                // suggested-prompt chips — the pal's prompts stay in the
                // pal itself.
                item {
                    HomeGreeting(modifier = Modifier.fillParentMaxHeight())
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
                    onRegenerate = { viewModel.regenerateFrom(index) },
                    onEdit = {
                        editingIndex = index
                        editingText = message.content
                    },
                    onDelete = { viewModel.deleteMessage(index) },
                    onShareText = onShareText,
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

        // Reply gate (spec §2.2): the last message was held because no
        // model was loaded. Picking a model here selects it; Load in the
        // model card above then sends the held message.
        if (state.replyGate) {
            SectionCard(title = stringResource(R.string.chat_gate_title)) {
                Text(stringResource(R.string.chat_gate_body))
                Spacer(Modifier.height(8.dp))
                Button(onClick = { pickerSheet = true }) {
                    Text(stringResource(R.string.chat_gate_pick))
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
            onVoiceInput = {
                Toast.makeText(
                    context,
                    R.string.chat_voice_input_unavailable,
                    Toast.LENGTH_SHORT,
                ).show()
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (lanState.enabled) {
            Text(
                text = stringResource(R.string.chat_lan_on, lanState.port),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

    if (modelSettingsSheet) {
        ModelSettingsSheet(
            ngl = state.ngl,
            ctx = state.ctx,
            backendOverride = state.backendOverride,
            mmprojPath = state.mmprojPath,
            embedding = state.embedding,
            models = state.models,
            onApply = { ngl, ctx, backend, mmproj, embedding ->
                viewModel.setNgl(ngl)
                viewModel.setCtx(ctx)
                viewModel.setBackendOverride(backend)
                viewModel.setMmproj(mmproj)
                viewModel.setEmbedding(embedding)
                modelSettingsSheet = false
            },
            onDismiss = { modelSettingsSheet = false },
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
        var title by rememberSaveable { mutableStateOf(state.sessionTitle) }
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
        PalColorDot(colorHex = pal.colorHex)
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.chat_pal_active, pal.name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear) { Text(stringResource(R.string.chat_pal_clear)) }
    }
}

/**
 * Home empty state (redesign): the centered greeting only. The type is
 * the app's headlineMedium token (24sp SemiBold) — the reference's
 * light-weight greeting is not reproducible here because the project
 * ships no Light face, and synthesising one from SemiBold would
 * distort it. No mascot, no Upgrade Plan pill, no suggested-prompt
 * chips — the pal's prompts stay in the pal itself.
 */
@Composable
private fun HomeGreeting(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.chat_home_greeting),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Model picker pill (home redesign): the loaded model, the selected
 * model, or "Select Model". Taps open the existing model+pal picker
 * sheet. The label truncates with an ellipsis; the full name is in
 * the sheet. 44 dp tall (11 dp padding + 22 sp line-height), so the
 * touch target holds.
 */
@Composable
private fun ModelPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
        )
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
                    color = statusOkColor(),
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
            Switch(checked = state.stripThink, onCheckedChange = { onToggleStripThink() }, colors = vibeSwitchColors())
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
    onShareText: (String) -> Unit,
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
                color = if (message.isError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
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
                MessageContent(text = message.content, onShareText = onShareText)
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
/**
 * Renders a Markdown subset, hand-rolled (no library): fenced code
 * blocks, headers (#/##/###), bullet and numbered lists, and inline
 * bold (**x**), italic (*x* / _x_) and inline code (`x`). Links are
 * deliberately NOT rendered as clickable in v1 — a URL stays plain
 * text (copyable via long-press) until click handling is added.
 */
@Composable
private fun MessageContent(text: String, onShareText: (String) -> Unit) {
    val segments = remember(text) { splitCodeFences(text) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((isCode, content) in segments) {
            if (isCode) {
                CodeBlock(content = content, onShareText = onShareText)
            } else {
                for (block in splitMarkdownBlocks(content)) {
                    when (block) {
                        is MarkdownBlock.Header -> {
                            val style = when (block.level) {
                                1 -> MaterialTheme.typography.titleLarge
                                2 -> MaterialTheme.typography.titleMedium
                                else -> MaterialTheme.typography.titleSmall
                            }
                            Text(
                                text = inlineAnnotated(block.text),
                                style = style.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        is MarkdownBlock.List -> {
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                for (item in block.items) {
                                    Row {
                                        Text(
                                            text = item.marker,
                                            modifier = Modifier.width(24.dp),
                                        )
                                        Text(
                                            text = inlineAnnotated(item.text),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                        is MarkdownBlock.Paragraph -> {
                            Text(text = inlineAnnotated(block.text))
                        }
                    }
                }
            }
        }
    }
}

/**
 * A fenced code block with Copy / Share actions (spec §2.2: code
 * output ships with copy/download/print; on a phone Share is the
 * download/print equivalent — there is no printer to send it to).
 */
@Composable
private fun CodeBlock(content: String, onShareText: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.small,
            )
            .padding(8.dp),
    ) {
        Row {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(content))
                copied = true
            }) {
                Text(
                    stringResource(
                        if (copied) R.string.chat_code_copied else R.string.chat_code_copy,
                    ),
                )
            }
            TextButton(onClick = { onShareText(content) }) {
                Text(stringResource(R.string.chat_code_share))
            }
        }
        Text(
            text = content,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        )
    }
}

/** One block of prose inside a non-code segment. */
private sealed interface MarkdownBlock {
    data class Header(val level: Int, val text: String) : MarkdownBlock
    data class List(val items: kotlin.collections.List<ListItem>) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

private data class ListItem(val marker: String, val text: String)

/** Splits prose into headers, lists and paragraphs. */
private fun splitMarkdownBlocks(text: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = StringBuilder()
    var listItems: MutableList<ListItem>? = null

    fun flushParagraph() {
        val t = paragraph.toString().trim()
        if (t.isNotEmpty()) blocks += MarkdownBlock.Paragraph(t)
        paragraph.clear()
    }

    fun flushList() {
        listItems?.takeIf { it.isNotEmpty() }?.let { blocks += MarkdownBlock.List(it) }
        listItems = null
    }

    for (rawLine in text.split('\n')) {
        val line = rawLine.trimStart()
        val headerLevel = when {
            line.startsWith("# ") -> 1
            line.startsWith("## ") -> 2
            line.startsWith("### ") -> 3
            else -> 0
        }
        when {
            headerLevel > 0 -> {
                flushParagraph()
                flushList()
                val headerText = line.drop(headerLevel + 1).trim()
                if (headerText.isNotEmpty()) {
                    blocks += MarkdownBlock.Header(headerLevel, headerText)
                }
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                flushParagraph()
                if (listItems == null) listItems = mutableListOf()
                listItems!!.add(ListItem("•", line.drop(2).trim()))
            }
            NUMBERED_ITEM.find(line) != null -> {
                flushParagraph()
                if (listItems == null) listItems = mutableListOf()
                val match = NUMBERED_ITEM.find(line)!!
                listItems!!.add(ListItem("${match.groupValues[1]}.", match.groupValues[2].trim()))
            }
            line.isBlank() -> {
                flushParagraph()
                flushList()
            }
            else -> {
                flushList()
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(rawLine)
            }
        }
    }
    flushParagraph()
    flushList()
    return blocks
}

private val NUMBERED_ITEM = Regex("""^(\d+)[.)] (.+)$""")

/**
 * Inline formatting for one paragraph: **bold**, *italic* / _italic_,
 * `inline code`. A marker only counts when it can open (next char is
 * not whitespace) or close (previous char is not whitespace) and a
 * matching partner exists — so "2 * 3 = 6" and "a*b" stay literal.
 */
private fun inlineAnnotated(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var bold = false
    var italic = false
    var i = 0

    fun appendRun(run: String) {
        if (run.isEmpty()) return
        if (bold || italic) {
            builder.pushStyle(
                SpanStyle(
                    fontWeight = if (bold) FontWeight.Bold else null,
                    fontStyle = if (italic) FontStyle.Italic else null,
                ),
            )
            builder.append(run)
            builder.pop()
        } else {
            builder.append(run)
        }
    }

    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                if (bold && canClose(text, i)) {
                    bold = false; i += 2
                } else if (!bold && canOpen(text, i, 2) && hasPartner(text, i + 2, "**")) {
                    bold = true; i += 2
                } else {
                    appendRun("**"); i += 2
                }
            }
            text[i] == '*' || text[i] == '_' -> {
                val marker = text[i].toString()
                if (italic && canClose(text, i)) {
                    italic = false; i++
                } else if (!italic && canOpen(text, i, 1) && hasPartner(text, i + 1, marker)) {
                    italic = true; i++
                } else {
                    appendRun(marker); i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end < 0) {
                    appendRun("`"); i++
                } else {
                    builder.pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                    builder.append(text.substring(i + 1, end))
                    builder.pop()
                    i = end + 1
                }
            }
            else -> {
                var j = i
                while (j < text.length && text[j] != '*' && text[j] != '_' && text[j] != '`') j++
                appendRun(text.substring(i, j))
                i = j
            }
        }
    }
    return builder.toAnnotatedString()
}

/** The char after a marker of [len] is not whitespace / end of text. */
private fun canOpen(text: String, at: Int, len: Int): Boolean {
    val next = at + len
    return next < text.length && !text[next].isWhitespace()
}

/** The char before a marker is not whitespace / start of text. */
private fun canClose(text: String, at: Int): Boolean {
    return at > 0 && !text[at - 1].isWhitespace()
}

/** A closing partner for [marker] exists at or after [from]. */
private fun hasPartner(text: String, from: Int, marker: String): Boolean {
    var j = from
    while (j < text.length) {
        val idx = text.indexOf(marker, j)
        if (idx < 0) return false
        if (canClose(text, idx)) return true
        j = idx + 1
    }
    return false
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
    onVoiceInput: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onAttach) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_plus),
                contentDescription = stringResource(R.string.chat_attach),
                tint = MaterialTheme.colorScheme.onSurface,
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
            shape = RoundedCornerShape(24.dp),
        )
        // Voice input (mic): no engine yet — an honest toast, never a
        // dead button or a fake working state.
        IconButton(onClick = onVoiceInput) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_mic),
                contentDescription = stringResource(R.string.chat_voice_input),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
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
