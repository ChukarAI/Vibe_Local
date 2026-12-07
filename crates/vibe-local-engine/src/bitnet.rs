//! bitnet.cpp sidecar backend (scaffolding).
//!
//! Compiled only under `backend-bitnet`. bitnet.cpp runs as a **separate
//! sidecar binary** (same process-isolation pattern as `llama-server`),
//! NOT statically linked — this avoids `ggml_*` / `llama_*` symbol
//! collisions with llama.cpp and simplifies Windows + Android NDK builds.
//!
//! This module only resolves the binary location and reports availability.
//! Spawning, health-checking and the chat proxy for the bitnet server are
//! a follow-up task; `load()` says so instead of pretending to serve.
//!
//! Binary resolution order:
//! 1. `VIBE_BITNET_SERVER` environment variable (explicit path).
//! 2. `bitnet-server` on `PATH`.
//! 3. Android: `libbitnet_server.so` in the app's `nativeLibraryDir`
//!    (passed in from the JNI layer — Rust cannot know the app's library
//!    dir on its own). See `android/README.md` for the packaging contract.

use std::path::{Path, PathBuf};

use vibe_local_core::device::DeviceCapabilities;

use crate::backend::{BackendError, BackendKind, InferenceBackend, ModelManifest};

/// Environment variable overriding the bitnet.cpp sidecar binary path.
pub const BITNET_SERVER_ENV: &str = "VIBE_BITNET_SERVER";
/// Binary name searched on `PATH` (desktop).
pub const BITNET_SERVER_BIN: &str = "bitnet-server";
/// Android library name inside `jniLibs/arm64-v8a/`.
pub const BITNET_SERVER_ANDROID_LIB: &str = "libbitnet_server.so";

/// Resolve the bitnet.cpp sidecar binary path, if one is configured.
/// `android_lib_dir` is the app's `nativeLibraryDir` on Android
/// (None on desktop).
pub fn resolve_server_path(android_lib_dir: Option<&Path>) -> Option<PathBuf> {
    if let Ok(path) = std::env::var(BITNET_SERVER_ENV)
        && !path.is_empty()
    {
        return Some(PathBuf::from(path));
    }
    if let Some(dir) = android_lib_dir {
        let lib = dir.join(BITNET_SERVER_ANDROID_LIB);
        if lib.is_file() {
            return Some(lib);
        }
    }
    // `bitnet-server` on PATH.
    let path_var = std::env::var_os("PATH")?;
    for dir in std::env::split_paths(&path_var) {
        let candidate = dir.join(BITNET_SERVER_BIN);
        if candidate.is_file() {
            return Some(candidate);
        }
        #[cfg(target_os = "windows")]
        {
            let candidate = dir.join(format!("{BITNET_SERVER_BIN}.exe"));
            if candidate.is_file() {
                return Some(candidate);
            }
        }
    }
    None
}

/// bitnet.cpp stub backend: resolves the binary, never executes.
pub struct BitnetBackend;

impl InferenceBackend for BitnetBackend {
    fn kind(&self) -> BackendKind {
        BackendKind::Bitnet
    }

    fn is_available(&self, device: &DeviceCapabilities) -> bool {
        // bitnet.cpp's CPU LUT kernels need ternary SIMD support.
        device.supports_ternary_lut
    }

    fn load(&self, _manifest: &ModelManifest) -> Result<(), BackendError> {
        match resolve_server_path(None) {
            None => Err(BackendError::BackendUnavailable {
                backend: BackendKind::Bitnet,
                reason: format!(
                    "bitnet.cpp sidecar binary not found: set {BITNET_SERVER_ENV} \
                     or put {BITNET_SERVER_BIN} on PATH"
                ),
            }),
            Some(path) => Err(BackendError::BackendUnavailable {
                backend: BackendKind::Bitnet,
                reason: format!(
                    "bitnet.cpp sidecar found at {} but its spawn / health / \
                     chat wiring is not landed yet (Phase-1 scaffolding)",
                    path.display()
                ),
            }),
        }
    }

    fn describe(&self) -> String {
        "bitnet.cpp (stub: binary resolution only, execution not wired)".to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use vibe_local_core::device::CpuSimdCaps;

    fn device(lut: bool) -> DeviceCapabilities {
        DeviceCapabilities {
            cpu_simd: CpuSimdCaps {
                avx2: lut,
                avx512: false,
                neon: false,
                neon_dotprod: false,
                neon_i8mm: false,
            },
            supports_ternary_lut: lut,
            supports_int8_activations: false,
            npu_backend: None,
            available_ram_mb: 8192,
            available_vram_mb: 0,
            is_mobile_battery: false,
            npu_diagnostics: Vec::new(),
        }
    }

    #[test]
    fn bitnet_availability_needs_ternary_lut() {
        let backend = BitnetBackend;
        assert_eq!(backend.kind(), BackendKind::Bitnet);
        assert!(backend.is_available(&device(true)));
        assert!(!backend.is_available(&device(false)));
    }

    #[test]
    fn resolve_prefers_env_var() {
        let dir = tempfile::tempdir().unwrap();
        let fake = dir.path().join("my-bitnet");
        std::fs::write(&fake, b"fake").unwrap();
        // SAFETY: single-threaded test process; the env var is restored
        // before returning.
        unsafe {
            std::env::set_var(BITNET_SERVER_ENV, &fake);
        }
        let resolved = resolve_server_path(None);
        unsafe {
            std::env::remove_var(BITNET_SERVER_ENV);
        }
        assert_eq!(resolved, Some(fake));
    }

    #[test]
    fn resolve_android_lib_dir() {
        let dir = tempfile::tempdir().unwrap();
        let lib = dir.path().join(BITNET_SERVER_ANDROID_LIB);
        std::fs::write(&lib, b"fake").unwrap();
        assert_eq!(
            resolve_server_path(Some(dir.path())),
            Some(lib),
            "Android nativeLibraryDir layout is libbitnet_server.so"
        );
        assert_eq!(resolve_server_path(Some(&dir.path().join("missing"))), None);
    }

    #[test]
    fn load_reports_unavailable_not_success() {
        // No binary is configured in the test env (env var unset above),
        // so load() must fail honestly either way.
        let backend = BitnetBackend;
        let manifest = ModelManifest {
            path: PathBuf::from("model.gguf"),
            format: vibe_local_core::quant::QuantFormat::Gguf("TQ1_0".to_string()),
        };
        let err = backend.load(&manifest).unwrap_err();
        assert!(matches!(err, BackendError::BackendUnavailable { .. }));
    }
}
