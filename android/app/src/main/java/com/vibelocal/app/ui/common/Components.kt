package com.vibelocal.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.VibeSpacing
import com.vibelocal.app.ui.theme.kimiDividerColor
import com.vibelocal.app.ui.theme.kimiSoftShadow
import com.vibelocal.app.ui.theme.statusWarningColor

/**
 * The photo-2 dropdown (Muse app): a small floating card anchored to
 * its trigger — 16 dp corners, surface colour, soft shadow — never a
 * full-width bottom sheet. Every menu in the app uses this: the chat
 * ⋯ menu, the message long-press menu, the composer + menu, the
 * drawer per-chat menu, and the option pickers in Settings/Pals/Hub.
 * M3 caps a dropdown at 280 dp wide, so menu content must fit that:
 * the message-actions reaction row uses 32 dp cells in a menu
 * instead of its 44 dp sheet size.
 *
 * Dismissal is the M3 default: outside tap or back.
 */
@Composable
fun VibeDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        content = content,
    )
}

/** Rounded surface card with an optional accent title. */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(VibeSpacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(VibeSpacing.cardContentGap),
        ) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (iconRes != null) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            content()
        }
    }
}

/**
 * Circular icon button (44 dp): a surface circle with a hairline
 * border, used for the chat top bar and the Settings back button —
 * the reference's circular back button. Shared so both stay the
 * same control.
 *
 * `accent = true` fills the circle with the theme accent (`primary`)
 * and tints the icon `onPrimary` instead. Icon-on-fill contrast:
 * light theme is white on the deep primary, worst 5.03:1 (PINK);
 * dark theme is near-black on the pastel primary, worst 11.79:1
 * (PINK) — both measured when the Muse pastel palette landed.
 *
 * `softAccent = true` is the Kimi-drawer disc: the pale accent
 * container (silver #D9DDE2 with the default SILVER accent)
 * with a dark icon and a hairline edge — the saturated accent discs
 * read much stronger than Kimi's white discs, so the drawer actions
 * soften to this while staying findable.
 */
@Composable
fun CircleIconButton(
    @androidx.annotation.DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    softAccent: Boolean = false,
    // Disc + glyph size; defaults are the app-wide 44/22 dp. The
    // drawer passes 46/20 to match its 46 dp search pill (Kimi's
    // bottom discs measure ~105 px = 47 dp).
    size: androidx.compose.ui.unit.Dp = 44.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
) {
    Surface(
        onClick = onClick,
        // Kimi-copy shadow: wide and very light (peaks ~6% black in
        // the reference), not Material's default elevation shadow.
        modifier = modifier.size(size).then(kimiSoftShadow(CircleShape, 8.dp)),
        shape = CircleShape,
        color = when {
            accent -> MaterialTheme.colorScheme.primary
            softAccent -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surface
        },
        // Barely-there edge (#F3F3F3 in light, as measured on the
        // Kimi discs) + the soft shadow — never the input `outline`
        // and never a heavy grey ring. An accent-filled circle
        // needs no border: the fill is the boundary.
        border = if (accent) null else BorderStroke(0.5.dp, kimiDividerColor()),
        shadowElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = when {
                    accent -> MaterialTheme.colorScheme.onPrimary
                    softAccent -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Status banner. The container is the card surface (so the status-coloured
 * text keeps its measured ≥ 4.5:1 contrast — a tinted container would drop
 * it below the threshold) with a 1 dp border in the status colour.
 * Icons are stroke-icon painters with an explicit tint, never the built-in icon set.
 */
@Composable
fun Banner(
    text: String,
    containerColor: Color,
    contentColor: Color,
    icon: Painter?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            }
            Text(text = text, color = contentColor, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun ErrorBanner(text: String, modifier: Modifier = Modifier) {
    Banner(
        text,
        MaterialTheme.colorScheme.surface,
        MaterialTheme.colorScheme.error,
        painterResource(R.drawable.ic_keyline_triangle_alert),
        modifier,
    )
}

@Composable
fun WarningBanner(text: String, modifier: Modifier = Modifier) {
    Banner(
        text,
        MaterialTheme.colorScheme.surface,
        statusWarningColor(),
        painterResource(R.drawable.ic_keyline_shield_alert),
        modifier,
    )
}

@Composable
fun InfoBanner(text: String, modifier: Modifier = Modifier) {
    Banner(
        text,
        MaterialTheme.colorScheme.surface,
        MaterialTheme.colorScheme.onSurface,
        painterResource(R.drawable.ic_keyline_info),
        modifier,
    )
}

@Composable
fun KeyValueRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
fun ChipLabel(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    // NOTE: the default is onSurface, not onSurfaceVariant — muted text on
    // the surfaceVariant chip is 4.35:1 in light (below 4.5:1).
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/**
 * A small colour dot for an assistant's `colorHex` ("#RRGGBB"). An
 * unparseable value falls back to the theme primary instead of crashing,
 * so a hand-edited pals file can never break the UI.
 */
@Composable
fun PalColorDot(colorHex: String, modifier: Modifier = Modifier) {
    val fallback = MaterialTheme.colorScheme.primary
    val color = remember(colorHex, fallback) {
        runCatching { Color(android.graphics.Color.parseColor(colorHex)) }
            .getOrDefault(fallback)
    }
    Box(
        modifier = modifier
            .size(12.dp)
            .background(color, shape = CircleShape),
    )
}

/**
 * Top bar for a destination with a way back: back arrow + title.
 * Top-level drawer destinations pass back-to-Chat; a detail screen
 * passes back-to-its-parent. The drawer itself stays reachable by
 * edge swipe from any destination.
 */
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_arrow_left),
                contentDescription = stringResource(R.string.common_back),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * An external link that is OBVIOUSLY tappable: a full-width outlined
 * button with the label on the left and an open-in-new icon on the
 * right. Plain TextButtons read as body text — the About links were
 * reported as not looking tappable at all, and the Hub "View on
 * Hugging Face" link had the same problem.
 */
@Composable
fun ExternalLinkRow(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start,
        )
        Icon(
            painter = painterResource(R.drawable.ic_keyline_square_arrow_out_up_right),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    }
}