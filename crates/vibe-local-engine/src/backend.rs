//! Shared inference-backend abstraction.
//!
//! Every runtime Vibe Local can serve models on — llama.cpp's
//! `llama-server`, `bitnet.cpp`, NPU runtimes, and the future SDT kernel —
//! sits behind one trait so the supervisor, the Grid scheduler and the
//! CLI dispatch on `BackendKind` instead of stringly-typed backend names.
//! Backends that are not compiled in (Cargo features) or not present on
//! the device report themselves as unavailable instead of failing at
//! load time with a confusing subprocess error.

use std::fmt;
use std::path::PathBuf;

use serde::{Deserialize, Serialize};
use vibe_local_core::device::{DeviceCapabilities, NpuKind};
use vibe_local_core::quant::QuantFormat;

/// Which runtime serves a model.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum BackendKind {
    /// External `llama-server` (llama.cpp).
    Llama,
    /// External `bitnet.cpp` sidecar binary (BitNet b1.58, CPU ternary).
    /// Fully wired: supervisor spawns it like llama-server.
    Bitnet,
    /// SDT (Surgical Dual-Ternary) kernel — stub only until Phase 2.
    Sdt,
    /// NPU runtime, dispatched by kind.
    Npu(NpuKind),
}

impl fmt::Display for BackendKind {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            BackendKind::Llama => write!(f, "llama"),
            BackendKind::Bitnet => write!(f, "bitnet"),
            BackendKind::Sdt => write!(f, "sdt"),
            BackendKind::Npu(kind) => write!(f, "npu:{}", kind.as_str()),
        }
    }
}

/// Structured backend failure. The `UnsupportedKernelVersion` variant is
/// the SDT stub's load result until the Phase-2 kernel lands.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum BackendError {
    /// The model needs a kernel version this build does not have.
    UnsupportedKernelVersion { spec_version: u16, detail: String },
    /// The device cannot run this backend (missing SIMD, wrong NPU, ...).
    IncompatibleDevice { reason: String },
    /// The model manifest / metadata is malformed or incomplete.
    ManifestInvalid { reason: String },
    /// The backend is known but not usable right now (binary missing,
    /// runtime not wired yet, ...).
    BackendUnavailable {
        backend: BackendKind,
        reason: String,
    },
}

impl fmt::Display for BackendError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            BackendError::UnsupportedKernelVersion {
                spec_version,
                detail,
            } => write!(
                f,
                "unsupported kernel version (spec v{spec_version}): {detail}"
            ),
            BackendError::IncompatibleDevice { reason } => {
                write!(f, "incompatible device: {reason}")
            }
            BackendError::ManifestInvalid { reason } => {
                write!(f, "invalid manifest: {reason}")
            }
            BackendError::BackendUnavailable { backend, reason } => {
                write!(f, "backend {backend} unavailable: {reason}")
            }
        }
    }
}

impl std::error::Error for BackendError {}

/// A model to load, identified by its artifact path and quant format.
/// SDT models point at their `<model>.sdt.json` sidecar manifest (or the
/// future single-file artifact); GGUF models point at the `.gguf` file.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ModelManifest {
    pub path: PathBuf,
    pub format: QuantFormat,
}

/// Shared interface for every inference backend.
///
/// `load` is the only fallible, stateful step in this scaffolding phase:
/// stubs parse + validate, then return `BackendError` explaining what is
/// missing. `chat` is deliberately NOT part of the trait yet — the
/// existing `Engine` supervisor owns the llama-server chat path, and the
/// other backends get their chat wiring with their real runtimes.
pub trait InferenceBackend {
    fn kind(&self) -> BackendKind;
    /// Whether this backend can run on this device at all (SIMD, NPU,
    /// compiled-in feature). Does not check for sidecar binaries.
    fn is_available(&self, device: &DeviceCapabilities) -> bool;
    /// Parse + validate the manifest, then load. Stubs return a
    /// structured `BackendError` instead of pretending to load.
    fn load(&self, manifest: &ModelManifest) -> Result<(), BackendError>;
    /// One-line description for status output.
    fn describe(&self) -> String;
}

/// Whether the bitnet.cpp backend was compiled in. Always true now:
/// bitnet.cpp is the second real engine, wired unconditionally (the
/// old `backend-bitnet` feature remains as a no-op for compatibility).
/// Whether it can RUN still depends on the sidecar binary being
/// present — see `crate::bitnet::resolve_server_path`.
pub fn bitnet_compiled() -> bool {
    true
}

/// Whether the SDT stub backend was compiled in
/// (`backend-sdt-experimental`).
pub fn sdt_compiled() -> bool {
    cfg!(feature = "backend-sdt-experimental")
}

/// Whether any ternary CPU backend (bitnet.cpp or SDT) was compiled in.
pub fn ternary_lut_compiled() -> bool {
    bitnet_compiled() || sdt_compiled()
}

/// Whether any NPU backend was compiled in.
pub fn npu_compiled() -> bool {
    cfg!(feature = "backend-npu-android") || cfg!(feature = "backend-npu-windows")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn backend_kind_display() {
        assert_eq!(BackendKind::Llama.to_string(), "llama");
        assert_eq!(BackendKind::Bitnet.to_string(), "bitnet");
        assert_eq!(BackendKind::Sdt.to_string(), "sdt");
        assert_eq!(
            BackendKind::Npu(NpuKind::QualcommQnn).to_string(),
            "npu:qualcomm_qnn"
        );
    }

    #[test]
    fn backend_error_display() {
        let e = BackendError::UnsupportedKernelVersion {
            spec_version: 1,
            detail: "Phase-2 kernel not landed".to_string(),
        };
        assert!(e.to_string().contains("spec v1"));
        assert!(e.to_string().contains("Phase-2 kernel"));
    }

    #[test]
    fn feature_probes_are_consistent() {
        // Exactly one of these is true per feature set; the default build
        // compiles no ternary/NPU backend.
        assert_eq!(ternary_lut_compiled(), bitnet_compiled() || sdt_compiled());
    }
}
