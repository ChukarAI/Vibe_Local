package com.vibelocal.app.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R
import com.vibelocal.app.core.parseModelDisplayName
import com.vibelocal.app.core.splitQuantHeadTail
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.ui.theme.kimiDividerColor
import com.vibelocal.app.ui.theme.kimiMutedTextColor
import com.vibelocal.app.ui.theme.kimiSoftShadow
import com.vibelocal.app.ui.theme.statusOkColor
import com.vibelocal.app.ui.theme.statusWarningColor
import com.vibelocal.app.ui.theme.vibeSwitchColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Sheet enter: slides down from above the screen in 350 ms. */
private const val SHEET_ENTER_MS = 350

/** Sheet exit (tap outside, back): slides back up in 200 ms. */
private const val SHEET_EXIT_MS = 200

/** Halo: expands from the model pill and fades out over 600 ms. */
private const val HALO_MS = 600

/** Halo peak opacity: a soft glow, never a solid disc. */
private const val HALO_ALPHA = 0.28f

/** Halo diameter at the pill (about the pill's own height). */
private val HALO_START_DP = 48.dp

/** Halo diameter at full expansion. */
private val HALO_END_DP = 320.dp

/**
 * Model picker as a card that descends from the top, Kimi style — a
 * floating rounded card, not a bottom sheet. Model rows carry name +
 * a one-line description built only from real metadata (maker, size,
 * quant — never invented copy), then a "More models" row to Hub, a
 * divider, then the two settings that exist: Thinking effort (our
 * Think harder level) and Context length (our default context).
 * There is NO Speed setting in the app, so there is no Speed row.
 *
 * The expand effect: as the card slides down, a soft glow in the
 * theme accent expands from the model pill ([pillCenter], measured
 * in this overlay's pixels) and fades out — the same element
 * morphing, as in the reference, but with no blue circle and no
 * persistent avatar anywhere: the glow is accent-tinted, transient,
 * and pointer-transparent, so it never blocks a tap. Timing:
 * sheet 0-350 ms ease-out (slide + fade in), halo 0-600 ms ease-out
 * (48 dp -> 320 dp, 0.28 -> 0 alpha). There is NO visible scrim:
 * Kimi shows the page behind at full brightness, so the dismiss
 * layer is transparent (tap outside still dismisses, as does
 * back). There is also no Close button, as in Kimi — a flagged,
 * vetoable change. Exit reverses the sheet only (200 ms); the
 * halo does not return.
 */
@Composable
fun ModelPalPickerSheet(
    state: ChatUiState,
    lanEnabled: Boolean,
    lanPort: Int,
    pillCenter: Offset,
    onSelectModel: (String) -> Unit,
    onLoadModel: () -> Unit,
    onUnloadModel: () -> Unit,
    onToggleThinkHarder: (Boolean) -> Unit,
    onManageModels: () -> Unit,
    onNavigateModelDefaults: () -> Unit,
    onAllowAccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val progress = remember { Animatable(0f) }
    val halo = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    fun dismiss() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(SHEET_EXIT_MS, easing = FastOutSlowInEasing))
            onDismiss()
        }
    }
    LaunchedEffect(Unit) {
        launch { progress.animateTo(1f, tween(SHEET_ENTER_MS, easing = FastOutSlowInEasing)) }
        launch { halo.animateTo(1f, tween(HALO_MS, easing = LinearOutSlowInEasing)) }
    }
    BackHandler { dismiss() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Dismiss layer: fully transparent, copied from Kimi (the
        // page behind the card stays at full brightness — no grey
        // dimming). Tap outside dismisses; back does too.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { dismiss() },
        )
        // The card: slides down from above its own height, fading in.
        // The height is measured on layout; alpha starts at 0, so the
        // first frame (height still unknown) never flashes at rest.
        var sheetHeightPx by remember { mutableStateOf(0) }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                // 16 dp side margins, measured from the Kimi
                // reference (card x 36..883 px on a 920 px shot =
                // 16.1/16.5 dp). The top stays 12 dp: Kimi's card
                // top edge aligns with its top-bar circles, as ours
                // does.
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp)
                .heightIn(max = maxHeight * 0.78f)
                .graphicsLayer {
                    translationY = -(1f - progress.value) * sheetHeightPx
                    alpha = progress.value
                }
                .onGloballyPositioned { sheetHeightPx = it.size.height }
                .then(kimiSoftShadow(RoundedCornerShape(20.dp), 16.dp, strength = 1.3f)),
            // 20 dp corners, measured from the Kimi reference
            // (fitted circle R ~45 px = 20.3 dp), not 24 dp. The
            // shadow is Kimi's: wide and very light (edge profile
            // peaks ~#F0F0F0 on white, spreading ~8 dp), not
            // Material's default 8 dp elevation shadow.
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // 24 dp side padding, measured: Kimi's row text
                    // starts at x91 px, card edge x36 px = 24.6 dp.
                    // Bottom 24 dp: Kimi leaves a large quiet space
                    // under its last row.
                    .padding(horizontal = 24.dp)
                    .padding(top = 20.dp, bottom = 24.dp),
            ) {
                // Model status + load/unload. Kimi's card has no such
                // header; ours must stay (it is the only load/unload
                // control), so it is one quiet row that does not
                // dominate the card: small Load pill left, status in
                // the middle, Unload right. No information is
                // deleted: the middle carries Loaded/model on one
                // line and Backend · Engine under it (the old single
                // status line, restyled); LAN state stays below.
                //
                // HARD RULE: Load, the status and Unload share ONE
                // row. Never stack Load above Unload: the first
                // polish round put Unload on its own row below the
                // header and the user called it broken.
                val status = state.status
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.loadingModel) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Button(
                            onClick = onLoadModel,
                            enabled = state.selectedPath != null,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_load),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    ) {
                        if (status?.loadedModel != null) {
                            Text(
                                text = stringResource(
                                    R.string.chat_loaded,
                                    state.loadedDisplayName ?: "",
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = statusOkColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.picker_model_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = kimiMutedTextColor(),
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.picker_backend_engine,
                                status?.backend
                                    ?: stringResource(R.string.common_not_available),
                                status?.engine
                                    ?: stringResource(R.string.common_not_available),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = kimiMutedTextColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (status?.loadedModel != null) {
                        TextButton(
                            onClick = onUnloadModel,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_unload),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                if (lanEnabled) {
                    Text(
                        text = stringResource(R.string.chat_lan_on, lanPort),
                        style = MaterialTheme.typography.bodySmall,
                        color = kimiMutedTextColor(),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                Spacer(Modifier.height(4.dp))
                if (state.models.isEmpty()) {
                    Text(stringResource(R.string.picker_no_models))
                    // Which folder was actually read — without this, a model
                    // dropped into the shared folder while all-files access
                    // is still off looks like a silent miss: the list was
                    // read from the app-private folder instead.
                    state.modelsFolder?.let { folder ->
                        Text(
                            text = folder.displayPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = kimiMutedTextColor(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val statusRes = when (folder.state) {
                            DataDirManager.ModelsFolderState.IN_USE -> R.string.models_folder_in_use
                            DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> R.string.models_folder_permission_needed
                            DataDirManager.ModelsFolderState.UNAVAILABLE -> R.string.models_folder_unavailable
                        }
                        val statusColor = when (folder.state) {
                            DataDirManager.ModelsFolderState.IN_USE -> MaterialTheme.colorScheme.primary
                            DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> statusWarningColor()
                            DataDirManager.ModelsFolderState.UNAVAILABLE -> MaterialTheme.colorScheme.error
                        }
                        Text(
                            text = stringResource(statusRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor,
                        )
                        when (folder.state) {
                            DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> {
                                Text(
                                    text = stringResource(R.string.models_folder_permission_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kimiMutedTextColor(),
                                )
                                Button(onClick = onAllowAccess) {
                                    Text(stringResource(R.string.models_folder_allow))
                                }
                            }
                            DataDirManager.ModelsFolderState.UNAVAILABLE -> {
                                Text(
                                    text = stringResource(R.string.models_folder_unavailable_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            DataDirManager.ModelsFolderState.IN_USE -> Unit
                        }
                    }
                } else {
                    state.models.forEach { model ->
                        ModelPickerRow(
                            modelName = model.name,
                            maker = state.makers[model.path],
                            selected = model.path == state.selectedPath,
                            onClick = { onSelectModel(model.path) },
                        )
                    }
                }
                // Group break 1 of 2: Kimi puts a divider above "More
                // models" as well as below it (div1 y=677, div2 y~843
                // in the reference), in barely-visible #F3F3F3. The
                // divider carries 12 dp each side and rows 12–14 dp,
                // so text-to-divider lands at Kimi's 27–32 dp.
                HorizontalDivider(
                    color = kimiDividerColor(),
                    modifier = Modifier.padding(vertical = 12.dp),
                )

                // "More models": Hub/Downloads, where models are added.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onManageModels)
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.picker_more_models),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_chevron_right),
                        contentDescription = null,
                        tint = kimiMutedTextColor(),
                        modifier = Modifier.size(26.dp),
                    )
                }

                // Group break 2 of 2, same #F3F3F3 and 12 dp each
                // side as group break 1.
                HorizontalDivider(
                    color = kimiDividerColor(),
                    modifier = Modifier.padding(vertical = 12.dp),
                )

                // "Think harder": the one first-glance mode. It is real, not
                // a label — ON raises the per-reply token budget from the
                // engine default 1024 to 4096 (see GenerationSettings),
                // which thinking models spend reasoning first. Per chat;
                // a new chat starts in auto (off). The row shows the level
                // ("Standard" / "Harder") and the switch is the same
                // control as before — tapping anywhere on the row toggles.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleThinkHarder(!state.generation.thinkHarder) }
                        // One row rhythm for the whole card: 12 dp vertical
                        // padding on every row — the Thinking row was 10 dp.
                        // Kimi's settings rows sit on a 48 dp pitch
                        // (12 + 24 + 12); ours is taller only because our
                        // row also carries the sub line, which Kimi lacks.
                        .padding(vertical = 12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.picker_thinking_effort),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        Text(
                            text = stringResource(R.string.picker_think_harder_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = kimiMutedTextColor(),
                        )
                    }
                    Text(
                        text = stringResource(
                            if (state.generation.thinkHarder) R.string.picker_thinking_harder
                            else R.string.picker_thinking_standard,
                        ),
                        // Kimi's value: 16 sp Regular grey (cap
                        // ~25 px), same size as the label.
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Normal,
                        ),
                        color = kimiMutedTextColor(),
                    )
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.generation.thinkHarder,
                        onCheckedChange = onToggleThinkHarder,
                        colors = vibeSwitchColors(),
                    )
                }

                // Context length: the default context for a fresh model
                // load (AppPrefs.defaultCtx, 512..131072, default 4096).
                // Opens the existing setting in Settings → Providers →
                // Model defaults; the sheet itself edits nothing.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateModelDefaults)
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.model_settings_ctx),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(
                            R.string.picker_context_tokens,
                            "%,d".format(state.ctx),
                        ),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Normal,
                        ),
                        color = kimiMutedTextColor(),
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_chevron_right),
                        contentDescription = null,
                        tint = kimiMutedTextColor(),
                        modifier = Modifier.size(26.dp),
                    )
                }

                // No Close button: Kimi has none. Tap outside or
                // back dismisses. Flagged as a vetoable change.
            }
        }
        // The halo: a soft accent-tinted glow expanding from the pill
        // and fading out, drawn OVER the card so it washes across the
        // descending sheet. Pointer-transparent (a plain Box takes no
        // clicks), and gone entirely after 600 ms, so it never blocks
        // a tap or muddies the rows. The colour is the theme accent
        // (peach with the default PEACH accent) — never a blue disc.
        val haloDiameter = HALO_START_DP + (HALO_END_DP - HALO_START_DP) * halo.value
        val haloDiameterPx = with(density) { haloDiameter.toPx() }
        val accent = MaterialTheme.colorScheme.primary
        Box(
            modifier = Modifier
                .size(haloDiameter)
                .offset {
                    IntOffset(
                        (pillCenter.x - haloDiameterPx / 2).roundToInt(),
                        (pillCenter.y - haloDiameterPx / 2).roundToInt(),
                    )
                }
                .graphicsLayer { alpha = HALO_ALPHA * (1f - halo.value) }
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent, accent.copy(alpha = 0f)),
                        center = Offset(haloDiameterPx / 2, haloDiameterPx / 2),
                        radius = haloDiameterPx / 2,
                    ),
                ),
        )
    }
}

/**
 * One model in the picker, copied from Kimi's rows: the name flush
 * left at the card's 24 dp padding (Kimi text x91 px, card x36 px),
 * SemiBold 16 sp on every row, and underneath the description in
 * 13 sp / 19 sp grey (Kimi desc cap ~20 px, line pitch ~42 px),
 * two lines max. Our description is real metadata only — maker ·
 * size · quant (`LiquidAI · 1.7B · Q4_K_M`), the quant's tail
 * (`_K_M`) smaller than its head (`Q4`); unknown maker is omitted,
 * never invented. Row pitch copies Kimi's 71 dp for a one-line
 * description (name pitch 158 px): 14 dp vertical padding +
 * 24 sp name line + 19 sp desc line = 71 dp.
 *
 * The selected model carries our check mark on the RIGHT, where
 * Kimi puts its model avatar (x780..801 px) — never an avatar,
 * and no left check slot pushing every name right of Kimi's edge.
 */
@Composable
private fun ModelPickerRow(
    modelName: String,
    maker: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val parsed = parseModelDisplayName(modelName)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = parsed.short,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = modelDetailLine(maker, parsed.size, parsed.quant)
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    ),
                    color = kimiMutedTextColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(12.dp))
            Icon(
                painter = painterResource(R.drawable.ic_keyline_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp).padding(end = 4.dp),
            )
        }
    }
}

/** Detail line for a picker row, or null when nothing is known. */
private fun modelDetailLine(
    maker: String?,
    size: String?,
    quant: String?,
): AnnotatedString? {
    if (maker == null && size == null && quant == null) return null
    return buildAnnotatedString {
        var first = true
        fun separator() {
            if (!first) append(" · ")
            first = false
        }
        maker?.let {
            separator()
            append(it)
        }
        size?.let {
            separator()
            append(it)
        }
        quant?.let {
            separator()
            val (head, tail) = splitQuantHeadTail(it)
            append(head)
            // The tail is smaller, not fainter: dropping its colour
            // would push it below 4.5:1 on the light theme.
            tail?.let { t ->
                withStyle(SpanStyle(fontSize = 11.sp)) { append(t) }
            }
        }
    }
}
