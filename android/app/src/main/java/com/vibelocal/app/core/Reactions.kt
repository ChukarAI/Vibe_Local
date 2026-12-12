package com.vibelocal.app.core

/**
 * Message reactions (quick reactions round).
 *
 * Pure Kotlin — no Android or org.json dependency — so the parsing,
 * note and ordering rules are unit-testable on the JVM (see
 * `android/tools/reactions-test/`).
 *
 * # The model contract (read before changing any string here)
 *
 * - The quick row is exactly [QUICK_REACTIONS], in that order.
 *   The row is the only set the model is ever told about.
 * - Each fixed emoji has ONE gloss in [MEANING_GLOSS], and the gloss
 *   is deliberately light: where an emoji covers a real social range
 *   the gloss lists the alternatives with " / " and lets the model
 *   infer which one fits from the conversation. Nothing here
 *   over-defines an emoji. In particular ❤️ is NEVER glossed as
 *   "love" (no romantic meaning): it is a like, agreement or
 *   appreciation — the user's own correction (2026-12-11).
 * - A reaction alone sends nothing to the model. Only when the user
 *   sends their NEXT message does the payload carry one plain-text
 *   note per reacted-to assistant message (see [reactionNote]).
 * - The note tells the model to READ the reaction's meaning — a
 *   negative reaction means the user disagreed or did not like
 *   what was said, a positive one means they liked or agreed —
 *   but the reaction is a WEAK signal: it carries less weight
 *   than the user's own words, and their words win on conflict.
 *   The model MAY refer to a reaction very lightly, now and then,
 *   but must not comment on every reaction (the user's rule,
 *   corrected 2026-12-11: his first "never comment" rule was too
 *   strict — the point is understanding the meaning, not silence).
 * - Variants are display-only: a skin-tone 👍🏽 or a coloured heart 💛
 *   is stored and reported as the BASE emoji (👍 / ❤️). The model
 *   never sees a variant.
 */

/** The 7 fixed quick reactions, in quick-row order. */
val QUICK_REACTIONS: List<String> = listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥")

/**
 * The one gloss per fixed emoji, used in the context note the model
 * receives. Light by design: ambiguous emoji list their real social
 * range and the model infers from the conversation.
 */
val MEANING_GLOSS: Map<String, String> = mapOf(
    "👍" to "agreement / approval",
    "❤️" to "like / agreement / appreciation",
    "😂" to "found it funny",
    "😮" to "surprised",
    "😢" to "sad / sympathetic",
    "🙏" to "thanks / please",
    "🔥" to "awesome / impressive",
)

/** Hand emoji the skin-tone setting applies to. */
val TONEABLE_HANDS: List<String> = listOf("👍", "👏", "💪", "🤝", "👋", "🤘")

/** Heart colours the heart-colour setting offers (all mean ❤️). */
val HEART_COLOURS: List<String> = listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎")

/** Skin-tone modifiers U+1F3FB..U+1F3FF, index 0 = no modifier (default). */
val SKIN_TONE_MODIFIERS: List<String> = listOf("", "🏻", "🏼", "🏽", "🏾", "🏿")

/** Characters the note keeps of the reacted-to message (see [reactionNote]). */
const val REACTION_NOTE_MAX_CHARS = 200

/**
 * The exact note inserted into the model payload for a reacted-to
 * assistant message. Format (quoted exactly — the report and the
 * contract quote this same string):
 *
 * `User reacted ❤️ (like / agreement / appreciation) to your message: '<text>'. Read it as a soft hint about how the user felt: a negative reaction means they disagreed or did not like it, a positive one means they liked or agreed. It is a weak signal — the user's own words always carry more weight than a reaction — and you may refer to it only very lightly, now and then.`
 *
 * where `<text>` is the assistant message truncated to
 * [REACTION_NOTE_MAX_CHARS] characters (with "…" appended when
 * truncated). An extra emoji picked via "+" carries no gloss:
 * `User reacted 😀 to your message: '<text>'. Read it as a soft hint about how the user felt: a negative reaction means they disagreed or did not like it, a positive one means they liked or agreed. It is a weak signal — the user's own words always carry more weight than a reaction — and you may refer to it only very lightly, now and then.`
 * The trailing sentence is the meaning-and-weight rule (the user's
 * rule, corrected 2026-12-11): the point is that the model
 * UNDERSTANDS what the reaction meant — a negative one means the
 * user disagreed or did not like what was said — but a reaction is
 * only a soft hint, never a strong statement: the user's own words
 * always carry more weight (if the user explicitly wrote that they
 * liked something, that outweighs a mere like reaction), and the
 * model may refer to a reaction only very lightly, now and then.
 * The note is payload-only: it is never stored on a message, never
 * shown in the UI, and never exported. It is sent ONLY with the
 * next user turn after the reaction; a reaction with no follow-up
 * message sends nothing.
 */
fun reactionNote(emoji: String, assistantText: String): String {
    val base = normalizeReaction(emoji) ?: emoji
    val gloss = MEANING_GLOSS[base]
    val text = assistantText.trim()
    val shown = if (text.length > REACTION_NOTE_MAX_CHARS) {
        text.take(REACTION_NOTE_MAX_CHARS) + "…"
    } else {
        text
    }
    // Fixed emoji carry their gloss; anything picked via "+" is
    // passed as the raw character with no gloss — the UI promises
    // nothing about whether the model understands it.
    val core = if (gloss != null) {
        "User reacted $base ($gloss) to your message: '$shown'"
    } else {
        "User reacted $base to your message: '$shown'"
    }
    // Meaning + weight: the model must understand what the reaction
    // meant, but a reaction is only a soft hint — the user's own
    // words always carry more weight, and the model may refer to a
    // reaction only very lightly, now and then.
    return "$core. Read it as a soft hint about how the user felt: a negative reaction " +
        "means they disagreed or did not like it, a positive one means they liked or " +
        "agreed. It is a weak signal — the user's own words always carry more weight " +
        "than a reaction — and you may refer to it only very lightly, now and then."
}

/**
 * The system-prompt paragraph that invites the model to react to the
 * user's message (AI reactions, item 3). Appended to the payload's
 * system message ONLY when the user enabled AI reactions in
 * Settings → Customization → Reactions (default OFF — see below).
 * The paragraph is the whole mechanism: no keyword guessing, no
 * sentiment analysis, no app-side invention of a reaction.
 *
 * The invite is deliberately SPARING (the user's rule, 2026-12-11:
 * he does not want the model reacting to all messages): it says
 * react only rarely, most replies must have no reaction at all,
 * and reacting to every message is wrong. Only a message that
 * genuinely calls for one — funny, sad, impressive, warm, or
 * worth celebrating — earns a marker. The last sentence tells the
 * model how to read a user reaction: understand its meaning (a
 * negative one means the user disagreed or did not like it),
 * treat it as a weak signal — the user's words carry more
 * weight — and refer to it only very lightly, now and then
 * (corrected 2026-12-11: the earlier "never comment" ban was too
 * strict).
 *
 * Why OFF by default: a trailing exact-format marker is a hard
 * instruction-following task for a 1–2B local model. It was NOT
 * verified against a live small model in this round (no on-device
 * model was available to this agent, and the `builtin-microeval`
 * fallback is a deterministic-embedding stub, not a chat model — it
 * cannot test instruction following at all). Until a live probe on
 * the real on-device model (e.g. LFM3-1.7B) shows the marker
 * arriving well-formed in at least 8 of 10 probe replies, the
 * invite stays off and the model is never asked. The parser below
 * is fail-closed either way, so a wrong reaction can never be shown.
 */
const val AI_REACTION_INVITE: String =
    "Reaction instruction: react only rarely. Most of your replies should have no reaction " +
        "at all — reacting to every message is wrong. Only when the user's latest message " +
        "genuinely calls for one — something funny, sad, impressive, warm, or worth " +
        "celebrating — you may end your reply with exactly one marker on its own at the " +
        "very end, like [react:❤️]. Choose only from 👍 ❤️ 😂 😮 😢 🙏 🔥, or end with no " +
        "marker at all. Never put the marker anywhere except the very end of your reply, " +
        "and never explain it. If the user reacted to one of your messages, read what it " +
        "means — a negative reaction means they disagreed or did not like it — but treat " +
        "it as a weak signal: the user's own words carry more weight than a reaction, and " +
        "refer to it only very lightly, now and then."

/**
 * Parses a trailing AI-reaction marker out of a model reply.
 *
 * Returns (visible text, reaction) where reaction is one of the 7
 * fixed base emoji, or null. Rules (hard, fail-closed):
 * - Only a marker that is the LAST non-whitespace token counts:
 *   the reply must end with `[react:<emoji>]` (trailing whitespace
 *   allowed). A marker in the middle, or with text after it, is not
 *   a reaction — the text is returned as-is.
 * - The emoji inside must normalise to one of the 7 fixed emoji.
 *   Anything else (💩, a word, an empty marker, a second marker) is
 *   not a reaction — the text is returned as-is.
 * - A reply that is ONLY the marker yields no reaction and the text
 *   is returned as-is (stripping it would leave an empty reply).
 * - The marker is never part of the stored message text, never
 *   exported, never copied, and never sent back to the model.
 */
fun parseAiReactionMarker(content: String): Pair<String, String?> {
    val trimmedEnd = content.trimEnd()
    if (!trimmedEnd.endsWith("]")) return content to null
    val open = trimmedEnd.lastIndexOf('[')
    if (open < 0) return content to null
    val marker = trimmedEnd.substring(open)
    if (!marker.startsWith("[react:")) return content to null
    val inner = marker.removePrefix("[react:").removeSuffix("]")
    val emoji = normalizeReaction(inner) ?: return content to null
    if (emoji !in QUICK_REACTIONS) return content to null
    val clean = trimmedEnd.substring(0, open).trimEnd()
    if (clean.isBlank()) return content to null
    return clean to emoji
}

/** Variation selector U+FE0F — ❤️ is "❤" + VS16; models may emit either. */
private const val VS16 = '\uFE0F'

/** Skin-tone modifiers U+1F3FB..U+1F3FF. */
private val TONE_MODIFIERS: Set<String> = setOf("🏻", "🏼", "🏽", "🏾", "🏿")

/**
 * Maps any reaction the UI can produce to its BASE emoji, or null
 * when it is not a reaction at all. Skin-tone variants of the hand
 * emoji map to the bare hand; every heart colour maps to ❤️; the
 * other fixed emoji map to themselves. VS16 is ignored, so "❤"
 * and "❤️" are the same reaction. The stored reaction and the
 * model's note always use the base returned here, never a variant.
 */
fun normalizeReaction(input: String): String? {
    var s = input.filter { it != VS16 }
    for (tone in TONE_MODIFIERS) {
        if (s.endsWith(tone)) {
            s = s.removeSuffix(tone)
            break
        }
    }
    if (s.isEmpty()) return null
    if (s in QUICK_REACTIONS) return s
    // Canonical ❤️ without VS16 is "❤" after the filter above.
    if (s == "❤") return "❤️"
    if (s in TONEABLE_HANDS) return s
    if (s in HEART_COLOURS) return "❤️"
    return null
}

/**
 * Renders a stored BASE emoji with the user's display variants:
 * the skin tone on hand emoji, the chosen colour on ❤️. Display
 * only — the stored value and the model note keep the base.
 * [skinToneIndex] is 0 (none) .. 5, [heartColour] one of
 * [HEART_COLOURS] (default ❤️).
 */
fun displayReaction(base: String, skinToneIndex: Int, heartColour: String): String {
    if (base == "❤️" && heartColour in HEART_COLOURS) return heartColour
    if (base in TONEABLE_HANDS && skinToneIndex in 1..5) {
        return base + SKIN_TONE_MODIFIERS[skinToneIndex]
    }
    return base
}

/** One emoji's usage record: how often tapped, and when last. */
data class ReactionUsage(val count: Long, val lastUsedMs: Long)

/**
 * Orders the quick row. Automatic (default): most-used first, then
 * most-recent, ties keep the fixed order. Manual: the user's saved
 * order, with any emoji missing from it appended in fixed order.
 */
fun orderQuickReactions(
    usage: Map<String, ReactionUsage>,
    manualOrder: List<String>,
    manual: Boolean,
): List<String> {
    if (manual) {
        val ordered = manualOrder.filter { it in QUICK_REACTIONS }.distinct()
        return ordered + QUICK_REACTIONS.filter { it !in ordered }
    }
    val fixedIndex = QUICK_REACTIONS.withIndex().associate { it.value to it.index }
    return QUICK_REACTIONS.sortedWith(
        compareByDescending<String> { usage[it]?.count ?: 0L }
            .thenByDescending { usage[it]?.lastUsedMs ?: 0L }
            .thenBy { fixedIndex[it] ?: 0 },
    )
}

/**
 * Usage persistence format (AppPrefs string, no JSON dependency):
 * `emoji,count,lastUsedMs;emoji,count,lastUsedMs`. Emoji contain
 * neither "," nor ";", so the format is unambiguous.
 */
fun encodeReactionUsage(usage: Map<String, ReactionUsage>): String =
    usage.entries.joinToString(";") { (emoji, u) -> "$emoji,${u.count},${u.lastUsedMs}" }

fun decodeReactionUsage(raw: String?): Map<String, ReactionUsage> {
    if (raw.isNullOrBlank()) return emptyMap()
    val out = mutableMapOf<String, ReactionUsage>()
    for (part in raw.split(";")) {
        val fields = part.split(",")
        if (fields.size != 3) continue
        val count = fields[1].toLongOrNull() ?: continue
        val last = fields[2].toLongOrNull() ?: continue
        if (fields[0] in QUICK_REACTIONS) out[fields[0]] = ReactionUsage(count, last)
    }
    return out
}

/** Manual quick-row order persistence format: the 7 emoji joined by ",". */
fun encodeManualOrder(order: List<String>): String =
    order.filter { it in QUICK_REACTIONS }.distinct().joinToString(",")

fun decodeManualOrder(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return QUICK_REACTIONS
    val order = raw.split(",").filter { it in QUICK_REACTIONS }.distinct()
    return order + QUICK_REACTIONS.filter { it !in order }
}

/**
 * The "+" picker's extra emoji: a broad set beyond the 7 fixed ones
 * (faces, hands, hearts, gestures, a few objects). Anything picked
 * here is still shown on the message and passed to the model as the
 * raw character in the same note format — but only the 7 fixed emoji
 * have a guaranteed meaning word; for extras the note carries the
 * raw character with no gloss, and the UI promises nothing about
 * whether the model understands it. This is a broad picker, not the
 * whole Unicode catalogue.
 */
val EXTRA_REACTIONS: List<String> = listOf(
    // Faces
    "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😊", "😇", "🙂", "🙃", "😉",
    "😌", "😍", "🥰", "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜", "🤪",
    "🤨", "🧐", "🤓", "😎", "🤩", "🥳", "😏", "😒", "😞", "😔", "😟", "😕",
    "🙁", "☹️", "😣", "😖", "😫", "😩", "🥺", "😭", "😤", "😡", "😠", "🤯",
    "😳", "🥵", "🥶", "😱", "😨", "😰", "😥", "😢", "😓", "🫣", "🤗", "🤔",
    "🫡", "🤭", "🫢", "🫠", "🤫", "🤥", "😶", "😐", "😑", "😬", "🙄", "😯",
    "😦", "😧", "😮", "😲", "🥱", "😴", "🤤", "😪", "😵", "🤐", "🥴", "🤢",
    "🤮", "🤧", "😷", "🤒", "🤕", "🤑", "🤠", "😈", "👿", "👹", "👺", "🤡",
    "💩", "👻", "💀", "☠️", "👽", "👾", "🤖", "🎃", "😺", "😸", "😹", "😻",
    "😼", "😽", "🙀", "😿", "😾",
    // Hands and gestures
    "👋", "🤚", "🖐️", "✋", "🖖", "🫱", "🫲", "🫳", "🫴", "👌", "🤌", "🤏",
    "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👈", "👉", "👆", "🖕", "👇", "☝️",
    "👍", "👎", "✊", "👊", "👏", "🙌", "👐", "🤲", "🤝", "🙏", "✍️", "💅",
    "🤳", "💪", "🦾", "🦿", "🦵", "🦶", "👂", "🦻", "👃", "🧠", "🫀", "🫁",
    // Hearts and symbols
    "💘", "💝", "💖", "💗", "💓", "💞", "💕", "💟", "❣️", "💔", "❤️‍🔥", "❤️‍🩹",
    "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💯", "💢", "💥",
    "💫", "💦", "💨", "🕳️", "💣", "💬", "👁️‍🗨️", "🗨️", "🗯️", "💭", "💤",
    "👀", "🙈", "🙉", "🙊", "🐵", "🎉", "🎊", "🎈", "🎁", "🏆", "🥇",
    "⭐", "🌟", "✨", "🔥", "🌈", "☀️", "🌙", "⚡", "❄️", "🌊", "🌸", "🌹",
    "🍀", "🎵", "🎶", "🎤", "🎧", "📚", "💡", "🔑", "🔒", "✅", "❌", "⚠️",
    "⛔", "🚀", "🛸", "⏰", "⌛", "💎", "👑", "🎩", "🕶️", "👓", "🧢", "👕",
)
