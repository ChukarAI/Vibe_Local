package com.vibelocal.app.core

/**
 * Model makers we have a real, sourced brand icon for (user,
 * 2026-12-12: "search the internet and put their icon next to the
 * model, like this" — maker mark before the name in the chat pill
 * and beside each model in the list).
 *
 * The set is derived from the app's own catalog
 * (MOBILE_CATALOG_ANDROID: LiquidAI LFM, Google Gemma, Qwen,
 * Hugging Face SmolLM, Prism ML Bonsai) plus the common GGUF
 * `general.organization` values for models a user may already have
 * on the device (Meta, Mistral AI, Microsoft, DeepSeek, NVIDIA,
 * IBM). Icon sources + licence notes: THIRD_PARTY_NOTICES.md.
 *
 * Identification is from real metadata only: the GGUF
 * `general.organization` when known, otherwise the well-known
 * model-family prefix in the file/catalog name (LFM is Liquid AI's
 * family, Gemma is Google's, …). Anything else is null — no icon,
 * never an invented or guessed brand.
 */
enum class Maker(val displayName: String) {
    LIQUID_AI("Liquid AI"),
    QWEN("Qwen"),
    GOOGLE("Google"),
    META("Meta"),
    MISTRAL_AI("Mistral AI"),
    MICROSOFT("Microsoft"),
    DEEPSEEK("DeepSeek"),
    NVIDIA("NVIDIA"),
    IBM("IBM"),
    HUGGING_FACE("Hugging Face"),
    PRISM_ML("Prism ML"),
}

/** Maker from a GGUF `general.organization` value, or null. */
fun makerFromOrganization(organization: String?): Maker? {
    val org = organization?.lowercase()?.replace(Regex("[^a-z]"), "") ?: return null
    if (org.isEmpty()) return null
    return when {
        org.contains("liquidai") || org == "liquid" -> Maker.LIQUID_AI
        org.contains("qwen") || org.contains("alibaba") -> Maker.QWEN
        org.contains("google") -> Maker.GOOGLE
        org.contains("meta") -> Maker.META
        org.contains("mistral") -> Maker.MISTRAL_AI
        org.contains("microsoft") -> Maker.MICROSOFT
        org.contains("deepseek") -> Maker.DEEPSEEK
        org.contains("nvidia") -> Maker.NVIDIA
        org.contains("ibm") -> Maker.IBM
        org.contains("huggingface") -> Maker.HUGGING_FACE
        org.contains("prism") -> Maker.PRISM_ML
        else -> null
    }
}

/**
 * Maker from a model/catalog name via its family prefix. Only
 * unambiguous, well-known family→maker pairs; a name that matches
 * none returns null (no icon shown).
 */
fun makerFromModelName(name: String?): Maker? {
    val n = name?.lowercase()?.substringAfterLast('/')?.trim() ?: return null
    return when {
        n.startsWith("lfm") -> Maker.LIQUID_AI
        n.startsWith("qwen") -> Maker.QWEN
        n.startsWith("gemma") -> Maker.GOOGLE
        n.startsWith("llama") -> Maker.META
        n.startsWith("mistral") || n.startsWith("mixtral") ||
            n.startsWith("ministral") || n.startsWith("codestral") -> Maker.MISTRAL_AI
        n.startsWith("phi") -> Maker.MICROSOFT
        n.startsWith("deepseek") -> Maker.DEEPSEEK
        n.startsWith("nemotron") -> Maker.NVIDIA
        n.startsWith("granite") -> Maker.IBM
        n.startsWith("smollm") || n.startsWith("smolvlm") -> Maker.HUGGING_FACE
        n.contains("bonsai") -> Maker.PRISM_ML
        else -> null
    }
}

/** Organization metadata first, family name second, else null. */
fun makerForModel(organization: String?, modelName: String?): Maker? =
    makerFromOrganization(organization) ?: makerFromModelName(modelName)
