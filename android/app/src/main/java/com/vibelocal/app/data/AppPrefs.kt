package com.vibelocal.app.data

import android.content.Context

/** Persistent app settings backed by SharedPreferences. */
class AppPrefs(context: Context) {

    private val sp = context.getSharedPreferences("vibe_local_prefs", Context.MODE_PRIVATE)

    init {
        // One-time migration (2026-12-12): SILVER (grey/silver)
        // became the default Chat theme; the colour is changed
        // from within Customization itself. The old PEACH default was
        // never persisted by the app — `accent_color` is written
        // only by an explicit Customization pick (or the Customization
        // reset) — so a stored value IS an explicit choice and is
        // never overridden here. Only a never-chosen default (no
        // stored value) is filled in as SILVER, exactly once; the
        // getter already defaults to SILVER, so this just makes
        // the default explicit on disk. The flag stops this ever
        // running again.
        if (!sp.getBoolean(KEY_ACCENT_SILVER_MIGRATED, false)) {
            val edit = sp.edit().putBoolean(KEY_ACCENT_SILVER_MIGRATED, true)
            if (sp.getString(KEY_ACCENT_COLOR, null) == null) {
                edit.putString(KEY_ACCENT_COLOR, AccentColor.SILVER.name)
            }
            edit.apply()
        }
    }

    /** Remote Vibe-Link base URL used when the native library is unavailable. */
    var remoteHost: String
        get() = sp.getString(KEY_REMOTE_HOST, DEFAULT_REMOTE_HOST) ?: DEFAULT_REMOTE_HOST
        set(value) = sp.edit().putString(KEY_REMOTE_HOST, value).apply()

    /** Optional X-Vibe-Local-Token for the remote host. */
    var remoteToken: String
        get() = sp.getString(KEY_REMOTE_TOKEN, "") ?: ""
        set(value) = sp.edit().putString(KEY_REMOTE_TOKEN, value).apply()

    /** Token of the LAN server this device currently hosts (null when offline). */
    var lanToken: String?
        get() = sp.getString(KEY_LAN_TOKEN, null)
        set(value) = sp.edit().putString(KEY_LAN_TOKEN, value).apply()

    var idleTimeoutSecs: Int
        get() = sp.getInt(KEY_IDLE_TIMEOUT, DEFAULT_IDLE_TIMEOUT).coerceIn(MIN_IDLE_TIMEOUT, MAX_IDLE_TIMEOUT)
        set(value) = sp.edit().putInt(KEY_IDLE_TIMEOUT, value.coerceIn(MIN_IDLE_TIMEOUT, MAX_IDLE_TIMEOUT)).apply()

    var safTreeUri: String?
        get() = sp.getString(KEY_SAF_TREE, null)
        set(value) = sp.edit().putString(KEY_SAF_TREE, value).apply()

    /**
     * User-picked models folder (SAF tree URI from the folder picker).
     * The picked folder IS the models folder — models live directly in
     * it, not in a "models" subfolder. Null = no custom folder; the
     * resolution in DataDirManager.modelsFolderInfo() decides instead.
     * Kept even when the drive is unplugged so replugging restores it.
     */
    var modelsFolderUri: String?
        get() = sp.getString(KEY_MODELS_FOLDER_URI, null)
        set(value) = sp.edit().putString(KEY_MODELS_FOLDER_URI, value).apply()

    var stripThink: Boolean
        get() = sp.getBoolean(KEY_STRIP_THINK, true)
        set(value) = sp.edit().putBoolean(KEY_STRIP_THINK, value).apply()

    /** Vibe Grid coordinator URL (the fleet brain, default port 7900). */
    var gridCoordinator: String
        get() = sp.getString(KEY_GRID_COORDINATOR, DEFAULT_GRID_COORDINATOR) ?: DEFAULT_GRID_COORDINATOR
        set(value) = sp.edit().putString(KEY_GRID_COORDINATOR, value).apply()

    /** Vibe Grid fleet secret (X-Compost-Key). */
    var gridKey: String
        get() = sp.getString(KEY_GRID_KEY, "") ?: ""
        set(value) = sp.edit().putString(KEY_GRID_KEY, value).apply()

    /** Local worker concurrency for the grid agent. */
    var gridWorkers: Int
        get() = sp.getInt(KEY_GRID_WORKERS, 2).coerceIn(1, 16)
        set(value) = sp.edit().putInt(KEY_GRID_WORKERS, value.coerceIn(1, 16)).apply()

    /** Hugging Face access token (optional; unlocks gated models in search). */
    var hfToken: String
        get() = sp.getString(KEY_HF_TOKEN, "") ?: ""
        set(value) = sp.edit().putString(KEY_HF_TOKEN, value.trim()).apply()

    /** Default GPU layers for a fresh model load (0 = CPU only). */
    var defaultNgl: Int
        get() = sp.getInt(KEY_DEFAULT_NGL, 0).coerceIn(0, 999)
        set(value) = sp.edit().putInt(KEY_DEFAULT_NGL, value.coerceIn(0, 999)).apply()

    /** Default context length for a fresh model load. */
    var defaultCtx: Int
        get() = sp.getInt(KEY_DEFAULT_CTX, DEFAULT_CTX).coerceIn(512, 131072)
        set(value) = sp.edit().putInt(KEY_DEFAULT_CTX, value.coerceIn(512, 131072)).apply()

    /** Default backend override for a fresh model load (blank = engine default). */
    var defaultBackendOverride: String
        get() = sp.getString(KEY_DEFAULT_BACKEND, "") ?: ""
        set(value) = sp.edit().putString(KEY_DEFAULT_BACKEND, value).apply()

    /** Default vision projector path, null = none. */
    var defaultMmprojPath: String?
        get() = sp.getString(KEY_DEFAULT_MMPROJ, null)?.takeIf { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_DEFAULT_MMPROJ, value).apply()

    /** Default embedding mode for a fresh model load. */
    var defaultEmbedding: Boolean
        get() = sp.getBoolean(KEY_DEFAULT_EMBEDDING, false)
        set(value) = sp.edit().putBoolean(KEY_DEFAULT_EMBEDDING, value).apply()

    /** Snapdragon Hexagon NPU use: on when detected (default), off
     * forces CPU. No Hexagon (e.g. MediaTek) = CPU either way. */
    var npuEnabled: Boolean
        get() = sp.getBoolean(KEY_NPU_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_NPU_ENABLED, value).apply()

    /** Show the live RAM chip in the chat header. */
    var showMemoryUsage: Boolean
        get() = sp.getBoolean(KEY_SHOW_MEMORY_USAGE, false)
        set(value) = sp.edit().putBoolean(KEY_SHOW_MEMORY_USAGE, value).apply()

    /** Draft (speculative decoding) model path, null = none. */
    var draftModelPath: String?
        get() = sp.getString(KEY_DRAFT_MODEL, null)?.takeIf { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_DRAFT_MODEL, value).apply()

    /** Default generation settings (JSON), null = engine defaults. */
    var generationPresetJson: String?
        get() = sp.getString(KEY_GENERATION_PRESET, null)
        set(value) = sp.edit().putString(KEY_GENERATION_PRESET, value).apply()

    /** First-run welcome shown once (null = not completed). */
    var onboardingDone: Boolean
        get() = sp.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = sp.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Onboarding step the user reached ("WELCOME" / "MODEL"): a process
     * kill mid-onboarding resumes at the model step instead of
     * restarting at Welcome (the reference persists its onboarding
     * state the same way). Reset when onboarding completes. */
    var onboardingStep: String
        get() = sp.getString(KEY_ONBOARDING_STEP, "WELCOME")?.takeIf { it == "MODEL" } ?: "WELCOME"
        set(value) = sp.edit().putString(KEY_ONBOARDING_STEP, value.takeIf { it == "MODEL" } ?: "WELCOME").apply()

    /** Light/dark theme. AUTO (the default) follows the OS — the
     * reference's default. Switched in Settings → Customization; the
     * preference is read by MainActivity + VibeLocalTheme, and the
     * activity is recreated when it changes. */
    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString(KEY_THEME_MODE, null) ?: "AUTO") }
            .getOrDefault(ThemeMode.AUTO)
        set(value) = sp.edit().putString(KEY_THEME_MODE, value.name).apply()

    /** App accent colour (Settings → Customization).
     * SILVER is the default theme (2026-12-12), changed from
     * within Customization; the one-time migration in `init` fills
     * in SILVER only when no colour was ever explicitly chosen.
     * Drives the app accent (`primary`) and the user chat bubble
     * (`primaryContainer`); the yellow-bird logo and brand marks
     * stay as they are. A stored name from the retired saturated
     * set fails `valueOf` and falls back to SILVER. */
    var accentColor: AccentColor
        get() = runCatching { AccentColor.valueOf(sp.getString(KEY_ACCENT_COLOR, null) ?: "SILVER") }
            .getOrDefault(AccentColor.SILVER)
        set(value) = sp.edit().putString(KEY_ACCENT_COLOR, value.name).apply()

    /** Temperature display unit (Settings → Customization). Celsius is
     * the default — the strip shows the bare number ("30" means
     * Celsius); the System Monitor screen shows the value with its
     * unit symbol. */
    var temperatureUnit: TemperatureUnit
        get() = runCatching { TemperatureUnit.valueOf(sp.getString(KEY_TEMPERATURE_UNIT, null) ?: "CELSIUS") }
            .getOrDefault(TemperatureUnit.CELSIUS)
        set(value) = sp.edit().putString(KEY_TEMPERATURE_UNIT, value.name).apply()

    /** Image attachments in chat (Settings → Attachments). The composer
     * hides its attach button while this is off. */
    var attachmentsEnabled: Boolean
        get() = sp.getBoolean(KEY_ATTACHMENTS_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_ATTACHMENTS_ENABLED, value).apply()

    /**
     * Path of the selected local voice model (a Piper .onnx in the
     * models folder's `voice/` subfolder), null = none selected. The
     * local Piper engine is not wired yet (see VoiceReader), so the
     * selection is stored for it and playback today uses the Android
     * system voice instead.
     */
    var activeVoiceModelPath: String?
        get() = sp.getString(KEY_VOICE_MODEL, null)?.takeIf { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_VOICE_MODEL, value).apply()

    /** Read each assistant reply aloud automatically when it arrives. */
    var voiceAutoRead: Boolean
        get() = sp.getBoolean(KEY_VOICE_AUTO_READ, false)
        set(value) = sp.edit().putBoolean(KEY_VOICE_AUTO_READ, value).apply()

    /**
     * Path of the selected local speech-to-text model (a Whisper GGML
     * `.bin` in the models folder's `voice/stt/` subfolder), null =
     * none selected. The local whisper.cpp engine is not wired yet
     * (see the Voice page), so the selection is stored for it and
     * the mic meanwhile uses the system speech recogniser.
     */
    var activeSttModelPath: String?
        get() = sp.getString(KEY_STT_MODEL, null)?.takeIf { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_STT_MODEL, value).apply()

    /**
     * Online (system/Google) speech recognition for the mic
     * (Settings -> Voice). ON by default — the current behaviour:
     * the Android system recogniser transcribes, which means
     * Google's service when the phone is online. OFF = local
     * models only: the mic must use the selected local STT model
     * (`voice/stt/`) and must NEVER silently fall back to the
     * online recogniser (privacy). Until the local whisper
     * engine lands, OFF means the mic honestly reports that
     * instead of transcribing.
     */
    var onlineSpeechRecognition: Boolean
        get() = sp.getBoolean(KEY_ONLINE_SPEECH_RECOGNITION, true)
        set(value) = sp.edit().putBoolean(KEY_ONLINE_SPEECH_RECOGNITION, value).apply()

    /**
     * Temperature warning in chat (the red thermometer under the ⋯
     * button): ON by default. Warns at 40 °C, before the native
     * governor throttles at 42 °C and pauses at 45 °C; it never
     * blocks sending. Off hides the icon entirely.
     */
    var tempWarningEnabled: Boolean
        get() = sp.getBoolean(KEY_TEMP_WARNING, true)
        set(value) = sp.edit().putBoolean(KEY_TEMP_WARNING, value).apply()

    /**
     * Size of the assistant avatar next to assistant messages
     * (Settings → Customization). HIDDEN removes it entirely.
     */
    var avatarSize: AvatarSize
        get() = runCatching {
            AvatarSize.valueOf(sp.getString(KEY_AVATAR_SIZE, null) ?: AvatarSize.MEDIUM.name)
        }.getOrDefault(AvatarSize.MEDIUM)
        set(value) = sp.edit().putString(KEY_AVATAR_SIZE, value.name).apply()

    /**
     * Chat font size in sp (Settings → Customization, stepped slider).
     * The body text size; the greeting, headers, code and composer
     * input scale by the same factor.
     */
    var chatFontSizeSp: Float
        get() {
            // One-time migration (2026-12-12 size+weight round): the
            // slider stops moved down (13/14.5/16/18/20 ->
            // 12/13.5/14.5/16/18). A stored old stop maps to the
            // SAME position on the new scale, so a user who never
            // touched the slider (or left it at M) gets the new
            // smaller base instead of silently keeping 16 sp. The
            // flag makes it run once — 16 sp is also the new L stop
            // and must not be remapped on later reads.
            if (!sp.getBoolean(KEY_CHAT_FONT_SIZE_V2, false)) {
                // No stored value = never touched the slider: the
                // new MEDIUM, NOT a remap of it (14.5 was the old S
                // stop and would otherwise drop to 13.5).
                val stored = if (sp.contains(KEY_CHAT_FONT_SIZE_SP)) {
                    sp.getFloat(KEY_CHAT_FONT_SIZE_SP, ChatFontSize.MEDIUM.bodySp)
                } else {
                    null
                }
                val migrated = when (stored) {
                    null -> ChatFontSize.MEDIUM.bodySp
                    13f -> 12f
                    14.5f -> 13.5f
                    16f -> 14.5f
                    18f -> 16f
                    20f -> 18f
                    else -> stored
                }
                sp.edit()
                    .putFloat(KEY_CHAT_FONT_SIZE_SP, migrated)
                    .putBoolean(KEY_CHAT_FONT_SIZE_V2, true)
                    .apply()
                return migrated
            }
            return sp.getFloat(KEY_CHAT_FONT_SIZE_SP, ChatFontSize.MEDIUM.bodySp)
        }
        set(value) = sp.edit().putFloat(KEY_CHAT_FONT_SIZE_SP, value).apply()

    // ------------------------------------------------------------ reactions
    // Settings → Customization → Reactions. All variants are display-only:
    // the stored reaction and the model's note always use the BASE
    // emoji (see core/Reactions.kt) — a tone or heart colour never
    // reaches storage or the model.

    /** Double-tap an assistant message to like it (default ON). */
    var doubleTapLikeEnabled: Boolean
        get() = sp.getBoolean(KEY_DOUBLE_TAP_LIKE, true)
        set(value) = sp.edit().putBoolean(KEY_DOUBLE_TAP_LIKE, value).apply()

    /** The emoji a double-tap attaches (default ❤️; one of the 7 fixed). */
    var doubleTapEmoji: String
        get() = sp.getString(KEY_DOUBLE_TAP_EMOJI, "❤️")
            ?.takeIf { it in com.vibelocal.app.core.QUICK_REACTIONS } ?: "❤️"
        set(value) = sp.edit().putString(
            KEY_DOUBLE_TAP_EMOJI,
            value.takeIf { it in com.vibelocal.app.core.QUICK_REACTIONS } ?: "❤️",
        ).apply()

    /** Skin tone for hand emoji (👍 👏 💪 🤝 👋 🤘): 0 = none, 1..5 =
     * light..dark (U+1F3FB..U+1F3FF). Display only. */
    var reactionSkinTone: Int
        get() = sp.getInt(KEY_REACTION_SKIN_TONE, 0).coerceIn(0, 5)
        set(value) = sp.edit().putInt(KEY_REACTION_SKIN_TONE, value.coerceIn(0, 5)).apply()

    /** Heart colour for ❤️ (one of the HEART_COLOURS). Display only. */
    var reactionHeartColour: String
        get() = sp.getString(KEY_REACTION_HEART_COLOUR, "❤️")
            ?.takeIf { it in com.vibelocal.app.core.HEART_COLOURS } ?: "❤️"
        set(value) = sp.edit().putString(
            KEY_REACTION_HEART_COLOUR,
            value.takeIf { it in com.vibelocal.app.core.HEART_COLOURS } ?: "❤️",
        ).apply()

    /** Quick-row order: false = automatic by usage/recency (default),
     * true = the user's manual order. */
    var reactionOrderManual: Boolean
        get() = sp.getBoolean(KEY_REACTION_ORDER_MANUAL, false)
        set(value) = sp.edit().putBoolean(KEY_REACTION_ORDER_MANUAL, value).apply()

    /** Manual quick-row order, comma-joined base emoji (see
     * [com.vibelocal.app.core.encodeManualOrder]). Empty = fixed order. */
    var reactionManualOrder: String
        get() = sp.getString(KEY_REACTION_MANUAL_ORDER, "") ?: ""
        set(value) = sp.edit().putString(KEY_REACTION_MANUAL_ORDER, value).apply()

    /** Per-emoji usage counts + recency (see
     * [com.vibelocal.app.core.encodeReactionUsage]). Empty = no usage yet. */
    var reactionUsage: String
        get() = sp.getString(KEY_REACTION_USAGE, "") ?: ""
        set(value) = sp.edit().putString(KEY_REACTION_USAGE, value).apply()

    /**
     * AI reactions (the model may end a reply with a trailing
     * `[react:<emoji>]` marker, parsed and shown on the user's
     * message). Default OFF: a trailing exact-format marker is a
     * hard instruction-following task for a 1–2B local model and it
     * was not verified against a live small model in the round that
     * added it — the parser is fail-closed (missing/malformed =
     * no reaction), but the invite stays off until a live probe on
     * the real on-device model shows the marker arriving
     * well-formed. See core/Reactions.kt (AI_REACTION_INVITE).
     */
    var aiReactionsEnabled: Boolean
        get() = sp.getBoolean(KEY_AI_REACTIONS, false)
        set(value) = sp.edit().putBoolean(KEY_AI_REACTIONS, value).apply()

    /** HTTPS proxy URL (Settings → HTTPS proxy). Stored only: the
     * download and Hub clients connect directly today, so the stored
     * value is not used yet — the screen says so instead of pretending
     * traffic goes through it. */
    var proxyUrl: String
        get() = sp.getString(KEY_PROXY_URL, "") ?: ""
        set(value) = sp.edit().putString(KEY_PROXY_URL, value.trim()).apply()

    /**
     * Preload the last used model on startup (Settings → General).
     * Off by default, so the app opens fast (the reference's General
     * page carries the same switch with the same default).
     */
    var preloadLastModel: Boolean
        get() = sp.getBoolean(KEY_PRELOAD_LAST_MODEL, false)
        set(value) = sp.edit().putBoolean(KEY_PRELOAD_LAST_MODEL, value).apply()

    /** Path of the model that loaded most recently; null = none yet.
     * Written on every successful load, read only by the preload. */
    var lastLoadedModelPath: String?
        get() = sp.getString(KEY_LAST_LOADED_MODEL, null)?.takeIf { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_LAST_LOADED_MODEL, value).apply()

    /** Clears every stored preference back to its default. Model files,
     * chats, assistants and downloads are untouched. */
    fun resetToDefaults() {
        sp.edit().clear().apply()
    }

    // ------------------------------------------- advanced load defaults
    // All nullable: null means "do not pass the flag" (llama-server
    // default). Integers use -1 as the stored sentinel for null.

    /** Prompt batch size for a fresh model load (1..4096). */
    var defaultNBatch: Int?
        get() = sp.getInt(KEY_DEFAULT_N_BATCH, -1).takeIf { it in 1..4096 }
        set(value) = sp.edit().putInt(KEY_DEFAULT_N_BATCH, value?.coerceIn(1, 4096) ?: -1).apply()

    /** Physical (micro) batch size for a fresh model load (1..4096). */
    var defaultNUbatch: Int?
        get() = sp.getInt(KEY_DEFAULT_N_UBATCH, -1).takeIf { it in 1..4096 }
        set(value) = sp.edit().putInt(KEY_DEFAULT_N_UBATCH, value?.coerceIn(1, 4096) ?: -1).apply()

    /** CPU threads for a fresh model load (1..256). */
    var defaultNThreads: Int?
        get() = sp.getInt(KEY_DEFAULT_N_THREADS, -1).takeIf { it in 1..256 }
        set(value) = sp.edit().putInt(KEY_DEFAULT_N_THREADS, value?.coerceIn(1, 256) ?: -1).apply()

    /** Lock the model in RAM ("on" / "off", null = server default). */
    var defaultMlock: String?
        get() = sp.getString(KEY_DEFAULT_MLOCK, null)?.takeIf { it == "on" || it == "off" }
        set(value) = sp.edit().putString(KEY_DEFAULT_MLOCK, value?.takeIf { it == "on" || it == "off" }).apply()

    /** Memory-map the model file ("on" / "off", null = server default). */
    var defaultMmap: String?
        get() = sp.getString(KEY_DEFAULT_MMAP, null)?.takeIf { it == "on" || it == "off" }
        set(value) = sp.edit().putString(KEY_DEFAULT_MMAP, value?.takeIf { it == "on" || it == "off" }).apply()

    /** Flash attention ("auto" / "on" / "off", null = server default). */
    var defaultFlashAttn: String?
        get() = sp.getString(KEY_DEFAULT_FLASH_ATTN, null)?.takeIf { it in FLASH_ATTN_MODES }
        set(value) = sp.edit().putString(KEY_DEFAULT_FLASH_ATTN, value?.takeIf { it in FLASH_ATTN_MODES }).apply()

    /** KV cache type for keys ("f32" / "f16" / "bf16" / "q8_0" / "q4_0" / "q4_1" / "iq4_nl", null = server default). */
    var defaultCacheTypeK: String?
        get() = sp.getString(KEY_DEFAULT_CACHE_K, null)?.takeIf { it in CACHE_TYPES }
        set(value) = sp.edit().putString(KEY_DEFAULT_CACHE_K, value?.takeIf { it in CACHE_TYPES }).apply()

    /** KV cache type for values (same values as [defaultCacheTypeK]). */
    var defaultCacheTypeV: String?
        get() = sp.getString(KEY_DEFAULT_CACHE_V, null)?.takeIf { it in CACHE_TYPES }
        set(value) = sp.edit().putString(KEY_DEFAULT_CACHE_V, value?.takeIf { it in CACHE_TYPES }).apply()

    companion object {
        const val DEFAULT_REMOTE_HOST = "http://127.0.0.1:20129"
        const val DEFAULT_IDLE_TIMEOUT = 300
        const val MIN_IDLE_TIMEOUT = 60
        const val MAX_IDLE_TIMEOUT = 1800
        const val DEFAULT_GRID_COORDINATOR = "http://127.0.0.1:7900"
        const val DEFAULT_CTX = 4096

        private const val KEY_REMOTE_HOST = "remote_host"
        private const val KEY_REMOTE_TOKEN = "remote_token"
        private const val KEY_LAN_TOKEN = "lan_token"
        private const val KEY_IDLE_TIMEOUT = "idle_timeout_secs"
        private const val KEY_SAF_TREE = "saf_tree_uri"
        private const val KEY_MODELS_FOLDER_URI = "models_folder_uri"
        private const val KEY_STRIP_THINK = "strip_think"
        private const val KEY_GRID_COORDINATOR = "grid_coordinator"
        private const val KEY_GRID_KEY = "grid_key"
        private const val KEY_GRID_WORKERS = "grid_workers"
        private const val KEY_HF_TOKEN = "hf_token"
        private const val KEY_DEFAULT_NGL = "default_ngl"
        private const val KEY_DEFAULT_CTX = "default_ctx"
        private const val KEY_DEFAULT_BACKEND = "default_backend_override"
        private const val KEY_DEFAULT_MMPROJ = "default_mmproj_path"
        private const val KEY_DEFAULT_EMBEDDING = "default_embedding"
        private const val KEY_SHOW_MEMORY_USAGE = "show_memory_usage"
        private const val KEY_NPU_ENABLED = "npu_enabled"
        private const val KEY_DRAFT_MODEL = "draft_model_path"
        private const val KEY_GENERATION_PRESET = "generation_preset_json"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_ONBOARDING_STEP = "onboarding_step"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACCENT_COLOR = "accent_color"
        private const val KEY_ACCENT_SILVER_MIGRATED = "accent_silver_migrated"
        private const val KEY_TEMPERATURE_UNIT = "temperature_unit"
        private const val KEY_ATTACHMENTS_ENABLED = "attachments_enabled"
        private const val KEY_VOICE_MODEL = "voice_model_path"
        private const val KEY_VOICE_AUTO_READ = "voice_auto_read"
        private const val KEY_STT_MODEL = "stt_model_path"
        private const val KEY_ONLINE_SPEECH_RECOGNITION = "online_speech_recognition"
        private const val KEY_TEMP_WARNING = "temp_warning_enabled"
        private const val KEY_AVATAR_SIZE = "avatar_size"
        private const val KEY_CHAT_FONT_SIZE_SP = "chat_font_size_sp"
        private const val KEY_CHAT_FONT_SIZE_V2 = "chat_font_size_v2"
        private const val KEY_DOUBLE_TAP_LIKE = "double_tap_like_enabled"
        private const val KEY_DOUBLE_TAP_EMOJI = "double_tap_emoji"
        private const val KEY_REACTION_SKIN_TONE = "reaction_skin_tone"
        private const val KEY_REACTION_HEART_COLOUR = "reaction_heart_colour"
        private const val KEY_REACTION_ORDER_MANUAL = "reaction_order_manual"
        private const val KEY_REACTION_MANUAL_ORDER = "reaction_manual_order"
        private const val KEY_REACTION_USAGE = "reaction_usage"
        private const val KEY_AI_REACTIONS = "ai_reactions_enabled"
        private const val KEY_PROXY_URL = "proxy_url"
        private const val KEY_PRELOAD_LAST_MODEL = "preload_last_model"
        private const val KEY_LAST_LOADED_MODEL = "last_loaded_model"
        private const val KEY_DEFAULT_N_BATCH = "default_n_batch"
        private const val KEY_DEFAULT_N_UBATCH = "default_n_ubatch"
        private const val KEY_DEFAULT_N_THREADS = "default_n_threads"
        private const val KEY_DEFAULT_MLOCK = "default_mlock"
        private const val KEY_DEFAULT_MMAP = "default_mmap"
        private const val KEY_DEFAULT_FLASH_ATTN = "default_flash_attn"
        private const val KEY_DEFAULT_CACHE_K = "default_cache_type_k"
        private const val KEY_DEFAULT_CACHE_V = "default_cache_type_v"

        /** Flash-attention modes the engine accepts. */
        val FLASH_ATTN_MODES = listOf("auto", "on", "off")

        /** KV cache types the engine accepts. */
        val CACHE_TYPES = listOf("f32", "f16", "bf16", "q8_0", "q4_0", "q4_1", "iq4_nl")
    }
}