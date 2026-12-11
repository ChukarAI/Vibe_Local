package com.vibelocal.app.data

/**
 * One local speech-to-text model found in the models folder's
 * `voice/stt/` subfolder: a Whisper GGML `.bin` file
 * (e.g. `ggml-tiny.en-q5_0.bin` from ggerganov/whisper.cpp).
 * Unlike a Piper voice there is no config pair — a `.bin` present
 * in the folder IS the model. The local whisper.cpp engine is not
 * wired yet (see the Voice page), so the selection is stored for it
 * and the mic meanwhile uses the Android system speech recogniser.
 */
data class SttModel(
    /** File base name without the extension, e.g. "ggml-tiny.en-q5_0". */
    val name: String,
    /** Filesystem path of the .bin file. */
    val path: String,
    val sizeBytes: Long,
)
