package com.vibelocal.app.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.core.Maker
import com.vibelocal.app.ui.theme.LocalVibeDark
import com.vibelocal.app.ui.theme.hairlineColor
import com.vibelocal.app.ui.theme.kimiSoftSurfaceColor

/**
 * A maker's real brand mark, shown next to the model name (chat
 * pill, picker rows, Models list) like the user's reference.
 * Sources + licence notes: THIRD_PARTY_NOTICES.md. Vector where a
 * clean one exists (Simple Icons), 96 px PNG otherwise (official
 * HF org avatars; Google's own multicolour G).
 *
 * Visibility, checked on light + dark surfaces: every mark reads
 * on both except Prism ML's dark-navy mark, which vanishes on
 * dark — it alone gets a subtle light disc backing in dark theme.
 * Liquid AI's avatar already carries its white disc. Unknown
 * maker = this composable is simply not called (no generic fake).
 */
@Composable
fun MakerIcon(
    maker: Maker,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    val res = when (maker) {
        Maker.LIQUID_AI -> R.drawable.ic_maker_liquidai
        Maker.QWEN -> R.drawable.ic_maker_qwen
        Maker.GOOGLE -> R.drawable.ic_maker_google
        Maker.META -> R.drawable.ic_maker_meta
        Maker.MISTRAL_AI -> R.drawable.ic_maker_mistralai
        Maker.MICROSOFT -> R.drawable.ic_maker_microsoft
        Maker.DEEPSEEK -> R.drawable.ic_maker_deepseek
        Maker.NVIDIA -> R.drawable.ic_maker_nvidia
        Maker.IBM -> R.drawable.ic_maker_ibm
        Maker.HUGGING_FACE -> R.drawable.ic_maker_huggingface
        Maker.PRISM_ML -> R.drawable.ic_maker_prismml
    }
    if (maker == Maker.PRISM_ML && LocalVibeDark.current) {
        Box(
            modifier = modifier
                .size(size)
                .background(Color(0xFFF2F2F2), CircleShape),
        ) {
            Image(
                painter = painterResource(res),
                contentDescription = maker.displayName,
                modifier = Modifier.size(size),
            )
        }
    } else {
        Image(
            painter = painterResource(res),
            contentDescription = maker.displayName,
            modifier = modifier.size(size),
        )
    }
}

/**
 * The maker mark on our own soft silver disc — the model-list
 * signature (user, 2026-12-12: the list had become very similar
 * to Atomic, change it a little). The disc is the Kimi soft
 * surface (#F7F7F7 light, #222222 dark) with the 0.5 dp
 * hairline edge, the same fill as the composer discs, so the
 * mark reads as ours at a glance while
 * the row layout he approved does not move. Used in the picker
 * rows and the Models-page cards; the chat pill keeps the bare
 * mark (too tight for a disc). Unknown maker = not called.
 */
@Composable
fun MakerDisc(
    maker: Maker,
    modifier: Modifier = Modifier,
    discSize: Dp = 38.dp,
    iconSize: Dp = 22.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(discSize)
            .background(kimiSoftSurfaceColor(), CircleShape)
            .border(0.5.dp, hairlineColor(), CircleShape),
    ) {
        MakerIcon(maker = maker, size = iconSize)
    }
}
