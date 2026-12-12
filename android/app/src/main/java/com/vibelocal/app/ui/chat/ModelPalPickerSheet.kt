package com.vibelocal.app.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibelocal.app.ui.common.EaseOutExpo
import com.vibelocal.app.ui.common.liquidMetalRing
import com.vibelocal.app.ui.common.neumorphicDiscPress
import com.vibelocal.app.ui.common.rememberReducedMotion
import com.vibelocal.app.R
import com.vibelocal.app.core.makerForModel
import com.vibelocal.app.core.parseModelDisplayName
import com.vibelocal.app.ui.common.MakerDisc
import com.vibelocal.app.core.splitQuantHeadTail
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.ui.theme.kimiDividerColor
import com.vibelocal.app.ui.theme.kimiMutedTextColor
import com.vibelocal.app.ui.theme.kimiSoftShadow
import com.vibelocal.app.ui.theme.kimiSoftSurfaceColor
import com.vibelocal.app.ui.theme.statusWarningColor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.vibelocal.app.ui.common.VibeSwitch
import com.vibelocal.app.ui.common.VibePrimaryButton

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
                // 16.1/16.5 dp). The top is 24 dp, matching the
                // chat top bar's lowered position (2026-12-12
                // camera-hole clearance round): Kimi's card top
                // edge aligns with its top-bar circles, as ours
                // does. The halo origin needs no change — it is
                // measured from the pill's live bounds.
                .padding(horizontal = 16.dp)
                .padding(top = 24.dp)
                .heightIn(max = maxHeight * 0.78f)
                .graphicsLayer {
                    translationY = -(1f - progress.value) * sheetHeightPx
                    alpha = progress.value
                }
                .onGloballyPositioned { sheetHeightPx = it.size.height }
                .then(kimiSoftShadow(RoundedCornerShape(20.dp), 16.dp, strength = 1.1f)),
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
                    // Top 24 / bottom 28 dp (breathing-space step
                    // 2026-12-12, was 20/24): Kimi leaves a large
                    // quiet space under its last row.
                    .padding(horizontal = 24.dp)
                    .padding(top = 24.dp, bottom = 28.dp),
            ) {
                // No header row (user's note): the card starts
                // directly with the model rows, like Kimi. Exactly
                // ONE action icon is ever on screen, in one row's
                // right slot (user's verdict 2026-12-12: a check
                // mark and a Load button together is wrong — the
                // check is gone entirely). On open the loaded
                // model shows its Unload icon, so the loaded state
                // is visible; tapping another row moves the single
                // action there as a Load icon; tapping the icon
                // acts (one model at a time).
                // The old header's backend/engine status line went
                // with it (flagged to the user, not silent): that
                // info lives in Settings / System Monitor and the
                // message details. LAN state is kept below the
                // rows so no information is deleted.
                val loadedPath = state.status?.loadedModel
                // The one row whose action icon is showing. Starts
                // on the loaded model; follows the loaded model
                // whenever a load/unload completes (so a finished
                // load lands on Unload, an unload clears the slot).
                // Tapping a row moves it; a failed load leaves it
                // on that row as a Load retry.
                var actionPath by remember { mutableStateOf(loadedPath) }
                LaunchedEffect(loadedPath) { actionPath = loadedPath }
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
                                VibePrimaryButton(onClick = onAllowAccess) {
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
                        val isLoaded = model.path == loadedPath
                        // The viewmodel exposes one loading flag;
                        // the model being loaded is the selected
                        // one (loadSelected loads selectedPath), so
                        // the spinner lands on that row honestly.
                        val isLoading = state.loadingModel &&
                            model.path == state.selectedPath
                        ModelPickerRow(
                            modelName = model.name,
                            maker = state.makers[model.path],
                            loaded = isLoaded,
                            loading = isLoading,
                            // The single action slot: only this row
                            // may show an icon, every other row's
                            // slot stays empty.
                            showAction = actionPath == model.path,
                            loadEnabled = !state.loadingModel,
                            onClick = {
                                // Two-step, deliberate: tapping the
                                // row only moves the single action
                                // icon here (and marks the
                                // selection); nothing loads until
                                // the icon itself is tapped. While a
                                // load is running row taps are
                                // ignored, so the spinner stays the
                                // one visible action.
                                if (!state.loadingModel) {
                                    actionPath = model.path
                                    onSelectModel(model.path)
                                }
                            },
                            onLoad = {
                                onSelectModel(model.path)
                                onLoadModel()
                            },
                            onUnload = onUnloadModel,
                        )
                    }
                }
                // Load failures (memory guard, thermal pause,
                // engine error) surface here, in the sheet the
                // user is looking at — not only behind it.
                state.loadError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (lanEnabled) {
                    Text(
                        text = stringResource(R.string.chat_lan_on, lanPort),
                        style = MaterialTheme.typography.bodySmall,
                        color = kimiMutedTextColor(),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                // Group break 1 of 2: Kimi puts a divider above "More
                // models" as well as below it (div1 y=677, div2 y~843
                // in the reference), in barely-visible #F3F3F3. The
                // divider carries 12 dp each side and rows 12–14 dp,
                // so text-to-divider lands at Kimi's 27–32 dp.
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = kimiDividerColor(),
                    modifier = Modifier.padding(vertical = 12.dp),
                )

                // "More models": Hub/Downloads, where models are added.
                // Navigation, not expansion, so the chevron morph is
                // on press: it extends 4 dp toward the destination
                // while pressed (190 ms ease-out-expo) and settles
                // back on release.
                val moreModelsInteraction = remember { MutableInteractionSource() }
                val moreModelsPressed by moreModelsInteraction.collectIsPressedAsState()
                val reducedMotion = rememberReducedMotion()
                val chevronShift by animateFloatAsState(
                    targetValue = if (moreModelsPressed) 4f else 0f,
                    animationSpec = if (reducedMotion) {
                        snap()
                    } else {
                        tween(190, easing = EaseOutExpo)
                    },
                    label = "moreModelsChevron",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = moreModelsInteraction,
                            indication = LocalIndication.current,
                            onClick = onManageModels,
                        )
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.picker_more_models),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Normal,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_chevron_right),
                        contentDescription = null,
                        tint = kimiMutedTextColor(),
                        modifier = Modifier
                            .size(26.dp)
                            .offset(x = chevronShift.dp),
                    )
                }

                // Group break 2 of 2, same #F3F3F3 and 12 dp each
                // side as group break 1.
                HorizontalDivider(
                    thickness = 0.5.dp,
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
                                fontWeight = FontWeight.Normal,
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
                        // Value: 14.5 sp Light grey, same size as the label
                        // (16 sp Regular before the size round).
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Light,
                        ),
                        color = kimiMutedTextColor(),
                    )
                    Spacer(Modifier.width(12.dp))
                    VibeSwitch(
                        checked = state.generation.thinkHarder,
                        onCheckedChange = onToggleThinkHarder,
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
                            fontWeight = FontWeight.Normal,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(
                            R.string.picker_context_tokens,
                            "%,d".format(state.ctx),
                        ),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Light,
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
        // (silver with the default SILVER accent) — never a blue disc.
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
 * Regular 14.5 sp on every row (Medium 16 sp until the 2026-12-12
 * size+weight round), and underneath the description in
 * 12 sp / 17 sp Light grey,
 * two lines max. Our description is real metadata only — maker ·
 * size · quant (`LiquidAI · 1.7B · Q4_K_M`), the quant's tail
 * (`_K_M`) smaller than its head (`Q4`); unknown maker is omitted,
 * never invented. Row pitch is 60 dp for a one-line description
 * (71 dp before the size round): 11 dp vertical padding +
 * 21 sp name line + 17 sp desc line = 60 dp.
 *
 * The right slot (where Kimi puts its model avatar, x780..801 px —
 * never an avatar here) carries the ONE action icon in the whole
 * picker (user's verdict 2026-12-12): no check mark anywhere, and
 * never a check and a Load button together. Only the row the user
 * last tapped — or, on open, the loaded model — shows an icon;
 * every other row's slot is empty (a fixed 44 dp box, so rows never
 * shift when the icon moves). The icon is not text: Load is the
 * Keyline up-arrow, Unload the prohibited/ban mark (circle with a
 * diagonal slash, hand-drawn in Keyline style — never an X, which
 * reads as delete). Two deliberate taps, so a model never loads by
 * accident; while it loads the slot shows a spinner instead.
 *
 * Differentiation (user, 2026-12-12: excellent but very similar to
 * Atomic, change it a little): the maker mark sits on our soft
 * silver disc and the loaded row carries a small accent dot
 * beside its name. Nothing else moves — margins, weights, the
 * single action icon and the detail line are as approved.
 */
@Composable
private fun ModelPickerRow(
    modelName: String,
    maker: String?,
    loaded: Boolean,
    loading: Boolean,
    showAction: Boolean,
    loadEnabled: Boolean,
    onClick: () -> Unit,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
) {
    val parsed = parseModelDisplayName(modelName)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
    ) {
        // Maker mark on our soft silver disc (38 dp, mark 22 dp):
        // the small differentiation from the Atomic-like bare
        // mark the user asked for 2026-12-12. The disc is shorter
        // than the name+detail column, so the row pitch (64 dp
        // after the breathing-space step; 60 before) and the
        // 12 dp gap he approved do not move.
        makerForModel(maker, modelName)?.let { m ->
            MakerDisc(maker = m, discSize = 38.dp, iconSize = 22.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = parsed.short,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (loaded) {
                    // Loaded mark: a 7 dp dot in the theme accent
                    // (silver #67707A light, 5.03:1 on the white
                    // card; #D9DDE2 dark on #171717) beside the
                    // name. It stays when the single action icon
                    // moves to another row, so the loaded model
                    // never becomes invisible — and it is a dot,
                    // not a second action icon or a check mark.
                    val loadedLabel = stringResource(R.string.chat_loaded_model)
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                MaterialTheme.colorScheme.primary,
                                CircleShape,
                            )
                            .semantics { contentDescription = loadedLabel },
                    )
                }
            }
            val detail = modelDetailLine(maker, parsed.size, parsed.quant)
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Light,
                    ),
                    color = kimiMutedTextColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        // Fixed 44 dp slot on every row: the icon (or spinner) sits
        // in exactly one of them, the rest stay empty, and no row
        // changes height when the action moves.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp),
        ) {
            when {
                loading -> {
                    val loadingLabel = stringResource(R.string.picker_loading)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(22.dp)
                            .semantics { contentDescription = loadingLabel },
                        strokeWidth = 1.25.dp,
                    )
                }
                showAction && loaded -> PickerSlotIcon(
                    iconRes = R.drawable.ic_keyline_circle_ban,
                    contentDescription = stringResource(R.string.chat_unload),
                    accent = false,
                    enabled = true,
                    onClick = onUnload,
                )
                showAction -> PickerSlotIcon(
                    iconRes = R.drawable.ic_keyline_arrow_up,
                    contentDescription = stringResource(R.string.chat_load),
                    accent = true,
                    enabled = loadEnabled,
                    onClick = onLoad,
                )
                else -> Unit
            }
        }
    }
}

/**
 * The single Load/Unload action in a model row's right slot: a soft
 * disc, icon only — NO written Load/Unload label (user,
 * 2026-12-12; the words live in the content description only) —
 * 44 dp touch target. Whichever model the user selects, its row
 * shows the Load up-arrow; once loaded, the same slot becomes
 * the Unload ban mark. Load carries the accent lightly — the
 * accent container fill (silver #D9DDE2 with the default SILVER
 * theme) with a dark up-arrow, not a saturated disc; Unload is
 * quiet — the soft surface with a muted ban mark. Pressing
 * sinks the disc neumorphically (Figma frame 06).
 */
@Composable
private fun PickerSlotIcon(
    iconRes: Int,
    contentDescription: String,
    accent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = CircleShape,
        color = when {
            !enabled -> kimiSoftSurfaceColor()
            accent -> MaterialTheme.colorScheme.primaryContainer
            else -> kimiSoftSurfaceColor()
        },
        // Liquid-metal ring on the Load disc only (accent +
        // enabled); Unload and the disabled state stay plain.
        // The neumorphic sink rides on top while pressed.
        modifier = Modifier.size(44.dp)
            .then(kimiSoftShadow(CircleShape, 8.dp, strength = 0.9f))
            .liquidMetalRing(CircleShape, active = accent && enabled)
            .neumorphicDiscPress(pressed = pressed && enabled),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = when {
                    !enabled -> kimiMutedTextColor()
                    accent -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> kimiMutedTextColor()
                },
                modifier = Modifier.size(22.dp),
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
