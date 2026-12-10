package com.vibelocal.app.ui.chat

import android.graphics.Bitmap as AndroidBitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Real glass for the chat composer pill — and only the composer pill.
 *
 * How it works: the message list is recorded once into an offscreen
 * [GraphicsLayer] whenever its backdrop changes (new / edited message,
 * scroll settling, theme change, resize). That capture is downscaled to
 * half resolution and blurred with a small radius, then the composer
 * draws the slice of it that lies behind the pill. On API 33+ an AGSL
 * shader bends the sample near the rim (a light refraction pull toward
 * the centre, fading fast away from the edge); on API 31–32 the blurred
 * slice is drawn plainly; below API 31 — or if capture or the shader
 * fails at any point — the pill falls back to the frosted look (the
 * Wave M surface colour at 86% + the same outline border), never a
 * blank box.
 *
 * The effect is static at rest: no animation, no per-frame work. Work
 * happens only on a backdrop change — one capture, one downscale +
 * blur, one shader rebuild — and the shader then runs only over the
 * pill's own small area, only when something redraws it.
 *
 * Look constants are adapted from the Liquid Glass UI kit's GlassCard
 * (see THIRD_PARTY_NOTICES.md): 3 px blur, a tint over the blurred
 * backdrop, a rim that pulls the backdrop toward the centre. The kit's
 * WebGL2 engine does not run in Compose, so no kit code is used — only
 * the look values, lightened for this pill (smaller tint coverage,
 * gentler saturation lift, an 8 dp refraction pull).
 */
private const val DOWNSCALE = 0.5f

/** Blur radius on the half-resolution capture — ≈ the kit's 3 px once upscaled. */
private const val BLUR_RADIUS_PX = 4f

/** Tint coverage over the blurred backdrop (kit GlassCard: 0.85 light / 0.62 dark). */
private const val TINT_ALPHA_LIGHT = 0.65f
private const val TINT_ALPHA_DARK = 0.58f

/** Colour vividness lift (kit: 1.5x). Kept gentle. */
private const val SATURATION = 1.2f

/** How far the rim pulls the backdrop toward the centre, at the edge. */
private const val REFRACT_DP = 8f

/** Fraction of the pill's smaller side over which the pull fades to zero. */
private const val BAND_FRACTION = 0.22f

/** Dark-theme hairline rim (kit: light glass draws no line). */
private const val RIM_ALPHA_DARK = 0.28f

/** Frosted fallback fill (Wave M surface colour, slightly translucent). */
private const val FROSTED_ALPHA = 0.86f

/** Pill corner radius, dp — the same 28 dp the Wave M composer used. */
internal const val CORNER_RADIUS_DP = 28f

/** Longest a streaming reply waits between re-captures. */
private const val CONTENT_DEBOUNCE_MS = 150L

/** Longest an active scroll waits between re-captures. */
private const val SCROLL_SAMPLE_MS = 200L

/**
 * Holds the glass backdrop: the capture layer, the blurred bitmap, and
 * the pill / list geometry (all in window pixels, so the crop needs no
 * density conversion).
 */
class GlassBackdropState internal constructor(val layer: GraphicsLayer) {
    var captureRequested by mutableStateOf(false)
        private set

    /** Set in the draw pass when a capture was recorded; read by the capture loop. */
    var recorded: Boolean = false

    /** Blurred half-resolution capture of the message list, or null before the first capture. */
    var blurred: ImageBitmap? by mutableStateOf(null)
        private set

    /** Blurred bitmap pixels per list pixel. */
    var bitmapScale: Float = 0f
        private set

    var listWindowPos by mutableStateOf(IntOffset.Zero)
        private set
    var listSize by mutableStateOf(IntSize.Zero)
        private set
    var pillWindowPos by mutableStateOf(IntOffset.Zero)
        private set

    fun requestCapture() {
        captureRequested = true
    }

    internal fun captureDone() {
        captureRequested = false
    }

    internal fun onCaptured(bitmap: ImageBitmap, scale: Float) {
        blurred = bitmap
        bitmapScale = scale
    }

    fun updateListGeometry(windowPos: IntOffset, size: IntSize) {
        val sizeChanged = listSize != size
        listWindowPos = windowPos
        listSize = size
        if (sizeChanged) requestCapture()
    }

    fun updatePillGeometry(windowPos: IntOffset) {
        pillWindowPos = windowPos
    }
}

/**
 * Wires the capture triggers for [state]: content or theme changes
 * (debounced, so a streaming reply does not re-capture per token),
 * scroll settling, and a throttled re-capture while scrolling. The
 * capture itself runs in [LaunchedEffect]: wait for the recording draw
 * pass, read the layer, blur it off the main thread.
 */
@Composable
fun rememberGlassBackdrop(
    listState: LazyListState,
    contentKey: Any?,
    isDark: Boolean,
): GlassBackdropState {
    val layer = rememberGraphicsLayer()
    val state = remember(layer) { GlassBackdropState(layer) }

    LaunchedEffect(contentKey, isDark) {
        snapshotFlow { contentKey }.debounce(CONTENT_DEBOUNCE_MS).collect {
            state.requestCapture()
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) state.requestCapture()
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.sample(SCROLL_SAMPLE_MS).collect {
            state.requestCapture()
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.captureRequested }.collect { requested ->
            if (!requested) return@collect
            // The recording draw pass runs in the next frame(s).
            withFrameNanos {}
            withFrameNanos {}
            if (!state.recorded) {
                state.captureDone()
                return@collect
            }
            state.recorded = false
            val bitmap = runCatching { state.layer.toImageBitmap() }.getOrNull()
            state.captureDone()
            if (bitmap == null || bitmap.width < 2 || bitmap.height < 2) return@collect
            val blurred = withContext(Dispatchers.Default) { blurDownscaled(bitmap) }
                ?: return@collect
            state.onCaptured(blurred.asImageBitmap(), blurred.width.toFloat() / bitmap.width)
        }
    }
    return state
}

/** Downscale to half resolution and blur. Null on API < 31 (no RenderEffect). */
private fun blurDownscaled(src: ImageBitmap): AndroidBitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val androidSrc = src.asAndroidBitmap()
    val width = (androidSrc.width * DOWNSCALE).roundToInt().coerceAtLeast(1)
    val height = (androidSrc.height * DOWNSCALE).roundToInt().coerceAtLeast(1)
    val out = AndroidBitmap.createBitmap(width, height, AndroidBitmap.Config.ARGB_8888)
    // RenderEffect applies to a View or a RenderNode, never to a Paint
    // (Paint has no setRenderEffect) — so the blur lives on a node that
    // records the downscaled capture, and the node is drawn into the
    // output bitmap. The filter paint keeps the downscale smooth.
    val node = RenderNode("glassBlur").apply {
        setPosition(0, 0, width, height)
        setRenderEffect(
            RenderEffect.createBlurEffect(BLUR_RADIUS_PX, BLUR_RADIUS_PX, Shader.TileMode.CLAMP),
        )
    }
    val recording = node.beginRecording()
    recording.drawBitmap(
        androidSrc,
        null,
        AndroidRect(0, 0, width, height),
        AndroidPaint().apply { isFilterBitmap = true },
    )
    node.endRecording()
    AndroidCanvas(out).drawRenderNode(node)
    return out
}

/**
 * Records the message list into [state]'s layer when a capture was
 * requested, and draws it normally otherwise. Apply to the LazyColumn
 * itself — never to a parent that also holds the composer, or the pill
 * would capture itself.
 */
fun Modifier.glassBackdropCapture(state: GlassBackdropState): Modifier = drawWithContent {
    if (state.captureRequested) {
        state.layer.record { this@drawWithContent.drawContent() }
        drawLayer(state.layer)
        state.recorded = true
    } else {
        drawContent()
    }
}

private const val GLASS_SHADER = """
    uniform shader backdrop;
    uniform vec2 size;
    uniform float cornerRadius;
    uniform float refractPx;
    uniform float bandPx;
    uniform vec4 tint;
    uniform float tintAlpha;
    uniform float saturation;

    float sdRoundBox(vec2 p, vec2 b, float r) {
        vec2 q = abs(p) - b + r;
        return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    vec4 main(vec2 fragCoord) {
        vec2 center = size * 0.5;
        vec2 p = fragCoord - center;
        // Distance from the rim, positive inside the pill.
        float edgeDist = clamp(-sdRoundBox(p, center, cornerRadius), 0.0, bandPx);
        // Pull toward the centre: strongest at the rim, gone bandPx inside.
        float pull = refractPx * (1.0 - smoothstep(0.0, bandPx, edgeDist));
        vec2 dir = p / max(length(p), 0.001);
        vec4 c = backdrop.eval(fragCoord - dir * pull);
        float luma = dot(c.rgb, vec3(0.299, 0.587, 0.114));
        c.rgb = mix(vec3(luma), c.rgb, saturation);
        c.rgb = mix(c.rgb, tint.rgb, tintAlpha);
        return vec4(c.rgb, 1.0);
    }
"""

/** Builds the AGSL paint for the current blurred bitmap and pill geometry. Null on failure. */
private fun buildGlassPaint(
    blurred: ImageBitmap,
    offsetInListPx: IntOffset,
    scale: Float,
    tint: Color,
): Paint? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return try {
        val bitmapShader = BitmapShader(
            blurred.asAndroidBitmap(),
            Shader.TileMode.CLAMP,
            Shader.TileMode.CLAMP,
        )
        // Bitmap coords = (pill-local coords + pill offset in the list) * scale.
        bitmapShader.setLocalMatrix(
            AndroidMatrix().apply {
                setScale(scale, scale)
                postTranslate(offsetInListPx.x * scale, offsetInListPx.y * scale)
            },
        )
        val shader = RuntimeShader(GLASS_SHADER)
        shader.setInputShader("backdrop", bitmapShader)
        shader.setColorUniform("tint", tint.toArgb())
        Paint().apply { asFrameworkPaint().shader = shader }
    } catch (_: Exception) {
        null
    }
}

/**
 * The glass background for the composer pill. Draws, in order of
 * preference: the AGSL refraction over the real blurred backdrop
 * (API 33+), the blurred backdrop plainly with tint and rim
 * (API 31–32), or the frosted fallback (API < 31, no capture yet, or
 * any failure). The shader paint is built in the cache block, so it is
 * rebuilt only when the bitmap, the geometry, or the theme changes —
 * never per frame.
 *
 * [tint] / [surface] / [outline] are the theme's own tokens: the tint
 * is the surface colour laid over the blurred backdrop, and the
 * fallback is the Wave M surface + outline border.
 */
fun Modifier.glassComposerBackground(
    state: GlassBackdropState,
    isDark: Boolean,
    tint: Color,
    surface: Color,
    outline: Color,
): Modifier = drawWithCache {
    val blurred = state.blurred
    val scale = state.bitmapScale
    val offsetInListPx = state.pillWindowPos - state.listWindowPos
    val radiusPx = CORNER_RADIUS_DP.dp.toPx()
    val tintAlpha = if (isDark) TINT_ALPHA_DARK else TINT_ALPHA_LIGHT
    val agslPaint = if (blurred != null && scale > 0f) {
        buildGlassPaint(blurred, offsetInListPx, scale, tint)
    } else {
        null
    }
    onDrawBehind {
        when {
            agslPaint != null -> {
                val shader = agslPaint.asFrameworkPaint().shader as RuntimeShader
                shader.setFloatUniform("size", size.width, size.height)
                shader.setFloatUniform("cornerRadius", radiusPx)
                shader.setFloatUniform("refractPx", REFRACT_DP.dp.toPx())
                shader.setFloatUniform("bandPx", minOf(size.width, size.height) * BAND_FRACTION)
                shader.setFloatUniform("tintAlpha", tintAlpha)
                shader.setFloatUniform("saturation", SATURATION)
                drawIntoCanvas { canvas ->
                    canvas.drawRoundRect(
                        0f,
                        0f,
                        size.width,
                        size.height,
                        radiusPx,
                        radiusPx,
                        agslPaint,
                    )
                }
                // Rim: the kit draws no line on light glass and a white
                // hairline on dark. This pill keeps a hairline in both
                // themes — the theme's outline on light, white 0.28 on
                // dark — because it is a text input, and an input needs
                // a visible boundary against its backdrop. At 1 px it
                // stays light; without it the light edge vanished into
                // the page in visual QA.
                drawRoundRect(
                    color = if (isDark) {
                        Color.White.copy(alpha = RIM_ALPHA_DARK)
                    } else {
                        outline
                    },
                    style = Stroke(1.dp.toPx()),
                    cornerRadius = CornerRadius(radiusPx),
                )
            }
            blurred != null && scale > 0f &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val srcOffset = IntOffset(
                    (offsetInListPx.x * scale).roundToInt(),
                    (offsetInListPx.y * scale).roundToInt(),
                ).let { raw ->
                    // Stay inside the bitmap: the pill sits at the very
                    // bottom of the list viewport, so rounding can push
                    // the crop one pixel past the edge.
                    IntOffset(
                        raw.x.coerceIn(0, (blurred.width - 1).coerceAtLeast(0)),
                        raw.y.coerceIn(0, (blurred.height - 1).coerceAtLeast(0)),
                    )
                }
                val srcSize = IntSize(
                    (size.width * scale).roundToInt()
                        .coerceIn(1, (blurred.width - srcOffset.x).coerceAtLeast(1)),
                    (size.height * scale).roundToInt()
                        .coerceIn(1, (blurred.height - srcOffset.y).coerceAtLeast(1)),
                )
                val clip = Path().apply {
                    addRoundRect(
                        RoundRect(0f, 0f, size.width, size.height, CornerRadius(radiusPx)),
                    )
                }
                clipPath(clip) {
                    drawImage(
                        image = blurred,
                        srcOffset = srcOffset,
                        srcSize = srcSize,
                        dstOffset = IntOffset.Zero,
                        dstSize = size.toIntSize(),
                    )
                    drawRect(color = tint.copy(alpha = tintAlpha))
                }
                drawRoundRect(
                    color = if (isDark) {
                        Color.White.copy(alpha = RIM_ALPHA_DARK)
                    } else {
                        outline
                    },
                    style = Stroke(1.dp.toPx()),
                    cornerRadius = CornerRadius(radiusPx),
                )
            }
            else -> {
                // Frosted fallback: the Wave M look, slightly translucent.
                drawRoundRect(
                    color = surface.copy(alpha = FROSTED_ALPHA),
                    cornerRadius = CornerRadius(radiusPx),
                )
                drawRoundRect(
                    color = outline,
                    style = Stroke(1.dp.toPx()),
                    cornerRadius = CornerRadius(radiusPx),
                )
            }
        }
    }
}
