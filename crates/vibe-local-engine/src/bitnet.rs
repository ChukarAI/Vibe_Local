//! bitnet.cpp sidecar backend — the second real engine.
//!
//! bitnet.cpp (microsoft/BitNet, MIT) is a llama.cpp fork with ternary
//! kernels (I2_S everywhere, TL1 on ARM, TL2 on x86). It builds a
//! `llama-server` binary that speaks the same OpenAI-compatible HTTP
//! API (`/health`, `/v1/chat/completions`, `/completion`), so the
//! supervisor spawns it exactly like llama-server — as a **separate
//! sidecar binary**, never linked in (that would collide with
//! llama.cpp's `ggml_*` symbols).
//!
//! Pinned upstream: microsoft/BitNet `0b341e582afbf9e1011f24744b554c96a3477eb5`
//! (main, 2026-12-12), whose `3rdparty/llama.cpp` submodule is the
//! isHuangXin fork at `390c307752ab78fd8189f359d6954c9ba1be74af`.
//! Android packaging: `libbitnet_server.so` in `jniLibs/arm64-v8a/`,
//! built by the `bitnet-server-android` CI job (see
//! `.github/workflows/ci.yml` and `android/README.md`).
//!
//! Routing ([`route_backend`]): only models bitnet.cpp can actually
//! load go to bitnet.cpp — GGUF architecture `bitnet`, or the
//! bitnet.cpp file conventions (`ggml-model-i2_s.gguf`, `*-tl1.gguf`,
//! `BitNet-b1.58-*`). Ternary llama.cpp quants (TQ1_0/TQ2_0, and the
//! Bonsai Q1_0/Q2_0 files) stay on llama.cpp: they are a different
//! packing that bitnet.cpp cannot read, and llama.cpp already serves
//! them. Everything else stays on llama.cpp too.
//!
//! Honesty rule: a BitNet model with no bitnet binary is a load
//! ERROR naming what is missing. It never falls back to llama-server
//! or the builtin micro-eval engine, which would silently serve the
//! wrong runtime (or fake generation).
//!
//! Binary resolution order (mirrors `find_llama_server`):
//! 1. Explicit path (`EngineConfig::bitnet_server_path`).
//! 2. `VIBE_BITNET_SERVER` environment variable.
//! 3. Android: `libbitnet_server.so` in the app's `nativeLibraryDir`.
//! 4. `bitnet-server` on `PATH`.

use std::path::{Path, PathBuf};

use vibe_local_core::device::DeviceCapabilities;
use vibe_local_core::gguf::GgufInfo;

use crate::backend::{BackendError, BackendKind, InferenceBackend, ModelManifest};

/// Environment variable overriding the bitnet.cpp sidecar binary path.
pub const BITNET_SERVER_ENV: &str = "VIBE_BITNET_SERVER";
/// Binary name searched on `PATH` (desktop).
pub const BITNET_SERVER_BIN: &str = "bitnet-server";
/// Android library name inside `jniLibs/arm64-v8a/`.
pub const BITNET_SERVER_ANDROID_LIB: &str = "libbitnet_server.so";
/// Pinned microsoft/BitNet commit the packaged binary is built from.
pub const BITNET_UPSTREAM_COMMIT: &str = "0b341e582afbf9e1011f24744b554c96a3477eb5";

/// Resolve the bitnet.cpp sidecar binary path, mirroring
/// `find_llama_server`: explicit > env > Android packaged lib > PATH.
/// `android_lib_dir` is the app's `nativeLibraryDir` on Android
/// (None on desktop). An explicit/env path that does not exist is
/// skipped (not returned), exactly like the llama resolution.
pub fn resolve_server_path(
    explicit: Option<&PathBuf>,
    android_lib_dir: Option<&Path>,
) -> Option<PathBuf> {
    if let Some(p) = explicit
        && p.is_file()
    {
        return Some(p.clone());
    }
    if let Ok(p) = std::env::var(BITNET_SERVER_ENV) {
        let path = PathBuf::from(p);
        if path.is_file() {
            return Some(path);
        }
    }
    if let Some(dir) = android_lib_dir {
        let lib = dir.join(BITNET_SERVER_ANDROID_LIB);
        if lib.is_file() {
            return Some(lib);
        }
    }
    let exe_name = if cfg!(windows) {
        "bitnet-server.exe"
    } else {
        BITNET_SERVER_BIN
    };
    let path_var = std::env::var_os("PATH")?;
    std::env::split_paths(&path_var)
        .map(|dir| dir.join(exe_name))
        .find(|candidate| candidate.is_file())
}

/// Which engine serves this model. BitNet only for models bitnet.cpp
/// can load (see module docs); llama.cpp for everything else,
/// including ternary TQ1_0/TQ2_0 and Bonsai Q1_0/Q2_0 files.
pub fn route_backend(info: &GgufInfo, path: &Path) -> BackendKind {
    if info.architecture.eq_ignore_ascii_case("bitnet") {
        return BackendKind::Bitnet;
    }
    let name = path
        .file_name()
        .map(|n| n.to_string_lossy().to_lowercase())
        .unwrap_or_default();
    // bitnet.cpp's own GGUF conventions: the official model repos ship
    // `ggml-model-i2_s.gguf` (I2_S) and TL1 builds ship `*-tl1.gguf`;
    // the model family name is BitNet-b1.58.
    if name.contains("i2_s")
        || name.contains("-tl1")
        || name.contains("_tl1")
        || name.contains("bitnet-b1.58")
        || name.contains("bitnet_b1_58")
    {
        return BackendKind::Bitnet;
    }
    BackendKind::Llama
}

/// Command-line arguments for the bitnet.cpp server. Deliberately the
/// small common subset of the llama-server flags bitnet.cpp's older
/// llama.cpp fork supports: model, host, port, context, threads.
/// No `-ngl` (CPU-only kernels), no mmproj/draft/embedding (the
/// supervisor rejects those requests for BitNet models honestly).
pub fn server_args(
    model_path: &str,
    internal_port: u16,
    ctx: u32,
    threads: Option<u32>,
) -> Vec<String> {
    let mut args = vec![
        "-m".to_string(),
        model_path.to_string(),
        "--host".to_string(),
        "127.0.0.1".to_string(),
        "--port".to_string(),
        internal_port.to_string(),
        "-c".to_string(),
        ctx.to_string(),
    ];
    if let Some(n) = threads {
        args.push("--threads".into());
        args.push(n.to_string());
    }
    args
}

/// bitnet.cpp backend handle. The supervisor owns spawning/health/
/// chat; this type validates availability for status surfaces.
pub struct BitnetBackend {
    pub explicit_path: Option<PathBuf>,
    pub android_lib_dir: Option<PathBuf>,
}

impl Default for BitnetBackend {
    fn default() -> Self {
        Self {
            explicit_path: None,
            android_lib_dir: None,
        }
    }
}

impl InferenceBackend for BitnetBackend {
    fn kind(&self) -> BackendKind {
        BackendKind::Bitnet
    }

    fn is_available(&self, device: &DeviceCapabilities) -> bool {
        // I2_S kernels run on any ARM64/x86_64 CPU; TL1/TL2 are
        // speedups, not requirements. Availability is about the
        // binary being present, which `load` checks.
        let _ = device;
        resolve_server_path(self.explicit_path.as_ref(), self.android_lib_dir.as_deref()).is_some()
    }

    fn load(&self, _manifest: &ModelManifest) -> Result<(), BackendError> {
        // Validation only: the supervisor performs the actual spawn
        // (it owns the child process, health polling and chat proxy,
        // shared with llama-server). A missing binary is an honest
        // error here, never a silent fallback.
        match resolve_server_path(self.explicit_path.as_ref(), self.android_lib_dir.as_deref()) {
            Some(_) => Ok(()),
            None => Err(BackendError::BackendUnavailable {
                backend: BackendKind::Bitnet,
                reason: format!(
                    "bitnet.cpp server binary not found: set {BITNET_SERVER_ENV}, \
                     put {BITNET_SERVER_BIN} on PATH, or use an APK with the \
                     packaged {BITNET_SERVER_ANDROID_LIB}"
                ),
            }),
        }
    }

    fn describe(&self) -> String {
        match resolve_server_path(self.explicit_path.as_ref(), self.android_lib_dir.as_deref()) {
            Some(path) => format!("bitnet.cpp sidecar ({})", path.display()),
            None => "bitnet.cpp sidecar (binary not found)".to_string(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::BTreeMap;
    use vibe_local_core::device::CpuSimdCaps;

    fn device() -> DeviceCapabilities {
        DeviceCapabilities {
            cpu_simd: CpuSimdCaps {
                avx2: false,
                avx512: false,
                neon: true,
                neon_dotprod: false,
                neon_i8mm: false,
            },
            supports_ternary_lut: false,
            supports_int8_activations: false,
            npu_backend: None,
            available_ram_mb: 8192,
            available_vram_mb: 0,
            is_mobile_battery: true,
            npu_diagnostics: Vec::new(),
        }
    }

    fn info(arch: &str) -> GgufInfo {
        GgufInfo {
            path: String::new(),
            version: 3,
            tensor_count: 0,
            metadata_kv_count: 0,
            architecture: arch.to_string(),
            name: String::new(),
            organization: None,
            quant: "UNKNOWN".to_string(),
            file_type: None,
            context_length: None,
            block_count: None,
            embedding_length: None,
            head_count: None,
            head_count_kv: None,
            expert_count: None,
            expert_used_count: None,
            is_moe: false,
            file_size_bytes: 0,
            kv: BTreeMap::new(),
            tensors: Vec::new(),
            data_offset: 0,
            ram: Vec::new(),
        }
    }

    #[test]
    fn routing_bitnet_models_to_bitnet() {
        assert_eq!(
            route_backend(&info("bitnet"), Path::new("model.gguf")),
            BackendKind::Bitnet
        );
        assert_eq!(
            route_backend(&info("llama"), Path::new("ggml-model-i2_s.gguf")),
            BackendKind::Bitnet
        );
        assert_eq!(
            route_backend(&info("llama"), Path::new("BitNet-b1.58-2B-4T.gguf")),
            BackendKind::Bitnet
        );
        assert_eq!(
            route_backend(&info("llama"), Path::new("bitnet_b1_58-3B-tl1.gguf")),
            BackendKind::Bitnet
        );
    }

    #[test]
    fn routing_ternary_llama_quants_stay_on_llama() {
        // TQ1_0/TQ2_0 and Bonsai Q1_0/Q2_0 are llama.cpp packings;
        // bitnet.cpp cannot read them.
        for name in [
            "Ternary-Bonsai-8B-Q2_0_g64.gguf",
            "Bonsai-8B-Q1_0.gguf",
            "model-TQ1_0.gguf",
            "model-TQ2_0.gguf",
            "LFM3-1.7B-Q4_K_M.gguf",
            "Qwen3-8B-Q4_K_M.gguf",
        ] {
            assert_eq!(
                route_backend(&info("llama"), Path::new(name)),
                BackendKind::Llama,
                "{name} must stay on llama.cpp"
            );
        }
    }

    #[test]
    fn resolve_prefers_explicit_then_android_lib() {
        let dir = tempfile::tempdir().unwrap();
        let explicit = dir.path().join("my-bitnet");
        std::fs::write(&explicit, b"fake").unwrap();
        let lib = dir.path().join(BITNET_SERVER_ANDROID_LIB);
        std::fs::write(&lib, b"fake").unwrap();
        assert_eq!(
            resolve_server_path(Some(&explicit), Some(dir.path())),
            Some(explicit)
        );
        assert_eq!(resolve_server_path(None, Some(dir.path())), Some(lib));
        // A nonexistent explicit path is skipped, not returned.
        let missing = dir.path().join("nope");
        assert_eq!(
            resolve_server_path(Some(&missing), Some(dir.path())),
            Some(dir.path().join(BITNET_SERVER_ANDROID_LIB))
        );
    }

    #[test]
    fn load_without_binary_is_honest_error() {
        let backend = BitnetBackend {
            explicit_path: Some(PathBuf::from("/nonexistent/bitnet-server")),
            android_lib_dir: Some(PathBuf::from("/nonexistent")),
        };
        // Env/PATH could theoretically provide one on a dev machine;
        // only assert the error shape when resolution finds nothing.
        if resolve_server_path(
            backend.explicit_path.as_ref(),
            backend.android_lib_dir.as_deref(),
        )
        .is_none()
        {
            let manifest = ModelManifest {
                path: PathBuf::from("ggml-model-i2_s.gguf"),
                format: vibe_local_core::quant::QuantFormat::Gguf("I2_S".to_string()),
            };
            let err = backend.load(&manifest).unwrap_err();
            assert!(matches!(err, BackendError::BackendUnavailable { .. }));
            assert!(!backend.is_available(&device()));
        }
        assert_eq!(backend.kind(), BackendKind::Bitnet);
    }

    #[test]
    fn server_args_are_the_common_subset() {
        let args = server_args("m.gguf", 20130, 4096, Some(4));
        assert_eq!(
            args,
            vec![
                "-m",
                "m.gguf",
                "--host",
                "127.0.0.1",
                "--port",
                "20130",
                "-c",
                "4096",
                "--threads",
                "4"
            ]
        );
        let args = server_args("m.gguf", 20130, 4096, None);
        assert!(!args.iter().any(|a| a == "--threads"));
        assert!(!args.iter().any(|a| a == "-ngl"));
    }
}
