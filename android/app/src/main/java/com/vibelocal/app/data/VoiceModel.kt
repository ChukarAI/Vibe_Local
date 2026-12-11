package com.vibelocal.app.data

/**
 * One local text-to-speech voice found in the models folder's
 * `voice/` subfolder. A Piper VITS voice is a pair of files:
 * `<name>.onnx` (the model) + `<name>.onnx.json` (its config:
 * sample rate, phoneme map, speaker id). A voice is [ready] only
 * when both files are present — an .onnx without its config cannot
 * be loaded, so it lists as incomplete instead of silently failing
 * at playback time.
 */
data class VoiceModel(
    /** File base name without the extension, e.g. "en_US-ryan-medium". */
    val name: String,
    /** Filesystem path of the .onnx file. */
    val path: String,
    /** Filesystem path of the .onnx.json config, null when missing. */
    val configPath: String?,
    val sizeBytes: Long,
    val ready: Boolean,
)
