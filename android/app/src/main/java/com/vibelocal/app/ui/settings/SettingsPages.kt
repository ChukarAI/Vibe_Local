package com.vibelocal.app.ui.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.vibelocal.app.data.AccentColor
import com.vibelocal.app.data.TemperatureUnit
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.data.AppPrefs
import com.vibelocal.app.data.GenerationSettings
import com.vibelocal.app.data.ThemeMode
import com.vibelocal.app.ui.chat.GenerationSettingsSheet
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.theme.vibeSwitchColors
import com.vibelocal.app.util.DeviceProfile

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

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Switch(
                        checked = state.preloadLastModel,
                        onCheckedChange = viewModel::setPreloadLastModel,
                        colors = vibeSwitchColors(),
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
                    Switch(
                        checked = state.stripThink,
                        onCheckedChange = viewModel::setStripThink,
                        colors = vibeSwitchColors(),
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
                Button(onClick = { genSheet = true }) {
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
                Button(onClick = { showReset = true }) {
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
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        DropdownMenu(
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
                    Switch(
                        checked = state.defaultEmbedding,
                        onCheckedChange = viewModel::setDefaultEmbedding,
                        colors = vibeSwitchColors(),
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
                Button(onClick = { viewModel.setHfToken(token) }) {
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
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_page_attachments)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_attachments_enable),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.attachmentsEnabled,
                        onCheckedChange = viewModel::setAttachmentsEnabled,
                        colors = vibeSwitchColors(),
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

@Composable
fun VoicePage() {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            InfoBanner(stringResource(R.string.settings_voice_unavailable))
        }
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
fun InterfacePage(state: SettingsUiState, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_theme_title)) {
                Text(
                    text = stringResource(R.string.settings_theme_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                Text(
                    text = stringResource(R.string.settings_font_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_appearance_title)) {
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
            SectionCard(shape = RoundedCornerShape(24.dp), title = stringResource(R.string.settings_app_title)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_show_memory),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.showMemoryUsage,
                        onCheckedChange = viewModel::setShowMemoryUsage,
                        colors = vibeSwitchColors(),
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
                Button(onClick = {
                    viewModel.setThemeMode(ThemeMode.AUTO)
                    viewModel.setAccentColor(AccentColor.YELLOW)
                    viewModel.setTemperatureUnit(TemperatureUnit.CELSIUS)
                    viewModel.setShowMemoryUsage(false)
                    restartActivity(context)
                }) {
                    Text(stringResource(R.string.settings_interface_reset))
                }
            }
        }
    }
}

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
            .clickable(onClick = onSelect)
            .padding(vertical = 6.dp),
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
        RadioButton(selected = selected, onClick = onSelect)
    }
}

/**
 * Appearance colour picker: one circle per [AccentColor], showing
 * its bubble colour. The selected circle gets a ring plus a
 * checkmark in the bubble's own text colour (never colour-only:
 * TalkBack announces the colour name and the selected state via
 * the RadioButton role). Tapping re-themes the running app
 * immediately — no restart.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentColorRow(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
) {
    FlowRow(
        modifier = Modifier.selectableGroup().fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (color in AccentColor.entries) {
            val isSelected = color == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color.bubble)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.onSurface,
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
                    .semantics { contentDescription = accentName(color) },
            ) {
                if (isSelected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_check),
                        contentDescription = null,
                        tint = color.onBubble,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun accentName(color: AccentColor): String = stringResource(
    when (color) {
        AccentColor.YELLOW -> R.string.accent_yellow
        AccentColor.BLUE -> R.string.accent_blue
        AccentColor.RED -> R.string.accent_red
        AccentColor.GREEN -> R.string.accent_green
        AccentColor.PINK -> R.string.accent_pink
        AccentColor.GREY -> R.string.accent_grey
        AccentColor.ORANGE -> R.string.accent_orange
        AccentColor.PURPLE -> R.string.accent_purple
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
                Button(onClick = onNavigateMonitor) {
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
            Switch(
                checked = lan.enabled,
                onCheckedChange = viewModel::setLanEnabled,
                colors = vibeSwitchColors(),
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
                Button(onClick = { viewModel.setProxyUrl(url) }) {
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
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
