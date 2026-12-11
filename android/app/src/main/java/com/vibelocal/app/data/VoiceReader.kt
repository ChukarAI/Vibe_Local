package com.vibelocal.app.data

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Read-aloud for chat replies, using the Android system
 * text-to-speech engine.
 *
 * Honest scope: this is the SYSTEM voice, not the user's selected
 * Piper model. The local Piper engine (Sherpa-ONNX running a
 * `.onnx` voice from the models folder's `voice/` subfolder) is not
 * wired yet — it needs the ~39 MB Sherpa AAR, the espeak-ng data
 * files, and model-metadata validation, none of which can be
 * verified without a CI build. Until it lands, the speaker button
 * and auto-read speak through the system voice, and the Voice page
 * says so instead of pretending the Piper model is speaking.
 *
 * Playback is sentence-chunked: a reply is split into sentences and
 * queued in order, so speech starts quickly after a reply arrives
 * and keeps up with it. It is NOT word-by-word streaming synthesis:
 * the app's chat itself is not token-streamed (chatJson returns the
 * full reply), so true live read-aloud while the model generates
 * needs streaming chat completions first — a separate feature.
 */
class VoiceReader(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsFailed = false
    private var pendingText: String? = null

    /** Utterances still queued or playing; zero means silent. */
    private val pendingUtterances = AtomicInteger(0)

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    /** True once the engine reported ready (or failed for good). */
    private val _engineState = MutableStateFlow(EngineState.UNKNOWN)
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

    enum class EngineState { UNKNOWN, READY, UNAVAILABLE }

    private fun ensureEngine() {
        if (tts != null || ttsFailed) return
        tts = TextToSpeech(context) { status ->
            if (status != TextToSpeech.SUCCESS) {
                Log.w("VoiceReader", "system TTS init failed: $status")
                ttsFailed = true
                _engineState.value = EngineState.UNAVAILABLE
                return@TextToSpeech
            }
            val engine = tts ?: return@TextToSpeech
            // Device locale first (the user may chat in Persian);
            // US English when the device language has no voice.
            val tried = listOf(Locale.getDefault(), Locale.US)
            val ok = tried.any { locale ->
                engine.setLanguage(locale) !in
                    listOf(TextToSpeech.LANG_MISSING_DATA, TextToSpeech.LANG_NOT_SUPPORTED)
            }
            if (!ok) {
                Log.w("VoiceReader", "no usable system TTS voice")
                ttsFailed = true
                _engineState.value = EngineState.UNAVAILABLE
                return@TextToSpeech
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _speaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    if (pendingUtterances.decrementAndGet() <= 0) {
                        pendingUtterances.set(0)
                        _speaking.value = false
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onUtteranceFailed()
                }

                // Newer platforms report the error code here instead.
                override fun onError(utteranceId: String?, errorCode: Int) {
                    onUtteranceFailed()
                }

                private fun onUtteranceFailed() {
                    if (pendingUtterances.decrementAndGet() <= 0) {
                        pendingUtterances.set(0)
                        _speaking.value = false
                    }
                }
            })
            ttsReady = true
            _engineState.value = EngineState.READY
            pendingText?.let { text ->
                pendingText = null
                speak(text)
            }
        }
    }

    /**
     * Reads [text] aloud, sentence by sentence, queued in order.
     * Think blocks and markdown markers are stripped first — the
     * spoken text is what the user sees, without the formatting.
     * No-op (and false) when there is nothing speakable.
     */
    fun speak(text: String): Boolean {
        val chunks = splitSentences(cleanForSpeech(text))
        if (chunks.isEmpty()) return false
        if (!ttsReady) {
            pendingText = chunks.joinToString(" ")
            ensureEngine()
            return true
        }
        speakChunks(chunks)
        return true
    }

    private fun speakChunks(chunks: List<String>) {
        val engine = tts ?: return
        for ((index, chunk) in chunks.withIndex()) {
            pendingUtterances.incrementAndGet()
            engine.speak(chunk, TextToSpeech.QUEUE_ADD, null, "vibe-$index-${System.nanoTime()}")
        }
        _speaking.value = true
    }

    /** Stops playback and clears the queue. */
    fun stop() {
        pendingUtterances.set(0)
        tts?.stop()
        _speaking.value = false
    }

    /** Releases the engine; called when the app goes away. */
    fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
        _speaking.value = false
    }

    companion object {
        /**
         * Splits text into speakable sentences. Long sentences are
         * split again on commas so no single utterance drags — the
         * queue keeps them in order, so it still sounds continuous.
         */
        fun splitSentences(text: String): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            val sentences = trimmed
                .split(Regex("(?<=[.!?\\n])\\s+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val out = ArrayList<String>()
            for (sentence in sentences) {
                if (sentence.length <= MAX_CHUNK_CHARS) {
                    out += sentence
                } else {
                    // Long sentence: split on commas, keeping each
                    // piece with its comma so the pause sounds right.
                    var rest = sentence
                    while (rest.length > MAX_CHUNK_CHARS) {
                        val cut = rest.lastIndexOf(", ", MAX_CHUNK_CHARS)
                            .takeIf { it > 0 } ?: MAX_CHUNK_CHARS
                        out += rest.substring(0, cut + 1).trim()
                        rest = rest.substring(cut + 1).trim()
                    }
                    if (rest.isNotEmpty()) out += rest
                }
            }
            return out
        }

        /** Removes think blocks and markdown markers before speaking. */
        fun cleanForSpeech(text: String): String {
            var out = text
            // <think>…</think> must never be read aloud.
            out = out.replace(Regex("(?s)<think>.*?</think>"), " ")
            // Links keep their text: [label](url) -> label.
            out = out.replace(Regex("\\[([^\\]]+)\\]\\([^\\)]+\\)"), "$1")
            // Bold/italic/code markers are not words.
            out = out.replace("**", "").replace("__", "")
                .replace("`", "").replace(Regex("^#+\\s?", RegexOption.MULTILINE), "")
            return out.replace(Regex("\\s+"), " ").trim()
        }

        private const val MAX_CHUNK_CHARS = 240
    }
}
