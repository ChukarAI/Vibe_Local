package com.vibelocal.app.core

/**
 * Short display names for model files, parsed from the filename alone.
 *
 * Rule: the stem (filename without `.gguf`) is scanned for the first
 * size token (`1.7B`, `8B`, `8x7B`, `0.5B` — a number with an optional
 * decimal, an optional `Nx` MoE factor, and a `B`/`M` suffix) or quant
 * token (`Q4_K_M`, `Q8_0`, `IQ4_XS`, `BF16`, … — the same tag list the
 * engine's `quant_from_filename` uses). The short name is everything
 * before the earliest such token, with trailing separators trimmed:
 *
 *   `LFM3-1.7B-Q4_K_M.gguf`        -> short `LFM3`, size `1.7B`, quant `Q4_K_M`
 *   `Qwen3-8B-Q4_K_M.gguf`         -> short `Qwen3`, size `8B`, quant `Q4_K_M`
 *   `llama-3.2-1b-instruct-q4_k_m` -> short `llama-3.2`, size `1B`, quant `Q4_K_M`
 *   `model.gguf`                   -> short `model`, no size, no quant
 *
 * A filename with no size or quant token shows its bare stem — the
 * name is never invented, and a token at position 0 (e.g. a file
 * named just `Q4_K_M.gguf`) falls back to the whole stem rather than
 * an empty short name. Matching is case-insensitive; size and quant
 * are normalised to upper case for display.
 *
 * Pure Kotlin, no Android dependency, so the standalone kotlin-check
 * covers it.
 */
data class ModelDisplayName(
    val short: String,
    val size: String?,
    val quant: String?,
)

/** Quant tags, longest first so `Q4_K_M` wins over a `Q4` prefix. */
private val QUANT_TAGS = listOf(
    "IQ2_XXS", "IQ2_XS", "IQ2_M", "IQ1_S", "IQ1_M", "IQ3_XXS", "IQ3_S", "IQ4_XS", "IQ4_NL",
    "TQ1_0", "TQ2_0", "Q2_K", "Q3_K_S", "Q3_K_M", "Q3_K_L", "Q4_K_S", "Q4_K_M", "Q5_K_S",
    "Q5_K_M", "Q6_K", "Q8_0", "Q5_0", "Q5_1", "Q4_0", "Q4_1", "BF16", "F16", "F32",
)

/** A size token: `1.7B`, `8B`, `0.5B`, `8x7B` — separator-bounded
 * (the trailing `.` is the extension dot, e.g. `model-1.7B.gguf`). */
private val SIZE_TOKEN = Regex("""(?:^|[-_.])(\d+(?:\.\d+)?(?:x\d+(?:\.\d+)?)?[BM])(?:[-_.]|$)""", RegexOption.IGNORE_CASE)

/** One hit of a size or quant token: where the token itself starts, and the token text. */
private data class TokenHit(val tokenStart: Int, val token: String)

private fun findSizeToken(stem: String): TokenHit? {
    val m = SIZE_TOKEN.find(stem) ?: return null
    // Group 1 is the token; the match may start with a separator.
    val lead = if (m.value.first() == '-' || m.value.first() == '_' || m.value.first() == '.') 1 else 0
    return TokenHit(m.range.first + lead, m.groupValues[1].uppercase())
}

private fun findQuantToken(stem: String): TokenHit? {
    var best: TokenHit? = null
    for (tag in QUANT_TAGS) {
        val re = Regex("""(?:^|[-_.])($tag)(?:[-_.]|$)""", RegexOption.IGNORE_CASE)
        val m = re.find(stem) ?: continue
        val lead = if (m.value.first() == '-' || m.value.first() == '_' || m.value.first() == '.') 1 else 0
        val hit = TokenHit(m.range.first + lead, m.groupValues[1].uppercase())
        if (best == null || hit.tokenStart < best.tokenStart) best = hit
    }
    return best
}

fun parseModelDisplayName(filename: String): ModelDisplayName {
    val stem = filename.removeSuffix(".gguf").removeSuffix(".GGUF")
        .substringAfterLast('/').substringAfterLast('\\')
    val size = findSizeToken(stem)
    val quant = findQuantToken(stem)
    val cut = listOfNotNull(size?.tokenStart, quant?.tokenStart).minOrNull()
    val short = if (cut == null || cut <= 0) {
        stem
    } else {
        stem.substring(0, cut).trimEnd('-', '_', '.', ' ').takeIf { it.isNotEmpty() } ?: stem
    }
    return ModelDisplayName(short = short, size = size?.token, quant = quant?.token)
}

/** The short name of a model file or full path, e.g. `LFM3`. */
fun shortModelName(filename: String): String = parseModelDisplayName(filename).short

/**
 * Splits a quant token for the picker row: `Q4_K_M` -> `("Q4", "_K_M")`,
 * `Q8_0` -> `("Q8", "_0")`, `BF16` -> `("BF16", null)`. The tail is
 * rendered fainter and smaller than the head.
 */
fun splitQuantHeadTail(quant: String): Pair<String, String?> {
    val idx = quant.indexOf('_')
    return if (idx <= 0) quant to null else quant.substring(0, idx) to quant.substring(idx)
}
