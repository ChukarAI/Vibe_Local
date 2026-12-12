package com.vibelocal.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Generative text loaders (visual-effects round, 2026-12-12).
 *
 * Inspiration: generativeloaders.com (React text loaders: Decode,
 * Typewriter, Skeleton, Cascade, Focus, Wipe, Flip, Redact, Line
 * by line, Terminal, Wave, Dissolve, Slice, Tracking, Coalesce,
 * Fragments) — patterns recreated natively in Compose; no web
 * code copied.
 *
 * Variants chosen for this app's calm, light design:
 * - Decode (scramble-resolve) for the thinking label: it says
 *   "something is being worked out" without a spinner's urgency,
 *   and the label stays readable for most of each cycle.
 * - Skeleton lines under the label: they anticipate the reply's
 *   shape in the assistant bubble while waiting for the first
 *   (non-streamed) reply, so the bubble does not jump from a
 *   one-line pill to a full answer.
 * - Cascade for the reply reveal: when the finished reply lands
 *   at once, its blocks fade/rise in a quick stagger. Honest —
 *   the whole reply is already there (full layout, full semantics,
 *   copy/long-press/scroll all work during the ~0.55 s reveal);
 *   it is not fake token streaming.
 *
 * The louder variants (Terminal, Flip, Slice, Redact, Wave…) were
 * left out: they fight the thin-line, light-weight design.
 *
 * Reduced motion ([rememberReducedMotion]): Decode shows the
 * plain label, Skeleton lines are static, Cascade is instant.
 * Every path degrades to plain content — never blank, never a
 * crash (the glass-crash lesson).
 */

// ---------------------------------------------------------------- Decode

private const val DECODE_GLYPHS =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

/**
 * Decode-style scramble-resolve label. Letters start as glyphs
 * and resolve left to right over ~0.95 s, hold readable, then one
 * letter flickers briefly before the next cycle — a calm loop for
 * an indefinite wait. Spaces and punctuation never scramble, the
 * widest (real) label reserves the width so the bubble never
 * resizes, and TalkBack reads the real [label], never glyphs.
 */
@Composable
fun DecodeText(
    label: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val resumed = rememberLifecycleResumed()
    var display by remember(label) { mutableStateOf(label) }

    LaunchedEffect(label, reduced, resumed) {
        if (reduced || !resumed) {
            display = label
            return@LaunchedEffect
        }
        var cycle = 0
        while (true) {
            val cycleStart = System.currentTimeMillis()
            var tick = 0
            while (true) {
                val elapsed = System.currentTimeMillis() - cycleStart
                if (elapsed >= DECODE_CYCLE_MS) break
                display = decodeFrame(label, elapsed, tick, cycle)
                tick++
                delay(DECODE_FRAME_MS)
            }
            cycle++
        }
    }

    Box(
        modifier = modifier.semantics { contentDescription = label },
    ) {
        // Invisible real label reserves the width (SwapText pattern).
        Text(
            text = label,
            style = style,
            color = Color.Transparent,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { },
        )
        Text(
            text = display,
            style = style,
            color = color,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

private const val DECODE_CYCLE_MS = 3200L
private const val DECODE_RESOLVE_MS = 950L
private const val DECODE_FRAME_MS = 45L

/** One Decode frame: resolve, hold, single-letter flicker, hold. */
private fun decodeFrame(label: String, elapsedMs: Long, tick: Int, cycle: Int): String {
    if (label.isEmpty()) return label
    val resolvedCount = when {
        elapsedMs < DECODE_RESOLVE_MS ->
            (label.length * elapsedMs / DECODE_RESOLVE_MS).toInt()
        else -> label.length
    }
    // One letter flickers late in the hold, so a long wait still
    // reads as alive without re-scrambling the whole word.
    val flickerIndex = if (elapsedMs in 2100L..2350L) {
        val letters = label.indices.filter { label[it].isLetter() }
        if (letters.isEmpty()) -1 else letters[(cycle * 7 + 3) % letters.size]
    } else {
        -1
    }
    return buildString(label.length) {
        for (i in label.indices) {
            val ch = label[i]
            when {
                !ch.isLetter() -> append(ch)
                i < resolvedCount && i != flickerIndex -> append(ch)
                else -> append(
                    DECODE_GLYPHS[
                        (i * 31 + tick * 17 + cycle * 13) % DECODE_GLYPHS.length
                    ],
                )
            }
        }
    }
}

// -------------------------------------------------------------- Skeleton

/**
 * Skeleton lines anticipating the reply's shape: three soft bars
 * (92% / 78% / 55% width) with a gentle alpha breath. Decorative
 * only — no semantics; the Decode label carries the meaning.
 * Reduced motion: static bars.
 */
@Composable
fun SkeletonLines(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val transition = rememberInfiniteTransition(label = "skeletonBreath")
    val breath by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    val alpha = if (reduced) 0.55f else breath
    Column(
        modifier = modifier.clearAndSetSemantics { },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (fraction in listOf(0.92f, 0.78f, 0.55f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(10.dp)
                    .background(
                        color.copy(alpha = alpha),
                        RoundedCornerShape(5.dp),
                    ),
            )
        }
    }
}

// --------------------------------------------------------------- Cascade

/** Total Cascade reveal time; per-unit stagger is capped inside it. */
const val CASCADE_TOTAL_MS = 560f

/**
 * Cascade clock for one reply reveal. Returns elapsed ms
 * (0..[CASCADE_TOTAL_MS]); [CascadeUnit] turns it into per-block
 * alpha/rise. Reduced motion or [enabled] = false returns the
 * total immediately (instant, fully visible). [onFinished] fires
 * once when the reveal completes — or when the bubble leaves
 * composition mid-reveal (scroll away), so it never replays.
 */
@Composable
fun rememberCascadeElapsedMs(
    enabled: Boolean,
    key: String?,
    onFinished: () -> Unit,
): Float {
    val reduced = rememberReducedMotion()
    val anim = remember(key) {
        Animatable(if (enabled && !reduced) 0f else CASCADE_TOTAL_MS)
    }
    LaunchedEffect(enabled, key, reduced) {
        if (!enabled) {
            anim.snapTo(CASCADE_TOTAL_MS)
        } else if (reduced) {
            anim.snapTo(CASCADE_TOTAL_MS)
            onFinished()
        } else {
            anim.snapTo(0f)
            anim.animateTo(
                CASCADE_TOTAL_MS,
                tween(CASCADE_TOTAL_MS.toInt(), easing = EaseOutQuint),
            )
            onFinished()
        }
    }
    DisposableEffect(key) {
        onDispose { if (enabled) onFinished() }
    }
    return anim.value
}

/**
 * One Cascade unit (a reply block: paragraph, header, list item,
 * code block). Fades in and rises 6 dp, staggered by [index]
 * (45 ms apart, capped at 270 ms) inside the total reveal.
 * Graphics-layer only: layout, semantics, tap/long-press and
 * scroll are never blocked, and the text is present from the
 * first frame — this is a reveal of a finished reply, not
 * streaming.
 */
@Composable
fun CascadeUnit(
    index: Int,
    elapsedMs: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (elapsedMs >= CASCADE_TOTAL_MS) {
        Box(modifier = modifier) { content() }
        return
    }
    val risePx = with(LocalDensity.current) { 6.dp.toPx() }
    val delayMs = minOf(index * 45f, 270f)
    val local = ((elapsedMs - delayMs) / 260f).coerceIn(0f, 1f)
    val eased = EaseOutQuint.transform(local)
    Box(
        modifier = modifier.graphicsLayer {
            alpha = 0.12f + 0.88f * eased
            translationY = (1f - eased) * risePx
        },
    ) {
        content()
    }
}
