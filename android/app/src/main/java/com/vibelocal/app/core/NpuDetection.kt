package com.vibelocal.app.core

import java.io.File

/**
 * On-device NPU detection for the drawer live strip (and anywhere else
 * that needs to say whether this phone has an NPU).
 *
 * This is the SAME probe the engine runs on Android
 * (`detect_npu()` in `crates/vibe-local-core/src/hardware.rs`): a
 * Qualcomm Hexagon NPU exposes the FastRPC device
 * `/dev/adsprpc-sdsp`; when that node exists the backend is
 * Qualcomm QNN, otherwise no NPU backend is detected. Nothing else
 * is probed — in particular, no usage percentage is invented here.
 * NPU execution is wired in the engine (ggml-hexagon, --device HTP0
 * for supported quants, honest CPU fallback with the reason in
 * engine status); this label is detection state only.
 *
 * Returns the short display label ("Hexagon") when an NPU is
 * detected, null when none is. On a phone without a Qualcomm NPU
 * (e.g. a MediaTek device) this honestly returns null.
 */
fun detectNpuLabel(): String? {
    return if (File("/dev/adsprpc-sdsp").exists()) "Hexagon" else null
}
