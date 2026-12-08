//! # vibe-local-engine
//!
//! Local GGUF inference management: `llama-server` process supervision with
//! Vulkan/CUDA/CPU backend selection, a deterministic built-in micro-eval
//! fallback engine, idle auto-unload (default 300s), a thermal governor
//! (42°C throttle / 45°C pause) and the 15-second Vibe Bench speed benchmark.
//!
//! Licensed under Apache-2.0.

pub mod backend;
#[cfg(feature = "backend-bitnet")]
pub mod bitnet;
pub mod decision;
pub mod embedding;
pub mod microeval;
#[cfg(any(feature = "backend-npu-android", feature = "backend-npu-windows"))]
pub mod npu;
#[cfg(feature = "backend-sdt-experimental")]
pub mod sdt;
pub mod supervisor;
pub mod thermal;
pub mod vibebench;

pub use backend::{
    BackendError, BackendKind, InferenceBackend, ModelManifest, bitnet_compiled, npu_compiled,
    sdt_compiled, ternary_lut_compiled,
};
#[cfg(feature = "backend-bitnet")]
pub use bitnet::BitnetBackend;
pub use microeval::{MicroEval, strip_think};
#[cfg(any(feature = "backend-npu-android", feature = "backend-npu-windows"))]
pub use npu::NpuBackend;
#[cfg(feature = "backend-sdt-experimental")]
pub use sdt::SdtBackendStub;
pub use supervisor::{
    ChatMessage, ChatReply, EmbeddingReply, Engine, EngineConfig, EngineStatus, LoadRequest,
    MAX_EMBED_INPUTS, SamplingParams,
};
pub use thermal::{ThermalGovernor, ThermalState};
pub use vibebench::VibeBenchResult;

/// The OS name the ported host-support tables take: `"macos"` /
/// `"windows"` / `"linux"`, or `"other"` for any host where none of those
/// three flags is set — including Android, where the reference app's
/// desktop globals were never defined.
pub(crate) fn current_host_os() -> &'static str {
    if cfg!(target_os = "macos") {
        "macos"
    } else if cfg!(target_os = "windows") {
        "windows"
    } else if cfg!(target_os = "linux") {
        "linux"
    } else {
        "other"
    }
}
