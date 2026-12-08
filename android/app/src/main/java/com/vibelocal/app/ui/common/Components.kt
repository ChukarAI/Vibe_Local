package com.vibelocal.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.statusWarningColor

/** Rounded surface card with an optional accent title. */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            content()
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
            fontWeight = FontWeight.SemiBold,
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