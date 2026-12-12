package com.vibelocal.app.ui.common

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.hairlineColor

/**
 * Micro-interactions polish round (user-approved patterns from
 * microinteractions.dev, reimplemented natively in Compose — no web
 * code copied). Shared timing/easing tokens live here so every
 * surface moves the same way:
 *
 * - ease-out-quint = cubic-bezier(0.22, 1, 0.36, 1): tab indicator
 *   slide (250 ms), text swap (220 ms in / 160 ms out), hold
 *   progress unwind (180 ms), drag-reorder gap (250 ms).
 * - ease-out-expo = cubic-bezier(0.16, 1, 0.3, 1): chevron morph
 *   (190 ms).
 * - hold-to-confirm: 1200 ms hold, early release cancels.
 *
 * Reduced motion: when the system animator duration scale is 0
 * (Settings → Accessibility / developer "animations off"), every
 * animation here snaps to its end state instead of animating. The
 * hold itself is a confirmation gesture, not motion, so its
 * duration stays — only the unwind snaps.
 */
val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** True when the system animator duration scale is 0 (reduced motion). */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
}

/**
 * A button label that swaps with the text-swap timing (220 ms in /
 * 160 ms out, ease-out-quint, small rise). [reserveLabels] are laid
 * out invisibly underneath so the box always reserves the widest
 * label's width — the button never jumps when the label changes
 * (Download ↔ Pause/Resume, Copy ↔ Copied). The invisible copies
 * carry no semantics, so TalkBack reads only the real label.
 */
@Composable
fun SwapText(
    label: String,
    reserveLabels: List<String> = listOf(label),
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        reserveLabels.forEach { reserve ->
            Text(
                text = reserve,
                style = style,
                color = Color.Transparent,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                if (reduced) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(tween(220, easing = EaseOutQuint)) +
                        slideInVertically(tween(220, easing = EaseOutQuint)) { it / 3 }) togetherWith
                        fadeOut(tween(160, easing = EaseOutQuint))
                }
            },
            label = "swapText",
        ) { current ->
            Text(text = current, style = style, color = color, maxLines = 1)
        }
    }
}

/**
 * Chevron that morphs with state: the right chevron rotates to
 * point down (90°) over 190 ms ease-out-expo when [expanded], and
 * back when collapsed. One drawable, rotated — never a drawable
 * swap, so the motion is continuous.
 */
@Composable
fun MorphChevron(
    expanded: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = if (reduced) snap() else tween(190, easing = EaseOutExpo),
        label = "chevronMorph",
    )
    androidx.compose.material3.Icon(
        painter = painterResource(R.drawable.ic_keyline_chevron_right),
        contentDescription = null,
        tint = tint,
        modifier = modifier.rotate(rotation),
    )
}

/**
 * Hold-to-confirm for destructive actions: press and hold for
 * 1200 ms while a fill sweeps the pill; releasing early cancels
 * and the fill unwinds over 180 ms ease-out-quint. Completing the
 * hold fires [onConfirm] exactly once.
 *
 * Accessibility: hold must never be the only path. The pill
 * exposes a semantics click action, so TalkBack / switch-access
 * users activate it with their normal activate gesture (double-tap
 * / switch press) without holding; it also always sits inside the
 * existing confirm dialog, which stays reachable by a normal tap
 * on the Delete entry that opens it.
 */
@Composable
fun HoldToConfirmButton(
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    holdMs: Int = 1200,
) {
    val reduced = rememberReducedMotion()
    val progress = remember { Animatable(0f) }
    var pressed by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            confirmed = false
            progress.animateTo(1f, tween(holdMs, easing = LinearEasing))
            if (progress.value >= 1f && !confirmed) {
                confirmed = true
                onConfirm()
            }
        } else if (!confirmed && progress.value > 0f) {
            if (reduced) {
                progress.snapTo(0f)
            } else {
                progress.animateTo(0f, tween(180, easing = EaseOutQuint))
            }
        }
    }
    val error = MaterialTheme.colorScheme.error
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .border(0.5.dp, error.copy(alpha = 0.55f), CircleShape)
            .background(hairlineColor().copy(alpha = 0.25f))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = label) {
                    if (!confirmed) {
                        confirmed = true
                        onConfirm()
                    }
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                )
            },
    ) {
        // Fill sweep: width follows hold progress, clipped by the pill.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(progress.value)
                .background(error.copy(alpha = 0.16f)),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp),
            color = error,
            maxLines = 1,
        )
    }
}
