package com.vibelocal.app.ui.common

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.LocalVibeDark
import com.vibelocal.app.ui.theme.hairlineColor
import com.vibelocal.app.ui.theme.kimiDividerColor
import com.vibelocal.app.ui.theme.kimiMutedTextColor
import com.vibelocal.app.ui.theme.kimiSoftShadow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Approved Figma design-system effects (2026-12-12), recreated
 * natively in Compose in the app's own language: silver default
 * (#67707A / bubble #D9DDE2 / ring #B7BFC7 via the theme accent
 * slots, so Customization recolours every component), thin lines
 * (1.25 strokes, 0.5 dp hairlines), Poppins Light, soft shadows.
 * The uiverse patterns behind them are credited in
 * THIRD_PARTY_NOTICES.md — patterns recreated, no code copied:
 * switch unlucky-sheep-74, button gentle-cheetah-21, checkbox
 * thin-hound-49, picker jolly-robin-0 (in ModelPalPickerSheet),
 * send young-walrus-64, wake quiet-bulldog-16, particles
 * red-duck-82.
 *
 * Every animation respects reduced motion
 * ([rememberReducedMotion]): slides/draw-ins snap, loops render
 * one static frame. Nothing here can crash or blank the screen:
 * sensor/shader-free paths only, and every effect is an overlay
 * or a self-contained control with a plain fallback look.
 */

// ---------------------------------------------------------------- switch

/**
 * Neumorphic inset switch (Figma frame 02): the track is a soft
 * inset well — light silver-grey when off, the theme accent when
 * on — and the white thumb carries a small centre dot (accent
 * when on, faint when off). 300 ms slide, 44 dp touch height,
 * 52×32 dp track so settings rows keep their rhythm.
 */
@Composable
fun VibeSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val reduced = rememberReducedMotion()
    val dark = LocalVibeDark.current
    val accent = MaterialTheme.colorScheme.primary
    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> accent
            dark -> Color(0xFF2A2A2A)
            else -> Color(0xFFE7EAED)
        },
        animationSpec = if (reduced) snap() else tween(300, easing = EaseOutQuint),
        label = "vibeSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (reduced) snap() else tween(300, easing = EaseOutQuint),
        label = "vibeSwitchThumb",
    )
    val dotColor by animateColorAsState(
        targetValue = if (checked) {
            // Dark accent is the pastel bubble; the dot goes deep
            // silver so it still reads on the white thumb.
            if (dark) Color(0xFF67707A) else accent
        } else if (dark) {
            Color(0xFF555555)
        } else {
            Color(0xFFE3E6E9)
        },
        animationSpec = if (reduced) snap() else tween(300, easing = EaseOutQuint),
        label = "vibeSwitchDot",
    )
    Box(
        modifier = modifier
            .size(width = 56.dp, height = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Inset well: the track fill plus an inner shadow along
        // the top edge and a light lip along the bottom, drawn
        // over the fill so the well reads carved, not flat.
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 32.dp)
                .clip(CircleShape)
                .background(trackColor)
                .drawWithContent {
                    drawContent()
                    // Inner top shadow.
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = if (checked) 0.22f else 0.13f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.55f,
                        ),
                    )
                    // Inner bottom highlight lip.
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (dark) 0.10f else 0.55f),
                            ),
                            startY = size.height * 0.55f,
                            endY = size.height,
                        ),
                    )
                },
        ) {
            // White thumb with its centre dot and a soft shadow.
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset, y = 2.dp)
                    .size(28.dp)
                    .then(kimiSoftShadow(CircleShape, 6.dp, strength = 1.4f))
                    .background(Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(dotColor, CircleShape),
                )
            }
        }
    }
}

// -------------------------------------------------------------- checkbox

/**
 * Scribble checkbox (Figma frame 04): a thin rounded square; the
 * check is hand-drawn, overshoots the box at the top-right like
 * ink, and draws itself in over 260 ms in the theme accent.
 * Unchecking fades the stroke out (no reverse scribble).
 */
@Composable
fun VibeCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val reduced = rememberReducedMotion()
    val accent = MaterialTheme.colorScheme.primary
    val outline = if (checked) accent else kimiMutedTextColor()
    val drawProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(260, easing = EaseOutQuint),
        label = "vibeCheckboxScribble",
    )
    Box(
        modifier = modifier
            .size(40.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val strokePx = 1.25.dp.toPx()
            // The thin square, inset so the scribble can overshoot.
            val boxLeft = 2.dp.toPx()
            val boxTop = 4.dp.toPx()
            val boxSize = 20.dp.toPx()
            drawRoundRect(
                color = outline,
                topLeft = Offset(boxLeft, boxTop),
                size = Size(boxSize, boxSize),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                style = Stroke(width = strokePx),
            )
            if (drawProgress > 0.01f) {
                // Hand-drawn check: dips below the box's left edge,
                // bottoms inside, and flicks past the top-right
                // corner — the overshoot is the whole character.
                val path = Path().apply {
                    moveTo(1.dp.toPx(), 13.dp.toPx())
                    quadraticBezierTo(
                        5.dp.toPx(), 19.dp.toPx(),
                        9.dp.toPx(), 21.5.dp.toPx(),
                    )
                    quadraticBezierTo(
                        14.dp.toPx(), 13.dp.toPx(),
                        25.dp.toPx(), 1.dp.toPx(),
                    )
                }
                val measure = PathMeasure()
                measure.setPath(path, false)
                val segment = Path()
                measure.getSegment(
                    0f,
                    measure.length * drawProgress.coerceIn(0f, 1f),
                    segment,
                    true,
                )
                drawPath(
                    path = segment,
                    color = accent,
                    style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- button

/**
 * Primary button (Figma frame 03): a pill in the theme accent
 * with a blurred gradient blob glowing inside it (bubble/white
 * radial washes, clipped by the pill). Pressed: the whole pill
 * scales to 0.97 and the blob tightens toward the centre.
 * Content keeps the Material label style so existing call sites
 * (Text, icon + Text) read unchanged.
 */
@Composable
fun VibePrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = if (reduced) snap() else tween(160, easing = EaseOutQuint),
        label = "vibeButtonScale",
    )
    val blobTighten by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(220, easing = EaseOutQuint),
        label = "vibeButtonBlob",
    )
    val accent = MaterialTheme.colorScheme.primary
    val bubble = MaterialTheme.colorScheme.primaryContainer
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val dark = LocalVibeDark.current
    val disabledFill = if (dark) Color(0xFF333333) else Color(0xFFE0E0E0)
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = CircleShape,
        color = if (enabled) accent else disabledFill,
        modifier = modifier
            .heightIn(min = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(kimiSoftShadow(CircleShape, 10.dp, strength = 0.8f))
            .drawWithContent {
                if (enabled) {
                    // The blurred blob: two overlapping radial
                    // washes (bubble, then white) drifting to a
                    // tighter, brighter core while pressed. Drawn
                    // under the content, clipped by the Surface.
                    val cx = size.width * (0.52f - 0.04f * blobTighten)
                    val cy = size.height * 0.58f
                    val radius = size.width * (0.42f - 0.13f * blobTighten)
                    val blobBase = if (dark) Color(0xFF67707A) else bubble
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blobBase.copy(alpha = 0.38f),
                                blobBase.copy(alpha = 0f),
                            ),
                            center = Offset(cx, cy),
                            radius = radius.coerceAtLeast(1f),
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.18f + 0.12f * blobTighten),
                                Color.White.copy(alpha = 0f),
                            ),
                            center = Offset(cx, cy),
                            radius = (radius * 0.55f).coerceAtLeast(1f),
                        ),
                    )
                }
                drawContent()
            },
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) {
                onAccent
            } else {
                kimiMutedTextColor()
            },
            LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Light,
                fontSize = 14.5.sp,
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

// ------------------------------------------------------------ lava orb

/**
 * Send-thinking lava orb (Figma frame 07): while a reply
 * generates, the send disc becomes a silver lava orb — soft
 * bubble/white blobs drifting and slowly rotating inside the
 * accent disc — with a clear white stop square in the centre.
 * The whole disc stays the stop tap target; the liquid-metal
 * ring stays around it, coherent with the ready disc. Reduced
 * motion: the same orb, one static frame.
 */
@Composable
fun LavaOrbStopDisc(
    contentDescription: String,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val resumed = rememberLifecycleResumed()
    val timeState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduced, resumed) {
        if (reduced || !resumed) return@LaunchedEffect
        var startMs = -1L
        val base = timeState.floatValue
        while (true) {
            withFrameMillis { frameMs ->
                if (startMs < 0L) startMs = frameMs
                timeState.floatValue = base + (frameMs - startMs) / 1000f
            }
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    val bubble = MaterialTheme.colorScheme.primaryContainer
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val dark = LocalVibeDark.current
    Surface(
        onClick = onStop,
        shape = CircleShape,
        color = accent,
        modifier = modifier
            .size(40.dp)
            .liquidMetalRing(CircleShape)
            .drawWithContent {
                // Lava blobs: three soft radial washes orbiting
                // the centre at different radii/speeds. The clock
                // is read here, in the draw phase, so frames
                // invalidate drawing only — never recomposition.
                val t = if (reduced) 1.7f else timeState.floatValue
                val centre = Offset(size.width / 2f, size.height / 2f)
                val blobs = listOf(
                    Triple(0.30f, 0.55f, 0.85f),
                    Triple(0.42f, -0.38f, 0.65f),
                    Triple(0.20f, 0.95f, 0.55f),
                )
                blobs.forEachIndexed { index, (orbit, speed, blobScale) ->
                    val angle = t * speed + index * (2f * PI.toFloat() / 3f)
                    val blobCentre = Offset(
                        centre.x + cos(angle) * size.width * orbit * 0.5f,
                        centre.y + sin(angle) * size.height * orbit * 0.5f,
                    )
                    val radius = (size.width * 0.42f * blobScale).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                when {
                                    index == 1 -> Color.White.copy(alpha = 0.8f)
                                    // Dark accent is the pastel
                                    // bubble: blobs go deep silver
                                    // so they still move visibly.
                                    dark ->
                                        Color(0xFF67707A).copy(alpha = 0.55f)
                                    else -> bubble.copy(alpha = 0.85f)
                                },
                                Color.Transparent,
                            ),
                            center = blobCentre,
                            radius = radius,
                        ),
                        radius = radius,
                        center = blobCentre,
                    )
                }
                drawContent()
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            // The stop square: a filled rounded square, unmistakable
            // over the moving blobs, exactly as pictured.
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(onAccent, RoundedCornerShape(3.dp))
                    .semantics { this.contentDescription = contentDescription },
            )
        }
    }
}

// -------------------------------------------------------------- particles

/** One rising particle's fixed character (seeded, deterministic). */
private data class ParticleSeed(
    val xFraction: Float,
    val speed: Float,
    val phase: Float,
    val radiusDp: Float,
    val alpha: Float,
    val sway: Float,
)

private val PARTICLE_SEEDS: List<ParticleSeed> = run {
    // A tiny LCG so the field is identical every launch and needs
    // no stored state — 64 particles is plenty at this subtlety.
    var state = 0x2F6E2B1
    fun next(): Float {
        state = state * 1103515245 + 12345
        return ((state ushr 16) and 0x7FFF) / 32767f
    }
    List(64) {
        ParticleSeed(
            xFraction = next(),
            // Deliberately slow (user, 2026-12-12: "سرعتش زیاد
            // نباشه") — a full rise takes ~80-250 s.
            speed = 0.004f + next() * 0.008f,
            phase = next(),
            radiusDp = 0.8f + next() * 1.7f,
            alpha = 0.10f + next() * 0.30f,
            sway = 2f + next() * 6f,
        )
    }
}

/**
 * Wake-state particles: the same seeded rising field as the home
 * dots, but each particle is a small letter "z" in the dots'
 * silver style (user, 2026-12-12: asleep model gets particles
 * too, "جای دایره های ریز ، بکنش z ، ولی با استایل اون دایره ها").
 * Fewer and a touch larger so the letter reads; rise stays slow.
 */
private val WAKE_Z_SEEDS: List<ParticleSeed> = run {
    var state = 0x51AB3
    fun next(): Float {
        state = state * 1103515245 + 12345
        return ((state ushr 16) and 0x7FFF) / 32767f
    }
    List(9) {
        ParticleSeed(
            xFraction = next(),
            speed = 0.020f + next() * 0.025f,
            phase = next(),
            // radiusDp slot carries the letter size in sp here.
            radiusDp = 7f + next() * 6f,
            alpha = 0.12f + next() * 0.28f,
            sway = 1.5f + next() * 3.5f,
        )
    }
}

/**
 * Empty-home rising silver particles (Figma frame 10): a quiet
 * starfield of theme-tinted dots rising slowly behind the
 * greeting, only before the chat starts. [active] fades the
 * field out (chat begun) and then the clock stops; [paused]
 * (drawer open) freezes it in place; backgrounding pauses via
 * the lifecycle; reduced motion draws one static field. Draw
 * phase only — the clock never recomposes the chat.
 */
@Composable
fun RisingParticles(
    active: Boolean,
    paused: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val resumed = rememberLifecycleResumed()
    val fade by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(450, easing = EaseOutQuint),
        label = "particlesFade",
    )
    val timeState = remember { mutableFloatStateOf(0f) }
    val running = active && !paused && !reduced && resumed
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var startMs = -1L
        val base = timeState.floatValue
        while (true) {
            withFrameMillis { frameMs ->
                if (startMs < 0L) startMs = frameMs
                timeState.floatValue = base + (frameMs - startMs) / 1000f
            }
        }
    }
    if (fade <= 0.01f && !active) return
    val tint = MaterialTheme.colorScheme.primary
    val bubble = MaterialTheme.colorScheme.primaryContainer
    Canvas(modifier = modifier.fillMaxSize()) {
        val t = if (reduced) 0f else timeState.floatValue
        PARTICLE_SEEDS.forEachIndexed { index, seed ->
            // Rise: phase + speed*t wrapped over the height, so a
            // particle leaving the top re-enters at the bottom.
            val rise = (seed.phase + seed.speed * t) % 1f
            val y = size.height * (1f - rise)
            val x = size.width * seed.xFraction +
                sin((t * 0.25f + seed.phase * 6.28f)) * seed.sway.dp.toPx() * 0.4f
            // Fade near the top/bottom edges so wrapping is invisible.
            val edgeFade = (rise * 6f).coerceAtMost(1f) *
                ((1f - rise) * 6f).coerceAtMost(1f)
            drawCircle(
                color = (if (index % 3 == 0) bubble else tint)
                    .copy(alpha = seed.alpha * edgeFade * fade),
                radius = seed.radiusDp.dp.toPx(),
                center = Offset(x, y),
            )
        }
    }
}

// ------------------------------------------------------------------ wake

/**
 * Wake Zzz (Figma frame 08): three Z's floating up and to the
 * right, shrinking as they rise, top-right of the last message,
 * over a slow field of small rising "z" particles in the home
 * dots' silver style.
 * Tapping the Zzz reloads the previous model (the accessibility
 * path — shake is never the only way); the small disc beside it
 * dismisses. While [loading], the Zzz holds still and dimmed
 * and taps are inert — an honest loading state, with the
 * capsule hint carrying the words. Reduced motion: static Zzz.
 */
@Composable
fun WakeZzz(
    loading: Boolean,
    wakeContentDescription: String,
    dismissContentDescription: String,
    onWake: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val resumed = rememberLifecycleResumed()
    val timeState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduced, resumed, loading) {
        if (reduced || !resumed || loading) return@LaunchedEffect
        var startMs = -1L
        val base = timeState.floatValue
        while (true) {
            withFrameMillis { frameMs ->
                if (startMs < 0L) startMs = frameMs
                timeState.floatValue = base + (frameMs - startMs) / 1000f
            }
        }
    }
    // Shake feedback (user, 2026-12-12): when the wake fires and
    // loading starts, the rising z's freeze where they are (the
    // clock above stops), hang for a beat, then tumble down with
    // a little scatter and bounce while the model loads — a bit
    // of fun, still silver and soft. Tap-to-wake gets the same
    // feedback. Reduced motion: no fall, just the dimmed hold.
    // If loading ends without a model (failure), the fall resets
    // and the field rises again from where it froze.
    val fall = remember { Animatable(0f) }
    LaunchedEffect(loading, reduced) {
        if (loading && !reduced) {
            fall.snapTo(0f)
            kotlinx.coroutines.delay(200)
            fall.animateTo(1f, tween(1150, easing = androidx.compose.animation.core.LinearEasing))
        } else if (!loading) {
            fall.snapTo(0f)
        }
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 76.dp)
                // Full strength through the freeze, dimming as
                // the z's fall, then the honest dimmed hold.
                .alpha(
                    when {
                        !loading -> 1f
                        reduced -> 0.45f
                        else -> 1f - 0.55f * fall.value
                    },
                )
                .clickable(enabled = !loading, onClick = onWake)
                .semantics { contentDescription = wakeContentDescription },
        ) {
            // Rising "z" particles behind the Zzz, same silver
            // style and slow drift as the home dot field. The
            // shared clock already freezes under reduced motion
            // and while loading, so this renders one static
            // field then — no separate handling needed.
            val zTint = MaterialTheme.colorScheme.primary
            val zBubble = MaterialTheme.colorScheme.primaryContainer
            val zPaint = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    typeface = android.graphics.Typeface.create(
                        "sans-serif-light",
                        android.graphics.Typeface.NORMAL,
                    )
                    textAlign = android.graphics.Paint.Align.CENTER
                }
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = timeState.floatValue
                // Fall clock: 0 while rising/frozen, then seconds
                // of falling (the Animatable spans 1.15 s).
                val fallT = fall.value * 1.15f
                val floorY = size.height - 3.dp.toPx()
                val gravity = 620.dp.toPx() // px/s^2, playful not harsh
                WAKE_Z_SEEDS.forEachIndexed { index, seed ->
                    val rise = (seed.phase + seed.speed * t) % 1f
                    val startY = size.height * (1f - rise)
                    var x = size.width * seed.xFraction +
                        sin((t * 0.2f + seed.phase * 6.28f)) *
                        seed.sway.dp.toPx() * 0.4f
                    var y = startY
                    var rotation = 0f
                    var fallFade = 1f
                    if (fallT > 0f) {
                        // Each z drops from where it froze, with a
                        // slight per-seed delay so they don't fall
                        // in lockstep, tumbling and scattering a
                        // little, then one soft bounce on the floor.
                        val localT = (fallT - seed.phase * 0.12f)
                            .coerceAtLeast(0f)
                        val drop = 0.5f * gravity * localT * localT
                        val room = (floorY - startY).coerceAtLeast(0f)
                        y = if (drop <= room) {
                            startY + drop
                        } else {
                            val hitT = sqrt(2f * room / gravity)
                            val after = localT - hitT
                            val bounce = room * 0.22f *
                                kotlin.math.exp(-3.2f * after) *
                                kotlin.math.abs(sin(after * 11f))
                            floorY - bounce
                        }
                        val scatterDir = (seed.xFraction - 0.5f) * 2f
                        x += scatterDir * drop.coerceAtMost(room) * 0.18f
                        rotation = scatterDir * localT * 190f +
                            (if (index % 2 == 0) 1f else -1f) * localT * 70f
                        fallFade = (1f - (fall.value - 0.55f) / 0.45f)
                            .coerceIn(0f, 1f)
                    }
                    val edgeFade = (rise * 5f).coerceAtMost(1f) *
                        ((1f - rise) * 5f).coerceAtMost(1f)
                    zPaint.textSize = seed.radiusDp.sp.toPx()
                    zPaint.color = (if (index % 3 == 0) zBubble else zTint)
                        .copy(alpha = seed.alpha * edgeFade * fallFade)
                        .toArgb()
                    val native = drawContext.canvas.nativeCanvas
                    if (rotation != 0f) {
                        native.save()
                        native.rotate(rotation, x, y)
                        native.drawText("z", x, y, zPaint)
                        native.restore()
                    } else {
                        native.drawText("z", x, y, zPaint)
                    }
                }
            }
            // Largest Z lowest-left, smallest highest-right, each
            // bobbing on its own phase — floating up and away.
            val zs = listOf(
                Triple(28.sp, 0.dp, 34.dp),
                Triple(20.sp, 26.dp, 16.dp),
                Triple(14.sp, 44.dp, 2.dp),
            )
            zs.forEachIndexed { index, (fontSize, x, y) ->
                val bob = if (reduced || loading) {
                    0f
                } else {
                    // Read in composition: three tiny texts, the
                    // recomposition cost is negligible and bounded
                    // to this overlay while wake is showing.
                    sin(timeState.floatValue * 1.6f + index * 1.1f) * 2.5f
                }
                // Startled hop as the z's drop: a tiny jump and
                // tilt, settling back — same playful beat.
                val hop = sin(fall.value * PI.toFloat()) *
                    (1f - fall.value)
                Text(
                    text = "Z",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSize,
                        fontWeight = FontWeight.Light,
                    ),
                    color = ink.copy(alpha = 0.85f - index * 0.18f),
                    modifier = Modifier
                        .offset(x = x, y = y + bob.dp - (hop * 4f).dp)
                        .graphicsLayer {
                            rotationZ = -hop * (5f + index * 3f)
                        },
                )
            }
        }
        // Dismiss disc: a small soft circle with the Keyline x.
        Surface(
            onClick = onDismiss,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, kimiDividerColor()),
            modifier = Modifier
                .padding(top = 40.dp)
                .size(28.dp)
                .then(kimiSoftShadow(CircleShape, 6.dp)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_x),
                    contentDescription = dismissContentDescription,
                    tint = kimiMutedTextColor(),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * Shake-to-wake: accelerometer listener registered ONLY while
 * [enabled] (the wake state is showing and not already loading).
 * A shake is two strong peaks (≥2.6 g total, gravity included)
 * within one second, peaks at least 220 ms apart — normal
 * handling, walking and picking the phone up stay well under
 * that, and a single knock never fires it. After firing, a 2 s
 * cooldown plus [enabled] dropping (loading starts) debounces
 * repeats. No sensor / any failure: silently inert, the tap
 * paths still work — never a crash.
 */
@Composable
fun rememberShakeToWake(enabled: Boolean, onShake: () -> Unit) {
    val context = LocalContext.current
    val currentOnShake by rememberUpdatedState(onShake)
    DisposableEffect(enabled, context) {
        if (!enabled) return@DisposableEffect onDispose { }
        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || accelerometer == null) {
            return@DisposableEffect onDispose { }
        }
        var firstPeakMs = 0L
        var lastPeakMs = 0L
        var cooldownUntilMs = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = event.timestamp / 1_000_000L
                if (now < cooldownUntilMs) return
                val x = event.values.getOrNull(0) ?: return
                val y = event.values.getOrNull(1) ?: return
                val z = event.values.getOrNull(2) ?: return
                val gForce = sqrt(x * x + y * y + z * z) /
                    SensorManager.GRAVITY_EARTH
                if (gForce < 2.6f) return
                if (now - lastPeakMs < 220L) return
                lastPeakMs = now
                if (firstPeakMs == 0L || now - firstPeakMs > 1000L) {
                    firstPeakMs = now
                } else {
                    firstPeakMs = 0L
                    cooldownUntilMs = now + 2000L
                    currentOnShake()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        runCatching {
            sensorManager.registerListener(
                listener,
                accelerometer,
                SensorManager.SENSOR_DELAY_GAME,
            )
        }
        onDispose {
            runCatching { sensorManager.unregisterListener(listener) }
        }
    }
}

// ------------------------------------------------------- picker disc fx

/**
 * Neumorphic press effect for the picker Load/Unload disc
 * (Figma frame 06, jolly-robin-0): at rest the disc floats on a
 * soft shadow; pressed, it sinks — scale 0.94 with an inner
 * top shadow, like a physical button going in. Icon only, no
 * text label (user, 2026-12-12); the signs stay ours.
 */
@Composable
fun Modifier.neumorphicDiscPress(pressed: Boolean): Modifier {
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = if (reduced) snap() else tween(160, easing = EaseOutQuint),
        label = "pickerDiscPress",
    )
    val sink by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(160, easing = EaseOutQuint),
        label = "pickerDiscSink",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (sink > 0.01f) {
                // Inner shadow: dark wash from the top edge,
                // light lip at the bottom — the disc reads sunk.
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.20f * sink),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.35f * sink),
                        ),
                        startY = 0f,
                        endY = size.height,
                    ),
                    radius = size.minDimension / 2f,
                    center = Offset(size.width / 2f, size.height / 2f),
                )
            }
        }
}

/** Hairline used by the wake caption pill (0.5 dp, theme divider). */
@Composable
fun wakeCaptionBorder(): androidx.compose.foundation.BorderStroke =
    androidx.compose.foundation.BorderStroke(0.5.dp, hairlineColor())
