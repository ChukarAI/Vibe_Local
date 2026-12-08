package com.vibelocal.app.ui.onboarding

import com.vibelocal.app.core.ModelCandidate

/**
 * The reference's published mobile model catalog (Wave B2 resolution
 * of parity spec §8 Q1). Source: `models/mobile.json` in the
 * reference's upstream conf repo, HEAD `b3830c6`, fetched 2026-12-08:
 * 25 entries, 17 Android (all engine `llama`). The "13-model" figure
 * in older research matches no current source and is not used.
 *
 * CAVEAT: the reference's main clone contains NO loader for
 * `mobile.json` — the released app falls back to a legacy catalog —
 * so which list the Play Store Hub actually shows is still
 * unverified on a real phone. Present these as the reference's
 * published mobile catalog, not as device-verified. The onboarding
 * step uses this list (plus the real device's free RAM for the fit
 * check); it does NOT use the engine's own Scan & Match recommender,
 * which tiers by the phone's RAM bucket and offers any registry model
 * that fits comfortably — onboarding offers only the three small
 * defaults below as a first model.
 *
 * `isOnboarding` flags the three first-run defaults: LFM 2 (700M),
 * Gemma 3 (1B), Qwen 3.5 (0.8B).
 */
data class MobileCatalogEntry(
    /** "<hf-repo>/<file.gguf>" — the download id. */
    val id: String,
    val name: String,
    /** What it is good for, verbatim from the catalog. */
    val description: String,
    val sizeBytes: Long,
    /** "<hf-repo>/<mmproj-file.gguf>", null when text-only. */
    val mmprojId: String?,
    val mmprojSizeBytes: Long?,
    val forceCpu: Boolean,
    val supportsThinking: Boolean,
    val badges: List<String>,
    val isOnboarding: Boolean,
) {
    val repo: String get() = id.substringBefore("/")
    val filename: String get() = id.substringAfter("/")
    val mmprojFilename: String? get() = mmprojId?.substringAfter("/")
    /** Total bytes to fetch (model + mmproj when present). */
    val totalSizeBytes: Long get() = sizeBytes + (mmprojSizeBytes ?: 0L)
    /**
     * False only for the MTP entry: multi-token-prediction draft
     * weights are not a standalone chat model, so onboarding never
     * offers them as a first model (they stay in the catalog list).
     */
    val standalone: Boolean get() = !id.contains("-MTP-")

    /**
     * A [ModelCandidate] for the existing [DownloadController]: the
     * download URL is the Hugging Face resolve URL for the file.
     * Parameter counts are not in the catalog, so they are 0.0 —
     * onboarding shows size + RAM need, never a param count. The size
     * IS the catalog's measured file size, so [ModelCandidate.sizeSource]
     * is "measured" and the mmproj/badges/forceCpu ride along (Wave G).
     */
    fun toCandidate(): ModelCandidate {
        // Quant tag parsed from the filename (Q4_K_M, Q4_0, Q1_0,
        // Q2_0_g64, UD-Q2_K_XL, …); the catalog carries no quant field.
        val quant = Regex("(UD-Q2_K_XL|Q2_0_g64|Q\\d+_K_M|Q\\d+_K_S|Q\\d+_0|Q1_0)")
            .find(filename)?.value ?: "unknown"
        return ModelCandidate(
            modelId = name,
            hfRepo = repo,
            filename = filename,
            quant = quant,
            family = "dense",
            totalParamsB = 0.0,
            activeParamsB = 0.0,
            sizeBytes = sizeBytes,
            downloadUrl = "https://huggingface.co/$id/resolve/main/$filename",
            estRamMb = sizeBytes / (1024 * 1024) + 512,
            fit = "ram",
            ngl = 0,
            reasons = listOf(description),
            estSpeedupVsDense7b = 0.0,
            sizeSource = "measured",
            mmprojFilename = mmprojFilename,
            mmprojSizeBytes = mmprojSizeBytes ?: 0L,
            badges = badges,
            forceCpu = forceCpu,
        )
    }

    /** Same as [toCandidate], for the vision projector file. */
    fun toMmprojCandidate(): ModelCandidate? {
        val mmprojFile = mmprojFilename ?: return null
        val mmprojRepo = mmprojId!!.substringBefore("/")
        return ModelCandidate(
            modelId = "$name (mmproj)",
            hfRepo = mmprojRepo,
            filename = mmprojFile,
            quant = "mmproj",
            family = "dense",
            totalParamsB = 0.0,
            activeParamsB = 0.0,
            sizeBytes = mmprojSizeBytes ?: 0L,
            downloadUrl = "https://huggingface.co/$mmprojId/resolve/main/$mmprojFile",
            estRamMb = 0,
            fit = "ram",
            ngl = 0,
            reasons = emptyList(),
            estSpeedupVsDense7b = 0.0,
        )
    }
}

/** Android entries of the published mobile catalog, in file order. */
val MOBILE_CATALOG_ANDROID: List<MobileCatalogEntry> = listOf(
    MobileCatalogEntry(
        id = "LiquidAI/LFM2.5-VL-3B-GGUF/LFM2.5-VL-3B-Q4_0.gguf",
        name = "LFM2.5-VL-3B",
        description = "A lightweight vision-language model that reads screens, documents and the physical world",
        sizeBytes = 1593894112L,
        mmprojId = "LiquidAI/LFM2.5-VL-3B-GGUF/mmproj-LFM2.5-VL-3B-Q8_0.gguf",
        mmprojSizeBytes = 583109120L,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("vision", "fast"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "LiquidAI/LFM2.5-2.6B-GGUF/LFM2.5-2.6B-Q4_K_M.gguf",
        name = "LFM2.5-2.6B",
        description = "On-device agentic model: plans, calls tools, handles multi-step tasks on your phone.",
        sizeBytes = 1674454848L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("thinking", "agentic"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "LiquidAI/LFM2.5-VL-1.6B-GGUF/LFM2.5-VL-1.6B-Q4_0.gguf",
        name = "LFM 2.5 VL (1.6B)",
        description = "An updated vision-language model with enhanced multilingual vision understanding.",
        sizeBytes = 695752480L,
        mmprojId = "LiquidAI/LFM2.5-VL-1.6B-GGUF/mmproj-LFM2.5-VL-1.6b-Q8_0.gguf",
        mmprojSizeBytes = 583109888L,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("vision"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "LiquidAI/LFM2.5-1.2B-Thinking-GGUF/LFM2.5-1.2B-Thinking-Q4_K_M.gguf",
        name = "LFM 2.5 Thinking (1.2B)",
        description = "A reasoning model optimized for math, programming, and complex problem-solving.",
        sizeBytes = 730895360L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("thinking"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "LiquidAI/LFM2-700M-GGUF/LFM2-700M-Q4_K_M.gguf",
        name = "LFM 2 (700M)",
        description = "Hybrid model for fast everyday chat and lightweight tasks. Onboarding default.",
        sizeBytes = 468624320L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("fast", "everyday"),
        isOnboarding = true,
    ),
    MobileCatalogEntry(
        id = "unsloth/gemma-4-E2B-it-GGUF/gemma-4-E2B-it-Q4_K_M.gguf",
        name = "Gemma 4 E2B IT",
        description = "A smaller, faster Gemma 4. Same multimodal abilities — text, photos, audio.",
        sizeBytes = 3106736256L,
        mmprojId = "unsloth/gemma-4-E2B-it-GGUF/mmproj-F16.gguf",
        mmprojSizeBytes = 985654080L,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("vision", "fast", "thinking"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "unsloth/gemma-4-E4B-it-qat-mobile-GGUF/gemma-4-E4B-it-qat-UD-Q2_K_XL.gguf",
        name = "Gemma 4 E4B IT (QAT)",
        description = "The most powerful on-device Gemma 4. Quantization-aware, mobile-tuned build with multimodal vision.",
        sizeBytes = 3219530176L,
        mmprojId = "unsloth/gemma-4-E4B-it-qat-mobile-GGUF/mmproj-F16.gguf",
        mmprojSizeBytes = 990372672L,
        forceCpu = true,
        supportsThinking = true,
        badges = listOf("vision", "thinking"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "unsloth/gemma-4-E2B-it-qat-mobile-GGUF/gemma-4-E2B-it-qat-UD-Q2_K_XL.gguf",
        name = "Gemma 4 E2B IT (QAT)",
        description = "A smaller, faster Gemma 4. Quantization-aware, mobile-tuned build with multimodal vision.",
        sizeBytes = 2186184768L,
        mmprojId = "unsloth/gemma-4-E2B-it-qat-mobile-GGUF/mmproj-F16.gguf",
        mmprojSizeBytes = 985654080L,
        forceCpu = true,
        supportsThinking = true,
        badges = listOf("vision", "fast", "thinking"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "ggml-org/gemma-3-1b-it-GGUF/gemma-3-1b-it-Q4_K_M.gguf",
        name = "Gemma 3 (1B)",
        description = "A fast model with improved memory consumption. Optimized for basic dialogue tasks. Onboarding default.",
        sizeBytes = 806058240L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("fast", "everyday"),
        isOnboarding = true,
    ),
    MobileCatalogEntry(
        id = "unsloth/Qwen3.5-4B-GGUF/Qwen3.5-4B-Q4_K_M.gguf",
        name = "Qwen 3.5 (4B)",
        description = "Powerful hybrid reasoning with vision. Best Qwen for demanding tasks.",
        sizeBytes = 2740937888L,
        mmprojId = "unsloth/Qwen3.5-4B-GGUF/mmproj-F16.gguf",
        mmprojSizeBytes = 672423616L,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("thinking", "vision"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "unsloth/Qwen3.5-2B-GGUF/Qwen3.5-2B-Q4_K_M.gguf",
        name = "Qwen 3.5 (2B)",
        description = "Lightweight model with strong vision and hybrid reasoning. Great for general-purpose conversation.",
        sizeBytes = 1280835840L,
        mmprojId = "unsloth/Qwen3.5-2B-GGUF/mmproj-F16.gguf",
        mmprojSizeBytes = 668227264L,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("thinking", "vision"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "unsloth/Qwen3.5-0.8B-GGUF/Qwen3.5-0.8B-Q4_K_M.gguf",
        name = "Qwen 3.5 (0.8B)",
        description = "Small model with good vision and hybrid reasoning. Great for simple conversation and fast answers.",
        sizeBytes = 532517120L,
        mmprojId = "unsloth/Qwen3.5-0.8B-GGUF/mmproj-F16.gguf",
        mmprojSizeBytes = 204987232L,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("thinking", "vision"),
        isOnboarding = true,
    ),
    MobileCatalogEntry(
        id = "ggml-org/SmolLM3-3B-GGUF/SmolLM3-Q4_K_M.gguf",
        name = "SmolLM 3 (3B)",
        description = "Great for complex reasoning, long conversations, and use in English, French, Spanish, German, Italian, and Portuguese.",
        sizeBytes = 1915305312L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("thinking", "multilingual"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "prism-ml/Ternary-Bonsai-8B-gguf/Ternary-Bonsai-8B-Q2_0_g64.gguf",
        name = "Ternary Bonsai (8B)",
        description = "Ternary-weight 8B model. Compact 8B-class reasoning at a fraction of the memory.",
        sizeBytes = 2310125920L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("efficient"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "prism-ml/Bonsai-8B-gguf/Bonsai-8B-Q1_0.gguf",
        name = "Bonsai (8B)",
        description = "1-bit quantized 8B model. Extremely lightweight for an 8B-class network.",
        sizeBytes = 1158654496L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("fast", "everyday"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "prism-ml/Bonsai-27B-gguf/Bonsai-27B-Q1_0.gguf",
        name = "Bonsai (27B)",
        description = "1-bit quantized 27B model with vision. Full 27B-class reasoning in under 4 GB.",
        sizeBytes = 3803452480L,
        mmprojId = "prism-ml/Bonsai-27B-gguf/Bonsai-27B-mmproj-Q8_0.gguf",
        mmprojSizeBytes = 629246880L,
        forceCpu = false,
        supportsThinking = true,
        badges = listOf("vision", "thinking", "efficient"),
        isOnboarding = false,
    ),
    MobileCatalogEntry(
        id = "prithivMLmods/Qwen3.5-0.8B-MTP-GGUF/Qwen3.5-0.8B.Q4_K_M.gguf",
        name = "Qwen 3.5 (0.8B) · MTP",
        description = "Text-only GGUF with embedded MTP draft layers. Optional MTP is off by default; speed depends on the device and prompt.",
        sizeBytes = 541903680L,
        mmprojId = null,
        mmprojSizeBytes = null,
        forceCpu = false,
        supportsThinking = false,
        badges = listOf("MTP", "Q4_K_M"),
        isOnboarding = false,
    ),
)
