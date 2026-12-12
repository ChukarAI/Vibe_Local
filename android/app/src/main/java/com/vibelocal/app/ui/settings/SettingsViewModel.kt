package com.vibelocal.app.ui.settings

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.LanWorkerController
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.core.QUICK_REACTIONS
import com.vibelocal.app.core.decodeManualOrder
import com.vibelocal.app.core.encodeManualOrder
import com.vibelocal.app.data.AccentColor
import com.vibelocal.app.data.AppPrefs
import com.vibelocal.app.data.AvatarSize
import com.vibelocal.app.data.ChatFontSize
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.data.GenerationSettings
import com.vibelocal.app.data.SttModel
import com.vibelocal.app.data.TemperatureUnit
import com.vibelocal.app.data.ThemeMode
import com.vibelocal.app.data.VoiceModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val defaultNgl: Int = 0,
    val defaultCtx: Int = AppPrefs.DEFAULT_CTX,
    val draftModelPath: String? = null,
    val defaultBackendOverride: String = "",
    val defaultMmprojPath: String? = null,
    val defaultEmbedding: Boolean = false,
    val models: List<ModelFile> = emptyList(),
    val generationPreset: GenerationSettings = GenerationSettings.DEFAULT,
    val stripThink: Boolean = true,
    val hfToken: String = "",
    val idleTimeoutSecs: Int = AppPrefs.DEFAULT_IDLE_TIMEOUT,
    val remoteHost: String = AppPrefs.DEFAULT_REMOTE_HOST,
    val remoteToken: String = "",
    val showMemoryUsage: Boolean = false,
    /** Snapdragon Hexagon NPU use (default on when detected). */
    val npuEnabled: Boolean = true,
    // Advanced load defaults (null = llama-server default).
    val defaultNBatch: Int? = null,
    val defaultNUbatch: Int? = null,
    val defaultNThreads: Int? = null,
    val defaultMlock: String? = null,
    val defaultMmap: String? = null,
    val defaultFlashAttn: String? = null,
    val defaultCacheTypeK: String? = null,
    val defaultCacheTypeV: String? = null,
    val lanState: LanWorkerController.LanWorkerState = LanWorkerController.LanWorkerState(),
    val dataDirPath: String = "",
    val modelsDirPath: String = "",
    /** Current models folder (path, origin, usable or not). */
    val modelsFolder: DataDirManager.ModelsFolderInfo? = null,
    /** A folder pick that could not be used (shown under the Models row). */
    val folderError: String? = null,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    /** App accent colour (Settings → Customization). */
    val accentColor: AccentColor = AccentColor.SILVER,
    /** Temperature display unit (Settings → Customization). */
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val appVersion: String = "?",
    val attachmentsEnabled: Boolean = true,
    val proxyUrl: String = "",
    /** Load the last used model on startup (Settings → General). */
    val preloadLastModel: Boolean = false,
    /** False while the native library failed to load (HTTP fallback). */
    val nativeAvailable: Boolean = false,
    /** Piper voices found in the models folder's `voice/` subfolder. */
    val voiceModels: List<VoiceModel> = emptyList(),
    /** Selected voice model path (null = none). */
    val activeVoiceModelPath: String? = null,
    /** Read each assistant reply aloud automatically. */
    val voiceAutoRead: Boolean = false,
    /** Display path of the `voice/` subfolder. */
    val voiceFolderDisplay: String = "",
    /** Whisper GGML models found in the models folder's `voice/stt/` subfolder. */
    val sttModels: List<SttModel> = emptyList(),
    /** Selected speech-to-text model path (null = none). */
    val activeSttModelPath: String? = null,
    /** Online (system/Google) speech recognition; OFF = local only. */
    val onlineSpeechRecognition: Boolean = true,
    /** Display path of the `voice/stt/` subfolder. */
    val sttFolderDisplay: String = "",
    /** Temperature warning in chat (Settings → General, default ON). */
    val tempWarningEnabled: Boolean = true,
    /** Assistant avatar size (Settings → Customization). */
    val avatarSize: AvatarSize = AvatarSize.MEDIUM,
    /** Chat font size in sp (Settings → Customization). */
    val chatFontSizeSp: Float = ChatFontSize.MEDIUM.bodySp,
    /** Double-tap a reply to like it (Settings → Customization → Reactions). */
    val doubleTapLikeEnabled: Boolean = true,
    /** The emoji a double-tap attaches (one of the 7 fixed). */
    val doubleTapEmoji: String = "❤️",
    /** Skin tone for hand emoji, 0 = none, 1..5 light..dark. */
    val reactionSkinTone: Int = 0,
    /** Heart colour shown for ❤️. */
    val reactionHeartColour: String = "❤️",
    /** Quick-row order: false = automatic, true = manual. */
    val reactionOrderManual: Boolean = false,
    /** The user's manual quick-row order. */
    val reactionManualOrder: List<String> = emptyList(),
    /** AI reactions (model trailing marker), default OFF. */
    val aiReactionsEnabled: Boolean = false,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            defaultNgl = container.prefs.defaultNgl,
            defaultCtx = container.prefs.defaultCtx,
            draftModelPath = container.prefs.draftModelPath,
            defaultBackendOverride = container.prefs.defaultBackendOverride,
            defaultMmprojPath = container.prefs.defaultMmprojPath,
            defaultEmbedding = container.prefs.defaultEmbedding,
            generationPreset = GenerationSettings.fromJsonString(container.prefs.generationPresetJson),
            stripThink = container.prefs.stripThink,
            hfToken = container.prefs.hfToken,
            idleTimeoutSecs = container.prefs.idleTimeoutSecs,
            remoteHost = container.prefs.remoteHost,
            remoteToken = container.prefs.remoteToken,
            showMemoryUsage = container.prefs.showMemoryUsage,
            npuEnabled = container.prefs.npuEnabled,
            defaultNBatch = container.prefs.defaultNBatch,
            defaultNUbatch = container.prefs.defaultNUbatch,
            defaultNThreads = container.prefs.defaultNThreads,
            defaultMlock = container.prefs.defaultMlock,
            defaultMmap = container.prefs.defaultMmap,
            defaultFlashAttn = container.prefs.defaultFlashAttn,
            defaultCacheTypeK = container.prefs.defaultCacheTypeK,
            defaultCacheTypeV = container.prefs.defaultCacheTypeV,
            dataDirPath = container.dataDirs.dataDirPath,
            modelsDirPath = modelsDirDisplay(container),
            modelsFolder = container.dataDirs.modelsFolderInfo(),
            themeMode = container.prefs.themeMode,
            accentColor = container.prefs.accentColor,
            temperatureUnit = container.prefs.temperatureUnit,
            appVersion = readAppVersion(container),
            attachmentsEnabled = container.prefs.attachmentsEnabled,
            proxyUrl = container.prefs.proxyUrl,
            preloadLastModel = container.prefs.preloadLastModel,
            nativeAvailable = container.repository.nativeAvailable,
            voiceModels = container.dataDirs.listVoiceModels(),
            activeVoiceModelPath = container.prefs.activeVoiceModelPath,
            voiceAutoRead = container.prefs.voiceAutoRead,
            voiceFolderDisplay = container.dataDirs.categoryDisplayPath(DataDirManager.ModelCategory.VOICE),
            sttModels = container.dataDirs.listSttModels(),
            activeSttModelPath = container.prefs.activeSttModelPath,
            onlineSpeechRecognition = container.prefs.onlineSpeechRecognition,
            sttFolderDisplay = container.dataDirs.sttDisplayPath(),
            tempWarningEnabled = container.prefs.tempWarningEnabled,
            avatarSize = container.prefs.avatarSize,
            chatFontSizeSp = container.prefs.chatFontSizeSp,
            doubleTapLikeEnabled = container.prefs.doubleTapLikeEnabled,
            doubleTapEmoji = container.prefs.doubleTapEmoji,
            reactionSkinTone = container.prefs.reactionSkinTone,
            reactionHeartColour = container.prefs.reactionHeartColour,
            reactionOrderManual = container.prefs.reactionOrderManual,
            reactionManualOrder = decodeManualOrder(container.prefs.reactionManualOrder),
            aiReactionsEnabled = container.prefs.aiReactionsEnabled,
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.lanWorker.state.collect { lan ->
                _state.update { it.copy(lanState = lan) }
            }
        }
        refreshModels()
    }

    fun refreshModels() {
        _state.update { it.copy(models = container.repository.listModels()) }
    }

    /**
     * Persists a folder picked with the SAF folder picker. Returns
     * false (and shows an error under the Models row) when the folder
     * could not be used — nothing is persisted then.
     */
    fun useModelsFolder(uri: Uri): Boolean {
        val ok = container.dataDirs.useModelsFolder(uri)
        refresh()
        if (!ok) {
            _state.update {
                it.copy(folderError = container.appContext.getString(R.string.models_folder_pick_failed))
            }
        }
        return ok
    }

    /** Drops the custom models folder; the default precedence applies. */
    fun clearModelsFolder() {
        container.dataDirs.clearModelsFolder()
        refresh()
    }

    fun clearFolderError() {
        _state.update { it.copy(folderError = null) }
    }

    /**
     * Re-reads every preference (they can change on the Chat screen — the
     * strip-think switch, the draft model — or in the Models screen's
     * remote-server dialog). Called when the Settings screen is shown.
     */
    fun refresh() {
        _state.update {
            it.copy(
                defaultNgl = container.prefs.defaultNgl,
                defaultCtx = container.prefs.defaultCtx,
                draftModelPath = container.prefs.draftModelPath,
                defaultBackendOverride = container.prefs.defaultBackendOverride,
                defaultMmprojPath = container.prefs.defaultMmprojPath,
                defaultEmbedding = container.prefs.defaultEmbedding,
                generationPreset = GenerationSettings.fromJsonString(container.prefs.generationPresetJson),
                stripThink = container.prefs.stripThink,
                hfToken = container.prefs.hfToken,
                idleTimeoutSecs = container.prefs.idleTimeoutSecs,
                remoteHost = container.prefs.remoteHost,
                remoteToken = container.prefs.remoteToken,
                showMemoryUsage = container.prefs.showMemoryUsage,
            npuEnabled = container.prefs.npuEnabled,
                defaultNBatch = container.prefs.defaultNBatch,
                defaultNUbatch = container.prefs.defaultNUbatch,
                defaultNThreads = container.prefs.defaultNThreads,
                defaultMlock = container.prefs.defaultMlock,
                defaultMmap = container.prefs.defaultMmap,
                defaultFlashAttn = container.prefs.defaultFlashAttn,
                defaultCacheTypeK = container.prefs.defaultCacheTypeK,
                defaultCacheTypeV = container.prefs.defaultCacheTypeV,
                dataDirPath = container.dataDirs.dataDirPath,
                modelsDirPath = modelsDirDisplay(container),
                modelsFolder = container.dataDirs.modelsFolderInfo(),
                folderError = null,
                themeMode = container.prefs.themeMode,
                accentColor = container.prefs.accentColor,
                temperatureUnit = container.prefs.temperatureUnit,
                attachmentsEnabled = container.prefs.attachmentsEnabled,
                proxyUrl = container.prefs.proxyUrl,
                preloadLastModel = container.prefs.preloadLastModel,
                nativeAvailable = container.repository.nativeAvailable,
                voiceModels = container.dataDirs.listVoiceModels(),
                activeVoiceModelPath = container.prefs.activeVoiceModelPath,
                voiceAutoRead = container.prefs.voiceAutoRead,
                onlineSpeechRecognition = container.prefs.onlineSpeechRecognition,
                activeSttModelPath = container.prefs.activeSttModelPath,
                voiceFolderDisplay = container.dataDirs.categoryDisplayPath(DataDirManager.ModelCategory.VOICE),
                avatarSize = container.prefs.avatarSize,
                chatFontSizeSp = container.prefs.chatFontSizeSp,
                doubleTapLikeEnabled = container.prefs.doubleTapLikeEnabled,
                doubleTapEmoji = container.prefs.doubleTapEmoji,
                reactionSkinTone = container.prefs.reactionSkinTone,
                reactionHeartColour = container.prefs.reactionHeartColour,
                reactionOrderManual = container.prefs.reactionOrderManual,
                reactionManualOrder = decodeManualOrder(container.prefs.reactionManualOrder),
                aiReactionsEnabled = container.prefs.aiReactionsEnabled,
            )
        }
        refreshModels()
    }

    // ------------------------------------------------------------ reactions

    /** Double-tap to like (Settings → Customization → Reactions). */
    fun setDoubleTapLikeEnabled(value: Boolean) {
        container.prefs.doubleTapLikeEnabled = value
        _state.update { it.copy(doubleTapLikeEnabled = value) }
    }

    /** The double-tap emoji: one of the 7 fixed; anything else is ignored. */
    fun setDoubleTapEmoji(emoji: String) {
        if (emoji !in QUICK_REACTIONS) return
        container.prefs.doubleTapEmoji = emoji
        _state.update { it.copy(doubleTapEmoji = emoji) }
    }

    /** Skin tone for hand emoji (0 = none, 1..5 light..dark). */
    fun setReactionSkinTone(index: Int) {
        val clean = index.coerceIn(0, 5)
        container.prefs.reactionSkinTone = clean
        _state.update { it.copy(reactionSkinTone = clean) }
    }

    /** Heart colour for ❤️: one of the HEART_COLOURS; anything else ignored. */
    fun setReactionHeartColour(heart: String) {
        if (heart !in com.vibelocal.app.core.HEART_COLOURS) return
        container.prefs.reactionHeartColour = heart
        _state.update { it.copy(reactionHeartColour = heart) }
    }

    /** Quick-row order mode: false = automatic by usage, true = manual. */
    fun setReactionOrderManual(manual: Boolean) {
        container.prefs.reactionOrderManual = manual
        _state.update { it.copy(reactionOrderManual = manual) }
    }

    /** Moves one emoji in the manual quick-row order. The order is
     * completed with any missing fixed emoji (in fixed order) so the
     * row never loses one. */
    fun moveReactionInManualOrder(emoji: String, up: Boolean) {
        if (emoji !in QUICK_REACTIONS) return
        val order = _state.value.reactionManualOrder.toMutableList()
        val index = order.indexOf(emoji)
        if (index < 0) return
        val swap = if (up) index - 1 else index + 1
        if (swap !in order.indices) return
        order[index] = order[swap]
        order[swap] = emoji
        container.prefs.reactionManualOrder = encodeManualOrder(order)
        _state.update { it.copy(reactionManualOrder = order) }
    }

    /** Persists a whole manual quick-row order (drag-to-reorder
     * drop). Same prefs path as the arrow moves; an order that is
     * not exactly the fixed emoji set is ignored. */
    fun setReactionManualOrder(order: List<String>) {
        if (order.size != QUICK_REACTIONS.size || order.toSet() != QUICK_REACTIONS.toSet()) return
        container.prefs.reactionManualOrder = encodeManualOrder(order)
        _state.update { it.copy(reactionManualOrder = order) }
    }

    /** AI reactions (model trailing marker). Default OFF — see AppPrefs. */
    fun setAiReactionsEnabled(value: Boolean) {
        container.prefs.aiReactionsEnabled = value
        _state.update { it.copy(aiReactionsEnabled = value) }
    }

    /** Assistant avatar size (Settings → Customization). Applies on the
     * next visit to Chat (the chat screen re-reads prefs then). */
    fun setAvatarSize(size: AvatarSize) {
        container.prefs.avatarSize = size
        _state.update { it.copy(avatarSize = size) }
    }

    /**
     * Font size while the slider is being dragged: updates the
     * in-memory state (the slider's label/value) without writing
     * prefs on every tick — [setChatFontSizeSp] persists on
     * release. The preview frame's bubbles are empty, so there
     * is no in-frame size preview to update.
     */
    fun previewChatFontSizeSp(value: Float) {
        _state.update { it.copy(chatFontSizeSp = value) }
    }

    /** Font size (Settings → Customization): persists and updates state. */
    fun setChatFontSizeSp(value: Float) {
        container.prefs.chatFontSizeSp = value
        _state.update { it.copy(chatFontSizeSp = value) }
    }

    /** Re-reads the voice models (a .onnx dropped into voice/ appears). */
    fun refreshVoiceModels() {
        _state.update { it.copy(voiceModels = container.dataDirs.listVoiceModels()) }
    }

    /** Selects the voice model the local engine will use when it lands. */
    fun setActiveVoiceModel(path: String?) {
        container.prefs.activeVoiceModelPath = path
        _state.update { it.copy(activeVoiceModelPath = path) }
    }

    /** Re-reads the STT models (a .bin dropped into voice/stt/ appears). */
    fun refreshSttModels() {
        _state.update { it.copy(sttModels = container.dataDirs.listSttModels()) }
    }

    /** Selects the speech-to-text model the local engine will use when it lands. */
    fun setActiveSttModel(path: String?) {
        container.prefs.activeSttModelPath = path
        _state.update { it.copy(activeSttModelPath = path) }
    }

    /** Temperature warning in chat (Settings → General). */
    fun setTempWarningEnabled(value: Boolean) {
        container.prefs.tempWarningEnabled = value
        _state.update { it.copy(tempWarningEnabled = value) }
    }

    /** Online speech recognition toggle (Settings -> Voice).
     * OFF = local STT models only, never a silent online fallback. */
    fun setOnlineSpeechRecognition(value: Boolean) {
        container.prefs.onlineSpeechRecognition = value
        _state.update { it.copy(onlineSpeechRecognition = value) }
    }

    /** Read each assistant reply aloud automatically when it arrives. */
    fun setVoiceAutoRead(value: Boolean) {
        container.prefs.voiceAutoRead = value
        _state.update { it.copy(voiceAutoRead = value) }
    }

    fun setPreloadLastModel(value: Boolean) {
        container.prefs.preloadLastModel = value
        _state.update { it.copy(preloadLastModel = value) }
    }

    /** Theme (Settings → Customization). The caller recreates the activity
     * after this returns, so MainActivity re-reads the preference. */
    fun setThemeMode(mode: ThemeMode) {
        container.prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    /**
     * App accent colour. Writes prefs + the container flow, so the
     * running app re-themes immediately with no restart.
     */
    fun setAccentColor(color: AccentColor) {
        container.prefs.accentColor = color
        container.accentColorFlow.value = color
        _state.update { it.copy(accentColor = color) }
    }

    /** Temperature display unit (strip + System Monitor screen). */
    fun setTemperatureUnit(unit: TemperatureUnit) {
        container.prefs.temperatureUnit = unit
        _state.update { it.copy(temperatureUnit = unit) }
    }

    fun setAttachmentsEnabled(enabled: Boolean) {
        container.prefs.attachmentsEnabled = enabled
        _state.update { it.copy(attachmentsEnabled = enabled) }
    }

    fun setProxyUrl(url: String) {
        container.prefs.proxyUrl = url
        _state.update { it.copy(proxyUrl = url) }
    }

    /** Clears every stored preference (model files, chats, assistants
     * and downloads are untouched). The caller recreates the activity. */
    fun resetSettings() {
        container.prefs.resetToDefaults()
        refresh()
    }

    // ------------------------------------------------- advanced load defaults

    /** Null clears the override (back to the server default). */
    fun setDefaultNBatch(value: Int?) {
        val clamped = value?.coerceIn(1, 4096)
        container.prefs.defaultNBatch = clamped
        _state.update { it.copy(defaultNBatch = clamped) }
    }

    fun setDefaultNUbatch(value: Int?) {
        val clamped = value?.coerceIn(1, 4096)
        container.prefs.defaultNUbatch = clamped
        _state.update { it.copy(defaultNUbatch = clamped) }
    }

    fun setDefaultNThreads(value: Int?) {
        val clamped = value?.coerceIn(1, 256)
        container.prefs.defaultNThreads = clamped
        _state.update { it.copy(defaultNThreads = clamped) }
    }

    /** "on" / "off" / null (server default); anything else is ignored. */
    fun setDefaultMlock(value: String?) {
        val clean = value?.takeIf { it == "on" || it == "off" }
        container.prefs.defaultMlock = clean
        _state.update { it.copy(defaultMlock = clean) }
    }

    fun setDefaultMmap(value: String?) {
        val clean = value?.takeIf { it == "on" || it == "off" }
        container.prefs.defaultMmap = clean
        _state.update { it.copy(defaultMmap = clean) }
    }

    /** "auto" / "on" / "off" / null (server default). */
    fun setDefaultFlashAttn(value: String?) {
        val clean = value?.takeIf { it in AppPrefs.FLASH_ATTN_MODES }
        container.prefs.defaultFlashAttn = clean
        _state.update { it.copy(defaultFlashAttn = clean) }
    }

    fun setDefaultCacheTypeK(value: String?) {
        val clean = value?.takeIf { it in AppPrefs.CACHE_TYPES }
        container.prefs.defaultCacheTypeK = clean
        _state.update { it.copy(defaultCacheTypeK = clean) }
    }

    fun setDefaultCacheTypeV(value: String?) {
        val clean = value?.takeIf { it in AppPrefs.CACHE_TYPES }
        container.prefs.defaultCacheTypeV = clean
        _state.update { it.copy(defaultCacheTypeV = clean) }
    }

    // ------------------------------------------------------------ model init

    fun setDefaultNgl(value: Int) {
        val clamped = value.coerceIn(0, 999)
        container.prefs.defaultNgl = clamped
        _state.update { it.copy(defaultNgl = clamped) }
    }

    fun setDefaultCtx(value: Int) {
        val clamped = value.coerceIn(512, 131072)
        container.prefs.defaultCtx = clamped
        _state.update { it.copy(defaultCtx = clamped) }
    }

    fun setDraftModel(path: String?) {
        container.prefs.draftModelPath = path
        _state.update { it.copy(draftModelPath = path) }
    }

    fun setDefaultBackendOverride(value: String) {
        container.prefs.defaultBackendOverride = value
        _state.update { it.copy(defaultBackendOverride = value) }
    }

    fun setDefaultMmprojPath(path: String?) {
        container.prefs.defaultMmprojPath = path
        _state.update { it.copy(defaultMmprojPath = path) }
    }

    fun setDefaultEmbedding(value: Boolean) {
        container.prefs.defaultEmbedding = value
        _state.update { it.copy(defaultEmbedding = value) }
    }

    // ------------------------------------------------------------- generation

    fun setStripThink(value: Boolean) {
        container.prefs.stripThink = value
        _state.update { it.copy(stripThink = value) }
    }

    fun setGenerationPreset(settings: GenerationSettings) {
        container.prefs.generationPresetJson = settings.toJson().toString()
        _state.update { it.copy(generationPreset = settings) }
    }

    // ------------------------------------------------------------------- hf

    fun setHfToken(token: String) {
        container.prefs.hfToken = token
        _state.update { it.copy(hfToken = token) }
    }

    // ------------------------------------------------------------------ idle

    fun setIdleTimeout(seconds: Int) {
        container.idleTimer.setTimeout(seconds)
        _state.update { it.copy(idleTimeoutSecs = container.prefs.idleTimeoutSecs) }
    }

    // ---------------------------------------------------------------- remote

    fun setRemoteHost(url: String): Boolean {
        val ok = container.repository.setRemoteHost(url)
        if (ok) _state.update { it.copy(remoteHost = container.prefs.remoteHost) }
        return ok
    }

    fun setRemoteToken(token: String) {
        container.repository.setRemoteToken(token)
        _state.update { it.copy(remoteToken = token) }
    }

    // ------------------------------------------------------------------ app

    fun setShowMemoryUsage(value: Boolean) {
        container.prefs.showMemoryUsage = value
        _state.update { it.copy(showMemoryUsage = value) }
    }

    fun setNpuEnabled(value: Boolean) {
        container.prefs.npuEnabled = value
        _state.update { it.copy(npuEnabled = value) }
    }

    // ------------------------------------------------------- local api server

    fun setLanEnabled(enabled: Boolean) {
        if (enabled) container.lanWorker.enable() else container.lanWorker.disable()
    }

    fun clearLanError() {
        container.lanWorker.clearError()
    }

    companion object {
        /**
         * Path shown for the models folder in Storage: the folder
         * actually in use — the app-private fallback while file access
         * is missing, the saved folder when it is unavailable.
         */
        private fun modelsDirDisplay(container: AppContainer): String {
            val folder = container.dataDirs.modelsFolderInfo()
            return when (folder.state) {
                DataDirManager.ModelsFolderState.PERMISSION_NEEDED ->
                    folder.fallbackPath ?: folder.displayPath
                else -> folder.displayPath
            }
        }

        /** Same version read as App Info (name + build number). */
        private fun readAppVersion(container: AppContainer): String {
            return runCatching {
                val context = container.appContext
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
                val name = info.versionName ?: "?"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    "$name (${info.longVersionCode})"
                } else {
                    @Suppress("DEPRECATION")
                    "$name (${info.versionCode})"
                }
            }.getOrDefault("?")
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                SettingsViewModel(app.container)
            }
        }
    }
}
