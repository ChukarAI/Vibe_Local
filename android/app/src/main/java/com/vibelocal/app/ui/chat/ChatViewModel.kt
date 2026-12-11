package com.vibelocal.app.ui.chat

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vibelocal.app.AppContainer
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ChatMessage
import com.vibelocal.app.core.ChatRoles
import com.vibelocal.app.core.ReplyReference
import com.vibelocal.app.core.LanWorkerController
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.core.ServerStatus
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.core.shortModelName
import com.vibelocal.app.data.AvatarSize
import com.vibelocal.app.data.ChatFontSize
import com.vibelocal.app.data.ChatHistoryStore
import com.vibelocal.app.data.ChatSession
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.data.GenerationSettings
import com.vibelocal.app.data.Pal
import com.vibelocal.app.data.TemperatureUnit
import com.vibelocal.app.util.imageToDataUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** One image attached to the composer (downscaled JPEG as a data URL). */
data class AttachedImage(val name: String, val dataUrl: String)

/**
 * One video attached to the composer. The model cannot see videos
 * yet, so a video blocks sending until it is removed — it is never
 * silently dropped.
 */
data class AttachedVideo(val name: String, val uri: String)

/**
 * One text file attached to the composer. Its content is sent with
 * the message as a quoted block, so the model can read it.
 */
data class AttachedTextFile(val name: String, val content: String)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val sending: Boolean = false,
    val stripThink: Boolean = true,
    val status: ServerStatus? = null,
    val models: List<ModelFile> = emptyList(),
    /**
     * Maker names from the GGUF `general.organization` metadata, keyed
     * by model path. Loaded lazily when the picker sheet opens; a
     * path missing here means the maker is unknown (never invented)
     * or the native engine is unavailable.
     */
    val makers: Map<String, String?> = emptyMap(),
    /** Where the models list above was read from — shown in the picker sheet when it is empty. */
    val modelsFolder: DataDirManager.ModelsFolderInfo? = null,
    val selectedPath: String? = null,
    val backendOverride: String = "",
    val ngl: Int = 0,
    val ctx: Int = 4096,
    val draftModelPath: String? = null,
    val mmprojPath: String? = null,
    val embedding: Boolean = false,
    val loadingModel: Boolean = false,
    val loadError: String? = null,
    val idleTimeoutSecs: Int = 300,
    // sessions
    val sessions: List<ChatSessionMeta> = emptyList(),
    /** Archived chats (Settings → Archived chats). Loaded with the
     * drawer list; archiving/unarchiving refreshes both. */
    val archivedSessions: List<ChatSessionMeta> = emptyList(),
    val pals: List<Pal> = emptyList(),
    val currentSessionId: String? = null,
    val currentCreatedAtMs: Long = 0L,
    val currentPinned: Boolean = false,
    /** Temporary chat: the transcript is never persisted (spec §2.2). */
    val temporary: Boolean = false,
    /**
     * Reply gate (spec §2.2): the user sent a message while no model
     * was loaded, so the message is held instead of failing — the gate
     * card offers a model, and the held turn is sent when one loads
     * (see loadSelected). Cleared by a new chat or opening a session.
     */
    val replyGate: Boolean = false,
    val sessionTitle: String = "New chat",
    val activePal: Pal? = null,
    val systemPrompt: String? = null,
    val generation: GenerationSettings = GenerationSettings.DEFAULT,
    val selectionMode: Boolean = false,
    val selectedSessionIds: Set<String> = emptySet(),
    val attachedImages: List<AttachedImage> = emptyList(),
    /** Videos picked from the attachment panel (not sent yet — see AttachedVideo). */
    val attachedVideos: List<AttachedVideo> = emptyList(),
    /** Text files picked from the attachment panel; sent as quoted blocks. */
    val attachedTextFiles: List<AttachedTextFile> = emptyList(),
    /** Live free RAM (MB) from the memory guard; null until the first poll. */
    val availMb: Long? = null,
    /** Show the live RAM chip in the chat header (Settings toggle). */
    val showMemoryUsage: Boolean = false,
    /** Read-aloud of new replies (the more menu's toggle; the Voice
     * page owns the same pref — one pref, two places to flip it). */
    val voiceAutoRead: Boolean = false,
    /** Assistant avatar size (Settings → Appearance). */
    val avatarSize: AvatarSize = AvatarSize.MEDIUM,
    /** Chat font size in sp (Settings → Appearance). */
    val chatFontSizeSp: Float = ChatFontSize.MEDIUM.bodySp,
    /** Temperature warning in chat (Settings → General, default ON). */
    val tempWarningEnabled: Boolean = true,
    /** Temperature display unit (Settings → Interface). */
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
) {
    /**
     * Short name shown to the user for the loaded model: the short
     * name of the loaded file when it is in the models list, else the
     * short name of the basename of the path the engine reports. The
     * engine's `loaded_model` is a full filesystem path — it must
     * never be shown raw as the model name. Null when nothing is loaded.
     */
    val loadedDisplayName: String?
        get() {
            val loaded = status?.loadedModel ?: return null
            return models.firstOrNull { it.path == loaded }?.name
                ?.let(::shortModelName)
                ?: loaded.substringAfterLast('/').takeIf { it.isNotEmpty() }
                    ?.let(::shortModelName)
                ?: loaded
        }
}

class ChatViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        ChatUiState(
            stripThink = container.prefs.stripThink,
            idleTimeoutSecs = container.prefs.idleTimeoutSecs,
            ngl = container.prefs.defaultNgl,
            ctx = container.prefs.defaultCtx,
            backendOverride = container.prefs.defaultBackendOverride,
            mmprojPath = container.prefs.defaultMmprojPath,
            embedding = container.prefs.defaultEmbedding,
            draftModelPath = container.prefs.draftModelPath,
            generation = GenerationSettings.fromJsonString(container.prefs.generationPresetJson),
            showMemoryUsage = container.prefs.showMemoryUsage,
            avatarSize = container.prefs.avatarSize,
            chatFontSizeSp = container.prefs.chatFontSizeSp,
            tempWarningEnabled = container.prefs.tempWarningEnabled,
            temperatureUnit = container.prefs.temperatureUnit,
        ),
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    val lanState: StateFlow<LanWorkerController.LanWorkerState> = container.lanWorker.state

    val nativeAvailable: Boolean get() = container.repository.nativeAvailable

    /** Whether a reply is being read aloud right now. */
    val speaking: StateFlow<Boolean> = container.voiceReader.speaking

    /** Live thermal state (5 s poll): the temperature warning reads it. */
    val thermalState: StateFlow<ThermalGovernor.ThermalState> = container.thermalGovernor.state

    private var sendJob: Job? = null

    /**
     * Multi-message: a follow-up sent while a reply is generating.
     * The in-flight reply no longer covers everything, so when it
     * finishes it is discarded (never shown, never spoken) and one
     * fresh generation runs with the full history — the model then
     * answers taking all messages into account. The flag is set by
     * [send] and consumed in [sendInternal]'s finally block; [stop]
     * clears it. The engine cannot abort a running generation (one
     * worker thread, serial commands, no cancel), so the restart
     * waits for the in-flight one to finish — its compute is wasted,
     * which is the cost of this method (see the contract).
     */
    private var followUpPending: Boolean = false

    init {
        refreshModels()
        preloadLastModel()
        viewModelScope.launch {
            container.idleTimer.timeoutSecs.collect { secs ->
                _state.update { it.copy(idleTimeoutSecs = secs) }
            }
        }
        // Live free-RAM reading for the optional header chip.
        viewModelScope.launch {
            container.memoryGuard.state.collect { mem ->
                _state.update { it.copy(availMb = mem.availMb) }
            }
        }
        // Keep the engine status card fresh while the app is in use.
        viewModelScope.launch {
            while (isActive) {
                refreshStatus()
                delay(STATUS_POLL_MS)
            }
        }
        viewModelScope.launch {
            refreshSessions()
            refreshPals()
            val metas = _state.value.sessions
            val latest = metas.filter { !it.pinned }.maxByOrNull { it.updatedAtMs }
                ?: metas.firstOrNull()
            if (latest != null) openSession(latest.id) else newChat()
        }
    }

    /**
     * Settings → General: load the last used model on startup when the
     * user opted in (off by default, so the app opens fast). The memory
     * and thermal guards in [loadSelected] still apply, and a model
     * that is no longer on disk is simply skipped.
     */
    private fun preloadLastModel() {
        if (!container.prefs.preloadLastModel) return
        val path = container.prefs.lastLoadedModelPath ?: return
        if (_state.value.models.none { it.path == path }) return
        selectModel(path)
        loadSelected()
    }

    fun refreshModels() {
        val models = container.repository.listModels()
        val folder = container.dataDirs.modelsFolderInfo()
        _state.update {
            val selected = it.selectedPath?.takeIf { p -> models.any { m -> m.path == p } }
                ?: models.firstOrNull()?.path
            it.copy(models = models, selectedPath = selected, modelsFolder = folder)
        }
    }

    /**
     * Maker names for the picker sheet, from each file's GGUF
     * `general.organization` metadata via the native inspector. A
     * model whose file has no maker (or cannot be inspected — native
     * engine unavailable, SAF-only path) simply stays absent from
     * the map, and the sheet omits the maker line rather than
     * inventing one. Only the header is read, so this stays fast.
     */
    fun refreshModelMakers() {
        val models = _state.value.models
        if (models.isEmpty()) return
        viewModelScope.launch {
            val makers = mutableMapOf<String, String?>()
            for (model in models) {
                val org = container.repository.inspectGguf(model.path)
                    .getOrNull()
                    ?.let { json ->
                        json.optString("organization").takeIf { it.isNotBlank() }
                            ?: json.optJSONObject("kv")
                                ?.optString("general.organization")
                                ?.takeIf { it.isNotBlank() }
                    }
                if (org != null) makers[model.path] = org
            }
            _state.update { it.copy(makers = makers) }
        }
    }

    /**
     * Re-reads the settings another screen may have changed (strip-think,
     * model defaults, draft model, RAM chip). Called when the chat screen
     * comes into view; this ViewModel otherwise holds the values it read
     * at init. Generation settings are deliberately NOT re-read here: the
     * preset only applies to new chats, and [newChat] reads it fresh.
     */
    fun refreshPrefs() {
        _state.update {
            it.copy(
                stripThink = container.prefs.stripThink,
                ngl = container.prefs.defaultNgl,
                ctx = container.prefs.defaultCtx,
                backendOverride = container.prefs.defaultBackendOverride,
                mmprojPath = container.prefs.defaultMmprojPath,
                embedding = container.prefs.defaultEmbedding,
                draftModelPath = container.prefs.draftModelPath,
                showMemoryUsage = container.prefs.showMemoryUsage,
                voiceAutoRead = container.prefs.voiceAutoRead,
                avatarSize = container.prefs.avatarSize,
                chatFontSizeSp = container.prefs.chatFontSizeSp,
                tempWarningEnabled = container.prefs.tempWarningEnabled,
                temperatureUnit = container.prefs.temperatureUnit,
            )
        }
    }

    /** Temperature warning toggle (Settings → General). */
    fun setTempWarningEnabled(value: Boolean) {
        container.prefs.tempWarningEnabled = value
        _state.update { it.copy(tempWarningEnabled = value) }
    }

    private suspend fun refreshStatus() {
        val status = container.repository.status().getOrNull()
        _state.update { it.copy(status = status) }
    }

    // ------------------------------------------------------------------ chat

    /**
     * Model name stamped on a user message: the loaded model, else the
     * selected model's file name, else null. Never invented — when
     * nothing is loaded or selected the detail line simply omits it.
     */
    private fun currentModelName(): String? {
        _state.value.loadedDisplayName?.let { return it }
        val selected = _state.value.selectedPath ?: return null
        return selected.substringAfterLast('/').takeIf { it.isNotBlank() }
    }

    fun send(text: String, replyTo: ReplyReference? = null) {
        val trimmed = text.trim()
        // A message may be just its attachments: a text file alone
        // (its content is the message) or images with a prompt. An
        // empty send with nothing attached does nothing.
        val hasAttachments = _state.value.attachedImages.isNotEmpty() ||
            _state.value.attachedTextFiles.isNotEmpty()
        if (trimmed.isEmpty() && !hasAttachments) return

        // Text files ride along as quoted blocks in the message text,
        // so the model can read them.
        val withFiles = buildString {
            append(trimmed)
            for (file in _state.value.attachedTextFiles) {
                if (isNotEmpty()) append("\n\n")
                append("--- ${file.name} ---\n")
                append(file.content)
            }
        }.trim()
        if (withFiles.isEmpty()) return

        if (container.thermalGovernor.state.value.inferencePaused) {
            appendError(container.appContext.getString(R.string.chat_paused_thermal))
            return
        }

        container.idleTimer.touch()
        val history = _state.value.messages + ChatMessage(
            role = ChatRoles.USER,
            content = withFiles,
            createdAtMs = System.currentTimeMillis(),
            modelName = currentModelName(),
            hasAttachments = hasAttachments,
            replyTo = replyTo,
        )
        // Multi-message: a follow-up while a reply is generating does
        // NOT start a second generation (the engine runs one at a time
        // and cannot abort the running one). The message is appended
        // and the flag marks the in-flight reply stale; when it
        // finishes it is discarded and one fresh generation runs with
        // the full history. The reply gate cannot trigger here — a
        // generation is running, so a model is loaded.
        if (_state.value.sending) {
            followUpPending = true
            _state.update { it.copy(messages = history) }
            persistCurrent()
            return
        }
        val images = _state.value.attachedImages
        // Reply gate (spec §2.2): with no model loaded the engine can
        // only answer with an error, so hold the message instead — it
        // is saved. When a model is already selected, load it: the held
        // message is sent when it loads (see loadSelected) and the gate
        // card shows "Loading model…". Only with nothing selected does
        // the gate card ask the user to pick a model. The status is
        // polled every 5 s; while it is still null we do not know, so
        // the send goes through and the engine answers honestly.
        val status = _state.value.status
        if (status != null && status.loadedModel == null) {
            _state.update { it.copy(messages = history, replyGate = true) }
            persistCurrent()
            if (_state.value.selectedPath != null) loadSelected()
            return
        }
        sendInternal(history, images)
    }

    /**
     * Single funnel for every generation: plain sends, regenerations and
     * edited re-sends all land here. [history] already contains the newest
     * user turn. The payload carries the session system prompt (pal) and,
     * for image turns, the attached images as OpenAI content parts.
     */
    private fun sendInternal(history: List<ChatMessage>, images: List<AttachedImage>) {
        container.idleTimer.touch()
        _state.update {
            it.copy(
                messages = history,
                sending = true,
                attachedImages = emptyList(),
                attachedVideos = emptyList(),
                attachedTextFiles = emptyList(),
            )
        }
        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            try {
                val payload = buildPayload(history, images)
                // The sheet's "keep thinking in context" is a per-session
                // opt-out of the global strip-think switch: thinking stays
                // in context only when the session asked for it; otherwise
                // the global switch decides.
                val stripThink = _state.value.stripThink &&
                    !_state.value.generation.includeThinkingInContext
                val result = container.repository.chatDetailed(payload, stripThink, _state.value.generation.forSend())
                container.idleTimer.touch()
                result.fold(
                    onSuccess = { stats ->
                        if (followUpPending) {
                            // Multi-message: a follow-up arrived while
                            // this reply was generating, so the reply
                            // does not cover everything — discard it
                            // (never shown, never spoken). The restart
                            // in the finally block below generates once
                            // with the full history.
                            return@fold
                        }
                        val gen = _state.value.generation
                        _state.update {
                            it.copy(
                                messages = it.messages + ChatMessage(
                                    role = ChatRoles.ASSISTANT,
                                    content = stats.content,
                                    createdAtMs = System.currentTimeMillis(),
                                    modelName = stats.model
                                        ?.substringAfterLast('/')
                                        ?.takeIf { name -> name.isNotBlank() }
                                        ?: currentModelName(),
                                    promptTokens = stats.promptTokens,
                                    completionTokens = stats.completionTokens,
                                    tokensPerSec = stats.tokensPerSec,
                                    elapsedSecs = stats.elapsedSecs,
                                    thinkingTokens = stats.thinkingTokens,
                                    temperature = gen.temperature?.toDouble(),
                                    topP = gen.topP?.toDouble(),
                                    topK = gen.topK,
                                    repeatPenalty = gen.repeatPenalty?.toDouble(),
                                ),
                            )
                        }
                        persistCurrent()
                        // Auto-read: when the user opted in, the reply
                        // is read aloud sentence by sentence as soon as
                        // it arrives. Chat is not token-streamed (the
                        // full reply arrives at once), so this is
                        // chunked playback of the finished reply, not
                        // live synthesis while the model generates.
                        if (container.prefs.voiceAutoRead) {
                            container.voiceReader.speak(stats.content)
                        }
                    },
                    onFailure = { e ->
                        val raw = e.message.orEmpty()
                        if (raw.contains("no model loaded")) {
                            // The model went away between the status poll
                            // and the send (idle unload): hold the turn and
                            // reload instead of showing the engine's raw
                            // error. The held message sends when the load
                            // succeeds (see loadSelected); with nothing
                            // selected the gate card asks to pick a model.
                            Log.w("ChatViewModel", "send hit unloaded model; auto-loading", e)
                            _state.update { it.copy(replyGate = true) }
                            persistCurrent()
                            if (_state.value.selectedPath != null) loadSelected()
                        } else {
                            Log.w("ChatViewModel", "chat failed: $raw", e)
                            appendError(friendlyChatError(e))
                            persistCurrent()
                        }
                    },
                )
            } catch (e: CancellationException) {
                // Stopped by the user (see stop()): no bubble here, the
                // "Interrupted" note is appended by stop() itself.
                throw e
            } finally {
                _state.update { it.copy(sending = false) }
                refreshStatus()
                // Multi-message restart: a follow-up arrived while this
                // reply was generating. The stale reply was discarded
                // above; generate once with the full history, so the
                // one answer takes all messages into account. The
                // restart runs here (not in onSuccess) so the
                // sending=false above does not clobber the new
                // generation's sending=true. Still-attached images ride
                // along (the follow-up branch leaves them in state).
                // Guard: only restart when the transcript ends in a
                // user turn — the follow-up may have been deleted while
                // generating, and answering an assistant turn is noise.
                if (followUpPending) {
                    followUpPending = false
                    val current = _state.value.messages
                    val lastTurn = current.lastOrNull { !it.isError }
                    if (lastTurn?.role == ChatRoles.USER) {
                        sendInternal(current, _state.value.attachedImages)
                    }
                }
            }
        }
    }

    /** Cancels the in-flight generation (client-side; see stop() note). */
    fun stop() {
        // No restart after a user stop: the follow-up (if any) stays as
        // a held user turn and the user sends it when they choose.
        followUpPending = false
        sendJob?.cancel()
        sendJob = null
        if (_state.value.sending) {
            _state.update { it.copy(sending = false) }
            appendError(container.appContext.getString(R.string.chat_interrupted))
            persistCurrent()
        }
    }

    /**
     * Speaker button: toggles read-aloud of the last assistant reply.
     * Returns true when speech started or stopped, false when there
     * is no assistant reply to read (the caller shows a toast then).
     * The spoken text is the reply the user sees (think blocks and
     * markdown markers stripped by VoiceReader).
     */
    fun toggleReadAloud(): Boolean {
        if (container.voiceReader.speaking.value) {
            container.voiceReader.stop()
            return true
        }
        val last = _state.value.messages
            .lastOrNull { it.role == ChatRoles.ASSISTANT && !it.isError }
            ?: return false
        return container.voiceReader.speak(last.content)
    }

    /** Auto-read replies (the more menu's toggle; same pref the Voice
     * page owns). Takes effect for the next reply. */
    fun setVoiceAutoRead(value: Boolean) {
        container.prefs.voiceAutoRead = value
        _state.update { it.copy(voiceAutoRead = value) }
    }

    /** Drops the last assistant turn and generates again from the last user turn. */
    fun regenerate() {
        val msgs = _state.value.messages
        val lastUser = msgs.indexOfLast { it.role == ChatRoles.USER && !it.isError }
        if (lastUser < 0 || _state.value.sending) return
        val truncated = msgs.subList(0, lastUser + 1)
        sendInternal(truncated, emptyList())
    }

    /**
     * Regenerates the assistant reply at [index]: drops that reply and
     * everything after it, and generates again from the user turn that
     * preceded it. (Plain [regenerate] always targets the last turn,
     * which is wrong for a long-pressed older message.)
     */
    fun regenerateFrom(index: Int) {
        val msgs = _state.value.messages
        if (index !in msgs.indices || _state.value.sending) return
        if (msgs[index].role != ChatRoles.ASSISTANT || msgs[index].isError) return
        val lastUser = msgs.subList(0, index)
            .indexOfLast { it.role == ChatRoles.USER && !it.isError }
        if (lastUser < 0) return
        val truncated = msgs.subList(0, lastUser + 1)
        sendInternal(truncated, emptyList())
    }

    /** Replaces a user turn, drops everything after it, and generates again. */
    fun editMessage(index: Int, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty() || _state.value.sending) return
        val msgs = _state.value.messages
        if (index !in msgs.indices) return
        if (msgs[index].role != ChatRoles.USER) return
        val truncated = msgs.subList(0, index) + ChatMessage(
            role = ChatRoles.USER,
            content = trimmed,
            createdAtMs = System.currentTimeMillis(),
            modelName = currentModelName(),
            // The edited text keeps the inlined file blocks, so the
            // message still counts as sent with a file.
            hasAttachments = msgs[index].hasAttachments,
            // ...and keeps its reply, so the header and quote card
            // survive an edit.
            replyTo = msgs[index].replyTo,
        )
        sendInternal(truncated, emptyList())
    }

    fun deleteMessage(index: Int) {
        val msgs = _state.value.messages
        if (index !in msgs.indices) return
        _state.update { it.copy(messages = msgs.subList(0, index) + msgs.subList(index + 1, msgs.size)) }
        persistCurrent()
    }

    private fun buildPayload(history: List<ChatMessage>, images: List<AttachedImage>): JSONArray {
        val arr = JSONArray()
        _state.value.systemPrompt?.takeIf { it.isNotBlank() }?.let {
            arr.put(JSONObject().put("role", ChatRoles.SYSTEM).put("content", it))
        }
        val turns = history.filter { !it.isError }
        for ((index, m) in turns.withIndex()) {
            if (index == turns.lastIndex && m.role == ChatRoles.USER && images.isNotEmpty()) {
                val parts = JSONArray()
                parts.put(JSONObject().put("type", "text").put("text", m.content))
                for (img in images) {
                    parts.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", img.dataUrl)),
                    )
                }
                arr.put(JSONObject().put("role", m.role).put("content", parts))
            } else {
                arr.put(JSONObject().put("role", m.role).put("content", m.content))
            }
        }
        return arr
    }

    private fun appendError(message: String) {
        _state.update {
            it.copy(messages = it.messages + ChatMessage(ChatRoles.ASSISTANT, message, isError = true))
        }
    }

    /**
     * One short line for a failed turn. The engine's error text is a
     * nested blob (its anyhow chain joined with ": ", URL included) —
     * it must never reach the chat; the raw text is in logcat instead.
     */
    private fun friendlyChatError(e: Throwable): String {
        val raw = e.message.orEmpty()
        return if (raw.contains("timed out", ignoreCase = true) ||
            raw.contains("timeout", ignoreCase = true)
        ) {
            container.appContext.getString(R.string.chat_error_timeout)
        } else {
            container.appContext.getString(R.string.chat_error_send_failed)
        }
    }

    fun toggleStripThink() {
        val next = !_state.value.stripThink
        container.prefs.stripThink = next
        _state.update { it.copy(stripThink = next) }
    }

    // ------------------------------------------------------------- attachments

    /** All attachments together share one cap of 5. */
    private fun totalAttachments(): Int =
        _state.value.attachedImages.size +
            _state.value.attachedVideos.size +
            _state.value.attachedTextFiles.size

    /** Display name of a picked document, or its last path segment. */
    private fun displayName(uri: Uri): String? = runCatching {
        container.appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment
    }.getOrNull()

    /** Downscales picked images (max 5) and attaches them to the next turn. */
    fun attachImages(uris: List<Uri>) {
        val remaining = MAX_ATTACHMENTS - totalAttachments()
        if (remaining <= 0) return
        viewModelScope.launch {
            val added = mutableListOf<AttachedImage>()
            for (uri in uris.take(remaining)) {
                val dataUrl = imageToDataUrl(container.appContext, uri)
                if (dataUrl != null) {
                    val name = dataUrl.hashCode().toString()
                    added += AttachedImage(name, dataUrl)
                }
            }
            if (added.isNotEmpty()) {
                _state.update { it.copy(attachedImages = it.attachedImages + added) }
            }
        }
    }

    /** Attaches picked videos by name. They are shown, not sent — the
     * model cannot see videos yet, so sending stays blocked while one
     * is attached (the composer says so). */
    fun attachVideos(uris: List<Uri>) {
        val remaining = MAX_ATTACHMENTS - totalAttachments()
        if (remaining <= 0) return
        val added = uris.take(remaining).mapNotNull { uri ->
            val name = displayName(uri) ?: return@mapNotNull null
            AttachedVideo(name, uri.toString())
        }
        if (added.isNotEmpty()) {
            _state.update { it.copy(attachedVideos = it.attachedVideos + added) }
        }
    }

    /** Reads picked text files (up to [MAX_TEXT_FILE_BYTES] each) and
     * attaches them; their content is sent with the message. Files
     * the UI already rejected (too large, wrong type) never reach
     * here — a null read is skipped, never faked. */
    fun attachTextFiles(uris: List<Uri>) {
        val remaining = MAX_ATTACHMENTS - totalAttachments()
        if (remaining <= 0) return
        viewModelScope.launch {
            val added = mutableListOf<AttachedTextFile>()
            for (uri in uris.take(remaining)) {
                val name = displayName(uri) ?: continue
                val content = readTextFile(uri) ?: continue
                added += AttachedTextFile(name, content)
            }
            if (added.isNotEmpty()) {
                _state.update { it.copy(attachedTextFiles = it.attachedTextFiles + added) }
            }
        }
    }

    private fun readTextFile(uri: Uri): String? = runCatching {
        container.appContext.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readBytes()
            if (bytes.size > MAX_TEXT_FILE_BYTES) return null
            String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()

    fun removeAttachment(index: Int) {
        val images = _state.value.attachedImages
        if (index !in images.indices) return
        _state.update { it.copy(attachedImages = images.subList(0, index) + images.subList(index + 1, images.size)) }
    }

    fun removeVideo(index: Int) {
        val videos = _state.value.attachedVideos
        if (index !in videos.indices) return
        _state.update { it.copy(attachedVideos = videos.subList(0, index) + videos.subList(index + 1, videos.size)) }
    }

    fun removeTextFile(index: Int) {
        val files = _state.value.attachedTextFiles
        if (index !in files.indices) return
        _state.update { it.copy(attachedTextFiles = files.subList(0, index) + files.subList(index + 1, files.size)) }
    }

    // ----------------------------------------------------------------- model

    fun selectModel(path: String) {
        _state.update { it.copy(selectedPath = path, loadError = null) }
    }

    fun setBackendOverride(value: String) {
        _state.update { it.copy(backendOverride = value) }
    }

    fun setNgl(value: Int) {
        _state.update { it.copy(ngl = value.coerceIn(0, 999)) }
    }

    fun setCtx(value: Int) {
        _state.update { it.copy(ctx = value.coerceIn(512, 131072)) }
    }

    fun setDraftModel(path: String?) {
        container.prefs.draftModelPath = path
        _state.update { it.copy(draftModelPath = path) }
    }

    fun setMmproj(path: String?) {
        _state.update { it.copy(mmprojPath = path) }
    }

    fun setEmbedding(value: Boolean) {
        _state.update { it.copy(embedding = value) }
    }

    fun loadSelected() {
        val s = _state.value
        if (s.loadingModel) return
        val model = s.models.firstOrNull { it.path == s.selectedPath }
        if (model == null) {
            _state.update { it.copy(loadError = container.appContext.getString(R.string.chat_pick_model)) }
            return
        }
        // Guard #1: block loads that would push us into lmkd territory.
        if (!container.memoryGuard.canLoadModel(model.sizeBytes)) {
            val availMb = container.memoryGuard.state.value.availMb
            val needMb = model.sizeBytes / (1024L * 1024L)
            _state.update {
                it.copy(loadError = container.appContext.getString(R.string.chat_load_blocked_memory, availMb, needMb))
            }
            return
        }
        if (container.thermalGovernor.state.value.inferencePaused) {
            _state.update { it.copy(loadError = container.appContext.getString(R.string.chat_paused_thermal)) }
            return
        }
        _state.update { it.copy(loadingModel = true, loadError = null) }
        viewModelScope.launch {
            val backend = s.backendOverride.takeIf { it.isNotBlank() }
            val result = container.repository.loadModelWithDefaults(
                model.path, backend, s.ngl, s.ctx,
                draftModelPath = s.draftModelPath,
                mmprojPath = s.mmprojPath,
                embedding = s.embedding,
            )
            result.fold(
                onSuccess = {
                    container.idleTimer.arm()
                    container.idleTimer.touch()
                    container.prefs.lastLoadedModelPath = model.path
                    _state.update { it.copy(loadingModel = false) }
                    refreshStatus()
                    // Reply gate: a message held while no model was
                    // loaded is sent now that one is. Only when the
                    // held turn is still the last user turn — if the
                    // user deleted it meanwhile, just clear the gate
                    // instead of sending a stale history.
                    val held = _state.value
                    if (held.replyGate) {
                        _state.update { it.copy(replyGate = false) }
                        if (held.messages.lastOrNull()?.role == ChatRoles.USER) {
                            sendInternal(held.messages, held.attachedImages)
                        }
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            loadingModel = false,
                            loadError = container.appContext.getString(
                                R.string.chat_load_failed,
                                e.message ?: "?",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun unload() {
        viewModelScope.launch {
            container.repository.unloadModel()
            container.idleTimer.disarm()
            refreshStatus()
        }
    }

    // ------------------------------------------------------------------ pals

    /** Applies an assistant: its system prompt steers every next turn. */
    fun setPal(pal: Pal?) {
        _state.update {
            val selected = pal?.defaultModelPath?.takeIf { p ->
                it.models.any { m -> m.path == p }
            } ?: it.selectedPath
            it.copy(
                activePal = pal,
                systemPrompt = pal?.systemPrompt,
                selectedPath = selected,
            )
        }
        persistCurrent()
    }

    // -------------------------------------------------------------- sessions

    fun newChat() {
        sendJob?.cancel()
        sendJob = null
        container.voiceReader.stop()
        val preset = GenerationSettings.fromJsonString(container.prefs.generationPresetJson)
        _state.update {
            it.copy(
                messages = emptyList(),
                sending = false,
                currentSessionId = container.chatHistory.newId(),
                currentCreatedAtMs = System.currentTimeMillis(),
                currentPinned = false,
                temporary = false,
                replyGate = false,
                sessionTitle = container.appContext.getString(R.string.chat_new),
                activePal = null,
                systemPrompt = null,
                generation = preset,
                attachedImages = emptyList(),
                attachedVideos = emptyList(),
                attachedTextFiles = emptyList(),
                selectionMode = false,
                selectedSessionIds = emptySet(),
            )
        }
    }

    /** A chat that is never saved to history (spec §2.2). Sending in it
     * still works; [persistCurrent] skips it, so it never appears in the
     * drawer. Starting any other chat ends temporary mode. */
    fun newTemporaryChat() {
        newChat()
        _state.update {
            it.copy(
                temporary = true,
                sessionTitle = container.appContext.getString(R.string.chat_temporary),
            )
        }
    }

    fun openSession(id: String) {
        viewModelScope.launch {
            val session = container.chatHistory.load(id) ?: run { newChat(); return@launch }
            val pal = session.palId?.let { palId ->
                container.pals.list().firstOrNull { it.id == palId }
            }
            _state.update {
                it.copy(
                    messages = session.messages,
                    currentSessionId = session.id,
                    currentCreatedAtMs = session.createdAtMs,
                    currentPinned = session.pinned,
                    temporary = false,
                    replyGate = false,
                    sessionTitle = session.title,
                    activePal = pal,
                    systemPrompt = session.systemPrompt,
                    generation = session.generation,
                    attachedImages = emptyList(),
                    attachedVideos = emptyList(),
                    attachedTextFiles = emptyList(),
                    selectionMode = false,
                    selectedSessionIds = emptySet(),
                )
            }
        }
    }

    fun renameSession(id: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        // A temporary chat has no stored session to rename — retitle the
        // live transcript only.
        if (_state.value.temporary && id == _state.value.currentSessionId) {
            _state.update { it.copy(sessionTitle = trimmed) }
            return
        }
        viewModelScope.launch {
            val session = container.chatHistory.load(id) ?: return@launch
            // Renaming must not move the chat: updatedAtMs is the
            // last-message time the drawer sorts by, so only the
            // title changes here.
            container.chatHistory.save(session.copy(title = trimmed))
            if (id == _state.value.currentSessionId) {
                _state.update { it.copy(sessionTitle = trimmed) }
            }
            refreshSessions()
        }
    }

    fun deleteSession(id: String) {
        viewModelScope.launch {
            container.chatHistory.delete(id)
            if (id == _state.value.currentSessionId) {
                refreshSessions()
                newChat()
            } else {
                refreshSessions()
            }
        }
    }

    fun pinSession(id: String, pinned: Boolean) {
        viewModelScope.launch {
            val session = container.chatHistory.load(id) ?: return@launch
            // Pinning must not move the chat either: updatedAtMs is
            // the last-message time the drawer sorts by, so only the
            // pin flag changes here. The pinned group still sorts by
            // that same time.
            container.chatHistory.save(
                session.copy(pinned = pinned),
            )
            if (id == _state.value.currentSessionId) {
                _state.update { it.copy(currentPinned = pinned) }
            }
            refreshSessions()
        }
    }

    /** Archives a chat: it leaves the history list (not deleted) and
     * appears on the Archived chats page in Settings. Archiving the
     * currently open chat starts a fresh chat, like deleting it —
     * otherwise the open transcript would keep saving into an
     * archived session. */
    fun archiveSession(id: String) {
        viewModelScope.launch {
            val session = container.chatHistory.load(id) ?: return@launch
            container.chatHistory.save(session.copy(archived = true))
            if (id == _state.value.currentSessionId) {
                refreshSessions()
                newChat()
            } else {
                refreshSessions()
            }
        }
    }

    /** Restores an archived chat to the history list. It is not
     * opened automatically — the user opens it from the drawer. */
    fun unarchiveSession(id: String) {
        viewModelScope.launch {
            val session = container.chatHistory.load(id) ?: return@launch
            container.chatHistory.save(session.copy(archived = false))
            refreshSessions()
        }
    }

    /**
     * Branches the current chat from the message at [index]: a new
     * session carrying the history up to and including that message,
     * marked with [ChatSession.branchedFrom] so the drawer shows the
     * branch icon. The original chat is untouched. The branch starts
     * unpinned with the same pal/system prompt/generation settings,
     * so the next reply continues from exactly that point.
     */
    fun branchFrom(index: Int) {
        val s = _state.value
        if (index !in s.messages.indices || s.sending) return
        val currentId = s.currentSessionId ?: return
        val branchMessages = s.messages.subList(0, index + 1).filter { !it.isError }
        val now = System.currentTimeMillis()
        // An unnamed chat branches under its derived title, not
        // "New chat (branch)" — the same derivation persistCurrent
        // uses for the original.
        val baseTitle =
            if (s.sessionTitle == container.appContext.getString(R.string.chat_new)) {
                ChatHistoryStore.deriveTitle(branchMessages)
            } else {
                s.sessionTitle
            }
        val branch = ChatSession(
            id = container.chatHistory.newId(),
            title = "$baseTitle (branch)",
            createdAtMs = now,
            updatedAtMs = now,
            pinned = false,
            branchedFrom = currentId,
            palId = s.activePal?.id,
            systemPrompt = s.systemPrompt,
            generation = s.generation,
            messages = branchMessages,
        )
        viewModelScope.launch {
            container.chatHistory.save(branch)
            refreshSessions()
            openSession(branch.id)
        }
    }

    fun duplicateSession(id: String) {
        viewModelScope.launch {
            val session = container.chatHistory.load(id) ?: return@launch
            val now = System.currentTimeMillis()
            val copy = session.copy(
                id = container.chatHistory.newId(),
                title = session.title + " (copy)",
                createdAtMs = now,
                updatedAtMs = now,
                pinned = false,
            )
            container.chatHistory.save(copy)
            refreshSessions()
            openSession(copy.id)
        }
    }

    /** Markdown export of one session, null when the session is gone. */
    suspend fun exportSessionMarkdown(id: String): String? {
        val session = container.chatHistory.load(id) ?: return null
        return container.chatHistory.toMarkdown(session)
    }

    /**
     * Markdown export of the CURRENT chat, from the live transcript:
     * the freshest text (including turns not yet flushed to disk) and
     * it works for temporary chats, which have no stored session.
     * Used by the more menu's Export and Share.
     */
    suspend fun exportCurrentMarkdown(): String {
        val s = _state.value
        val session = ChatSession(
            id = s.currentSessionId ?: container.chatHistory.newId(),
            title = s.sessionTitle,
            createdAtMs = s.currentCreatedAtMs,
            updatedAtMs = System.currentTimeMillis(),
            pinned = s.currentPinned,
            palId = s.activePal?.id,
            systemPrompt = s.systemPrompt,
            generation = s.generation,
            messages = s.messages.filter { !it.isError },
        )
        return container.chatHistory.toMarkdown(session)
    }

    /** JSON export of every session (for backup / import elsewhere). */
    suspend fun exportAllJson(): String = container.chatHistory.exportAllJson()

    /** Imports sessions from an export document; returns how many landed. */
    suspend fun importSessions(raw: String): Int {
        val count = container.chatHistory.importJson(raw)
        if (count > 0) refreshSessions()
        return count
    }

    // --------------------------------------------------------- multi-select

    fun toggleSelectionMode() {
        _state.update {
            it.copy(
                selectionMode = !it.selectionMode,
                selectedSessionIds = if (it.selectionMode) emptySet() else it.selectedSessionIds,
            )
        }
    }

    fun toggleSelectSession(id: String) {
        _state.update {
            val selected = it.selectedSessionIds.toMutableSet()
            if (!selected.add(id)) selected.remove(id)
            it.copy(selectedSessionIds = selected)
        }
    }

    fun selectAllSessions() {
        _state.update { it.copy(selectedSessionIds = it.sessions.map { s -> s.id }.toSet()) }
    }

    fun deleteSelected() {
        val ids = _state.value.selectedSessionIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { container.chatHistory.delete(it) }
            _state.update { it.copy(selectionMode = false, selectedSessionIds = emptySet()) }
            if (ids.contains(_state.value.currentSessionId)) {
                refreshSessions()
                newChat()
            } else {
                refreshSessions()
            }
        }
    }

    /** Markdown export of the selected sessions, concatenated. */
    suspend fun exportSelectedMarkdown(): String? {
        val ids = _state.value.selectedSessionIds
        if (ids.isEmpty()) return null
        val parts = mutableListOf<String>()
        for (id in ids) {
            val session = container.chatHistory.load(id) ?: continue
            parts += container.chatHistory.toMarkdown(session)
        }
        if (parts.isEmpty()) return null
        _state.update { it.copy(selectionMode = false, selectedSessionIds = emptySet()) }
        return parts.joinToString("\n---\n\n")
    }

    // -------------------------------------------------------- generation

    /** Applies generation settings to the current session (and persists). */
    fun updateGeneration(settings: GenerationSettings) {
        _state.update { it.copy(generation = settings) }
        persistCurrent()
    }

    /**
     * "Think harder" for this chat only: ON gives the model up to
     * [GenerationSettings.THINK_HARDER_MAX_TOKENS] tokens per reply
     * (default 1024) — see [GenerationSettings.forSend]. Session-only:
     * the default preset is untouched, so a new chat starts in auto
     * (OFF). Persisted with the session like the other generation
     * settings.
     */
    fun setThinkHarder(enabled: Boolean) {
        _state.update { it.copy(generation = it.generation.copy(thinkHarder = enabled)) }
        persistCurrent()
    }

    /** Saves settings as the default preset for new chats. */
    fun saveGenerationPreset(settings: GenerationSettings) {
        container.prefs.generationPresetJson = settings.toJson().toString()
        _state.update { it.copy(generation = settings) }
        persistCurrent()
    }

    // -------------------------------------------------------------- settings

    fun setLanEnabled(enabled: Boolean) {
        if (enabled) container.lanWorker.enable() else container.lanWorker.disable()
    }

    fun clearLoadError() {
        _state.update { it.copy(loadError = null) }
    }

    // -------------------------------------------------------------- internal

    private suspend fun refreshSessions() {
        val metas = container.chatHistory.listMetas()
        val archived = container.chatHistory.listArchivedMetas()
        _state.update { it.copy(sessions = metas, archivedSessions = archived) }
    }

    private suspend fun refreshPals() {
        val pals = container.pals.list()
        _state.update { it.copy(pals = pals) }
    }

    /** Persists the current session (no-op until it has a real user turn). */
    private fun persistCurrent() {
        val s = _state.value
        if (s.temporary) return
        if (s.messages.none { it.role == ChatRoles.USER && !it.isError }) return
        val id = s.currentSessionId ?: return
        val title = if (s.sessionTitle == container.appContext.getString(R.string.chat_new) ||
            s.sessionTitle.isBlank()
        ) {
            ChatHistoryStore.deriveTitle(s.messages)
        } else {
            s.sessionTitle
        }
        val now = System.currentTimeMillis()
        val session = ChatSession(
            id = id,
            title = title,
            createdAtMs = if (s.currentCreatedAtMs > 0) s.currentCreatedAtMs else now,
            updatedAtMs = now,
            pinned = s.currentPinned,
            palId = s.activePal?.id,
            systemPrompt = s.systemPrompt,
            generation = s.generation,
            messages = s.messages,
        )
        viewModelScope.launch {
            container.chatHistory.save(session)
            _state.update { it.copy(sessionTitle = title) }
            refreshSessions()
        }
    }

    companion object {
        private const val STATUS_POLL_MS = 5_000L
        private const val MAX_ATTACHMENTS = 5

        /** Text files larger than this are refused by the picker (see ChatScreen). */
        const val MAX_TEXT_FILE_BYTES = 100_000

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as VibeLocalApp
                ChatViewModel(app.container)
            }
        }
    }
}
