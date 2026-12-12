package com.vibelocal.app.ui.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.core.HEART_COLOURS
import com.vibelocal.app.core.QUICK_REACTIONS
import com.vibelocal.app.core.SKIN_TONE_MODIFIERS
import com.vibelocal.app.core.displayReaction
import com.vibelocal.app.data.AccentColor
import com.vibelocal.app.data.AppPrefs
import com.vibelocal.app.data.AvatarSize
import com.vibelocal.app.data.ChatFontSize
import com.vibelocal.app.data.GenerationSettings
import com.vibelocal.app.data.TemperatureUnit
import com.vibelocal.app.data.ThemeMode
import com.vibelocal.app.ui.chat.ChatViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.vibelocal.app.data.VoiceModel
import com.vibelocal.app.ui.chat.GenerationSettingsSheet
import com.vibelocal.app.ui.common.EaseOutQuint
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.rememberReducedMotion
import com.vibelocal.app.ui.common.VibeDropdownMenu
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.theme.VibeSpacing
import com.vibelocal.app.ui.theme.kimiSoftSurfaceColor
import com.vibelocal.app.util.DeviceProfile
import kotlin.math.roundToInt
import com.vibelocal.app.ui.common.VibeSwitch
import com.vibelocal.app.ui.common.VibePrimaryButton

/**
 * Settings sub-pages (parity spec §2.5). Each page is a @Composable with
 * its own LazyColumn — LazyColumn's content lambda is not a composable
 * context, so page state (remember, LocalContext) cannot live in a
 * LazyListScope extension. Every page is honest about what exists on
 * the phone: Voice and Media have no engines, so they show an
 * unavailable state instead of fake toggles; the proxy URL is stored
 * but not used yet, and the page says so.
 */

// ------------------------------------------------------------------ General

@Composable
fun GeneralPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    var genSheet by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap)) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_general_version)) {
                KeyValueRow(
                    stringResource(R.string.settings_version),
                    state.appVersion,
                )
                KeyValueRow(
                    stringResource(R.string.settings_engine),
                    stringResource(R.string.settings_provider_detail_engine_value),
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_preload_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_preload_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    VibeSwitch(
                        checked = state.preloadLastModel,
                        onCheckedChange = viewModel::setPreloadLastModel,
                    )
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_temp_warning_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_temp_warning_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    VibeSwitch(
                        checked = state.tempWarningEnabled,
                        onCheckedChange = viewModel::setTempWarningEnabled,
                    )
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_idle_title)) {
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
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_generation_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.chat_strip_think),
                        modifier = Modifier.weight(1f),
                    )
                    VibeSwitch(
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VibePrimaryButton(onClick = { genSheet = true }) {
                    Text(stringResource(R.string.settings_generation_edit))
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_storage_title)) {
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
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_reset_title)) {
                Text(
                    text = stringResource(R.string.settings_reset_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VibePrimaryButton(onClick = { showReset = true }) {
                    Text(stringResource(R.string.settings_reset_confirm))
                }
            }
        }
    }

    if (genSheet) {
        GenerationSettingsSheet(
            initial = state.generationPreset,
            onApply = { settings: GenerationSettings ->
                viewModel.setGenerationPreset(settings)
                genSheet = false
            },
            onSavePreset = { settings: GenerationSettings ->
                viewModel.setGenerationPreset(settings)
                genSheet = false
            },
            onDismiss = { genSheet = false },
        )
    }
    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            title = { Text(stringResource(R.string.settings_reset_title)) },
            text = { Text(stringResource(R.string.settings_reset_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showReset = false
                    viewModel.resetSettings()
                    restartActivity(context)
                }) { Text(stringResource(R.string.settings_reset_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showReset = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

// --------------------------------------------------------------- Providers

@Composable
fun ProvidersPage(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenDetail: () -> Unit = {},
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap)) {
        item {
            // No card title here: the SettingsRow inside already carries
            // the provider name, and repeating it as the card title was
            // a duplicate (visual QA, Wave D).
            SectionCard(shape = RoundedCornerShape(24.dp), title = null) {
                SettingsRow(
                    R.drawable.ic_keyline_plug_zap,
                    stringResource(R.string.settings_provider_title),
                    stringResource(R.string.settings_provider_detail_install),
                    onClick = onOpenDetail,
                )
                Text(stringResource(R.string.settings_provider_body))
                Text(
                    text = if (state.nativeAvailable) {
                        stringResource(R.string.settings_provider_native)
                    } else {
                        stringResource(R.string.settings_provider_fallback)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_model_title)) {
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
                        VibeDropdownMenu(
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.model_settings_backend),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.defaultBackendOverride,
                        onValueChange = viewModel::setDefaultBackendOverride,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(0.5f),
                    )
                }
                var mmprojExpanded by remember { mutableStateOf(false) }
                val mmprojFiles = remember(state.models) {
                    state.models.filter { it.name.contains("mmproj", ignoreCase = true) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.model_settings_mmproj),
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        TextButton(onClick = { mmprojExpanded = true }) {
                            Text(
                                state.models.firstOrNull { it.path == state.defaultMmprojPath }?.name
                                    ?: stringResource(R.string.model_settings_mmproj_none),
                            )
                        }
                        VibeDropdownMenu(
                            expanded = mmprojExpanded,
                            onDismissRequest = { mmprojExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.model_settings_mmproj_none)) },
                                onClick = { mmprojExpanded = false; viewModel.setDefaultMmprojPath(null) },
                            )
                            mmprojFiles.forEach { file ->
                                DropdownMenuItem(
                                    text = { Text(file.name) },
                                    onClick = { mmprojExpanded = false; viewModel.setDefaultMmprojPath(file.path) },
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
                    VibeSwitch(
                        checked = state.defaultEmbedding,
                        onCheckedChange = viewModel::setDefaultEmbedding,
                    )
                }
            }
        }
        item {
            var showAdvanced by remember { mutableStateOf(false) }
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_advanced_title)) {
                Text(
                    text = stringResource(R.string.settings_advanced_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!showAdvanced) {
                    TextButton(onClick = { showAdvanced = true }) {
                        Text(stringResource(R.string.settings_advanced_show))
                    }
                } else {
                    TextButton(onClick = { showAdvanced = false }) {
                        Text(stringResource(R.string.settings_advanced_hide))
                    }
                    NumberField(
                        label = stringResource(R.string.settings_n_batch),
                        value = state.defaultNBatch?.toString() ?: "",
                        onChange = { text ->
                            text.toIntOrNull()?.let(viewModel::setDefaultNBatch)
                                ?: viewModel.setDefaultNBatch(null)
                        },
                    )
                    Text(
                        text = stringResource(R.string.settings_n_batch_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NumberField(
                        label = stringResource(R.string.settings_n_ubatch),
                        value = state.defaultNUbatch?.toString() ?: "",
                        onChange = { text ->
                            text.toIntOrNull()?.let(viewModel::setDefaultNUbatch)
                                ?: viewModel.setDefaultNUbatch(null)
                        },
                    )
                    Text(
                        text = stringResource(R.string.settings_n_ubatch_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NumberField(
                        label = stringResource(R.string.settings_n_threads),
                        value = state.defaultNThreads?.toString() ?: "",
                        onChange = { text ->
                            text.toIntOrNull()?.let(viewModel::setDefaultNThreads)
                                ?: viewModel.setDefaultNThreads(null)
                        },
                    )
                    Text(
                        text = stringResource(R.string.settings_n_threads_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OptionDropdown(
                        label = stringResource(R.string.settings_mlock),
                        value = state.defaultMlock,
                        options = listOf(
                            null to stringResource(R.string.settings_option_default),
                            "on" to stringResource(R.string.settings_option_on),
                            "off" to stringResource(R.string.settings_option_off),
                        ),
                        onSelect = viewModel::setDefaultMlock,
                    )
                    OptionDropdown(
                        label = stringResource(R.string.settings_mmap),
                        value = state.defaultMmap,
                        options = listOf(
                            null to stringResource(R.string.settings_option_default),
                            "on" to stringResource(R.string.settings_option_on),
                            "off" to stringResource(R.string.settings_option_off),
                        ),
                        onSelect = viewModel::setDefaultMmap,
                    )
                    OptionDropdown(
                        label = stringResource(R.string.settings_flash_attn),
                        value = state.defaultFlashAttn,
                        options = listOf(
                            null to stringResource(R.string.settings_option_default),
                            "auto" to stringResource(R.string.settings_option_auto),
                            "on" to stringResource(R.string.settings_option_on),
                            "off" to stringResource(R.string.settings_option_off),
                        ),
                        onSelect = viewModel::setDefaultFlashAttn,
                    )
                    OptionDropdown(
                        label = stringResource(R.string.settings_cache_k),
                        value = state.defaultCacheTypeK,
                        options = listOf(
                            null to stringResource(R.string.settings_option_default),
                        ) + AppPrefs.CACHE_TYPES.map { it to it },
                        onSelect = viewModel::setDefaultCacheTypeK,
                    )
                    OptionDropdown(
                        label = stringResource(R.string.settings_cache_v),
                        value = state.defaultCacheTypeV,
                        options = listOf(
                            null to stringResource(R.string.settings_option_default),
                        ) + AppPrefs.CACHE_TYPES.map { it to it },
                        onSelect = viewModel::setDefaultCacheTypeV,
                    )
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_hf_title)) {
                var token by remember(state.hfToken) { mutableStateOf(state.hfToken) }
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.settings_hf_token)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                VibePrimaryButton(onClick = { viewModel.setHfToken(token) }) {
                    Text(stringResource(R.string.common_save))
                }
                Text(
                    text = stringResource(R.string.settings_hf_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Provider detail (parity spec §1 route 27, `/settings/providers/$providerName`).
 * On the phone only the llama.cpp provider applies: the llama-server binary
 * is packaged with the app, so there is no install step — the page states
 * that, shows the engine version and native status, and notes that other
 * providers do NOT apply here instead of listing them as installable.
 */
@Composable
fun ProviderDetailPage(state: SettingsUiState) {
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap)) {
        item {
            // No card title here: the sub-page scaffold already shows
            // "llama.cpp (built in)" above, and repeating it as the
            // first card's title was a duplicate (visual QA, Wave D).
            SectionCard(shape = RoundedCornerShape(24.dp), title = null) {
                Text(stringResource(R.string.settings_provider_detail_desc))
                KeyValueRow(
                    stringResource(R.string.settings_provider_detail_engine),
                    stringResource(R.string.settings_provider_detail_engine_value),
                )
                KeyValueRow(
                    stringResource(R.string.settings_provider_detail_status),
                    if (state.nativeAvailable) {
                        stringResource(R.string.settings_provider_native)
                    } else {
                        stringResource(R.string.settings_provider_fallback)
                    },
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_provider_detail_defaults)) {
                KeyValueRow(
                    stringResource(R.string.settings_ngl),
                    state.defaultNgl.toString(),
                )
                KeyValueRow(
                    stringResource(R.string.settings_ctx),
                    state.defaultCtx.toString(),
                )
                KeyValueRow(
                    stringResource(R.string.settings_draft),
                    state.models.firstOrNull { it.path == state.draftModelPath }?.name
                        ?: stringResource(R.string.settings_draft_none),
                )
            }
        }
        item {
            InfoBanner(stringResource(R.string.settings_provider_detail_other))
        }
    }
}

// ------------------------------------------------------------- Attachments

@Composable
fun AttachmentsPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap)) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_attachments)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_attachments_enable),
                        modifier = Modifier.weight(1f),
                    )
                    VibeSwitch(
                        checked = state.attachmentsEnabled,
                        onCheckedChange = viewModel::setAttachmentsEnabled,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_attachments_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ------------------------------------------------------------------- Voice

/**
 * Voice: manage local text-to-speech models and speech-to-text
 * models.
 *
 * The format is Piper VITS (.onnx + .onnx.json), discovered in the
 * models folder's `voice/` subfolder. The selected model is stored
 * for the local engine — but the local engine (Sherpa-ONNX) is NOT
 * wired yet, so read-aloud today uses the Android system voice and
 * this page says so instead of pretending the Piper model is
 * speaking. See VoiceReader for the exact gap.
 *
 * Voice input (the mic) is the mirror image: Whisper GGML `.bin`
 * models in `voice/stt/`, selected here and stored for the local
 * whisper.cpp engine, which is NOT wired yet either — the mic
 * meanwhile uses the Android system speech recogniser, real
 * transcription, and this page says so.
 */
@Composable
fun VoicePage(state: SettingsUiState, viewModel: SettingsViewModel) {
    // A .onnx dropped into voice/ (or a .bin into voice/stt/) while
    // the app runs only shows up when the list is re-read.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.refreshVoiceModels()
        viewModel.refreshSttModels()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap),
    ) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_engine_title)) {
                Text(
                    text = stringResource(R.string.settings_voice_engine_system),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_models_title)) {
                Text(
                    text = stringResource(R.string.settings_voice_models_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_voice_models_folder, state.voiceFolderDisplay),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (state.voiceModels.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_voice_models_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_voice_models_empty_body,
                            state.voiceFolderDisplay,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    // "No voice model": read-aloud falls back to the
                    // system voice, and the local engine (when it
                    // lands) has nothing to load.
                    VoiceModelRow(
                        name = stringResource(R.string.settings_voice_none),
                        subtitle = stringResource(R.string.settings_voice_none_body),
                        selected = state.activeVoiceModelPath == null,
                        onSelect = { viewModel.setActiveVoiceModel(null) },
                    )
                    for (model in state.voiceModels) {
                        VoiceModelRow(
                            name = model.name,
                            subtitle = if (model.ready) {
                                stringResource(R.string.settings_voice_ready)
                            } else {
                                stringResource(R.string.settings_voice_missing_config)
                            },
                            selected = state.activeVoiceModelPath == model.path,
                            onSelect = { viewModel.setActiveVoiceModel(model.path) },
                        )
                    }
                }
            }
        }
        item {
            // Online speech recognition (user, 2026-12-12: keep
            // the Google/system path, but make it switchable to
            // local models). Default ON = current behaviour.
            // OFF = local only with NO silent online fallback;
            // the honest off-state line depends on whether a
            // local model is selected below.
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_online_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_voice_online_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    VibeSwitch(
                        checked = state.onlineSpeechRecognition,
                        onCheckedChange = viewModel::setOnlineSpeechRecognition,
                    )
                }
                if (!state.onlineSpeechRecognition) {
                    Text(
                        text = stringResource(
                            if (state.activeSttModelPath == null) {
                                R.string.settings_voice_online_off_no_model
                            } else {
                                R.string.settings_voice_online_off_model
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_stt_engine_title)) {
                Text(
                    text = stringResource(R.string.settings_voice_stt_engine_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_stt_title)) {
                Text(
                    text = stringResource(R.string.settings_voice_stt_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_voice_models_folder, state.sttFolderDisplay),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (state.sttModels.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_voice_stt_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_voice_stt_empty_body,
                            state.sttFolderDisplay,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    // "No speech-to-text model": the mic uses the
                    // system recogniser, and the local engine (when
                    // it lands) has nothing to load.
                    VoiceModelRow(
                        name = stringResource(R.string.settings_voice_stt_none),
                        subtitle = stringResource(R.string.settings_voice_stt_none_body),
                        selected = state.activeSttModelPath == null,
                        onSelect = { viewModel.setActiveSttModel(null) },
                    )
                    for (model in state.sttModels) {
                        VoiceModelRow(
                            name = model.name,
                            subtitle = stringResource(R.string.settings_voice_ready),
                            selected = state.activeSttModelPath == model.path,
                            onSelect = { viewModel.setActiveSttModel(model.path) },
                        )
                    }
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_auto_read_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_voice_auto_read_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    VibeSwitch(
                        checked = state.voiceAutoRead,
                        onCheckedChange = viewModel::setVoiceAutoRead,
                    )
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_voice_formats_title)) {
                Text(
                    text = stringResource(R.string.settings_voice_formats_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One voice-model row: radio + name + readiness subtitle. */
@Composable
private fun VoiceModelRow(
    name: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = VibeSpacing.rowVertical),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RadioButton(selected = selected, onClick = onSelect)
    }
}

// ------------------------------------------------------------------- Media

@Composable
fun MediaPage() {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            InfoBanner(stringResource(R.string.settings_media_unavailable))
        }
    }
}

// --------------------------------------------------------------- Interface

@Composable
fun InterfacePage(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenVoice: () -> Unit = {},
) {
    val context = LocalContext.current
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap)) {
        // Live preview: a miniature phone showing a chat in the
        // selected theme colour — empty bubbles only, no text,
        // no model pill, no avatar (there is no avatar anywhere
        // in the app any more). It uses the real theme tokens, so
        // it recolours live when the user taps a colour. The
        // bubbles carry no text (user's instruction, like the
        // Muse reference), so the Font size slider below has no
        // size preview in the frame — its label/value is the
        // feedback while dragging. (The Mode card applies after
        // the restart it asks for.)
        item {
            AppearancePreview(state = state)
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_chat_theme_title)) {
                Text(
                    text = stringResource(R.string.settings_appearance_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                AccentColorRow(
                    selected = state.accentColor,
                    onSelect = viewModel::setAccentColor,
                )
            }
        }
        // Font size sits where Avatar size was: directly under
        // Chat theme, before Mode — the Muse page's order
        // (preview → Chat theme → Font size → Mode). There is no
        // Avatar size section any more: the app has no avatar.
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_font_size_title)) {
                Text(
                    text = stringResource(R.string.settings_font_size_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FontSizeSlider(
                    bodySp = state.chatFontSizeSp,
                    onPreview = viewModel::previewChatFontSizeSp,
                    onSettled = viewModel::setChatFontSizeSp,
                )
            }
        }
        item {
            // Mode: header + options only — no descriptive
            // subtitle (user, 2026-12-12: remove the
            // "choose light..." text).
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_mode_title)) {
                ThemeOption(
                    iconRes = R.drawable.ic_keyline_sun_moon,
                    label = stringResource(R.string.settings_theme_system),
                    selected = state.themeMode == ThemeMode.AUTO,
                    onSelect = {
                        viewModel.setThemeMode(ThemeMode.AUTO)
                        restartActivity(context)
                    },
                )
                ThemeOption(
                    iconRes = R.drawable.ic_keyline_sun,
                    label = stringResource(R.string.settings_theme_light),
                    selected = state.themeMode == ThemeMode.LIGHT,
                    onSelect = {
                        viewModel.setThemeMode(ThemeMode.LIGHT)
                        restartActivity(context)
                    },
                )
                ThemeOption(
                    iconRes = R.drawable.ic_keyline_moon,
                    label = stringResource(R.string.settings_theme_dark),
                    selected = state.themeMode == ThemeMode.DARK,
                    onSelect = {
                        viewModel.setThemeMode(ThemeMode.DARK)
                        restartActivity(context)
                    },
                )
            }
        }
        item {
            ReactionSection(state = state, viewModel = viewModel)
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_temp_unit_title)) {
                Text(
                    text = stringResource(R.string.settings_temp_unit_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ThemeOption(
                    iconRes = R.drawable.ic_keyline_thermometer,
                    label = stringResource(R.string.settings_temp_unit_celsius),
                    selected = state.temperatureUnit == TemperatureUnit.CELSIUS,
                    onSelect = { viewModel.setTemperatureUnit(TemperatureUnit.CELSIUS) },
                )
                ThemeOption(
                    iconRes = R.drawable.ic_keyline_thermometer,
                    label = stringResource(R.string.settings_temp_unit_fahrenheit),
                    selected = state.temperatureUnit == TemperatureUnit.FAHRENHEIT,
                    onSelect = { viewModel.setTemperatureUnit(TemperatureUnit.FAHRENHEIT) },
                )
                ThemeOption(
                    iconRes = R.drawable.ic_keyline_thermometer,
                    label = stringResource(R.string.settings_temp_unit_kelvin),
                    selected = state.temperatureUnit == TemperatureUnit.KELVIN,
                    onSelect = { viewModel.setTemperatureUnit(TemperatureUnit.KELVIN) },
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp)) {
                SettingsRow(
                    iconRes = R.drawable.ic_keyline_mic_wide,
                    title = stringResource(R.string.settings_page_voice),
                    subtitle = state.voiceModels.firstOrNull { it.path == state.activeVoiceModelPath }?.name,
                    onClick = onOpenVoice,
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_app_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_show_memory),
                        modifier = Modifier.weight(1f),
                    )
                    VibeSwitch(
                        checked = state.showMemoryUsage,
                        onCheckedChange = viewModel::setShowMemoryUsage,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(R.string.settings_npu))
                        Text(
                            text = stringResource(R.string.settings_npu_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    VibeSwitch(
                        checked = state.npuEnabled,
                        onCheckedChange = viewModel::setNpuEnabled,
                    )
                }
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_interface_reset_title)) {
                Text(
                    text = stringResource(R.string.settings_interface_reset_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VibePrimaryButton(onClick = {
                    viewModel.setThemeMode(ThemeMode.AUTO)
                    viewModel.setAccentColor(AccentColor.SILVER)
                    viewModel.setTemperatureUnit(TemperatureUnit.CELSIUS)
                    viewModel.setAvatarSize(AvatarSize.MEDIUM)
                    viewModel.setChatFontSizeSp(ChatFontSize.MEDIUM.bodySp)
                    viewModel.setShowMemoryUsage(false)
                    viewModel.setDoubleTapLikeEnabled(true)
                    viewModel.setDoubleTapEmoji("❤️")
                    viewModel.setReactionSkinTone(0)
                    viewModel.setReactionHeartColour("❤️")
                    viewModel.setReactionOrderManual(false)
                    viewModel.setAiReactionsEnabled(false)
                    restartActivity(context)
                }) {
                    Text(stringResource(R.string.settings_interface_reset))
                }
            }
        }
    }
}

/**
 * Reactions (Settings → Customization). Placed here — not General —
 * because reactions are chat-surface behaviour, grouped with the
 * other chat appearance settings (font size, theme). One section,
 * five controls:
 * - double-tap to like (on/off + which emoji),
 * - skin tone for hand emoji and heart colour (display only — the
 *   stored reaction and the model's note always use the base emoji),
 * - quick-row order (automatic by usage/recency, or manual with
 *   up/down arrows — a drag alternative that works with one pointer
 *   and a screen reader),
 * - AI reactions (experimental, default OFF — the model may end a
 *   reply with a trailing `[react:<emoji>]` marker; missing or
 *   malformed markers never show a reaction).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReactionSection(state: SettingsUiState, viewModel: SettingsViewModel) {
    SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_reactions_title)) {
        Text(
            text = stringResource(R.string.settings_reactions_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.settings_reactions_double_tap))
                Text(
                    text = stringResource(R.string.settings_reactions_double_tap_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            VibeSwitch(
                checked = state.doubleTapLikeEnabled,
                onCheckedChange = viewModel::setDoubleTapLikeEnabled,
            )
        }
        if (state.doubleTapLikeEnabled) {
            Spacer(Modifier.height(8.dp))
            Text(text = stringResource(R.string.settings_reactions_double_tap_emoji))
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (emoji in QUICK_REACTIONS) {
                    ReactionChoiceChip(
                        emoji = displayReaction(emoji, state.reactionSkinTone, state.reactionHeartColour),
                        selected = state.doubleTapEmoji == emoji,
                        onSelect = { viewModel.setDoubleTapEmoji(emoji) },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text = stringResource(R.string.settings_reactions_skin_tone))
        Text(
            text = stringResource(R.string.settings_reactions_skin_tone_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (tone in SKIN_TONE_MODIFIERS.indices) {
                ReactionChoiceChip(
                    emoji = displayReaction("👍", tone, state.reactionHeartColour),
                    selected = state.reactionSkinTone == tone,
                    onSelect = { viewModel.setReactionSkinTone(tone) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text = stringResource(R.string.settings_reactions_heart_colour))
        Text(
            text = stringResource(R.string.settings_reactions_heart_colour_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (heart in HEART_COLOURS) {
                ReactionChoiceChip(
                    emoji = heart,
                    selected = state.reactionHeartColour == heart,
                    onSelect = { viewModel.setReactionHeartColour(heart) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text = stringResource(R.string.settings_reactions_order))
        OptionRow(
            label = stringResource(R.string.settings_reactions_order_auto),
            selected = !state.reactionOrderManual,
            onSelect = { viewModel.setReactionOrderManual(false) },
        )
        Text(
            text = stringResource(R.string.settings_reactions_order_auto_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OptionRow(
            label = stringResource(R.string.settings_reactions_order_manual),
            selected = state.reactionOrderManual,
            onSelect = { viewModel.setReactionOrderManual(true) },
        )
        Text(
            text = stringResource(R.string.settings_reactions_order_manual_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.reactionOrderManual) {
            Spacer(Modifier.height(4.dp))
            // Drag to reorder (micro-interactions round): drag a row
            // by its handle; the gap follows the dragged row and the
            // rows it passes glide one slot over 250 ms
            // ease-out-quint. Layout order only changes on drop, so
            // the glide is a pure offset; on drop the offsets snap
            // as the new layout lands exactly where the visuals
            // already are, and on cancel everything settles back.
            // The up/down arrows stay — drag is not reachable for
            // TalkBack/switch users, so the buttons remain the
            // accessible path. The order persists through the same
            // prefs path as the arrows.
            val rowHeight = 48.dp
            val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
            var draggedEmoji by remember { mutableStateOf<String?>(null) }
            var settlingEmoji by remember { mutableStateOf<String?>(null) }
            var dropSnap by remember { mutableStateOf(false) }
            var dragStartIndex by remember { mutableStateOf(0) }
            var dragOffsetPx by remember { mutableFloatStateOf(0f) }
            val order = state.reactionManualOrder
            val targetIndex = (dragStartIndex +
                (dragOffsetPx / rowHeightPx).roundToInt())
                .coerceIn(order.indices)
            // The gesture detector is keyed by emoji only (re-keying
            // mid-drag would cancel it), so its callbacks read the
            // latest values through updated-state holders.
            val currentOrder by rememberUpdatedState(order)
            val currentTarget by rememberUpdatedState(targetIndex)
            val currentStart by rememberUpdatedState(dragStartIndex)
            Column {
                for ((index, emoji) in order.withIndex()) {
                    key(emoji) {
                        val isDragged = draggedEmoji == emoji
                        val shift = when {
                            draggedEmoji == null || isDragged -> 0
                            dragStartIndex < targetIndex &&
                                index in (dragStartIndex + 1)..targetIndex -> -1
                            targetIndex < dragStartIndex &&
                                index in targetIndex until dragStartIndex -> 1
                            else -> 0
                        }
                        val offsetTargetPx = when {
                            isDragged -> dragOffsetPx
                            emoji == settlingEmoji -> 0f
                            else -> shift * rowHeightPx
                        }
                        val reduced = rememberReducedMotion()
                        val animatedOffsetPx by animateFloatAsState(
                            targetValue = offsetTargetPx,
                            animationSpec = if (isDragged || dropSnap || reduced) {
                                snap()
                            } else {
                                tween(250, easing = EaseOutQuint)
                            },
                            label = "reactionRowOffset",
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight)
                                .zIndex(if (isDragged) 1f else 0f)
                                .offset { IntOffset(0, animatedOffsetPx.roundToInt()) }
                                .background(
                                    if (isDragged) kimiSoftSurfaceColor()
                                    else Color.Transparent,
                                    RoundedCornerShape(12.dp),
                                ),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_keyline_more_vertical),
                                contentDescription = stringResource(
                                    R.string.settings_reactions_drag,
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(44.dp)
                                    .padding(10.dp)
                                    .pointerInput(emoji) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                draggedEmoji = emoji
                                                settlingEmoji = null
                                                dropSnap = false
                                                dragStartIndex = currentOrder.indexOf(emoji)
                                                dragOffsetPx = 0f
                                            },
                                            onDragEnd = {
                                                if (currentTarget != currentStart) {
                                                    val reordered = currentOrder.toMutableList().apply {
                                                        removeAt(currentStart)
                                                        add(currentTarget, emoji)
                                                    }
                                                    dropSnap = true
                                                    viewModel.setReactionManualOrder(reordered)
                                                } else {
                                                    settlingEmoji = emoji
                                                }
                                                draggedEmoji = null
                                            },
                                            onDragCancel = {
                                                settlingEmoji = emoji
                                                draggedEmoji = null
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetPx += dragAmount
                                            },
                                        )
                                    },
                            )
                            Text(
                                text = displayReaction(
                                    emoji,
                                    state.reactionSkinTone,
                                    state.reactionHeartColour,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.size(44.dp).padding(start = 12.dp),
                            )
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                onClick = { viewModel.moveReactionInManualOrder(emoji, up = true) },
                                enabled = index > 0,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_keyline_arrow_up),
                                    contentDescription = stringResource(
                                        R.string.settings_reactions_move_up,
                                    ),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            IconButton(
                                onClick = { viewModel.moveReactionInManualOrder(emoji, up = false) },
                                enabled = index < order.lastIndex,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_keyline_arrow_up),
                                    contentDescription = stringResource(
                                        R.string.settings_reactions_move_down,
                                    ),
                                    modifier = Modifier
                                        .size(24.dp)
                                        .rotate(180f),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.settings_reactions_ai))
                Text(
                    text = stringResource(R.string.settings_reactions_ai_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            VibeSwitch(
                checked = state.aiReactionsEnabled,
                onCheckedChange = viewModel::setAiReactionsEnabled,
            )
        }
    }
}

/** One 44 dp emoji choice (double-tap emoji, skin tone, heart colour). */
@Composable
private fun ReactionChoiceChip(
    emoji: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            )
            .clickable(onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = emoji,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/**
 * Live preview: a miniature phone frame like the Muse app's
 * Appearance preview (measured from the reference, 2026-12-12:
 * frame 191 dp wide, ~30 dp top corners, bottom edge cut square,
 * ~2.5 dp outline in the selected accent; bubbles inset 8 dp,
 * 6 dp apart) — but with NO mascot and no name label, by the
 * user's instruction. Inside, the reference's bubble arrangement:
 * grey assistant, accent user, grey pill, accent pill, and a grey
 * bubble cut off at the frame's bottom edge. The bubbles are
 * EMPTY, like the reference (user, 2026-12-12: remove the texts
 * from inside it, fade its bottom too, no bottom border) — so
 * the Font size slider below no longer previews size in the
 * frame; its label/value updates live instead. The outline is
 * drawn on the top and sides ONLY (no bottom border segment),
 * and the whole frame — outline, background and bubbles — fades
 * out over its bottom 60 dp via an alpha mask, so the side
 * lines dissolve instead of ending in a hard cut. The frame
 * outline and user bubbles recolour live with the Chat theme.
 * Without the mascot zone the frame is 210 dp tall instead of
 * the reference's 228 dp visible height, so the bottom bubble
 * still cuts at ~32 dp (inside the fade). Real theme tokens
 * throughout (assistant surfaceContainerHigh, user
 * primaryContainer = the accent bubble), so what the user sees
 * is what the chat will look like.
 */
@Composable
private fun AppearancePreview(state: SettingsUiState) {
    val frameShape = RoundedCornerShape(
        topStart = 30.dp,
        topEnd = 30.dp,
        bottomStart = 0.dp,
        bottomEnd = 0.dp,
    )
    // ring, not bubble: the SILVER bubble (#D9DDE2) is
    // near-invisible as an outline on the light page; the ring
    // is the same colour a shade deeper.
    val ring = state.accentColor.ring
    val frameSurface = MaterialTheme.colorScheme.surface
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .width(190.dp)
                .height(210.dp)
                .previewBottomFade(60.dp)
                .background(frameSurface, frameShape)
                .drawBehind {
                    // Top + sides only — deliberately NO bottom
                    // segment. Inset by half the stroke so the
                    // line sits inside the frame bounds; the
                    // corner arcs keep the outer radius at 30 dp.
                    val stroke = 2.5.dp.toPx()
                    val inset = stroke / 2f
                    val corner = 30.dp.toPx()
                    val arc = corner - inset
                    val path = Path().apply {
                        moveTo(inset, size.height)
                        lineTo(inset, corner)
                        arcTo(
                            rect = Rect(inset, inset, inset + 2f * arc, inset + 2f * arc),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false,
                        )
                        lineTo(size.width - corner, inset)
                        arcTo(
                            rect = Rect(
                                size.width - inset - 2f * arc,
                                inset,
                                size.width - inset,
                                inset + 2f * arc,
                            ),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false,
                        )
                        lineTo(size.width - inset, size.height)
                    }
                    drawPath(path = path, color = ring, style = Stroke(width = stroke))
                },
        ) {
            Column(
                modifier = Modifier
                    .clip(frameShape)
                    .padding(start = 8.dp, end = 8.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PreviewBubble(
                    width = 163.dp,
                    height = 59.dp,
                    radius = 16.dp,
                    accent = false,
                    modifier = Modifier.align(Alignment.Start),
                )
                PreviewBubble(
                    width = 134.dp,
                    height = 42.dp,
                    radius = 16.dp,
                    accent = true,
                    modifier = Modifier.align(Alignment.End),
                )
                PreviewBubble(
                    width = 147.dp,
                    height = 21.dp,
                    radius = 11.dp,
                    accent = false,
                    modifier = Modifier.align(Alignment.Start),
                )
                PreviewBubble(
                    width = 131.dp,
                    height = 20.dp,
                    radius = 10.dp,
                    accent = true,
                    modifier = Modifier.align(Alignment.End),
                )
                // Cut off by the frame's bottom edge, like the
                // reference: taller than the space left (32 dp),
                // and dissolving into the bottom fade.
                PreviewBubble(
                    width = 163.dp,
                    height = 64.dp,
                    radius = 16.dp,
                    accent = false,
                    modifier = Modifier.align(Alignment.Start),
                )
            }
        }
    }
}

/**
 * Fades the bottom [fadeHeight] of the preview frame to fully
 * transparent — outline, frame background and bubbles together —
 * with an alpha mask drawn into an offscreen layer (the same
 * pattern as the chat list's fading edges), so it dissolves into
 * whatever page background sits behind it in either theme
 * instead of ending in a hard cut or a bottom border line.
 */
private fun Modifier.previewBottomFade(fadeHeight: Dp): Modifier = drawWithContent {
    val fadePx = fadeHeight.toPx()
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black,
                1f to Color.Transparent,
                startY = size.height - fadePx,
                endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
        canvas.restore()
    }
}

/** One fixed-size EMPTY bubble in the [AppearancePreview] frame. */
@Composable
private fun PreviewBubble(
    width: Dp,
    height: Dp,
    radius: Dp,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(
                if (accent) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ),
    )
}

/** A label + radio row with no icon (reactions order). */
@Composable
private fun OptionRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = VibeSpacing.rowVertical),
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
        )
        RadioButton(selected = selected, onClick = onSelect)
    }
}

/**
 * Font size as a horizontal bar with five named stops (XS / S / M /
 * L / XL). The thumb snaps to the nearest stop; the current size
 * name is shown above the bar, and the stops are labelled below it.
 * Dragging updates the label/value above the bar live (the
 * preview frame's bubbles are empty, so it cannot show the
 * size); the value is persisted when the thumb is released and
 * applies to chat text and the composer input.
 */
@Composable
private fun FontSizeSlider(
    bodySp: Float,
    onPreview: (Float) -> Unit,
    onSettled: (Float) -> Unit,
) {
    val stops = ChatFontSize.STOPS
    val current = ChatFontSize.nearest(bodySp)
    val index = stops.indexOf(current)
    // Edge-aware value label (micro-interactions round): the label
    // rides above the thumb, but its offset is clamped so it never
    // leaves the slider's container at either end stop.
    val density = LocalDensity.current
    var labelWidthPx by remember { mutableFloatStateOf(0f) }
    val reduced = rememberReducedMotion()
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
    ) {
        val containerPx = with(density) { maxWidth.toPx() }
        // The M3 thumb centre travels inset by ~10 dp at each end.
        val insetPx = with(density) { 10.dp.toPx() }
        val fraction = if (stops.size > 1) index.toFloat() / (stops.size - 1) else 0f
        val thumbCentrePx = insetPx + fraction * (containerPx - 2 * insetPx)
        val targetOffsetPx = (thumbCentrePx - labelWidthPx / 2f)
            .coerceIn(0f, (containerPx - labelWidthPx).coerceAtLeast(0f))
        val labelOffsetPx by animateFloatAsState(
            targetValue = targetOffsetPx,
            animationSpec = if (reduced) snap() else tween(160, easing = EaseOutQuint),
            label = "fontSizeLabel",
        )
        // 14.5 stays "14.5 sp" (was truncated to "14 sp" by toInt()).
        val spText = if (current.bodySp % 1f == 0f) {
            current.bodySp.toInt().toString()
        } else {
            current.bodySp.toString()
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(labelOffsetPx.roundToInt(), 0) }
                .clip(RoundedCornerShape(999.dp))
                .background(kimiSoftSurfaceColor())
                .onSizeChanged { labelWidthPx = it.width.toFloat() }
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = "${stringResource(current.labelRes)} · $spText sp",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
    Slider(
        value = index.toFloat(),
        onValueChange = { value ->
            val snapped = value.roundToInt().coerceIn(stops.indices)
            onPreview(stops[snapped].bodySp)
        },
        valueRange = 0f..(stops.size - 1).toFloat(),
        steps = stops.size - 2,
        onValueChangeFinished = { onSettled(ChatFontSize.nearest(bodySp).bodySp) },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        for (stop in stops) {
            Text(
                text = stop.shortLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (stop == current) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/**
 * A label + icon row with a Muse-style radio: the selected row
 * shows a filled circle with a check, unselected a hollow circle.
 * The fill is `onSurface` (near-black in light, near-white in
 * dark) and the check is `surface`, so the style adapts to the
 * theme instead of being black-on-black in dark. The row is a
 * `selectable` with the RadioButton role, so TalkBack announces
 * the selected state. Used by Mode and by Temperature unit.
 */
@Composable
private fun ThemeOption(
    iconRes: Int,
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                onClick = onSelect,
                role = Role.RadioButton,
            )
            .padding(vertical = VibeSpacing.rowVertical),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier.background(MaterialTheme.colorScheme.onSurface)
                    } else {
                        Modifier.border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            shape = CircleShape,
                        )
                    },
                ),
        ) {
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Customization colour picker: one circle per [AccentColor], showing
 * its bubble colour, in a single row like the Muse app's. The
 * selected circle gets a thin ring in a slightly deeper shade of
 * itself ([AccentColor.ring]) with a gap — no checkmark, like
 * Muse's. Tapping re-themes the running app immediately — no
 * restart. TalkBack announces the colour name and the selected
 * state via the RadioButton role.
 *
 * Sizing is set by the 390 px width: the row gets 326 dp (page
 * 16 dp + card 16 dp padding each side), so with eight colours
 * (SILVER added 2026-12-12) the dots are 34 dp, the Muse
 * reference's own ~34 dp footprint. The row is SpaceBetween —
 * first and last dots flush with the card content edges, like
 * the Mode rows and the Font size stop labels below — so the
 * left and right margins are equal (16 dp from the card edge)
 * and the leftover width spreads evenly between the dots
 * ((326 - 8 x 34) / 7 = ~7.7 dp gaps at 390 dp; the old fixed
 * 6 dp gaps left all 12 dp of slack on the right). Selected:
 * 34 dp total, 2 dp ring, 26 dp dot, so a 2 dp gap shows the
 * card surface between ring and dot.
 */
@Composable
private fun AccentColorRow(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
) {
    Row(
        modifier = Modifier.selectableGroup().fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        for (color in AccentColor.entries) {
            val isSelected = color == selected
            // accentName is @Composable (stringResource), so it cannot
            // run inside the semantics {} lambda — resolve it here, in
            // the Row's composable content, and pass the plain
            // string in.
            val description = accentName(color)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 2.dp,
                                color = color.ring,
                                shape = CircleShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .selectable(
                        selected = isSelected,
                        onClick = { onSelect(color) },
                        role = Role.RadioButton,
                    )
                    .semantics { contentDescription = description },
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isSelected) 26.dp else 34.dp)
                        .clip(CircleShape)
                        .background(color.bubble),
                )
            }
        }
    }
}

@Composable
private fun accentName(color: AccentColor): String = stringResource(
    when (color) {
        AccentColor.SILVER -> R.string.accent_silver
        AccentColor.ICE -> R.string.accent_ice
        AccentColor.BLACK -> R.string.accent_black
        AccentColor.BEIGE -> R.string.accent_beige
        AccentColor.SKY -> R.string.accent_sky
        AccentColor.LAVENDER -> R.string.accent_lavender
        AccentColor.PINK -> R.string.accent_pink
        AccentColor.PEACH -> R.string.accent_peach
    },
)

// ----------------------------------------------------------------- Privacy

@Composable
fun PrivacyPage() {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_privacy)) {
                Text(stringResource(R.string.settings_privacy_body))
                Text(
                    text = stringResource(R.string.settings_privacy_analytics),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// --------------------------------------------------------------- Shortcuts

@Composable
fun ShortcutsPage() {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_shortcuts)) {
                // Read-only reference list: a phone has no keyboard, so no
                // shortcut is editable or assignable here.
                KeyValueRow(stringResource(R.string.settings_shortcut_new_chat), "Ctrl + N")
                KeyValueRow(stringResource(R.string.settings_shortcut_new_project), "Ctrl + Shift + N")
                KeyValueRow(stringResource(R.string.settings_shortcut_sidebar), "Ctrl + B")
                KeyValueRow(stringResource(R.string.settings_shortcut_zoom_in), "Ctrl + +")
                KeyValueRow(stringResource(R.string.settings_shortcut_zoom_out), "Ctrl + -")
                KeyValueRow(stringResource(R.string.settings_shortcut_send), "Enter")
                KeyValueRow(stringResource(R.string.settings_shortcut_new_line), "Shift + Enter")
                KeyValueRow(stringResource(R.string.settings_shortcut_search), "Ctrl + K")
                KeyValueRow(stringResource(R.string.settings_shortcut_settings), "Ctrl + ,")
                Text(
                    text = stringResource(R.string.settings_shortcuts_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// --------------------------------------------------------------- Hardware

@Composable
fun HardwarePage(onNavigateMonitor: () -> Unit) {
    val context = LocalContext.current
    val info = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        HardwareInfo(
            device = DeviceProfile.deviceLabel,
            android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            cpu = "${Build.HARDWARE} · ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}",
            cores = Runtime.getRuntime().availableProcessors().toString(),
            ramTotalMb = mem.totalMem / (1024L * 1024L),
            ramFreeMb = mem.availMem / (1024L * 1024L),
            storageFreeBytes = stat?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L,
        )
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_hardware)) {
                KeyValueRow(stringResource(R.string.settings_hw_device), info.device)
                KeyValueRow(stringResource(R.string.settings_hw_android), info.android)
                KeyValueRow(stringResource(R.string.settings_hw_cpu), info.cpu)
                KeyValueRow(stringResource(R.string.settings_hw_cores), info.cores)
                KeyValueRow(
                    stringResource(R.string.settings_hw_ram_total),
                    stringResource(R.string.units_mb, info.ramTotalMb.toInt()),
                )
                KeyValueRow(
                    stringResource(R.string.settings_hw_ram_free),
                    stringResource(R.string.units_mb, info.ramFreeMb.toInt()),
                )
                KeyValueRow(
                    stringResource(R.string.settings_hw_storage_free),
                    formatBytes(info.storageFreeBytes),
                )
                VibePrimaryButton(onClick = onNavigateMonitor) {
                    Text(stringResource(R.string.settings_hw_monitor))
                }
            }
        }
    }
}

private data class HardwareInfo(
    val device: String,
    val android: String,
    val cpu: String,
    val cores: String,
    val ramTotalMb: Long,
    val ramFreeMb: Long,
    val storageFreeBytes: Long,
)

// -------------------------------------------------------------- Extensions

@Composable
fun ExtensionsPage(state: SettingsUiState) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_extensions)) {
                KeyValueRow(
                    stringResource(R.string.settings_ext_builtin),
                    if (state.nativeAvailable) {
                        stringResource(R.string.settings_provider_native)
                    } else {
                        stringResource(R.string.settings_provider_fallback)
                    },
                )
                Text(
                    text = stringResource(R.string.settings_ext_builtin_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_ext_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The LAN worker card, shared by Local API server and Remote LAN. */
@Composable
fun LanServerCard(state: SettingsUiState, viewModel: SettingsViewModel) {
    val clipboard = LocalClipboardManager.current
    SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_api_title)) {
        val lan = state.lanState
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_api_body),
                modifier = Modifier.weight(1f),
            )
            VibeSwitch(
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Text(error, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = viewModel::clearLanError) {
                Text(stringResource(R.string.common_dismiss))
            }
        }
    }
}

// ------------------------------------------------------------- HTTPS proxy

@Composable
fun HttpsProxyPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_proxy)) {
                var url by remember(state.proxyUrl) { mutableStateOf(state.proxyUrl) }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.settings_proxy_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                VibePrimaryButton(onClick = { viewModel.setProxyUrl(url) }) {
                    Text(stringResource(R.string.common_save))
                }
                Text(
                    text = stringResource(R.string.settings_proxy_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// -------------------------------------------------------------- Remote LAN

@Composable
fun RemoteLanPage(state: SettingsUiState, viewModel: SettingsViewModel) {
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap)) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_remote_title)) {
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
                VibePrimaryButton(onClick = {
                    if (viewModel.setRemoteHost(host)) {
                        viewModel.setRemoteToken(token)
                    } else {
                        hostError = true
                    }
                }) { Text(stringResource(R.string.common_save)) }
                Text(
                    text = stringResource(R.string.settings_remote_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            LanServerCard(state, viewModel)
        }
    }
}

/** Recreates the hosting activity so MainActivity re-reads the theme. */
private fun restartActivity(context: Context) {
    (context as? Activity)?.recreate()
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024L -> "%.0f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}

// ------------------------------------------------------------ Archived chats

/**
 * Archived chats: chats removed from the history list by Archive
 * (not deleted). Each row shows the title and its last-message time
 * with Restore (back to the history list) and Delete (permanent, the
 * same direct delete the drawer uses — no confirm, like there).
 * Empty state when there are none. The rows do not open the chat
 * directly: an archived chat must be restored first, so the open
 * transcript never keeps saving into an archived session.
 */
@Composable
fun ArchivedChatsPage(
    chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory),
) {
    val chatState by chatViewModel.state.collectAsStateWithLifecycle()
    val dateFormat = remember {
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap),
    ) {
        if (chatState.archivedSessions.isEmpty()) {
            item {
                SectionCard(shape = RoundedCornerShape(24.dp)) {
                    Text(stringResource(R.string.settings_archived_empty))
                    Text(
                        text = stringResource(R.string.settings_archived_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.settings_archived_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(chatState.archivedSessions, key = { it.id }) { session ->
                SectionCard(shape = RoundedCornerShape(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = dateFormat.format(Date(session.updatedAtMs)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { chatViewModel.unarchiveSession(session.id) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_keyline_rotate_ccw),
                                contentDescription = stringResource(R.string.settings_archived_restore),
                            )
                        }
                        IconButton(onClick = { chatViewModel.deleteSession(session.id) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_keyline_bin),
                                contentDescription = stringResource(R.string.drawer_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
