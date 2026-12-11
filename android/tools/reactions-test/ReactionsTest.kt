import com.vibelocal.app.core.AI_REACTION_INVITE
import com.vibelocal.app.core.QUICK_REACTIONS
import com.vibelocal.app.core.MEANING_GLOSS
import com.vibelocal.app.core.ReactionUsage
import com.vibelocal.app.core.decodeManualOrder
import com.vibelocal.app.core.decodeReactionUsage
import com.vibelocal.app.core.displayReaction
import com.vibelocal.app.core.encodeManualOrder
import com.vibelocal.app.core.encodeReactionUsage
import com.vibelocal.app.core.normalizeReaction
import com.vibelocal.app.core.orderQuickReactions
import com.vibelocal.app.core.parseAiReactionMarker
import com.vibelocal.app.core.reactionNote

/**
 * Standalone JVM checks for core/Reactions.kt (pure Kotlin, no
 * Android dependency). Run with `run-check.sh` — it copies the real
 * Reactions.kt from the repo, compiles both files with kotlinc, and
 * runs this main. Exit code 0 = all pass.
 *
 * These are the rules the round stands on: the exact note format
 * (including the corrected ❤️ gloss — like / agreement /
 * appreciation, NEVER love), the fail-closed marker parser, variant
 * normalisation, and quick-row ordering. Plus the 2026-12-11
 * sparing rules: the invite says react only rarely (most replies
 * none, reacting to every message is wrong), and the note is
 * context only — it never asks the model to acknowledge, thank, or
 * comment on a reaction.
 */
private var passed = 0
private var failed = 0

private fun check(name: String, actual: Any?, expected: Any?) {
    if (actual == expected) {
        passed++
    } else {
        failed++
        println("FAIL $name\n  expected: $expected\n  actual:   $actual")
    }
}

fun main() {
    // The context-only suffix every note carries (see reactionNote):
    // the note is informational context, never a prompt to reply to
    // the reaction — the user's rule, 2026-12-11.
    val noteSuffix = ". This is context only — do not comment on the reaction; " +
        "only refer to it if the user asks about it."

    // --- 1. The note format, quoted exactly ---
    check(
        "note heart",
        reactionNote("❤️", "Hello there"),
        "User reacted ❤️ (like / agreement / appreciation) to your message: 'Hello there'$noteSuffix",
    )
    check(
        "note thumbs",
        reactionNote("👍", "Yes, do it"),
        "User reacted 👍 (agreement / approval) to your message: 'Yes, do it'$noteSuffix",
    )
    check(
        "note funny",
        reactionNote("😂", "joke"),
        "User reacted 😂 (found it funny) to your message: 'joke'$noteSuffix",
    )
    check(
        "note surprised",
        reactionNote("😮", "wow"),
        "User reacted 😮 (surprised) to your message: 'wow'$noteSuffix",
    )
    check(
        "note sad",
        reactionNote("😢", "sorry"),
        "User reacted 😢 (sad / sympathetic) to your message: 'sorry'$noteSuffix",
    )
    check(
        "note thanks",
        reactionNote("🙏", "please help"),
        "User reacted 🙏 (thanks / please) to your message: 'please help'$noteSuffix",
    )
    check(
        "note fire",
        reactionNote("🔥", "great work"),
        "User reacted 🔥 (awesome / impressive) to your message: 'great work'$noteSuffix",
    )
    // The corrected gloss: ❤️ is never "love".
    check("heart gloss has no love", MEANING_GLOSS["❤️"]!!.contains("love"), false)
    check("heart gloss", MEANING_GLOSS["❤️"], "like / agreement / appreciation")
    check("quick set", QUICK_REACTIONS, listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥"))

    // --- 1b. The note never asks the model to reply to the reaction ---
    // No "reply to this", no "thank", no acknowledgement instruction
    // anywhere in the note — it is context only, and the model only
    // ever refers to a reaction if the user's own next message asks
    // about it.
    val sampleNote = reactionNote("❤️", "Hello there")
    check("note never says reply to this", sampleNote.contains("reply to this"), false)
    check("note never says thank", sampleNote.contains("thank"), false)
    check("note never says acknowledge", sampleNote.contains("acknowledge"), false)
    check("note is context only", sampleNote.contains("This is context only"), true)
    check(
        "note defers to user asking",
        sampleNote.contains("only refer to it if the user asks about it"),
        true,
    )

    // --- 2. Truncation (200 chars + "…") ---
    val long = "x".repeat(250)
    val note = reactionNote("👍", long)
    check("note truncates", note.contains("'" + "x".repeat(200) + "…'"), true)
    check("note ends context-only", note.endsWith(noteSuffix), true)
    check("note short kept whole", reactionNote("👍", "short").contains("'short'"), true)

    // --- 3. Extra emoji: raw character, no gloss, no promise ---
    check(
        "note extra",
        reactionNote("😀", "hi"),
        "User reacted 😀 to your message: 'hi'$noteSuffix",
    )
    check("note extra has no gloss parens", reactionNote("😀", "hi").contains("("), false)

    // --- 4. Marker parser: the happy path ---
    check(
        "marker trailing",
        parseAiReactionMarker("That makes sense [react:❤️]"),
        "That makes sense" to "❤️",
    )
    check(
        "marker trailing whitespace",
        parseAiReactionMarker("Done [react:🔥]  \n"),
        "Done" to "🔥",
    )
    check(
        "marker heart without VS16",
        parseAiReactionMarker("Love it [react:❤]"),
        "Love it" to "❤️",
    )
    check(
        "marker last of two",
        parseAiReactionMarker("Hi [react:👍] [react:❤️]"),
        "Hi [react:👍]" to "❤️",
    )

    // --- 5. Marker parser: fail-closed ---
    val mid = "Hello [react:❤️] world"
    check("marker mid-text untouched", parseAiReactionMarker(mid), mid to null)
    val wrong = "Nice [react:💩]"
    check("marker wrong emoji untouched", parseAiReactionMarker(wrong), wrong to null)
    val empty = "Hi [react:]"
    check("marker empty untouched", parseAiReactionMarker(empty), empty to null)
    val word = "Hi [react:love]"
    check("marker word untouched", parseAiReactionMarker(word), word to null)
    val only = "[react:❤️]"
    check("marker-only reply untouched", parseAiReactionMarker(only), only to null)
    val plain = "Just a normal reply."
    check("marker plain untouched", parseAiReactionMarker(plain), plain to null)
    val after = "[react:❤️] trailing text"
    check("marker leading untouched", parseAiReactionMarker(after), after to null)
    val bracket = "Array[0] is first"
    check("marker brackets untouched", parseAiReactionMarker(bracket), bracket to null)

    // --- 6. Variant normalisation (display-only) ---
    check("tone thumbs", normalizeReaction("👍🏽"), "👍")
    check("tone clap", normalizeReaction("👏🏻"), "👏")
    check("heart yellow", normalizeReaction("💛"), "❤️")
    check("heart black", normalizeReaction("🖤"), "❤️")
    check("heart bare", normalizeReaction("❤"), "❤️")
    check("heart vs16", normalizeReaction("❤️"), "❤️")
    check("extra unknown", normalizeReaction("😀"), null)
    check("empty unknown", normalizeReaction(""), null)
    check("word unknown", normalizeReaction("love"), null)

    // --- 7. Display variants ---
    check("display tone", displayReaction("👍", 3, "❤️"), "👍🏽")
    check("display no tone", displayReaction("👍", 0, "❤️"), "👍")
    check("display heart", displayReaction("❤️", 0, "💙"), "💙")
    check("display face ignores tone", displayReaction("😂", 4, "💚"), "😂")

    // --- 8. Ordering ---
    val usage = mapOf(
        "👍" to ReactionUsage(2, 100L),
        "❤️" to ReactionUsage(2, 200L),
        "🔥" to ReactionUsage(5, 50L),
    )
    check(
        "order auto",
        orderQuickReactions(usage, emptyList(), false),
        listOf("🔥", "❤️", "👍", "😂", "😮", "😢", "🙏"),
    )
    check(
        "order manual",
        orderQuickReactions(emptyMap(), listOf("🔥", "👍", "❤️", "😂", "😮", "😢", "🙏"), true),
        listOf("🔥", "👍", "❤️", "😂", "😮", "😢", "🙏"),
    )
    check(
        "order manual completes missing",
        orderQuickReactions(emptyMap(), listOf("🔥", "👍"), true),
        listOf("🔥", "👍", "❤️", "😂", "😮", "😢", "🙏"),
    )

    // --- 9. Persistence codecs ---
    val encoded = encodeReactionUsage(usage)
    check("usage round-trip", decodeReactionUsage(encoded), usage)
    check("usage garbage", decodeReactionUsage("nonsense"), emptyMap<String, ReactionUsage>())
    check("usage empty", decodeReactionUsage(""), emptyMap<String, ReactionUsage>())
    val order = listOf("🔥", "👍", "❤️", "😂", "😮", "😢", "🙏")
    check("manual round-trip", decodeManualOrder(encodeManualOrder(order)), order)
    check("manual garbage", decodeManualOrder("bogus"), QUICK_REACTIONS)

    // --- 10. The invite ---
    check("invite has marker example", AI_REACTION_INVITE.contains("[react:❤️]"), true)
    check("invite lists all 7", QUICK_REACTIONS.all { AI_REACTION_INVITE.contains(it) }, true)
    check("invite never says love", AI_REACTION_INVITE.contains("love"), false)
    check("invite says or nothing", AI_REACTION_INVITE.contains("or end with no marker"), true)
    // The sparing rule (user's rule, 2026-12-11): the model must NOT
    // react to every message — only rarely, only when a reaction
    // genuinely fits, and most replies must have none at all.
    check("invite says only rarely", AI_REACTION_INVITE.contains("only rarely"), true)
    check("invite says most replies none", AI_REACTION_INVITE.contains("no reaction at all"), true)
    check(
        "invite says every message is wrong",
        AI_REACTION_INVITE.contains("reacting to every message is wrong"),
        true,
    )
    check("invite says genuinely", AI_REACTION_INVITE.contains("genuinely calls for one"), true)
    // The invite also carries the context-only rule for user
    // reactions: never comment on one unless the user asks.
    check("invite says context only", AI_REACTION_INVITE.contains("context only"), true)
    check(
        "invite never comments unless asked",
        AI_REACTION_INVITE.contains("never comment on it unless the user asks about it"),
        true,
    )

    println("reactions-check: $passed passed, $failed failed")
    if (failed > 0) throw IllegalStateException("$failed reaction check(s) failed")
}
