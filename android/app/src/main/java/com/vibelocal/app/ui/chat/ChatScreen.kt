package com.vibelocal.app.ui.chat

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalDragOrCancellation
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.ui.common.CascadeUnit
import com.vibelocal.app.ui.common.DecodeText
import com.vibelocal.app.ui.common.SkeletonLines
import com.vibelocal.app.ui.common.SwapText
import com.vibelocal.app.ui.common.LavaOrbStopDisc
import com.vibelocal.app.ui.common.RisingParticles
import com.vibelocal.app.ui.common.VibePrimaryButton
import com.vibelocal.app.ui.common.VibeSwitch
import com.vibelocal.app.ui.common.VoiceWaveform
import com.vibelocal.app.ui.common.WakeZzz
import com.vibelocal.app.ui.common.rememberShakeToWake
import com.vibelocal.app.ui.common.wakeCaptionBorder
import com.vibelocal.app.ui.common.liquidMetalRing
import com.vibelocal.app.ui.common.rememberCascadeElapsedMs
import com.vibelocal.app.ui.common.rememberReducedMotion
import com.vibelocal.app.ui.common.rmsToLevel
import com.vibelocal.app.R
import com.vibelocal.app.core.ChatMessage
import com.vibelocal.app.core.ChatRoles
import com.vibelocal.app.core.EXTRA_REACTIONS
import com.vibelocal.app.core.QUICK_REACTIONS
import com.vibelocal.app.core.ReplyReference
import com.vibelocal.app.core.displayReaction
import com.vibelocal.app.core.parseModelDisplayName
import com.vibelocal.app.core.shortModelName
import kotlin.math.abs
import kotlin.math.roundToInt
import com.vibelocal.app.data.AvatarSize
import com.vibelocal.app.data.ChatFontSize
import com.vibelocal.app.data.Pal
import com.vibelocal.app.data.format
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.vibelocal.app.core.Maker
import com.vibelocal.app.core.makerForModel
import com.vibelocal.app.ui.common.CircleIconButton
import com.vibelocal.app.ui.common.MakerIcon
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.PalColorDot
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.common.VibeDropdownMenu
import com.vibelocal.app.ui.theme.PoppinsBody
import com.vibelocal.app.ui.theme.geminiSendArrowColor
import com.vibelocal.app.ui.theme.geminiSendDiscColor
import com.vibelocal.app.ui.theme.hairlineColor
import com.vibelocal.app.ui.theme.kimiDividerColor
import com.vibelocal.app.ui.theme.kimiMutedTextColor
import com.vibelocal.app.ui.theme.kimiSoftShadow


/** Warn at 40 °C — below the native governor's 42 °C throttle and
 * 45 °C pause, so the warning arrives while work still continues. */
private const val TEMP_WARN_CELSIUS = 40.0

/** Clear the warning below 39 °C (hysteresis: no flicker at 40 °C). */
private const val TEMP_WARN_CLEAR_CELSIUS = 39.0

/** Saves a reply target across rotation: role, quoted text, model. */
private val replyReferenceSaver = Saver<ReplyReference?, List<String>>(
    save = { ref ->
        ref?.let {
            listOf(it.role, it.text, it.modelName ?: "", if (it.isExcerpt) "1" else "")
        }
    },
    restore = { list ->
        if (list.size >= 2 && list[0].isNotBlank() && list[1].isNotBlank()) {
            ReplyReference(
                role = list[0],
                text = list[1],
                modelName = list.getOrNull(2)?.takeIf { it.isNotBlank() },
                isExcerpt = list.getOrNull(3) == "1",
            )
        } else {
            null
        }
    },
)

/**
 * Removes the leading `> quote` block the send path prepends to a
 * reply (see ChatScreen onSend), so the bubble shows the quote once —
 * as the nested card — instead of twice. Only the leading block is
 * removed; a `> ` line anywhere else is user text and stays. If
 * nothing remains after the strip, the original text is kept (never
 * hide a message because its shape surprised us).
 */
private fun stripLeadingQuoteBlock(content: String): String {
    val lines = content.lines()
    var i = 0
    while (i < lines.size && (lines[i].startsWith("> ") || lines[i] == ">")) i++
    while (i < lines.size && lines[i].isBlank()) i++
    if (i == 0) return content
    val rest = lines.subList(i, lines.size).joinToString("\n").trim()
    return rest.ifBlank { content }
}

/** Blends a colour toward white; the quote card lightens the accent. */
private fun lighten(color: Color, fraction: Float): Color =
    Color(
        red = color.red + (1f - color.red) * fraction,
        green = color.green + (1f - color.green) * fraction,
        blue = color.blue + (1f - color.blue) * fraction,
        alpha = color.alpha,
    )

/**
 * Chat: the message list, the centered greeting, and the single-pill
 * composer. The top bar holds the drawer button and the more (⋯)
 * button in bordered circles around the centered model-picker pill —
 * the more sheet holds the chat-level actions (read aloud, auto-read,
 * export, share, context limit). Generation and model settings live
 * in Settings, and rename / pin / archive / export / delete live in
 * the Chats long-press menu. Image attach (up to 5) sends the images
 * as content parts to a vision-capable model (mmproj loaded); without
 * one the engine answers from text only.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    onOpenDrawer: () -> Unit,
    onNavigateModels: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateModelDefaults: () -> Unit,
    onShareText: (String) -> Unit,
    modifier: Modifier = Modifier,
    // Drawer open (page slid over it): the empty-home particles
    // pause while the drawer covers the chat (battery).
    drawerOpen: Boolean = false,
    viewModel: ChatViewModel = viewModel(factory = ChatViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lanState by viewModel.lanState.collectAsStateWithLifecycle()
    val speaking by viewModel.speaking.collectAsStateWithLifecycle()
    val thermal by viewModel.thermalState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var pickerSheet by remember { mutableStateOf(false) }
    // Pill centre (window) + chat-area origin (window): the picker
    // sheet's halo expands from the pill, so the sheet needs the
    // pill's centre in the overlay's coordinates (window minus
    // origin). Both are measured, never assumed — the pill is
    // centred by layout, not by a constant.
    var pillCenterWindow by remember { mutableStateOf(Offset.Zero) }
    var chatBoxTopLeft by remember { mutableStateOf(Offset.Zero) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    // Typed text survives rotation (remember would lose it).
    var editingText by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    // Which bubble's detail line is open (tap a bubble to show it, tap
    // again or tap another to move/hide it). Index-based: the list
    // changing (send/delete) closes it, so the line never sticks to a
    // different bubble after a shift.
    var expandedDetailIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.messages.size) { expandedDetailIndex = null }

    // Cascade reply reveal (generative-loaders round): when a
    // generation finishes and the last message is a fresh
    // assistant reply, that bubble reveals its blocks in a quick
    // stagger. History on open, errors and user messages never
    // reveal; once finished (or scrolled away) it never replays.
    var revealKey by remember { mutableStateOf<String?>(null) }
    var revealDoneKey by remember { mutableStateOf<String?>(null) }
    var wasSending by remember { mutableStateOf(false) }
    LaunchedEffect(state.sending, state.messages.size) {
        if (wasSending && !state.sending) {
            val last = state.messages.lastOrNull()
            if (last != null && last.role == ChatRoles.ASSISTANT && !last.isError) {
                revealKey = "${state.messages.lastIndex}:" +
                    "${last.createdAtMs}:${last.content.hashCode()}"
            }
        }
        wasSending = state.sending
    }

    // Re-read prefs changed on other screens (Settings, Models) each time
    // this screen is shown; the ViewModel otherwise holds init-time values.
    LaunchedEffect(Unit) { viewModel.refreshPrefs() }

    // Wake state (Figma frame 08): returning to the app to find
    // the previous model unloaded (idle/background unload) shows
    // the floating Zzz top-right of the last message and the
    // capsule hint "Shake it to Wake it". Shake (or a
    // tap on the Zzz / hint) reloads that model; the small disc
    // dismisses until the next return. It arms only on a real
    // background -> foreground return, only when a previous
    // model exists on disk and nothing is loaded, and the status
    // is re-read immediately so a stale pre-background "loaded"
    // cannot hide it (the arm window covers the re-read landing).
    var wakeArmed by remember { mutableStateOf(false) }
    var wakeShown by remember { mutableStateOf(false) }
    var wasBackgrounded by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasBackgrounded = true
                Lifecycle.Event.ON_RESUME -> if (wasBackgrounded) {
                    wasBackgrounded = false
                    wakeArmed = true
                    viewModel.refreshStatusNow()
                    viewModel.refreshPrefs()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val previousModel = state.models.firstOrNull { it.path == state.previousModelPath }
    LaunchedEffect(wakeArmed, state.status?.loadedModel, state.loadingModel, previousModel) {
        if (wakeArmed && state.status != null &&
            state.status?.loadedModel == null && !state.loadingModel &&
            previousModel != null
        ) {
            wakeShown = true
            wakeArmed = false
        }
    }
    LaunchedEffect(wakeArmed) {
        if (wakeArmed) {
            delay(4000)
            wakeArmed = false
        }
    }
    // Loaded again (wake reload or any other path): wake is over.
    LaunchedEffect(state.status?.loadedModel) {
        if (state.status?.loadedModel != null) wakeShown = false
    }
    val wakeActive = wakeShown && previousModel != null &&
        state.status?.loadedModel == null
    rememberShakeToWake(
        enabled = wakeActive && !state.loadingModel,
        onShake = viewModel::wakePreviousModel,
    )

    // A .gguf dropped into the models folder while the app runs only
    // shows up when the list is re-read — the picker sheet used to open
    // on the stale init-time list.
    LaunchedEffect(pickerSheet) {
        if (pickerSheet) {
            viewModel.refreshModels()
            viewModel.refreshModelMakers()
        }
    }

    // Temperature warning: shown at >= 40 °C, cleared below 39 °C
    // (hysteresis, so it does not flicker at the threshold) — before
    // the native governor throttles at 42 °C and pauses at 45 °C.
    // It warns only; it never blocks sending.
    var tempWarnVisible by remember { mutableStateOf(false) }
    LaunchedEffect(thermal.effectiveCelsius) {
        val temp = thermal.effectiveCelsius
        tempWarnVisible = when {
            temp == null -> false
            temp >= TEMP_WARN_CELSIUS -> true
            temp < TEMP_WARN_CLEAR_CELSIUS -> false
            else -> tempWarnVisible
        }
    }
    val showTempWarning = state.tempWarningEnabled && tempWarnVisible
    var tempDialog by remember { mutableStateOf(false) }

    // Reply: the message being replied to, shown as a chip inside the
    // composer and prepended to the next send as a `> quote` block (the
    // same quoted-block pattern text-file attachments use). The engine
    // payload has no reply-reference field, so the quote rides in the
    // message text the model sees; the reference is also stored on the
    // sent message so its bubble can render the header + quote card.
    var replyTarget by rememberSaveable(stateSaver = replyReferenceSaver) {
        mutableStateOf<ReplyReference?>(null)
    }
    val composerFocus = remember { FocusRequester() }
    LaunchedEffect(replyTarget) {
        if (replyTarget != null) composerFocus.requestFocus()
    }

    // Voice input (mic): the Android system speech recogniser —
    // real transcription, its result lands in the composer. The
    // local whisper.cpp engine is not wired yet (see the Voice
    // page), so the mic does not pretend a local model is
    // listening. The recogniser runs in-app (SpeechRecognizer +
    // RecognitionListener, not the system activity) so the capsule's voice
    // section can show a waveform driven by the REAL microphone level
    // (onRmsChanged): silence is flat, speech moves the bars —
    // never a fake looping animation. That path needs the
    // RECORD_AUDIO runtime permission (the system activity did
    // not); denial is an honest toast and nothing starts.
    var voiceListening by remember { mutableStateOf(false) }
    var voiceLevels by remember { mutableStateOf<List<Float>>(emptyList()) }
    var voicePartial by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun finishVoiceInput() {
        voiceListening = false
        voiceLevels = emptyList()
        voicePartial = ""
        recognizer?.destroy()
        recognizer = null
    }

    fun beginListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(
                context,
                R.string.chat_voice_input_unavailable,
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val rec = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }
            .getOrNull()
        if (rec == null) {
            Toast.makeText(
                context,
                R.string.chat_voice_input_unavailable,
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        recognizer = rec
        voiceLevels = emptyList()
        voicePartial = ""
        var smoothedLevel = 0f
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                // Real level, honestly mapped (rmsToLevel clamps
                // the platform's unguaranteed dB range) with
                // attack/release smoothing only.
                val level = rmsToLevel(rmsdB)
                smoothedLevel = maxOf(level, smoothedLevel * 0.82f)
                voiceLevels = (voiceLevels + smoothedLevel).takeLast(36)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                finishVoiceInput()
                when (error) {
                    // Heard nothing / timed out / user cancelled:
                    // close quietly, like the system activity did.
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_CLIENT -> Unit
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        Toast.makeText(
                            context,
                            R.string.chat_voice_permission,
                            Toast.LENGTH_SHORT,
                        ).show()
                    else -> Toast.makeText(
                        context,
                        R.string.chat_voice_input_unavailable,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            override fun onResults(results: Bundle?) {
                val heard = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                finishVoiceInput()
                if (heard.isNotEmpty()) {
                    // Into the same chat box, appended to any
                    // existing draft, cursor at the end (the
                    // composer syncs external text that way) —
                    // NOT auto-sent: the user reviews/edits and
                    // taps send themselves.
                    input = if (input.isBlank()) heard else "$input $heard"
                    runCatching { composerFocus.requestFocus() }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                voicePartial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        voiceListening = true
        runCatching { rec.startListening(intent) }.onFailure {
            finishVoiceInput()
            Toast.makeText(
                context,
                R.string.chat_voice_input_unavailable,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val voicePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            beginListening()
        } else {
            Toast.makeText(
                context,
                R.string.chat_voice_permission,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun startVoiceInput() {
        if (voiceListening) return
        // Online recognition OFF (Settings -> Voice): local
        // models only, and NO silent fallback to the system /
        // Google recogniser — privacy first. Until the local
        // whisper engine lands, the mic says so honestly
        // (different words for no model selected vs a model
        // waiting for its engine) and nothing starts, not even
        // the permission ask. The waveform-in-capsule flow is
        // identical when recognition does run.
        if (!state.onlineSpeechRecognition) {
            Toast.makeText(
                context,
                if (state.activeSttModelPath == null) {
                    R.string.chat_voice_local_only_no_model
                } else {
                    R.string.chat_voice_local_only_engine_pending
                },
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            beginListening()
        } else {
            voicePermission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    // Stop = finish speaking, keep the transcript (the recogniser
    // delivers final results, then the section closes). Cancel =
    // discard everything and close now.
    fun stopVoiceInput() {
        runCatching { recognizer?.stopListening() }
    }
    fun cancelVoiceInput() {
        runCatching { recognizer?.cancel() }
        finishVoiceInput()
    }

    DisposableEffect(Unit) {
        onDispose { recognizer?.destroy() }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachImages(uris)
    }

    // Attachment panel (Camera / Photos / Videos / Files): the + button
    // opens the panel first, never a picker directly.
    var attachMenu by remember { mutableStateOf(false) }
    // More (⋯) menu: the chat-level actions sheet.
    var moreMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Export to a .md file: the system file saver. The Markdown is
    // produced first (suspend), held here, then written when the user
    // picks a location — the launcher callback only has the Uri.
    var pendingExportMarkdown by remember { mutableStateOf<String?>(null) }
    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val md = pendingExportMarkdown ?: return@rememberLauncherForActivityResult
        pendingExportMarkdown = null
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(md.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("no output stream")
        }.isSuccess
        Toast.makeText(
            context,
            if (ok) R.string.chat_export_saved else R.string.chat_export_failed,
            Toast.LENGTH_SHORT,
        ).show()
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.attachVideos(uris)
    }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        // Images and text files are real attachments; anything else
        // is refused honestly here, before it reaches the ViewModel.
        val images = ArrayList<Uri>()
        val texts = ArrayList<Uri>()
        for (uri in uris) {
            val type = context.contentResolver.getType(uri).orEmpty()
            when {
                type.startsWith("image/") -> images += uri
                type.startsWith("text/") -> {
                    if (fileSizeBytes(context, uri) > ChatViewModel.MAX_TEXT_FILE_BYTES) {
                        Toast.makeText(
                            context,
                            R.string.chat_file_too_large,
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        texts += uri
                    }
                }
                else -> {
                    Toast.makeText(
                        context,
                        R.string.chat_file_unsupported,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
        if (images.isNotEmpty()) viewModel.attachImages(images)
        if (texts.isNotEmpty()) viewModel.attachTextFiles(texts)
    }
    // Camera: a content URI for a fresh cache file, handed to the
    // camera app. The photo is attached like a gallery image on
    // success; the temp file is deleted after attaching.
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraCapture = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = cameraUri
        if (success && uri != null) {
            viewModel.attachImages(listOf(uri))
        }
        cameraUri = null
    }
    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchCamera(context, onUri = { cameraUri = it }, cameraCapture)
        } else {
            Toast.makeText(
                context,
                R.string.chat_camera_permission,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // Chat font size (Settings → Customization): the body size in sp;
    // everything in the chat scales by the same factor, so the
    // hierarchy keeps its proportions.
    val fontScale = state.chatFontSizeSp / ChatFontSize.MEDIUM.bodySp

    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            // Follow new messages only when the user is already near the
            // bottom; scrolling up to read history must not yank them down.
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            val atBottom = lastVisible == null || lastVisible >= state.messages.lastIndex - 1
            if (atBottom) {
                listState.animateScrollToItem(state.messages.lastIndex)
            }
        }
    }

    // The chat column sits in a Box so the picker sheet can overlay
    // it: the sheet descends from the top over the top bar, with its
    // halo expanding from the model pill.
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { chatBoxTopLeft = it.positionInWindow() },
    ) {
        // Empty-home rising silver particles (Figma frame 10):
        // behind everything, only before the chat starts; they
        // fade out on the first message and pause while the
        // drawer or picker covers the chat. Pointer-transparent
        // (a Canvas takes no clicks).
        RisingParticles(
            active = state.messages.isEmpty() && !state.sending,
            paused = drawerOpen || pickerSheet,
            modifier = Modifier.fillMaxSize(),
        )
        // Horizontal margins are per-element, copied from Kimi: top
        // bar inset 16 dp, composer and messages 12 dp. The top
        // padding is 24 dp BELOW the status-bar inset (the Scaffold
        // in MainScreen supplies the inset; this column adds the
        // breathing room): at 12 dp the discs/pill crowded the
        // status bar and the punch-hole camera on his Nothing
        // Phone 2a — user, 2026-12-12: the top buttons have gone
        // too far up, leave space for the camera hole too.
        Column(
            modifier = Modifier.fillMaxSize().imePadding()
                .padding(top = 24.dp, bottom = 12.dp),
        ) {
            // Home top bar, copied from the Kimi reference: hamburger
            // disc, then a COMPACT model pill left-aligned next to it
            // (12 dp gap — Kimi measures disc right x133 px to pill
            // left x161 px = 12.5 dp), empty space, then the right
            // disc. Side inset 16 dp: Kimi's disc starts at
            // x35 px = 15.7 dp. The pill
            // shows short name dark + size grey ("LFM3 1.7B", like
            // Kimi's "Kimi K3.1 Pro"), or "Select Model", and opens
            // the model picker sheet — which also holds the model
            // status and load/unload. The right disc keeps our ⋯
            // (Chat options); Kimi's is a speaker — swapping it is
            // the user's decision, flagged, not done silently. The
            // session title no longer sits here: the session is
            // named in the drawer history and renamed from the
            // Chats long-press menu.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    iconRes = R.drawable.ic_keyline_menu,
                    contentDescription = stringResource(R.string.chat_open_menu),
                    onClick = onOpenDrawer,
                )
                Spacer(Modifier.width(12.dp))
                val pillModel = state.models.firstOrNull {
                    it.path == state.status?.loadedModel
                } ?: state.models.firstOrNull { it.path == state.selectedPath }
                val pillParsed = pillModel?.name?.let(::parseModelDisplayName)
                    ?: state.status?.loadedModel
                        ?.substringAfterLast('/')
                        ?.takeIf { it.isNotEmpty() }
                        ?.let(::parseModelDisplayName)
                ModelPill(
                    // Maker mark before the name, like the
                    // reference: GGUF organization when known,
                    // else the family prefix; unknown = no icon.
                    maker = makerForModel(
                        pillModel?.path?.let { state.makers[it] },
                        pillModel?.name ?: pillParsed?.short,
                    ),
                    shortName = pillParsed?.short
                        ?: stringResource(R.string.chat_select_model),
                    size = pillParsed?.size,
                    onClick = { pickerSheet = true },
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .onGloballyPositioned { pillCenterWindow = it.boundsInWindow().center },
                )
                Spacer(Modifier.weight(1f))
                // More (⋯): the chat-level actions live in its dropdown —
                // a small floating card anchored to this button (photo 2),
                // not a bottom sheet. Under it, when the device is warm,
                // the red thermometer: a warning only, never a block —
                // tapping it explains what is hot.
                Box {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircleIconButton(
                            iconRes = R.drawable.ic_keyline_more_horizontal,
                            contentDescription = stringResource(R.string.chat_more),
                            onClick = { moreMenu = true },
                        )
                        if (showTempWarning) {
                            Spacer(Modifier.height(8.dp))
                            TempWarningButton(onClick = { tempDialog = true })
                        }
                    }
                    if (moreMenu) {
                        MoreMenu(
                            speaking = speaking,
                            autoRead = state.voiceAutoRead,
                            modelName = state.loadedDisplayName,
                            contextLimit = state.status?.contextTokens,
                            contextUsed = state.messages
                                .lastOrNull { it.role == ChatRoles.ASSISTANT && !it.isError }
                                ?.promptTokens,
                            onDismiss = { moreMenu = false },
                            onReadAloud = {
                                if (!viewModel.toggleReadAloud()) {
                                    Toast.makeText(
                                        context,
                                        R.string.chat_voice_nothing_to_read,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            onToggleAutoRead = { viewModel.setVoiceAutoRead(!state.voiceAutoRead) },
                            onExport = {
                                moreMenu = false
                                scope.launch {
                                    val md = viewModel.exportCurrentMarkdown()
                                    pendingExportMarkdown = md
                                    exportFileLauncher.launch(exportFileName(state.sessionTitle))
                                }
                            },
                            onShare = {
                                moreMenu = false
                                scope.launch { onShareText(viewModel.exportCurrentMarkdown()) }
                            },
                        )
                    }
                }
            }

            // Temporary chat (spec §2.2): the transcript is never saved. The
            // banner is the only thing marking the mode — the title alone
            // ("Temporary Chat") is too easy to miss.
            if (state.temporary) {
                InfoBanner(
                    text = stringResource(R.string.chat_temporary_desc),
                    modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp),
                )
            }

            state.activePal?.let { pal ->
                PalChip(
                    pal = pal,
                    onClear = { viewModel.setPal(null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp),
                )
            }

            // Live RAM chip (Settings toggle "Show memory usage"). The memory
            // guard already polls this; the chip only makes it visible.
            if (state.showMemoryUsage) {
                state.availMb?.let { mb ->
                    Text(
                        text = stringResource(R.string.chat_ram_free, mb),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp),
                    )
                }
            }

            // No model card, no model bar, no status line in this column:
            // the reference layout keeps the empty state clean and centred,
            // so model controls and status live in the model picker sheet
            // (opened from the pill above), and no-models guidance is
            // reached from there via Manage models.
            if (state.loadError != null) {
                Text(
                    text = state.loadError!!,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .chatListFadingEdges(
                        fadeTop = listState.canScrollBackward,
                        fadeBottom = listState.canScrollForward,
                    ),
                // In-group gap is 3 dp; the 9 dp bottom padding on a
                // group-ending bubble (below) restores the 12 dp gap
                // between groups and before the composer
                // (breathing-space step, 2026-12-12; was 2/6/8).
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (state.messages.isEmpty()) {
                    // Home empty state: the centered greeting fills the list
                    // height. No mascot, no Upgrade Plan pill, no
                    // suggested-prompt chips — the pal's prompts stay in the
                    // pal itself.
                    item {
                        HomeGreeting(
                            fontScale = fontScale,
                            modifier = Modifier.fillParentMaxHeight(),
                        )
                    }
                }
                itemsIndexed(state.messages) { index, message ->
                    val isEditing = editingIndex == index
                    // Grouped-bubble position: a run is maximal consecutive
                    // messages from the same side (user vs assistant/error);
                    // any other side's message breaks it. Drives the bubble
                    // corners in MessageBubble.
                    val isUserMsg = message.role == ChatRoles.USER
                    val prevSame = index > 0 &&
                        (state.messages[index - 1].role == ChatRoles.USER) == isUserMsg
                    val nextSame = index < state.messages.lastIndex &&
                        (state.messages[index + 1].role == ChatRoles.USER) == isUserMsg
                    val groupPosition = when {
                        !prevSame && !nextSame -> BubbleGroupPosition.SINGLE
                        !prevSame -> BubbleGroupPosition.FIRST
                        !nextSame -> BubbleGroupPosition.LAST
                        else -> BubbleGroupPosition.MIDDLE
                    }
                    MessageBubble(
                        message = message,
                        isEditing = isEditing,
                        editingText = editingText,
                        avatarSize = state.avatarSize,
                        fontScale = fontScale,
                        groupPosition = groupPosition,
                        modifier = Modifier.padding(bottom = if (nextSame) 0.dp else 9.dp),
                        showDetails = expandedDetailIndex == index,
                        onToggleDetails = {
                            expandedDetailIndex = if (expandedDetailIndex == index) null else index
                        },
                        onEditingTextChange = { editingText = it },
                        onEditSave = {
                            viewModel.editMessage(index, editingText)
                            editingIndex = null
                        },
                        onEditCancel = { editingIndex = null },
                        onCopy = { clipboard.setText(AnnotatedString(message.content)) },
                        onRegenerate = { viewModel.regenerateFrom(index) },
                        onEdit = {
                            editingIndex = index
                            editingText = message.content
                        },
                        onReply = {
                            replyTarget = ReplyReference(
                                role = message.role,
                                text = message.content,
                                modelName = message.modelName,
                            )
                        },
                        onQuote = { excerpt ->
                            replyTarget = ReplyReference(
                                role = message.role,
                                text = excerpt,
                                modelName = message.modelName,
                                isExcerpt = true,
                            )
                        },
                        onBranch = { viewModel.branchFrom(index) },
                        onDelete = { viewModel.deleteMessage(index) },
                        onShareText = onShareText,
                        revealKey = revealKey?.takeIf { key ->
                            index == state.messages.lastIndex &&
                                key != revealDoneKey &&
                                message.role == ChatRoles.ASSISTANT &&
                                !message.isError
                        },
                        onRevealFinished = { revealDoneKey = revealKey },
                        quickRowOrder = state.quickRowOrder,
                        doubleTapEnabled = state.doubleTapLikeEnabled,
                        doubleTapEmoji = state.doubleTapEmoji,
                        skinTone = state.reactionSkinTone,
                        heartColour = state.reactionHeartColour,
                        onSetReaction = { emoji -> viewModel.setReaction(index, emoji) },
                        onDoubleTapLike = { viewModel.doubleTapLike(index) },
                    )
                }
                if (state.sending) {
                    item {
                        // The "Thinking…" indicator sits in an assistant-side
                        // bubble, like a message that has not arrived yet.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start,
                        ) {
                            // Generative loaders: Decode label
                            // (scramble-resolve) over Skeleton
                            // lines anticipating the reply's
                            // shape. No spinner — the label and
                            // lines carry the wait, calmly.
                            // Reduced motion: plain label, static
                            // lines.
                            Box(
                                modifier = Modifier
                                    .clip(
                                        RoundedCornerShape(
                                            topStart = 16.dp,
                                            topEnd = 16.dp,
                                            bottomStart = 4.dp,
                                            bottomEnd = 16.dp,
                                        ),
                                    )
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Column(modifier = Modifier.width(248.dp)) {
                                    DecodeText(
                                        label = stringResource(R.string.chat_thinking),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    SkeletonLines(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Reply gate (spec §2.2): the last message was held because no
            // model was loaded. With a model selected the send auto-loads
            // it, so the card shows the loading state; only with nothing
            // selected does it ask the user to pick a model.
            if (state.replyGate) {
              Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                SectionCard(
                    title = stringResource(
                        if (state.loadingModel) R.string.chat_loading_model else R.string.chat_gate_title,
                    ),
                ) {
                    if (state.loadingModel) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 1.5.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.chat_gate_loading_body))
                        }
                    } else {
                        Text(stringResource(R.string.chat_gate_body))
                        Spacer(Modifier.height(8.dp))
                        VibePrimaryButton(onClick = { pickerSheet = true }) {
                            Text(stringResource(R.string.chat_gate_pick))
                        }
                    }
                }
              }
            }

            Composer(
                input = input,
                onInputChange = { input = it },
                sending = state.sending,
                images = state.attachedImages,
                videos = state.attachedVideos,
                textFiles = state.attachedTextFiles,
                onRemoveImage = viewModel::removeAttachment,
                onRemoveVideo = viewModel::removeVideo,
                onRemoveTextFile = viewModel::removeTextFile,
                fontScale = fontScale,
                focusRequester = composerFocus,
                replyTarget = replyTarget,
                onReplyDismiss = { replyTarget = null },
                onSend = {
                    // Videos are shown, never sent: sending stays blocked
                    // while one is attached, with the reason on screen.
                    if (state.attachedVideos.isNotEmpty()) {
                        Toast.makeText(
                            context,
                            R.string.chat_video_not_sent,
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@Composer
                    }
                    val text = replyTarget?.let { target ->
                        // Label the quote so the model reads it as a
                        // reference, not as the user's own words —
                        // and, for a selected excerpt, knows the
                        // user is pointing at that part specifically.
                        val who = when {
                            target.role == ChatRoles.USER -> "my earlier message"
                            target.modelName != null ->
                                "your earlier message (${shortModelName(target.modelName)})"
                            else -> "your earlier message"
                        }
                        val label = if (target.isExcerpt) {
                            "[Quoting part of $who:]"
                        } else {
                            "[In reply to $who:]"
                        }
                        "> $label\n> " +
                            target.text.trim().replace("\n", "\n> ") +
                            "\n\n" + input
                    } ?: input
                    viewModel.send(text, replyTo = replyTarget)
                    input = ""
                    replyTarget = null
                },
                onStop = viewModel::stop,
                onAttach = { attachMenu = true },
                attachMenu = attachMenu,
                onAttachMenuDismiss = { attachMenu = false },
                onCamera = {
                    attachMenu = false
                    cameraPermission.launch(android.Manifest.permission.CAMERA)
                },
                onPhotos = {
                    attachMenu = false
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onVideos = {
                    attachMenu = false
                    videoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                    )
                },
                onFiles = {
                    attachMenu = false
                    filePicker.launch(arrayOf("image/*", "text/*"))
                },
                onVoiceInput = { startVoiceInput() },
                voiceListening = voiceListening,
                voiceLevels = voiceLevels,
                voicePartial = voicePartial,
                onVoiceCancel = { cancelVoiceInput() },
                onVoiceStop = { stopVoiceInput() },
                // Wake: the capsule hint becomes the shake hint
                // (or the honest loading words while reloading),
                // and tapping the hint reloads too — shake is
                // never the only path.
                hintOverride = when {
                    wakeActive && state.loadingModel ->
                        stringResource(R.string.chat_loading_model)
                    wakeActive -> stringResource(R.string.chat_wake_hint)
                    else -> null
                },
                onHintTap = if (wakeActive && !state.loadingModel) {
                    viewModel::wakePreviousModel
                } else {
                    null
                },
            )
        }

        // Wake overlay: Zzz top-right of the last message (below
        // the top bar, clear of the more disc), caption pill
        // under it. Each piece is only its own size, so message
        // taps elsewhere are never blocked.
        if (wakeActive) {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 12.dp, top = 72.dp),
            ) {
                WakeZzz(
                    loading = state.loadingModel,
                    wakeContentDescription = stringResource(
                        R.string.chat_wake_reload,
                        previousModel?.name?.let(::shortModelName) ?: "",
                    ),
                    dismissContentDescription = stringResource(R.string.chat_wake_dismiss),
                    onWake = viewModel::wakePreviousModel,
                    onDismiss = { wakeShown = false },
                )
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    border = wakeCaptionBorder(),
                ) {
                    Text(
                        text = if (state.loadingModel) {
                            stringResource(R.string.chat_loading_model)
                        } else {
                            stringResource(R.string.chat_wake_caption)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Light,
                        ),
                        color = kimiMutedTextColor(),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        if (pickerSheet) {
            ModelPalPickerSheet(
                state = state,
                lanEnabled = lanState.enabled,
                lanPort = lanState.port,
                pillCenter = pillCenterWindow - chatBoxTopLeft,
                // Selecting only marks the row (the sheet stays
                // open): Load/Unload lives in the row itself now,
                // a deliberate two-step tap.
                onSelectModel = { path -> viewModel.selectModel(path) },
                onLoadModel = viewModel::loadSelected,
                onUnloadModel = viewModel::unload,
                onToggleThinkHarder = viewModel::setThinkHarder,
                onManageModels = {
                    pickerSheet = false
                    onNavigateModels()
                },
                onNavigateModelDefaults = {
                    pickerSheet = false
                    onNavigateModelDefaults()
                },
                onAllowAccess = { openAllFilesSettings(context) },
                onDismiss = { pickerSheet = false },
            )
        }
    }

    if (tempDialog) {
        // What the red thermometer means: the chip temperature in
        // the user's unit, what is hot (SoC, not battery), and the
        // two governor lines above this warning — with the explicit
        // note that nothing is blocked. "Turn off" disables the
        // warning in Settings → General.
        val tempText = thermal.effectiveCelsius?.let { state.temperatureUnit.format(it) }
            ?: stringResource(R.string.chat_temp_warning_unknown)
        AlertDialog(
            onDismissRequest = { tempDialog = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_thermometer),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp),
                )
            },
            title = { Text(stringResource(R.string.chat_temp_warning_title)) },
            text = { Text(stringResource(R.string.chat_temp_warning_body, tempText)) },
            confirmButton = {
                TextButton(onClick = { tempDialog = false }) {
                    Text(stringResource(R.string.common_got_it))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.setTempWarningEnabled(false)
                    tempDialog = false
                }) {
                    Text(stringResource(R.string.chat_temp_warning_turn_off))
                }
            },
        )
    }
}

/**
 * Telegram-style fade edges for the message list: as messages scroll
 * under the top bar / above the composer they fade out with a
 * gradient instead of being hard-clipped. The fade is scroll-aware:
 * the top edge fades only once the list has scrolled down, the bottom
 * edge only while more content sits below — so at rest the first and
 * last messages are fully visible, and the "Thinking…" indicator
 * (the last item) never fades while it is on screen. The mask is
 * drawn into an offscreen layer so it only affects the list, never
 * the screen background behind it. The reply-gate card, attachments
 * and composer sit outside the list and are never faded. No per-frame
 * work at rest: Compose only redraws on state change.
 */
private fun Modifier.chatListFadingEdges(
    fadeTop: Boolean,
    fadeBottom: Boolean,
    fadeHeight: Dp = 24.dp,
): Modifier = drawWithContent {
    if (!fadeTop && !fadeBottom) {
        drawContent()
        return@drawWithContent
    }
    val fadePx = fadeHeight.toPx()
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        drawContent()
        if (fadeTop) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black,
                    startY = 0f,
                    endY = fadePx,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
        if (fadeBottom) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black,
                    1f to Color.Transparent,
                    startY = size.height - fadePx,
                    endY = size.height,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
        canvas.restore()
    }
}

/** Opens system Settings at this app's all-files-access page. Twin of the same helper in HubScreen.kt — keep both in step. */
private fun openAllFilesSettings(context: Context) {
    val specific = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )
    val opened = runCatching { context.startActivity(specific) }.isSuccess
    if (!opened) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }
}

@Composable
private fun PalChip(pal: Pal, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PalColorDot(colorHex = pal.colorHex)
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.chat_pal_active, pal.name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear) { Text(stringResource(R.string.chat_pal_clear)) }
    }
}

/**
 * Home empty state (redesign): the centered greeting only. The type
 * is 15 sp Poppins Light (17 sp Regular before the 2026-12-12
 * size+weight round; Poppins reads bigger than Kimi's face
 * sp-for-sp, so the visual match sits below the measured em). No mascot, no Upgrade Plan
 * pill, no suggested-prompt chips — the pal's prompts stay in the
 * pal itself.
 *
 * The greeting sits dead-centre of the empty area (1:1 spacers):
 * Kimi's greeting block centre is at 48% of screen height, which is
 * 50% of the middle area between the top bar and the composer — the
 * 1.15/0.85 spacers of the first polish round were a misread (the
 * blue orb above Kimi's greeting made the group look lower).
 * Spacing only — no new element. The empty home is greeting +
 * composer only: the shortcut-chips row that sat above the capsule
 * was removed 2026-12-12 at the user's request (Models / Skills /
 * Connectors live in the drawer; New workspace in the drawer's
 * Workspace section).
 */
@Composable
private fun HomeGreeting(fontScale: Float, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(R.string.chat_home_greeting),
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = PoppinsBody,
                fontWeight = FontWeight.Light,
                fontSize = 15.sp * fontScale,
                lineHeight = 24.sp,
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.weight(1f))
    }
}

/**
 * Model picker pill, copied from the Kimi reference: a compact
 * white pill next to the hamburger (not a wide centred bar), 44 dp
 * tall, 12 dp side padding (Kimi: pill x161..434 px, text
 * x191..405 px = 13.4/13.0 dp of padding at 2.236 px/dp, text
 * 14.5 sp Light after the size round), barely-there #F3F3F3 edge and the wide soft
 * shadow. The short name is near-black and the size grey
 * ("LFM3" + "1.7B", like Kimi's "Kimi" + "K3.1 Pro"); the grey is
 * #767676, the closest step to Kimi's that passes 4.5:1. With no
 * model it reads "Select Model" in near-black alone. The label
 * truncates with an ellipsis; the full name is in the sheet.
 */
@Composable
private fun ModelPill(
    maker: Maker?,
    shortName: String,
    size: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = kimiMutedTextColor()
    Surface(
        onClick = onClick,
        // Liquid-metal ring (silver, thin): the pill is a primary
        // action; the hairline border stays under the ring.
        modifier = modifier
            .then(kimiSoftShadow(CircleShape, 8.dp))
            .liquidMetalRing(CircleShape, ringWidth = 1.5.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, kimiDividerColor()),
        shadowElevation = 0.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            if (maker != null) {
                MakerIcon(maker = maker, size = 18.dp)
                Spacer(Modifier.width(7.dp))
            }
            Text(
            text = buildAnnotatedString {
                append(shortName)
                if (size != null) {
                    append(" ")
                    withStyle(SpanStyle(color = muted)) { append(size) }
                }
            },
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Light,
                lineHeight = 20.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Position of a message inside a run of consecutive same-side
 * messages (user vs assistant/error). Drives the bubble corners:
 * SINGLE is one message on its own (simple form, all corners
 * equally rounded); FIRST tops a group, MIDDLE sits inside one,
 * LAST ends one. */
private enum class BubbleGroupPosition { SINGLE, FIRST, MIDDLE, LAST }

/**
 * One message as a Telegram-style bubble: the user's own messages on
 * the right (primary container), Vibe Local's on the left (surface
 * container). No "You"/"Assistant" labels — the side and the colour
 * say whose turn it is. Errors keep their own colour (error
 * container) plus the small "Error" label, so they stay visibly
 * distinct without dumping raw text.
 *
 * Bubble form ([groupPosition], [BubbleGroupPosition]): no tail. The
 * large radius is 20 dp on the user bubble (measured from the Muse
 * reference: ~54 px on the 1084 px-wide reference shot, ~2.78 px/dp).
 * The sender-side corner is sharper (8 dp) only when the message is
 * part of a group of consecutive same-side messages or was sent with
 * a file ([ChatMessage.hasAttachments]); a single plain message keeps
 * the simple form with all four corners 20 dp. The assistant bubble
 * keeps its long-standing form (16 dp, 4 dp sender-side corner) and
 * gains the sharp meeting corner only inside a group.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isEditing: Boolean,
    editingText: String,
    avatarSize: AvatarSize = AvatarSize.MEDIUM,
    fontScale: Float = 1f,
    groupPosition: BubbleGroupPosition = BubbleGroupPosition.SINGLE,
    revealKey: String? = null,
    onRevealFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    showDetails: Boolean = false,
    onToggleDetails: () -> Unit = {},
    onEditingTextChange: (String) -> Unit,
    onEditSave: () -> Unit,
    onEditCancel: () -> Unit,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onReply: () -> Unit,
    onBranch: () -> Unit,
    onDelete: () -> Unit,
    onQuote: (String) -> Unit = {},
    onShareText: (String) -> Unit,
    quickRowOrder: List<String> = QUICK_REACTIONS,
    doubleTapEnabled: Boolean = true,
    doubleTapEmoji: String = "❤️",
    skinTone: Int = 0,
    heartColour: String = "❤️",
    onSetReaction: (String?) -> Unit = {},
    onDoubleTapLike: () -> Unit = {},
) {
    var actionsMenu by remember { mutableStateOf(false) }
    var emojiPicker by remember { mutableStateOf(false) }
    // Text selection (user, 2026-12-12): first long-press opens the
    // actions menu; long-pressing the same message again while the
    // menu is up / just dismissed enters selection mode instead —
    // handles on the text, Copy or Quote the selected part.
    // The menu popup eats the first touch of that second press
    // (outside-tap dismiss), so detection is: a long-press within
    // 6 s of the menu being dismissed without an action. The menu
    // also carries an explicit "Select text" item. Done, system
    // back, Copy and Quote all leave selection mode.
    var selectionMode by remember { mutableStateOf(false) }
    var menuDismissedAtMs by remember { mutableStateOf(0L) }
    val selectionToolbar = remember { SelectionActionToolbar() }
    val bubbleClipboard = LocalClipboardManager.current
    BackHandler(enabled = selectionMode) { selectionMode = false }
    // Double-tap pop: the badge briefly scales up when a double-tap
    // lands (subtle — 1.3 → 1.0 on a medium-low spring; nothing
    // animates at rest).
    var popKey by remember { mutableStateOf(0) }
    val badgePop = remember { Animatable(1f) }
    LaunchedEffect(popKey) {
        if (popKey > 0) {
            badgePop.snapTo(1.3f)
            badgePop.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }
    val isUser = message.role == ChatRoles.USER

    // Editing stays full-width: the bubble would cramp the editor.
    if (isEditing) {
        Column(modifier = modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = editingText,
                onValueChange = onEditingTextChange,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 6,
            )
            Row {
                TextButton(onClick = onEditSave) { Text(stringResource(R.string.common_save)) }
                TextButton(onClick = onEditCancel) { Text(stringResource(R.string.common_cancel)) }
            }
        }
        return
    }

    val bubbleColor = when {
        message.isError -> MaterialTheme.colorScheme.errorContainer
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        message.isError -> MaterialTheme.colorScheme.onErrorContainer
        isUser -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    // The reply's display text: a reply's stored content starts with
    // the `> quote` block the send path prepends. The bubble shows the
    // quote once, as the nested card, so the block is stripped here
    // for display only — the stored text, the model payload and
    // export/copy keep the quote.
    val displayText = if (message.replyTo != null) {
        stripLeadingQuoteBlock(message.content)
    } else {
        message.content
    }
    // Swipe-to-reply geometry (dp values are converted below; the
    // detector's rules live on the bubble Box's pointerInput).
    val density = LocalDensity.current
    val swipeTriggerPx = with(density) { 56.dp.toPx() }
    val swipeNudgePx = with(density) { 16.dp.toPx() }
    val swipeEdgeGuardPx = with(density) { 40.dp.toPx() }
    var bubbleWindowX by remember { mutableFloatStateOf(Float.NaN) }
    val swipeOffset = remember { Animatable(0f) }
    // Animatable.snapTo/animateTo are suspending member calls, which the
    // pointer-input restricted scope forbids — the gesture detector runs
    // them on the bubble's coroutine scope instead (same frame, same
    // values; only the call site moves).
    val gestureScope = rememberCoroutineScope()
    val currentOnReply by rememberUpdatedState(onReply)
    // Bubble form — the grouped-bubble rule (see the doc comment):
    // - the meeting corner (top, facing the previous same-side bubble)
    //   is sharp on MIDDLE and LAST bubbles;
    // - the user bubble's sender-side corner (bottomEnd) is sharp when
    //   a next same-side bubble meets below, or the message was sent
    //   with a file; a single plain message is 20 dp on all corners;
    // - the assistant bubble keeps its 16 dp / 4 dp form, gaining only
    //   the sharp meeting corner (topStart) inside a group.
    val userRound = 20.dp
    val userSharp = 8.dp
    val assistantRound = 16.dp
    val assistantSharp = 4.dp
    val bubbleShape = if (isUser) {
        RoundedCornerShape(
            topStart = userRound,
            topEnd = if (groupPosition == BubbleGroupPosition.MIDDLE ||
                groupPosition == BubbleGroupPosition.LAST
            ) userSharp else userRound,
            bottomStart = userRound,
            bottomEnd = if (groupPosition == BubbleGroupPosition.SINGLE &&
                !message.hasAttachments
            ) userRound else userSharp,
        )
    } else {
        RoundedCornerShape(
            topStart = if (groupPosition == BubbleGroupPosition.MIDDLE ||
                groupPosition == BubbleGroupPosition.LAST
            ) assistantSharp else assistantRound,
            topEnd = assistantRound,
            bottomStart = assistantSharp,
            bottomEnd = assistantRound,
        )
    }
    // The outer Box anchors the long-press menu to the bubble.
    Box(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Reply header above the bubble (only user messages are
            // replies): curved arrow + "You replied to <model>".
            message.replyTo?.let { ref -> ReplyHeader(ref) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            ) {
                // No assistant avatar: the app has no avatar any
                // more (Appearance decision — "we don't need an
                // avatar"). The avatarSize setting, its plumbing
                // and [AssistantAvatar] stay in place, inert, so
                // this is reversible in one line: restore the
                // condition below. User messages never had one.
                // if (!isUser && avatarSize != AvatarSize.HIDDEN) {
                //     AssistantAvatar(size = avatarSize.sizeDp)
                //     Spacer(Modifier.width(8.dp))
                // }
                // Swipe-to-reply arrow, revealed left of the bubble while
                // it slides right (reference photo 1). The slot grows with
                // the drag; at rest it is 0 dp wide, so the resting layout
                // is unchanged. A user bubble also nudges up to 16 dp — the
                // room it has to the screen edge — an assistant bubble is
                // pushed by the growing slot instead.
                val swipeProgress = (swipeOffset.value / swipeTriggerPx).coerceIn(0f, 1f)
                if (swipeProgress > 0f) {
                    Box(
                        modifier = Modifier
                            .width(40.dp * swipeProgress)
                            .align(Alignment.CenterVertically)
                            .alpha(swipeProgress)
                            .graphicsLayer {
                                val scale = 0.8f + 0.2f * swipeProgress
                                scaleX = scale
                                scaleY = scale
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_keyline_reply),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.widthIn(max = 320.dp)) {
                    if (message.isError) {
                        Text(
                            text = stringResource(R.string.chat_role_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                        )
                    }
                    // Errors get a red hairline as well as their own colour:
                    // errorContainer is white in light mode (== background),
                    // so colour alone would not mark the bubble.
                    Box(
                        modifier = Modifier
                            .clip(bubbleShape)
                            .background(bubbleColor)
                            .then(
                                if (message.isError) {
                                    Modifier.border(
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                        bubbleShape,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            // Double-tap to like (assistant messages
                            // only, when enabled): foundation's
                            // combinedClickable delays onClick until
                            // the double-tap timeout elapses when
                            // onDoubleClick is present, so a single
                            // tap still toggles the details line (a
                            // fraction later) and a double-tap likes
                            // WITHOUT toggling it; a single tap never
                            // fires the like. When double-tap is off
                            // (or this is a user message) onDoubleClick
                            // is null and the tap behaves exactly as
                            // before, with no delay.
                            .then(
                                if (selectionMode) {
                                    // Selection owns the text gestures.
                                    Modifier
                                } else {
                                    Modifier.combinedClickable(
                                onClick = onToggleDetails,
                                onLongClick = {
                                    val now = System.currentTimeMillis()
                                    if (menuDismissedAtMs > 0L &&
                                        now - menuDismissedAtMs < 6_000L
                                    ) {
                                        menuDismissedAtMs = 0L
                                        selectionMode = true
                                    } else {
                                        actionsMenu = true
                                    }
                                },
                                onDoubleClick = if (!isUser && doubleTapEnabled) {
                                    {
                                        popKey++
                                        onDoubleTapLike()
                                    }
                                } else {
                                    null
                                },
                                    )
                                },
                            )
                            .pointerInput(swipeTriggerPx, swipeEdgeGuardPx, selectionMode) {
                                // Swipe-to-reply. Rules (verified against
                                // the Material 3 1.3.0 drawer and
                                // foundation 1.7.0 gesture sources):
                                //
                                // - The drawer opens with foundation
                                //   `draggable` on the drawer root: it waits
                                //   for horizontal touch slop, then consumes.
                                //   Arbitration is consumption-based and the
                                //   Main pass dispatches leaf-first, so the
                                //   bubble (leaf) wins any horizontal drag
                                //   it consumes, and the drawer never sees
                                //   it. A drag the bubble declines (edge
                                //   start, vertical, leftward) is left
                                //   unconsumed, so the drawer can claim it.
                                // - Edge guard: a drag starting within 40 dp
                                //   of the left screen edge is never tracked
                                //   here at all — that strip belongs to the
                                //   drawer. The leftmost part of an
                                //   assistant bubble (its left 24 dp) is
                                //   excluded by the same guard; user bubbles
                                //   sit far from the edge.
                                // - Direction lock: the drag must be
                                //   rightward and more horizontal than
                                //   vertical when slop is crossed, or it is
                                //   a scroll, not a swipe.
                                // - Trigger: release at >= 56 dp of drag, or
                                //   a rightward fling >= 1000 px/s. Below
                                //   that the bubble springs back; the reply
                                //   arrow fades in with the drag (photo 1).
                                if (selectionMode) return@pointerInput
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val startX = bubbleWindowX + down.position.x
                                    if (!startX.isNaN() && startX < swipeEdgeGuardPx) {
                                        return@awaitEachGesture
                                    }
                                    awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                        val dx = change.position.x - down.position.x
                                        val dy = change.position.y - down.position.y
                                        if (dx > 0f && abs(dx) > abs(dy)) change.consume()
                                    } ?: return@awaitEachGesture
                                    val tracker = VelocityTracker()
                                    tracker.addPosition(down.uptimeMillis, down.position)
                                    var offset = swipeOffset.value
                                    var endedByUp = false
                                    while (!endedByUp) {
                                        val change = awaitHorizontalDragOrCancellation(down.id)
                                            ?: break
                                        if (change.changedToUpIgnoreConsumed()) {
                                            endedByUp = true
                                            break
                                        }
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        offset = (offset + change.positionChange().x)
                                            .coerceIn(0f, swipeTriggerPx)
                                        gestureScope.launch { swipeOffset.snapTo(offset) }
                                        change.consume()
                                    }
                                    val velocity = tracker.calculateVelocity().x
                                    if (endedByUp &&
                                        (offset >= swipeTriggerPx || velocity > 1000f)
                                    ) {
                                        currentOnReply()
                                    }
                                    gestureScope.launch {
                                        swipeOffset.animateTo(
                                            0f,
                                            spring(stiffness = Spring.StiffnessMediumLow),
                                        )
                                    }
                                }
                            }
                            .onGloballyPositioned { bubbleWindowX = it.positionInWindow().x }
                            .offset {
                                val nudge = if (isUser) {
                                    minOf(swipeOffset.value, swipeNudgePx)
                                } else {
                                    0f
                                }
                                IntOffset(nudge.roundToInt(), 0)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides contentColor) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                // The quoted original, as a small nested
                                // card above the reply text.
                                message.replyTo?.let { ref ->
                                    ReplyQuoteCard(
                                        ref = ref,
                                        bubbleColor = bubbleColor,
                                        contentColor = contentColor,
                                        fontScale = fontScale,
                                    )
                                }
                                if (selectionMode) {
                                    CompositionLocalProvider(
                                        LocalTextToolbar provides selectionToolbar,
                                    ) {
                                        SelectionContainer {
                                            MessageContent(
                                                text = displayText,
                                                fontScale = fontScale,
                                                onShareText = onShareText,
                                            )
                                        }
                                    }
                                } else {
                                    MessageContent(
                                        text = displayText,
                                        fontScale = fontScale,
                                        onShareText = onShareText,
                                        revealKey = revealKey,
                                        onRevealFinished = onRevealFinished,
                                    )
                                }
                            }
                        }
                        // Long-press actions, as a dropdown anchored
                        // to this bubble (this Box is the anchor):
                        // Reply, Copy, Edit (user) / Regenerate
                        // (assistant), Branch, Delete. Assistant
                        // messages also get the quick-reaction row
                        // as the TOP section of the menu; user
                        // messages do not — the AI reacts to those
                        // instead.
                        if (actionsMenu) {
                            MessageActionsMenu(
                                isUser = isUser,
                                isError = message.isError,
                                showReactions = !isUser && !message.isError,
                                quickRowOrder = quickRowOrder,
                                currentReaction = message.reaction,
                                skinTone = skinTone,
                                heartColour = heartColour,
                                onSetReaction = { emoji ->
                                    actionsMenu = false
                                    onSetReaction(emoji)
                                },
                                onOpenEmojiPicker = { emojiPicker = true },
                                onDismiss = {
                                    actionsMenu = false
                                    menuDismissedAtMs = System.currentTimeMillis()
                                },
                                onSelectText = {
                                    actionsMenu = false
                                    selectionMode = true
                                },
                                onReply = { actionsMenu = false; onReply() },
                                onCopy = { actionsMenu = false; onCopy() },
                                onEdit = { actionsMenu = false; onEdit() },
                                onRegenerate = { actionsMenu = false; onRegenerate() },
                                onBranch = { actionsMenu = false; onBranch() },
                                onDelete = { actionsMenu = false; onDelete() },
                            )
                        }
                    }
                    // Selection actions: Copy / Quote act on the
                    // selected part only (disabled until a selection
                    // exists); Quote starts a reply quoting just the
                    // excerpt. Done returns to the normal chat.
                    if (selectionMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            if (selectionToolbar.hasSelection) {
                            TextButton(
                                onClick = {
                                    selectionToolbar.copySelection()
                                    selectionMode = false
                                },
                            ) { Text(stringResource(R.string.chat_msg_copy)) }
                            TextButton(
                                onClick = {
                                    if (selectionToolbar.copySelection()) {
                                        val excerpt = bubbleClipboard
                                            .getText()?.text?.trim().orEmpty()
                                        if (excerpt.isNotEmpty()) {
                                            onQuote(excerpt)
                                        }
                                    }
                                    selectionMode = false
                                },
                            ) { Text(stringResource(R.string.chat_msg_quote)) }
                            }
                            TextButton(onClick = { selectionMode = false }) {
                                Text(stringResource(R.string.common_done))
                            }
                        }
                    }
                    // Reaction badge: one emoji per message — the
                    // user's reaction on an assistant bubble, the AI's
                    // reaction on a user bubble. It tucks against the
                    // bubble's bottom-right corner (8 dp overlap, so
                    // it reads as attached to the bubble, not as a
                    // separate row). Card surface + hairline border in
                    // both themes; emoji are pictographs, so no text
                    // contrast applies. The border is decorative, not
                    // an input boundary, so it is the hairline, not
                    // the `outline` token. Tap re-opens the actions
                    // sheet, whose row shows the current reaction
                    // highlighted; tapping that same emoji again
                    // removes it. The clickable is padded to a 44 dp
                    // touch target (WCAG 2.5.8).
                    val badgeEmoji = if (isUser) message.aiReaction else message.reaction
                    if (badgeEmoji != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Box(
                                modifier = Modifier
                                    .offset(y = (-8).dp)
                                    .graphicsLayer {
                                        scaleX = badgePop.value
                                        scaleY = badgePop.value
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .border(
                                        BorderStroke(0.5.dp, hairlineColor()),
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                                    .clickable(
                                        onClickLabel = stringResource(R.string.chat_reaction_change),
                                    ) { actionsMenu = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = displayReaction(badgeEmoji, skinTone, heartColour),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontSize = 16.sp,
                                )
                            }
                        }
                    }
                    // Per-message details, revealed by tapping the bubble:
                    // a small line directly under it, aligned to the
                    // bubble's side. It wraps inside the bubble column,
                    // never clips or overlaps the next bubble.
                    if (showDetails) {
                        Text(
                            text = messageDetailsLine(message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = if (isUser) TextAlign.End else TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                        )
                    }
            }
        }
        }
        // Full emoji picker ("+" in the quick row): the 7 fixed
        // first, then the broad extra set. Tapping any emoji
        // attaches it and closes both sheets. Only the 7 fixed have
        // a meaning the model is told about — the sheet says so.
        if (emojiPicker) {
            EmojiPickerSheet(
                skinTone = skinTone,
                heartColour = heartColour,
                onPick = { emoji ->
                    emojiPicker = false
                    actionsMenu = false
                    onSetReaction(emoji)
                },
                onDismiss = { emojiPicker = false },
            )
        }
    }
}

/**
 * The reply header above a reply bubble (reference photo 3): the
 * curved reply arrow and "You replied to <model>" — the model name
 * is the short name (e.g. LFM3), never "Muse". A reply to the user's
 * own message reads "You replied to yourself"; with no model name
 * on record it reads "You replied to the assistant". The header is a
 * full-width row aligned to the bubble's (right) edge, so it never
 * widens the bubble; the text truncates at 280 dp.
 */
@Composable
private fun ReplyHeader(ref: ReplyReference) {
    val label = when {
        ref.role == ChatRoles.USER -> stringResource(R.string.chat_replied_to_self)
        ref.modelName != null -> stringResource(
            R.string.chat_replied_to_model,
            shortModelName(ref.modelName),
        )
        else -> stringResource(R.string.chat_replied_to_assistant)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_keyline_reply),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 280.dp),
        )
    }
    Spacer(Modifier.height(4.dp))
}

/**
 * The quoted original as a small nested card inside the reply bubble,
 * above the reply text. The card wears the original sender's colour:
 * the assistant's surface for assistant quotes; for own messages the
 * same accent lightened 20% toward white, so it reads as an inset
 * instead of disappearing into the bubble. The lightened accent keeps
 * onPrimaryContainer text readable on all eight accents (worst
 * 6.60:1, purple; measured), and the card text scales with the
 * font-size setting like the message text.
 */
@Composable
private fun ReplyQuoteCard(
    ref: ReplyReference,
    bubbleColor: Color,
    contentColor: Color,
    fontScale: Float,
) {
    val isSelf = ref.role == ChatRoles.USER
    val cardColor = if (isSelf) {
        lighten(bubbleColor, 0.2f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val cardTextColor = if (isSelf) {
        contentColor
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(cardColor)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = ref.text.trim().replace("\n", " "),
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = MaterialTheme.typography.bodySmall.fontSize * fontScale,
            ),
            color = cardTextColor,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The small line under a tapped bubble: date/time, model name,
 * token speed, token usage, reply duration, thinking tokens and the
 * sampling settings — only what is actually known. User messages
 * show date/time + model only: there is no per-user-message token
 * count in the data, so none is shown rather than invented. Token
 * usage is the turn's total (prompt + generated + thinking when
 * known); it is shown only when both prompt and completion counts
 * are known. Old messages with no metadata get the honest "no
 * details" line. First-token latency is never shown — non-streaming
 * chat has no first token, and 0 would be a lie. Context usage does
 * NOT go here: it lives in the more menu's context section. */
@Composable
private fun messageDetailsLine(message: ChatMessage): String {
    val dateFormat = remember {
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    }
    val parts = mutableListOf<String>()
    message.createdAtMs?.let { parts += dateFormat.format(Date(it)) }
    message.modelName?.let { parts += shortModelName(it) }
    if (message.role == ChatRoles.ASSISTANT) {
        message.tokensPerSec?.takeIf { it > 0.0 }?.let {
            parts += stringResource(R.string.chat_details_speed, it)
        }
        val prompt = message.promptTokens
        val completion = message.completionTokens
        if (prompt != null && completion != null) {
            val total = prompt + completion + (message.thinkingTokens ?: 0L)
            parts += stringResource(R.string.chat_details_tokens, total)
        }
        message.elapsedSecs?.takeIf { it > 0.0 }?.let {
            parts += stringResource(R.string.chat_details_duration, it)
        }
        message.thinkingTokens?.takeIf { it > 0 }?.let {
            parts += stringResource(R.string.chat_details_thinking, it)
        }
        val sampling = listOfNotNull(
            message.temperature?.let { formatSamplingNumber(it) },
            message.topP?.let { formatSamplingNumber(it) },
            message.topK?.toString(),
            message.repeatPenalty?.let { formatSamplingNumber(it) },
        )
        if (sampling.isNotEmpty()) {
            parts += stringResource(R.string.chat_details_sampling, sampling.joinToString("/"))
        }
    }
    return if (parts.isEmpty()) {
        stringResource(R.string.chat_details_no_data)
    } else {
        parts.joinToString(" · ")
    }
}

/** A sampling number with no trailing zeros: 0.7 stays "0.7", 1.12
 * stays "1.12" (one decimal would lose it). */
private fun formatSamplingNumber(value: Double): String =
    String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

/**
 * The temperature warning button: a red thermometer in the same
 * 44 dp bordered circle as the menu button, sitting under the ⋯
 * button at the top-right. The icon pulses gently (alpha only, no
 * layout work, and only composed while the warning is visible, so
 * nothing animates at rest); the red colour is the static cue, so
 * the warning still reads with motion off.
 */
@Composable
private fun TempWarningButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "temp-warning")
    val alpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "temp-warning-alpha",
    )
    Surface(
        onClick = onClick,
        modifier = modifier.size(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_thermometer),
                contentDescription = stringResource(R.string.chat_temp_warning_desc),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp).alpha(alpha),
            )
        }
    }
}

/**
 * The reply chip, the composer's top section (reference photo 2): an
 * inner card a step darker than the composer surface, with the sender
 * label ("Replying to Muse" / "Replying to you") above the one-line
 * truncated quote and the X at the right. The quote is prepended to
 * the next send as a `> quote` block; the chip only marks what will
 * be quoted. No icon: the photo shows label + quote only.
 */
@Composable
private fun ReplyChip(
    target: ReplyReference,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (target.role == ChatRoles.USER) {
                            R.string.chat_replying_to_you
                        } else {
                            R.string.chat_replying_to_muse
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = target.text.trim().replace("\n", " "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_x),
                        contentDescription = stringResource(R.string.chat_reply_cancel),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Quick-reaction row (Telegram-style pill): the 7 fixed emoji in
 * [quickRowOrder] plus a "+" that opens the full picker. Tapping an
 * emoji attaches it; tapping the one already on the message removes
 * it (the toggle lives in ChatViewModel.setReaction). The current
 * reaction shows with a primaryContainer disc behind it. Each cell
 * is a 44 dp touch target by default (WCAG 2.5.8 heuristic);
 * 8 x 44 dp = 352 dp fits the 358 dp the sheet has at 390 px wide.
 * In the anchored menu `itemSize` is 32 dp instead: 8 x 32 = 256 dp
 * + padding fits the dropdown's 280 dp cap. Emoji and "+" scale
 * with the cell (x0.55: 24 dp/sp at 44 dp, 17.6 at 32 dp).
 */
@Composable
private fun QuickReactionRow(
    quickRowOrder: List<String>,
    currentReaction: String?,
    skinTone: Int,
    heartColour: String,
    onSetReaction: (String?) -> Unit,
    onOpenEmojiPicker: () -> Unit,
    modifier: Modifier = Modifier,
    itemSize: Dp = 44.dp,
) {
    val emojiSize = itemSize * 0.55f
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (emoji in quickRowOrder) {
                val selected = currentReaction == emoji
                Box(
                    modifier = Modifier
                        .size(itemSize)
                        .clip(CircleShape)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable(
                            onClickLabel = stringResource(
                                if (selected) {
                                    R.string.chat_reaction_remove
                                } else {
                                    R.string.chat_reaction_add
                                },
                            ),
                        ) { onSetReaction(emoji) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = displayReaction(emoji, skinTone, heartColour),
                        style = MaterialTheme.typography.bodyLarge,
                        fontSize = emojiSize.value.sp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(itemSize)
                    .clip(CircleShape)
                    .clickable(
                        onClickLabel = stringResource(R.string.chat_reaction_more),
                    ) { onOpenEmojiPicker() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_plus),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(emojiSize),
                )
            }
        }
    }
}

/**
 * Full emoji picker: the 7 fixed first, then the broad extra set
 * (see EXTRA_REACTIONS). 44 dp cells, adaptive grid. The note under
 * the title is honest on purpose: only the 7 fixed have a meaning
 * the model is told about; anything else is sent to the model as
 * the raw character, and the UI promises nothing about whether the
 * model understands it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmojiPickerSheet(
    skinTone: Int,
    heartColour: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_reaction_picker_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                text = stringResource(R.string.chat_reaction_picker_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 44.dp),
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val all = (QUICK_REACTIONS + EXTRA_REACTIONS).distinct()
                items(all) { emoji ->
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(
                                onClickLabel = stringResource(R.string.chat_reaction_add),
                            ) { onPick(emoji) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = displayReaction(emoji, skinTone, heartColour),
                            style = MaterialTheme.typography.bodyLarge,
                            fontSize = 24.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Long-press message actions, as a small floating dropdown card
 * anchored to the pressed bubble (photo 2: rounded, soft shadow,
 * icon + label rows) — NOT a bottom sheet. The quick-reaction row
 * sits at the TOP (Telegram-style pill row, 7 fixed + "+"), then
 * the small muted "Message actions" header, then Reply, Copy,
 * Edit (user) / Regenerate (assistant), Branch, Delete in red.
 * Copy and Delete were the old menu; Reply and Branch are new;
 * Edit and Regenerate moved here from the old menu unchanged.
 * Assistant messages get the reaction row; user messages do not —
 * the AI reacts to those instead.
 *
 * The row uses 32 dp cells (8 x 32 = 256 dp + padding fits the
 * dropdown's 280 dp cap). The full emoji picker ("+") stays a
 * sheet: it is a grid to browse, not a menu.
 */
/** Captures SelectionContainer's copy callback so the selection
 * action row can Copy the selected part, or Quote it (copy, then
 * read the excerpt back from the clipboard — the toolbar API does
 * not hand over the selected text directly). */
private class SelectionActionToolbar : TextToolbar {
    var hasSelection by mutableStateOf(false)
        private set
    private var onCopyRequested: (() -> Unit)? = null

    override val status: TextToolbarStatus
        get() = if (hasSelection) {
            TextToolbarStatus.Shown
        } else {
            TextToolbarStatus.Hidden
        }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        this.onCopyRequested = onCopyRequested
        hasSelection = onCopyRequested != null
    }

    override fun hide() {
        hasSelection = false
        onCopyRequested = null
    }

    fun copySelection(): Boolean {
        val copy = onCopyRequested ?: return false
        copy()
        return true
    }
}

@Composable
private fun MessageActionsMenu(
    isUser: Boolean,
    isError: Boolean,
    showReactions: Boolean = false,
    quickRowOrder: List<String> = QUICK_REACTIONS,
    currentReaction: String? = null,
    skinTone: Int = 0,
    heartColour: String = "❤️",
    onSetReaction: (String?) -> Unit = {},
    onOpenEmojiPicker: () -> Unit = {},
    onDismiss: () -> Unit,
    onSelectText: () -> Unit = {},
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onBranch: () -> Unit,
    onDelete: () -> Unit,
) {
    VibeDropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
    ) {
        // Quick reactions sit above the title: the first thing
        // a long-press shows on an assistant message is the row
        // (reference screenshot), the actions follow below it.
        if (showReactions) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                QuickReactionRow(
                    quickRowOrder = quickRowOrder,
                    currentReaction = currentReaction,
                    skinTone = skinTone,
                    heartColour = heartColour,
                    onSetReaction = onSetReaction,
                    onOpenEmojiPicker = onOpenEmojiPicker,
                    itemSize = 32.dp,
                )
            }
        }
        // Small muted header, like the per-chat menu's date header.
        Text(
            text = stringResource(R.string.chat_msg_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_msg_reply)) },
            onClick = onReply,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_message_square),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_msg_copy)) },
            onClick = onCopy,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_copy),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_msg_select)) },
            onClick = onSelectText,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_file_text),
                    contentDescription = null,
                )
            },
        )
        if (isUser) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_msg_edit)) },
                onClick = onEdit,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_pen_line),
                        contentDescription = null,
                    )
                },
            )
        }
        if (!isUser && !isError) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_msg_regenerate)) },
                onClick = onRegenerate,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_refresh_cw),
                        contentDescription = null,
                    )
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_msg_branch)) },
            onClick = onBranch,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_git_branch),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_msg_delete)) },
            onClick = onDelete,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_bin),
                    contentDescription = null,
                )
            },
            colors = MenuDefaults.itemColors(
                textColor = MaterialTheme.colorScheme.error,
                leadingIconColor = MaterialTheme.colorScheme.error,
            ),
        )
    }
}

/** The assistant avatar: our yellow-bird mark in a circle. The logo
 * vector is a yellow field with the bird, so clipping it to a circle
 * is the avatar — no mascot is borrowed from anywhere else. */
@Composable
private fun AssistantAvatar(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.vibe_local_logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(CircleShape),
    )
}

/** Renders plain text with ``` fenced code blocks kept as monospace blocks. */
/**
 * Renders a Markdown subset, hand-rolled (no library): fenced code
 * blocks, headers (#/##/###), bullet and numbered lists, and inline
 * bold (**x**), italic (*x* / _x_) and inline code (`x`). Links are
 * deliberately NOT rendered as clickable in v1 — a URL stays plain
 * text (copyable via long-press) until click handling is added.
 */
@Composable
private fun MessageContent(
    text: String,
    fontScale: Float,
    onShareText: (String) -> Unit,
    revealKey: String? = null,
    onRevealFinished: () -> Unit = {},
) {
    val segments = remember(text) { splitCodeFences(text) }
    // Cascade reveal for a just-landed reply: blocks fade/rise in
    // a quick stagger (see GenerativeLoaders). The full reply is
    // laid out from the first frame — honest reveal of a finished
    // reply, not fake streaming. No key (history, user, error)
    // or reduced motion = instant.
    val cascadeElapsed = rememberCascadeElapsedMs(
        enabled = revealKey != null,
        key = revealKey,
        onFinished = onRevealFinished,
    )
    var cascadeUnit = 0
    // The font-size setting scales the base size; headers and code
    // scale by the same factor, so the hierarchy keeps its proportions.
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = MaterialTheme.typography.bodyLarge.fontSize * fontScale,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((isCode, content) in segments) {
            if (isCode) {
                CascadeUnit(index = cascadeUnit++, elapsedMs = cascadeElapsed) {
                    CodeBlock(content = content, fontScale = fontScale, onShareText = onShareText)
                }
            } else {
                for (block in splitMarkdownBlocks(content)) {
                    when (block) {
                        is MarkdownBlock.Header -> {
                            val style = when (block.level) {
                                1 -> MaterialTheme.typography.titleLarge
                                2 -> MaterialTheme.typography.titleMedium
                                else -> MaterialTheme.typography.titleSmall
                            }
                            CascadeUnit(index = cascadeUnit++, elapsedMs = cascadeElapsed) {
                                Text(
                                    text = inlineAnnotated(block.text),
                                    style = style.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = style.fontSize * fontScale,
                                    ),
                                )
                            }
                        }
                        is MarkdownBlock.List -> {
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                for (item in block.items) {
                                    CascadeUnit(index = cascadeUnit++, elapsedMs = cascadeElapsed) {
                                        Row {
                                            Text(
                                                text = item.marker,
                                                style = bodyStyle,
                                                modifier = Modifier.width(24.dp),
                                            )
                                            Text(
                                                text = inlineAnnotated(item.text),
                                                style = bodyStyle,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        is MarkdownBlock.Paragraph -> {
                            CascadeUnit(index = cascadeUnit++, elapsedMs = cascadeElapsed) {
                                Text(text = inlineAnnotated(block.text), style = bodyStyle)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A fenced code block with Copy / Share actions (spec §2.2: code
 * output ships with copy/download/print; on a phone Share is the
 * download/print equivalent — there is no printer to send it to).
 */
@Composable
private fun CodeBlock(content: String, fontScale: Float, onShareText: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.small,
            )
            .padding(8.dp),
    ) {
        Row {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(content))
                copied = true
            }) {
                // Text swap Copy -> Copied (220/160 ms ease-out-quint),
                // widest label reserved so Share does not shift.
                SwapText(
                    label = stringResource(
                        if (copied) R.string.chat_code_copied else R.string.chat_code_copy,
                    ),
                    reserveLabels = listOf(
                        stringResource(R.string.chat_code_copy),
                        stringResource(R.string.chat_code_copied),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = { onShareText(content) }) {
                Text(stringResource(R.string.chat_code_share))
            }
        }
        Text(
            text = content,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = MaterialTheme.typography.bodyLarge.fontSize * fontScale,
            ),
        )
    }
}

/** One block of prose inside a non-code segment. */
private sealed interface MarkdownBlock {
    data class Header(val level: Int, val text: String) : MarkdownBlock
    data class List(val items: kotlin.collections.List<ListItem>) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

private data class ListItem(val marker: String, val text: String)

/** Splits prose into headers, lists and paragraphs. */
private fun splitMarkdownBlocks(text: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = StringBuilder()
    var listItems: MutableList<ListItem>? = null

    fun flushParagraph() {
        val t = paragraph.toString().trim()
        if (t.isNotEmpty()) blocks += MarkdownBlock.Paragraph(t)
        paragraph.clear()
    }

    fun flushList() {
        listItems?.takeIf { it.isNotEmpty() }?.let { blocks += MarkdownBlock.List(it) }
        listItems = null
    }

    for (rawLine in text.split('\n')) {
        val line = rawLine.trimStart()
        val headerLevel = when {
            line.startsWith("# ") -> 1
            line.startsWith("## ") -> 2
            line.startsWith("### ") -> 3
            else -> 0
        }
        when {
            headerLevel > 0 -> {
                flushParagraph()
                flushList()
                val headerText = line.drop(headerLevel + 1).trim()
                if (headerText.isNotEmpty()) {
                    blocks += MarkdownBlock.Header(headerLevel, headerText)
                }
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                flushParagraph()
                if (listItems == null) listItems = mutableListOf()
                listItems!!.add(ListItem("•", line.drop(2).trim()))
            }
            NUMBERED_ITEM.find(line) != null -> {
                flushParagraph()
                if (listItems == null) listItems = mutableListOf()
                val match = NUMBERED_ITEM.find(line)!!
                listItems!!.add(ListItem("${match.groupValues[1]}.", match.groupValues[2].trim()))
            }
            line.isBlank() -> {
                flushParagraph()
                flushList()
            }
            else -> {
                flushList()
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(rawLine)
            }
        }
    }
    flushParagraph()
    flushList()
    return blocks
}

private val NUMBERED_ITEM = Regex("""^(\d+)[.)] (.+)$""")

/**
 * Inline formatting for one paragraph: **bold**, *italic* / _italic_,
 * `inline code`. A marker only counts when it can open (next char is
 * not whitespace) or close (previous char is not whitespace) and a
 * matching partner exists — so "2 * 3 = 6" and "a*b" stay literal.
 */
private fun inlineAnnotated(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var bold = false
    var italic = false
    var i = 0

    fun appendRun(run: String) {
        if (run.isEmpty()) return
        if (bold || italic) {
            builder.pushStyle(
                SpanStyle(
                    fontWeight = if (bold) FontWeight.Medium else null,
                    fontStyle = if (italic) FontStyle.Italic else null,
                ),
            )
            builder.append(run)
            builder.pop()
        } else {
            builder.append(run)
        }
    }

    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                if (bold && canClose(text, i)) {
                    bold = false; i += 2
                } else if (!bold && canOpen(text, i, 2) && hasPartner(text, i + 2, "**")) {
                    bold = true; i += 2
                } else {
                    appendRun("**"); i += 2
                }
            }
            text[i] == '*' || text[i] == '_' -> {
                val marker = text[i].toString()
                if (italic && canClose(text, i)) {
                    italic = false; i++
                } else if (!italic && canOpen(text, i, 1) && hasPartner(text, i + 1, marker)) {
                    italic = true; i++
                } else {
                    appendRun(marker); i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end < 0) {
                    appendRun("`"); i++
                } else {
                    builder.pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                    builder.append(text.substring(i + 1, end))
                    builder.pop()
                    i = end + 1
                }
            }
            else -> {
                var j = i
                while (j < text.length && text[j] != '*' && text[j] != '_' && text[j] != '`') j++
                appendRun(text.substring(i, j))
                i = j
            }
        }
    }
    return builder.toAnnotatedString()
}

/** The char after a marker of [len] is not whitespace / end of text. */
private fun canOpen(text: String, at: Int, len: Int): Boolean {
    val next = at + len
    return next < text.length && !text[next].isWhitespace()
}

/** The char before a marker is not whitespace / start of text. */
private fun canClose(text: String, at: Int): Boolean {
    return at > 0 && !text[at - 1].isWhitespace()
}

/** A closing partner for [marker] exists at or after [from]. */
private fun hasPartner(text: String, from: Int, marker: String): Boolean {
    var j = from
    while (j < text.length) {
        val idx = text.indexOf(marker, j)
        if (idx < 0) return false
        if (canClose(text, idx)) return true
        j = idx + 1
    }
    return false
}

private fun splitCodeFences(text: String): List<Pair<Boolean, String>> {
    val out = mutableListOf<Pair<Boolean, String>>()
    var rest = text
    while (true) {
        val start = rest.indexOf("```")
        if (start < 0) {
            if (rest.isNotEmpty()) out += false to rest
            break
        }
        if (start > 0) out += false to rest.substring(0, start)
        val afterOpen = rest.substring(start + 3)
        val nl = afterOpen.indexOf('\n')
        val body = if (nl >= 0) afterOpen.substring(nl + 1) else afterOpen
        val end = body.indexOf("```")
        if (end < 0) {
            out += true to body
            break
        }
        out += true to body.substring(0, end)
        rest = body.substring(end + 3)
    }
    return out
}

/**
 * The composer copies the Gemini bottom capsule (user's screenshots
 * 1000058167 / 1000058170, 1084 px wide at ~2.64 px/dp, measured
 * with PIL): a white stadium pill 208 px = 79 dp tall (80 dp here,
 * radius 40 dp) with a soft wide shadow, a plain + on the left
 * with NO disc behind it (glyph 50 px = 19 dp, centre 39 dp from
 * the pill edge), the hint starting 72 dp from the edge — exactly
 * "ask", the user's word and his lowercase (2026-12-12)
 * in #767676 (measured #757777), a plain mic with NO disc (glyph
 * 40x50 px = 15x19 dp, centre 87 dp from the right edge), and a
 * 104 px = 40 dp light-grey (#E0E0E0) circular send button with a
 * #8E8E8E up-arrow, 20 dp from the right edge. Mic and send are
 * BOTH visible at once, Gemini style: the send disc is grey and
 * disabled while there is nothing to send, and takes the theme
 * accent fill (PEACH by default) once text is typed.
 *
 * Grow-on-focus: measured, the capsule's HEIGHT does not change
 * (210 px in both shots) — its LENGTH grows. Keyboard open the
 * capsule spans x53–1030 px of 1084 (978 px = 90.2%, insets
 * 53 px = 4.9%) and keeps that grown proportion. Unfocused it
 * is now SMALLER than Gemini's closed 80.4% (x106–977 px) at
 * the user's request (2026-12-12: smaller while not yet
 * selected): side insets 15% each, capsule 70% of the width —
 * 273 dp at 390 dp, 288 dp at his 411 dp; grown 352/371 dp.
 * The insets are PROPORTIONS of the screen width, not fixed dp
 * widths. Every glyph keeps its distance from its own edge.
 * The inset animates (280 ms FastOutSlowIn) from the IME
 * insets, so it tracks the keyboard instead of hard-cutting —
 * and snaps under reduced motion (animator duration scale 0).
 * The expanded form (reply chip, long text, attachments, voice
 * listening) keeps the same capsule look at the grown
 * (keyboard-open) inset, so the capsule never exceeds Gemini's
 * grown width: plain +/mic, mic and send both present. Voice
 * is a section inside this capsule (VoiceInputSection), never
 * a separate bar above it.
 *
 * Enter inserts a newline; the message is sent only via the send
 * button. Voice input (mic): the Android system speech recogniser,
 * its result lands in the composer — real transcription, never a
 * dead button or a fake working state. The mic glyph is always the
 * Keyline vector ic_keyline_mic_wide, never an emoji.
 */
@Composable
private fun Composer(
    input: String,
    onInputChange: (String) -> Unit,
    sending: Boolean,
    images: List<AttachedImage>,
    videos: List<AttachedVideo>,
    textFiles: List<AttachedTextFile>,
    onRemoveImage: (Int) -> Unit,
    onRemoveVideo: (Int) -> Unit,
    onRemoveTextFile: (Int) -> Unit,
    fontScale: Float,
    focusRequester: FocusRequester? = null,
    replyTarget: ReplyReference? = null,
    onReplyDismiss: () -> Unit = {},
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttach: () -> Unit,
    attachMenu: Boolean = false,
    onAttachMenuDismiss: () -> Unit = {},
    onCamera: () -> Unit = {},
    onPhotos: () -> Unit = {},
    onVideos: () -> Unit = {},
    onFiles: () -> Unit = {},
    onVoiceInput: () -> Unit,
    voiceListening: Boolean = false,
    voiceLevels: List<Float> = emptyList(),
    voicePartial: String = "",
    onVoiceCancel: () -> Unit = {},
    onVoiceStop: () -> Unit = {},
    // Wake state: replaces the "ask" hint while the previous
    // model sleeps; tapping the hint reloads it (accessibility
    // path beside the Zzz). Null = the normal hint.
    hintOverride: String? = null,
    onHintTap: (() -> Unit)? = null,
) {
    val hasAttachments = images.isNotEmpty() || videos.isNotEmpty() || textFiles.isNotEmpty()
    // A reply forces the tall form: the chip is the composer's top
    // section, above the input row. Voice listening does the same
    // (user, 2026-12-12): the waveform is a section INSIDE this
    // capsule, like an attachment preview — never a separate bar
    // above it.
    val expanded = hasAttachments || input.contains('\n') || input.length > 60 ||
        replyTarget != null || voiceListening
    // Something sendable: text, a text file (its content is the
    // message), or a video — the video shows the send button so the
    // tap can explain why it cannot be sent.
    val canSend = input.isNotBlank() || textFiles.isNotEmpty() || videos.isNotEmpty()
    val inputStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 16.sp * fontScale,
        color = MaterialTheme.colorScheme.onSurface,
    )
    // TextFieldValue mirror so externally inserted text (voice
    // transcript appended to the draft) lands with the cursor at
    // the end, ready to edit. Typing flows through onValueChange
    // and keeps its own cursor; only a text change that did not
    // come from typing resets the selection to the end.
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(input, TextRange(input.length)))
    }
    LaunchedEffect(input) {
        if (fieldValue.text != input) {
            fieldValue = TextFieldValue(input, TextRange(input.length))
        }
    }
    val onFieldValueChange: (TextFieldValue) -> Unit = { value ->
        fieldValue = value
        onInputChange(value.text)
    }
    // Grow-on-focus, driven by the IME insets. Grown keeps the
    // measured Gemini proportion (keyboard open side insets
    // 53/1084 = 4.9% of the width, capsule 90.2%); the expanded
    // form (long text / attachments / reply / voice) uses the
    // same grown inset. Unfocused is SMALLER than Gemini's
    // closed 80.4% at the user's request (2026-12-12: make the
    // capsule smaller while it is not yet selected): side insets
    // 15% each, capsule 70% of the width — 273 dp at 390 dp
    // (was 314 dp), 288 dp at his 411 dp. The fixed interior
    // (+ 48 + mic 44 + send 40 + gaps/padding ~170 dp) still
    // leaves ~100 dp for "ask" at 390 dp, so nothing crowds.
    // Proportions, not fixed dp widths, on every screen.
    // Height is the measured constant 80 dp in the single-row form.
    val density = LocalDensity.current
    val keyboardOpen = WindowInsets.ime.getBottom(density) > 0
    // Reduced motion (animator duration scale 0): the grow/shrink
    // and the expanded-form height change snap instead of
    // animating, like every other animation in the app.
    val reducedMotion = rememberReducedMotion()
    val composerShape = RoundedCornerShape(if (expanded) 28.dp else 40.dp)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
    val sideInset by animateDpAsState(
        targetValue = when {
            // Wake hint ("Shake it to Wake it") needs
            // the grown width to read in full, as pictured.
            expanded || keyboardOpen || hintOverride != null -> maxWidth * 0.049f
            else -> maxWidth * 0.15f
        },
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(280, easing = FastOutSlowInEasing)
        },
        label = "composerSideInset",
    )
    Surface(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = sideInset)
            .animateContentSize(
                // Same 280 ms FastOutSlowIn as the width inset, so
                // growing into the tall form (voice included) and
                // widening read as one motion; snaps reduced-motion.
                animationSpec = if (reducedMotion) {
                    snap()
                } else {
                    tween(280, easing = FastOutSlowInEasing)
                },
            )
            .then(kimiSoftShadow(composerShape, 12.dp)),
        shape = composerShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 0.dp,
    ) {
        if (expanded) {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                if (voiceListening) {
                    VoiceInputSection(
                        levels = voiceLevels,
                        partial = voicePartial,
                        onCancel = onVoiceCancel,
                        onStop = onVoiceStop,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                replyTarget?.let { target ->
                    ReplyChip(
                        target = target,
                        onDismiss = onReplyDismiss,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (hasAttachments) {
                    AttachmentPreviewRow(
                        images = images,
                        videos = videos,
                        textFiles = textFiles,
                        onRemoveImage = onRemoveImage,
                        onRemoveVideo = onRemoveVideo,
                        onRemoveTextFile = onRemoveTextFile,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = onFieldValueChange,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    minLines = 3,
                    maxLines = 8,
                    textStyle = inputStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    decorationBox = { innerTextField ->
                        Box {
                            if (input.isEmpty()) {
                                Text(
                                    text = hintOverride
                                        ?: stringResource(R.string.chat_input_hint),
                                    // Wake hint at 13.5 sp: the full
                                    // sentence must fit the grown
                                    // capsule without truncating.
                                    style = if (hintOverride != null) {
                                        inputStyle.copy(fontSize = 13.5.sp)
                                    } else {
                                        inputStyle
                                    },
                                    color = kimiMutedTextColor(),
                                    maxLines = 1,
                                    modifier = if (onHintTap != null) {
                                        Modifier.clickable(onClick = onHintTap)
                                    } else {
                                        Modifier
                                    },
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 7.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Plain +, no disc (Gemini). The Box anchors the
                    // attachment dropdown above the composer.
                    Box {
                        ComposerPlainIcon(
                            iconRes = R.drawable.ic_keyline_plus,
                            contentDescription = stringResource(R.string.chat_attach),
                            onClick = onAttach,
                            iconSize = 32.dp,
                        )
                        if (attachMenu) {
                            AttachmentMenu(
                                onDismiss = onAttachMenuDismiss,
                                onCamera = onCamera,
                                onPhotos = onPhotos,
                                onVideos = onVideos,
                                onFiles = onFiles,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    ComposerTrailing(
                        sending = sending,
                        canSend = canSend,
                        onSend = onSend,
                        onStop = onStop,
                        onVoiceInput = onVoiceInput,
                        hideMic = hintOverride != null,
                    )
                }
            }
        } else {
            // Single-row Gemini capsule: 80 dp tall. + touch box
            // 48 dp starting 15 dp in (glyph centre 39 dp, as
            // measured), hint at 72 dp (15 + 48 + 9), then the
            // plain mic and the 40 dp send disc 20 dp from the
            // right edge, mic centre ~85 dp from that edge.
            Row(
                modifier = Modifier.fillMaxWidth().height(80.dp)
                    .padding(start = 15.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    ComposerPlainIcon(
                        iconRes = R.drawable.ic_keyline_plus,
                        contentDescription = stringResource(R.string.chat_attach),
                        onClick = onAttach,
                        iconSize = 32.dp,
                    )
                    if (attachMenu) {
                        AttachmentMenu(
                            onDismiss = onAttachMenuDismiss,
                            onCamera = onCamera,
                            onPhotos = onPhotos,
                            onVideos = onVideos,
                            onFiles = onFiles,
                        )
                    }
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = onFieldValueChange,
                    modifier = Modifier.weight(1f).padding(start = 9.dp, end = 4.dp)
                        .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    maxLines = 5,
                    textStyle = inputStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    decorationBox = { innerTextField ->
                        Box {
                            if (input.isEmpty()) {
                                Text(
                                    text = hintOverride
                                        ?: stringResource(R.string.chat_input_hint),
                                    style = if (hintOverride != null) {
                                        inputStyle.copy(fontSize = 13.5.sp)
                                    } else {
                                        inputStyle
                                    },
                                    color = kimiMutedTextColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (onHintTap != null) {
                                        Modifier.clickable(onClick = onHintTap)
                                    } else {
                                        Modifier
                                    },
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                ComposerTrailing(
                    sending = sending,
                    canSend = canSend,
                    onSend = onSend,
                    onStop = onStop,
                    onVoiceInput = onVoiceInput,
                    hideMic = hintOverride != null,
                )
            }
        }
    }
    }
}

/**
 * Voice-input section INSIDE the composer capsule (user,
 * 2026-12-12: the voice part must be part of the same chat
 * capsule, not a separate capsule — like a long message or an
 * added file). It sits at the top of the capsule's tall form,
 * where an attachment preview sits, with the draft text below
 * it and + / mic / send on the bottom row: one rounded surface.
 * A live waveform reacting to the real microphone level
 * (SpeechRecognizer onRmsChanged, mapped by rmsToLevel; silence
 * flat, speech moving, never a fake loop), the partial
 * transcript as it arrives, Cancel (discard) on the left and a
 * stop disc (finish, keep the transcript) on the right wearing
 * the liquid-metal ring. No surface, border or shadow of its
 * own — the capsule provides all three; a hairline under the
 * section separates it from the draft.
 */
@Composable
private fun VoiceInputSection(
    levels: List<Float>,
    partial: String,
    onCancel: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ComposerPlainIcon(
                iconRes = R.drawable.ic_keyline_x,
                contentDescription = stringResource(R.string.common_cancel),
                onClick = onCancel,
                iconSize = 20.dp,
                width = 40.dp,
            )
            VoiceWaveform(
                levels = levels,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f).height(36.dp),
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onStop,
                modifier = Modifier.size(40.dp)
                    .liquidMetalRing(CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_check),
                        contentDescription = stringResource(R.string.chat_voice_stop),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Text(
            text = partial.ifEmpty {
                stringResource(R.string.chat_voice_listening)
            },
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Light,
            ),
            color = kimiMutedTextColor(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(0.5.dp)
                .background(hairlineColor()),
        )
    }
}

/**
 * The Gemini trailing pair: plain mic (no disc, Keyline
 * ic_keyline_mic_wide at 24 dp — glyph 14x19 dp, as measured) and
 * the circular send disc, BOTH visible at once. The disc is grey
 * (#E0E0E0, #8E8E8E arrow) and honestly disabled while there is
 * nothing to send; with text it takes the theme accent fill.
 * While generating, a stop disc joins the pair (and replaces the
 * send disc when there is no follow-up text to send), so stop and
 * send-a-follow-up stay possible without hiding the mic.
 */
@Composable
private fun ComposerTrailing(
    sending: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onVoiceInput: () -> Unit,
    // Wake hint showing: the mic steps aside so the full
    // "Shake it to Wake it" fits the grown capsule
    // (voice returns the moment wake ends).
    hideMic: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!hideMic) {
            ComposerPlainIcon(
                iconRes = R.drawable.ic_keyline_mic_wide,
                contentDescription = stringResource(R.string.chat_voice_input),
                onClick = onVoiceInput,
                iconSize = 24.dp,
                width = 44.dp,
            )
            Spacer(Modifier.width(3.dp))
        }
        if (sending) {
            // Thinking: the send disc is the lava orb (Figma
            // frame 07) — blobs drift inside the accent disc,
            // the white stop square stays clear, and the whole
            // disc is the stop tap. A follow-up send disc still
            // joins it when there is text to send.
            LavaOrbStopDisc(
                contentDescription = stringResource(R.string.chat_stop),
                onStop = onStop,
            )
            if (canSend) {
                Spacer(Modifier.width(8.dp))
                ComposerSendDisc(
                    iconRes = R.drawable.ic_keyline_arrow_up,
                    contentDescription = stringResource(R.string.chat_send),
                    onClick = onSend,
                    enabled = true,
                    accent = true,
                )
            }
        } else {
            ComposerSendDisc(
                iconRes = R.drawable.ic_keyline_arrow_up,
                contentDescription = stringResource(R.string.chat_send),
                onClick = onSend,
                enabled = canSend,
                accent = canSend,
            )
        }
    }
}

/** A plain Keyline glyph with no disc behind it (Gemini + and mic):
 * a 48 dp tall touch box, glyph centred, near-black tint. */
@Composable
private fun ComposerPlainIcon(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    iconSize: androidx.compose.ui.unit.Dp,
    width: androidx.compose.ui.unit.Dp = 48.dp,
) {
    Box(
        modifier = Modifier.size(width = width, height = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** The Gemini send disc: 40 dp circle. Disabled is the measured
 * #E0E0E0 with a #8E8E8E arrow; active is the theme accent fill
 * (PEACH by default) with its on-colour arrow. */
@Composable
private fun ComposerSendDisc(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    enabled: Boolean,
    accent: Boolean,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        // Liquid-metal ring in the active (accent) state only;
        // the disabled grey disc keeps its plain measured look.
        modifier = Modifier.size(40.dp)
            .liquidMetalRing(CircleShape, active = accent),
        shape = CircleShape,
        color = if (accent) {
            MaterialTheme.colorScheme.primary
        } else {
            geminiSendDiscColor()
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = if (accent) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    geminiSendArrowColor()
                },
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * Attachments inside the composer: a row of 64 dp thumbnails with an
 * X to remove each one and the file name underneath. Images show the
 * photo; videos and text files show their icon. Scrolls horizontally
 * past five attachments.
 */
@Composable
private fun AttachmentPreviewRow(
    images: List<AttachedImage>,
    videos: List<AttachedVideo>,
    textFiles: List<AttachedTextFile>,
    onRemoveImage: (Int) -> Unit,
    onRemoveVideo: (Int) -> Unit,
    onRemoveTextFile: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        images.forEachIndexed { index, image ->
            AttachmentThumb(
                label = stringResource(R.string.chat_attachment, index + 1),
                onRemove = { onRemoveImage(index) },
            ) {
                val bitmap = rememberThumbnailBitmap(image.dataUrl)
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // While the thumbnail decodes, the image icon
                    // marks the slot — never a blank box.
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_image),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        videos.forEachIndexed { index, video ->
            AttachmentThumb(
                label = video.name,
                onRemove = { onRemoveVideo(index) },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_video),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        textFiles.forEachIndexed { index, file ->
            AttachmentThumb(
                label = file.name,
                onRemove = { onRemoveTextFile(index) },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_file_text),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** One attachment in the composer: thumbnail + X + file name. */
@Composable
private fun AttachmentThumb(
    label: String,
    onRemove: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp),
    ) {
        Box(modifier = Modifier.size(64.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
                content = content,
            )
            // Remove target is 28 dp (WCAG 2.5.8 needs 24 dp minimum;
            // the old 20 dp circle failed it) with a 16 dp glyph — the
            // keyline sheet forbids scaling a 24-grid icon below 16 dp.
            Surface(
                onClick = onRemove,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .size(28.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_x),
                        contentDescription = stringResource(R.string.chat_remove_attachment),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** Decodes a thumbnail from an attached image's data URL, off the
 * main thread. Null while decoding or when the data is bad. */
@Composable
private fun rememberThumbnailBitmap(dataUrl: String): ImageBitmap? {
    var bitmap by remember(dataUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(dataUrl) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val base64 = dataUrl.substringAfter(",", "")
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

/**
 * The + menu: Camera / Photos / Videos / Files, as a small floating
 * dropdown card anchored to the + button (photo 2: rounded, soft
 * shadow, icon + label rows) — NOT a bottom sheet. The composer sits
 * at the bottom of the screen, so the menu opens ABOVE the button
 * (the dropdown positions itself where there is room). No title:
 * the reference has none. The + button opens this menu first, never
 * a picker directly; tapping a row runs that picker and closes it.
 */
@Composable
private fun AttachmentMenu(
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onVideos: () -> Unit,
    onFiles: () -> Unit,
) {
    VibeDropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_attach_camera)) },
            onClick = onCamera,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_camera),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_attach_photos)) },
            onClick = onPhotos,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_image),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_attach_videos)) },
            onClick = onVideos,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_video),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_attach_files)) },
            onClick = onFiles,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_folder),
                    contentDescription = null,
                )
            },
        )
    }
}

/**
 * The more (⋯) menu: the chat-level actions, as a small floating
 * dropdown card anchored to the ⋯ button (photo 2: rounded, soft
 * shadow, icon + label rows) — NOT a bottom sheet. Rows: Text to
 * voice (reads the last reply aloud; Stop while speaking),
 * Auto-read replies (a Switch — the same pref the Voice page
 * owns), Export chat (saves a .md file), Share (the Markdown via
 * the share sheet). Below them, the context limit section: a
 * horizontal fill bar with the numbers underneath. Nothing here is
 * a dead row — every action does something real.
 *
 * Read aloud and Auto-read do NOT dismiss the menu (the user may
 * toggle and read in one open); Export and Share dismiss (their
 * call-site lambdas close it before launching).
 */
@Composable
private fun MoreMenu(
    speaking: Boolean,
    autoRead: Boolean,
    modelName: String?,
    contextLimit: Int?,
    contextUsed: Long?,
    onDismiss: () -> Unit,
    onReadAloud: () -> Unit,
    onToggleAutoRead: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    VibeDropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
    ) {
        // Small muted header, like the per-chat menu's date header.
        Text(
            text = stringResource(R.string.chat_more_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (speaking) R.string.chat_more_stop_reading
                        else R.string.chat_more_read_aloud,
                    ),
                )
            },
            onClick = onReadAloud,
            leadingIcon = {
                Icon(
                    painter = painterResource(
                        if (speaking) R.drawable.ic_keyline_circle_stop
                        else R.drawable.ic_keyline_play,
                    ),
                    contentDescription = null,
                )
            },
        )
        // Auto-read: a Switch row in the same row shape as the
        // menu items (24 dp icon, 12 dp gap, label, Switch at the
        // end). Both the row and the Switch toggle — they never
        // double-fire, because a tap on the Switch is consumed
        // by the Switch itself and never reaches the row (the
        // same pattern the bottom-sheet version already used).
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleAutoRead)
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .height(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_volume),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.chat_more_auto_read),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            VibeSwitch(checked = autoRead, onCheckedChange = { onToggleAutoRead() })
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_more_export)) },
            onClick = onExport,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_download),
                    contentDescription = null,
                )
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_more_share)) },
            onClick = onShare,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_share),
                    contentDescription = null,
                )
            },
        )
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            ContextLimitSection(
                modelName = modelName,
                contextLimit = contextLimit,
                contextUsed = contextUsed,
            )
        }
    }
}

/**
 * Context usage for the current chat and loaded model: a horizontal
 * bar that fills with the theme accent (same visual language as the
 * strip's stat bars), and the numbers underneath — "used / limit
 * tokens". The used number is the last reply's prompt tokens (the
 * whole context at the last turn); before the first reply the bar is
 * empty and the caption says so. When the engine does not report a
 * limit, there is no bar and the caption says the limit is unknown —
 * never a fabricated number.
 */
@Composable
private fun ContextLimitSection(
    modelName: String?,
    contextLimit: Int?,
    contextUsed: Long?,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_gauge),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = stringResource(R.string.chat_more_context_title),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
        if (contextLimit == null) {
            Text(
                text = stringResource(R.string.chat_more_context_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 40.dp, top = 6.dp),
            )
        } else {
            val used = contextUsed ?: 0L
            val fraction = (used.toFloat() / contextLimit.toFloat()).coerceIn(0f, 1f)
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.chat_more_context_numbers,
                    String.format(Locale.US, "%,d", used),
                    String.format(Locale.US, "%,d", contextLimit),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 40.dp),
            )
            Text(
                text = if (contextUsed == null) {
                    stringResource(R.string.chat_more_context_no_reply)
                } else {
                    modelName ?: stringResource(R.string.chat_more_context_model_unknown)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 40.dp, top = 2.dp),
            )
        }
    }
}

/** A safe .md filename from the chat title: illegal characters
 * replaced, whitespace collapsed, capped at 48 chars. */
private fun exportFileName(title: String): String {
    val clean = title.trim()
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .replace(Regex("\\s+"), " ")
        .take(48)
        .trim()
        .takeIf { it.isNotBlank() } ?: "chat"
    return "$clean.md"
}

/** Creates a fresh cache file for the camera and hands the camera app
 * a content URI for it. Null + toast when it cannot be created. */
private fun launchCamera(
    context: Context,
    onUri: (Uri) -> Unit,
    launcher: androidx.activity.result.ActivityResultLauncher<Uri>,
) {
    val file = runCatching {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        File.createTempFile("camera_", ".jpg", dir)
    }.getOrNull()
    val uri = file?.let {
        runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
        }.getOrNull()
    }
    if (uri == null) {
        Toast.makeText(context, R.string.chat_camera_unavailable, Toast.LENGTH_SHORT).show()
        return
    }
    onUri(uri)
    launcher.launch(uri)
}

/** Size of a picked document, or Long.MAX_VALUE when it cannot be read. */
private fun fileSizeBytes(context: Context, uri: Uri): Long = runCatching {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.SIZE),
        null,
        null,
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0) cursor.getLong(idx) else Long.MAX_VALUE
        } else {
            Long.MAX_VALUE
        }
    } ?: Long.MAX_VALUE
}.getOrDefault(Long.MAX_VALUE)
