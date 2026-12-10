package com.vibelocal.app.ui.chat

import android.widget.Toast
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.core.ChatMessage
import com.vibelocal.app.core.ChatRoles
import com.vibelocal.app.data.Pal
import androidx.annotation.DrawableRes
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.PalColorDot
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.theme.LocalVibeDark
import kotlin.math.roundToInt


/**
 * Chat: the message list, the centered greeting, and the single-pill
 * composer. The top bar holds the drawer button and the voice-output
 * button in bordered circles around the centered model-picker pill —
 * there is no ⋮ menu on this screen: generation and model settings
 * live in the model picker sheet, and rename / duplicate / export /
 * delete live in the Chats long-press menu. Image attach (up to 5)
 * sends the images as content parts to a vision-capable model (mmproj
 * loaded); without one the engine answers from text only.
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
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var pickerSheet by remember { mutableStateOf(false) }
    var settingsSheet by remember { mutableStateOf(false) }
    var modelSettingsSheet by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    // Typed text survives rotation (remember would lose it).
    var editingText by rememberSaveable { mutableStateOf("") }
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

    Column(modifier = modifier.fillMaxSize().imePadding().padding(12.dp)) {
        // Home top bar (redesign): hamburger left and speaker right,
        // each in a bordered circle, with the model-picker pill centred
        // between them. The pill shows the loaded model, the selected
        // model, or "Select Model", and opens the model+pal picker
        // sheet — which also holds the model status, load/unload, the
        // think toggle, and generation / model settings. The session
        // title no longer sits here: the session is named in the
        // drawer history and renamed from the Chats long-press menu.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(
                iconRes = R.drawable.ic_keyline_menu,
                contentDescription = stringResource(R.string.chat_open_menu),
                onClick = onOpenDrawer,
            )
            val loadedName = state.status?.loadedModel
            val selectedName = state.models.firstOrNull { it.path == state.selectedPath }?.name
            ModelPill(
                label = loadedName ?: selectedName ?: stringResource(R.string.chat_select_model),
                onClick = { pickerSheet = true },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            // Voice output (TTS): no engine yet — an honest toast, never
            // a dead button or a fake working state.
            CircleIconButton(
                iconRes = R.drawable.ic_keyline_volume_x,
                contentDescription = stringResource(R.string.chat_voice_output),
                onClick = {
                    Toast.makeText(
                        context,
                        R.string.chat_voice_output_unavailable,
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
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

        // No model card, no model bar, no status line in this column:
        // the reference layout keeps the empty state clean and centred,
        // so model controls and status live in the model picker sheet
        // (opened from the pill above), and no-models guidance is
        // reached from there via Manage models.
        if (state.loadError != null) {
            Text(
                text = state.loadError!!,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }

        // Glass needs a backdrop: the composer floats over the message
        // list (bottom stack: reply gate, attachments, composer), and
        // the list scrolls beneath it with bottom padding equal to the
        // stack's height, so the last message is never hidden behind
        // the pill. In the Wave M Column layout the composer sat below
        // the list, so nothing but flat background lay behind it and
        // real backdrop blur was impossible. The composer itself —
        // size, layout, behaviour — is unchanged; only its position
        // relative to the list moved. The capture modifier sits on the
        // LazyColumn itself, never on this Box, or the pill would
        // capture itself.
        val isDark = LocalVibeDark.current
        val density = LocalDensity.current
        val glass = rememberGlassBackdrop(
            listState = listState,
            contentKey = state.messages to state.sending,
            isDark = isDark,
        )
        var bottomStackHeight by remember { mutableStateOf(0) }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
                    .glassBackdropCapture(glass)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInWindow()
                        glass.updateListGeometry(
                            IntOffset(pos.x.roundToInt(), pos.y.roundToInt()),
                            coords.size,
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(
                    bottom = with(density) { bottomStackHeight.toDp() + 12.dp },
                ),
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

            // Bottom stack, floating over the list: reply gate, attachments,
            // then the composer. Its measured height becomes the list's
            // bottom padding (above), so content never hides behind it.
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { bottomStackHeight = it.height },
            ) {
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
                glassState = glass,
                isDark = isDark,
                )
            }
        }
    }

    if (pickerSheet) {
        ModelPalPickerSheet(
            state = state,
            pals = state.pals,
            lanEnabled = lanState.enabled,
            lanPort = lanState.port,
            onSelectModel = { path ->
                viewModel.selectModel(path)
                pickerSheet = false
            },
            onSelectPal = { pal ->
                viewModel.setPal(pal)
                pickerSheet = false
            },
            onLoadModel = viewModel::loadSelected,
            onUnloadModel = viewModel::unload,
            onToggleStripThink = viewModel::toggleStripThink,
            onOpenGenerationSettings = { pickerSheet = false; settingsSheet = true },
            onOpenModelSettings = { pickerSheet = false; modelSettingsSheet = true },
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
 * Home empty state (redesign): the centered greeting only. The type
 * is the app's headlineMedium scale (24sp) in Inter Light: the
 * bundled `inter_variable.ttf` is a variable font whose wght axis
 * spans 100–900, so Light (300) is a real face in the file, not a
 * synthesis — it is registered here because the shared Type.kt
 * families only register Normal and heavier. No mascot, no Upgrade
 * Plan pill, no suggested-prompt chips — the pal's prompts stay in
 * the pal itself.
 */
@OptIn(ExperimentalTextApi::class)
private val InterLightDisplay = FontFamily(
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Light,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(FontWeight.Light.weight),
            FontVariation.Setting("opsz", 32f),
        ),
    ),
)

@Composable
private fun HomeGreeting(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.chat_home_greeting),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = InterLightDisplay,
                fontWeight = FontWeight.Light,
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * One of the two top-bar circles (drawer, voice output): a 44 dp
 * bordered circle matching the model pill's height, so the row stays
 * balanced — circle, pill, circle.
 */
@Composable
private fun CircleIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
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

/**
 * The composer is ONE pill: a rounded surface holding the attach
 * button in a filled circle, a borderless text field, and the right
 * slot in a filled circle — mic while the input is empty (voice
 * input is not available yet, so it toasts honestly), the send icon
 * once there is text to send, Stop while a reply is streaming. No
 * separate Send/Stop button. Sending goes through the same `onSend`
 * path as before, including the keyboard Send action.
 *
 * The pill is glass, not a flat surface: [glassComposerBackground]
 * draws the blurred message list from behind it, bent lightly at
 * the rim by an AGSL shader on API 33+ (plain blurred slice on
 * API 31–32, frosted fallback below that or on any failure). Layout,
 * sizes, and behaviour are exactly as Wave M left them — the pill is
 * still 28 dp corners, 8 dp inner padding, 40 dp circles — only the
 * background drawing changed.
 */
@Composable
private fun Composer(
    input: String,
    onInputChange: (String) -> Unit,
    sending: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttach: () -> Unit,
    onVoiceInput: () -> Unit,
    glassState: GlassBackdropState,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(CORNER_RADIUS_DP.dp))
            .glassComposerBackground(
                state = glassState,
                isDark = isDark,
                tint = MaterialTheme.colorScheme.surface,
                surface = MaterialTheme.colorScheme.surface,
                outline = MaterialTheme.colorScheme.outlineVariant,
            )
            .onGloballyPositioned { coords ->
                val pos = coords.positionInWindow()
                glassState.updatePillGeometry(
                    IntOffset(pos.x.roundToInt(), pos.y.roundToInt()),
                )
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComposerCircle(
                iconRes = R.drawable.ic_keyline_plus,
                contentDescription = stringResource(R.string.chat_attach),
                onClick = onAttach,
            )
            TextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                placeholder = { Text(stringResource(R.string.chat_input_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                maxLines = 5,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            )
            // Voice input (mic): no engine yet — an honest toast, never
            // a dead button or a fake working state.
            when {
                sending -> ComposerCircle(
                    iconRes = R.drawable.ic_keyline_circle_stop,
                    contentDescription = stringResource(R.string.chat_stop),
                    onClick = onStop,
                )
                input.isNotBlank() -> ComposerCircle(
                    iconRes = R.drawable.ic_keyline_send,
                    contentDescription = stringResource(R.string.chat_send),
                    onClick = onSend,
                )
                else -> ComposerCircle(
                    iconRes = R.drawable.ic_keyline_mic,
                    contentDescription = stringResource(R.string.chat_voice_input),
                    onClick = onVoiceInput,
                )
            }
        }
    }
}

/** A filled 40 dp circle inside the composer pill. */
@Composable
private fun ComposerCircle(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
