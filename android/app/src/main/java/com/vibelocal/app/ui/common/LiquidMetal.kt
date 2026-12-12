package com.vibelocal.app.ui.common

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vibelocal.app.ui.theme.LocalVibeDark

/**
 * Liquid-metal ring (visual-effects round, 2026-12-12).
 *
 * Inspiration: metal-fx (metal.jakubantalik.com, MIT) — an animated
 * liquid-metal ring around buttons/chips, silver preset — recreated
 * natively in Compose; no web code copied. The shader below is our
 * own AGSL, written for this app: a slow angular flow through the
 * SILVER theme palette (deep #67707A, ring #B7BFC7, bubble #D9DDE2,
 * white highlight), with a brighter variant for the dark theme. It
 * is deliberately subtle — a thin 1.5–2 dp ring at the element's
 * edge, never a fill — so labels and icons stay fully legible and
 * the light design is not fought.
 *
 * Degradation (the glass-crash lesson: every effect path degrades
 * gracefully, never crashes, never blanks):
 * - API 33+: animated AGSL [RuntimeShader] ring. Shader creation
 *   and uniform updates are wrapped in runCatching; any failure
 *   falls back to the static gradient ring.
 * - Below API 33, or under reduced motion
 *   ([rememberReducedMotion]): a static silver sweep-gradient ring
 *   in the same palette — same read, no motion.
 * - [active] = false: no ring at all (the plain current look),
 *   e.g. the disabled send disc or the closed drawer.
 * - Animation pauses when the element leaves composition /
 *   detaches, when the lifecycle drops below RESUMED, and when
 *   [active] is false. The clock state is read in the draw phase
 *   only, so frames invalidate drawing, never recomposition.
 *
 * Applied tastefully to primary actions only: the active send
 * disc, the drawer New chat capsule, the Models Download pill,
 * the picker Load disc, and the chat-top model pill.
 */

/** True while the lifecycle is at least RESUMED (animation gate). */
@Composable
internal fun rememberLifecycleResumed(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState
                .isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return resumed
}

/**
 * Our own AGSL liquid-metal ring shader. Angular flow: two slow
 * sine waves around the element centre mix deep silver into mid
 * silver, and a narrow highlight band drifts around the ring.
 * Periods are long (tens of seconds) — the motion is a sheen,
 * not a spinner.
 */
private const val LIQUID_METAL_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float dark;

half4 main(float2 fragCoord) {
    float2 p = (fragCoord - resolution * 0.5) / max(resolution.x, resolution.y);
    float angle = atan(p.y, p.x);

    // SILVER palette, light and dark variants.
    float3 deepL = float3(0.404, 0.439, 0.478);   // #67707A primaryLight
    float3 midL = float3(0.718, 0.749, 0.780);    // #B7BFC7 ring
    float3 lightL = float3(0.851, 0.867, 0.886);  // #D9DDE2 bubble
    float3 deepD = float3(0.541, 0.576, 0.612);   // #8A939C
    float3 midD = float3(0.718, 0.749, 0.780);    // #B7BFC7 ring
    float3 lightD = float3(0.910, 0.922, 0.933);  // #E8EBEE
    float3 deep = mix(deepL, deepD, dark);
    float3 mid = mix(midL, midD, dark);
    float3 light = mix(lightL, lightD, dark);

    float flow = 0.5 + 0.5 * sin(angle * 2.0 - time * 0.45
        + 1.3 * sin(angle * 3.0 + time * 0.22));
    float band = pow(
        0.5 + 0.5 * sin(angle - time * 0.30
            + 0.8 * sin(angle * 2.0 - time * 0.18)),
        6.0
    );
    float sheen = 0.5 - p.y;

    float3 col = mix(deep, mid, smoothstep(0.15, 0.85, flow));
    col = mix(col, light, band * 0.85);
    col = mix(col, float3(1.0), band * sheen * 0.35);
    return half4(col, 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidMetalShader(): RuntimeShader =
    RuntimeShader(LIQUID_METAL_AGSL)

/** Static silver sweep gradient — the below-API-33 / reduced-motion ring. */
private fun staticSilverBrush(dark: Boolean, center: Offset): Brush =
    Brush.sweepGradient(
        colors = if (dark) {
            listOf(
                Color(0xFF8A939C), Color(0xFFE8EBEE), Color.White,
                Color(0xFFB7BFC7), Color(0xFF8A939C),
            )
        } else {
            listOf(
                Color(0xFF67707A), Color(0xFFD9DDE2), Color.White,
                Color(0xFFB7BFC7), Color(0xFF67707A),
            )
        },
        center = center,
    )

/**
 * Draws the liquid-metal ring just inside this element's edge,
 * following [shape]. Place after size/height in the modifier
 * chain; the ring is drawn over the element's own background but
 * only at the perimeter, so content stays legible.
 */
@Composable
fun Modifier.liquidMetalRing(
    shape: Shape,
    active: Boolean = true,
    ringWidth: Dp = 1.75.dp,
): Modifier {
    val dark = LocalVibeDark.current
    val reduced = rememberReducedMotion()
    val resumed = rememberLifecycleResumed()
    val visibleState = remember { mutableStateOf(false) }
    val timeState = remember { mutableFloatStateOf(0f) }

    // Shader creation can fail on odd drivers; never let it take
    // the screen down — null means the static gradient ring.
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createLiquidMetalShader() }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(shader) { shader?.let { ShaderBrush(it) } }
    val animate = active && shader != null && !reduced

    // Frame clock: runs only while the ring is active, attached,
    // and the app is resumed. Reading/writing the state object
    // (not a delegate) keeps frames in the draw phase.
    LaunchedEffect(animate, resumed, visibleState.value) {
        if (!animate || !resumed || !visibleState.value) return@LaunchedEffect
        var startMs = -1L
        val baseSeconds = timeState.floatValue
        while (true) {
            withFrameMillis { frameMs ->
                if (startMs < 0L) startMs = frameMs
                timeState.floatValue =
                    baseSeconds + (frameMs - startMs) / 1000f
            }
        }
    }

    return this
        .onGloballyPositioned { visibleState.value = it.isAttached }
        .drawWithContent {
            drawContent()
            if (!active) return@drawWithContent
            val ringPx = ringWidth.toPx()
            val inset = ringPx / 2f
            val outlineSize = Size(
                width = (size.width - ringPx).coerceAtLeast(1f),
                height = (size.height - ringPx).coerceAtLeast(1f),
            )
            val outline = shape.createOutline(outlineSize, layoutDirection, this)
            val brush: Brush = if (shader != null && shaderBrush != null && !reduced) {
                val ok = runCatching {
                    shader.setFloatUniform("resolution", size.width, size.height)
                    shader.setFloatUniform("time", timeState.floatValue)
                    shader.setFloatUniform("dark", if (dark) 1f else 0f)
                }.isSuccess
                if (ok) {
                    shaderBrush
                } else {
                    staticSilverBrush(dark, Offset(size.width / 2f, size.height / 2f))
                }
            } else {
                staticSilverBrush(dark, Offset(size.width / 2f, size.height / 2f))
            }
            withTransform({ translate(inset, inset) }) {
                // No DrawScope.drawOutline in this Compose version;
                // stroke the outline by kind instead.
                val stroke = Stroke(width = ringPx)
                when (outline) {
                    is Outline.Rectangle -> drawRect(
                        brush = brush,
                        topLeft = outline.rect.topLeft,
                        size = outline.rect.size,
                        style = stroke,
                    )
                    is Outline.Rounded -> drawRoundRect(
                        brush = brush,
                        topLeft = Offset(
                            outline.roundRect.left,
                            outline.roundRect.top,
                        ),
                        size = Size(
                            outline.roundRect.width,
                            outline.roundRect.height,
                        ),
                        cornerRadius = outline.roundRect.topLeftCornerRadius,
                        style = stroke,
                    )
                    is Outline.Generic -> drawPath(
                        path = outline.path,
                        brush = brush,
                        style = stroke,
                    )
                }
            }
        }
}
