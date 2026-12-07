//! NPU stub backend.
//!
//! Compiled only under `backend-npu-android` / `backend-npu-windows`.
//! Dispatches on `NpuKind` (Qualcomm QNN, Windows DirectML, Intel
//! OpenVINO); the actual runtime calls (QNN context creation, DirectML
//! device creation, OpenVINO inference) are a follow-up task. `load()`
//! says so instead of pretending to serve.
//!
//! Structured diagnostic (locked): when QNN HTP context creation fails
//! at runtime, emit [`QNN_HVCI_HINT`] — Windows Memory Integrity (HVCI)
//! can block Hexagon DSP skeleton loading.

use vibe_local_core::device::{DeviceCapabilities, NpuKind};

use crate::backend::{BackendError, BackendKind, InferenceBackend, ModelManifest};

/// Diagnostic hint for a failed QNN HTP initialization on Windows: HVCI
/// (Memory Integrity) blocks the Hexagon DSP skeleton load. Emit this
/// when QNN context creation fails; it is NOT emitted by the probe (the
/// probe only checks that `QnnHtp.dll` loads).
pub const QNN_HVCI_HINT: &str = "QNN HTP initialization failed. Windows Memory \
    Integrity (HVCI) can block Hexagon DSP skeleton loading: disable Memory \
    Integrity or allow the QNN HTP driver through HVCI to use the Qualcomm NPU.";

fn runtime_name(kind: NpuKind) -> &'static str {
    match kind {
        NpuKind::QualcommQnn => "Qualcomm QNN (Hexagon)",
        NpuKind::WindowsDirectMl => "Windows DirectML",
        NpuKind::IntelOpenVino => "Intel OpenVINO NPU",
    }
}

/// NPU stub backend for one NPU kind.
pub struct NpuBackend {
    pub kind: NpuKind,
}

impl NpuBackend {
    pub fn new(kind: NpuKind) -> Self {
        NpuBackend { kind }
    }
}

impl InferenceBackend for NpuBackend {
    fn kind(&self) -> BackendKind {
        BackendKind::Npu(self.kind)
    }

    fn is_available(&self, device: &DeviceCapabilities) -> bool {
        device.npu_backend == Some(self.kind)
    }

    fn load(&self, _manifest: &ModelManifest) -> Result<(), BackendError> {
        let mut reason = format!(
            "{} runtime calls are not wired yet (Phase-1 scaffolding)",
            runtime_name(self.kind)
        );
        if self.kind == NpuKind::QualcommQnn {
            // Recorded here so the future QNN init path finds it; the stub
            // itself never initializes HTP, so this hint is not the cause
            // of the current failure.
            reason.push_str(&format!(" Note for the future init path: {QNN_HVCI_HINT}"));
        }
        Err(BackendError::BackendUnavailable {
            backend: BackendKind::Npu(self.kind),
            reason,
        })
    }

    fn describe(&self) -> String {
        format!("npu:{} (stub: runtime not wired)", self.kind.as_str())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use vibe_local_core::device::CpuSimdCaps;

    fn device(npu: Option<NpuKind>) -> DeviceCapabilities {
        DeviceCapabilities {
            cpu_simd: CpuSimdCaps::default(),
            supports_ternary_lut: false,
            supports_int8_activations: false,
            npu_backend: npu,
            available_ram_mb: 8192,
            available_vram_mb: 0,
            is_mobile_battery: false,
            npu_diagnostics: Vec::new(),
        }
    }

    #[test]
    fn npu_availability_matches_advertised_kind() {
        let qnn = NpuBackend::new(NpuKind::QualcommQnn);
        assert_eq!(qnn.kind(), BackendKind::Npu(NpuKind::QualcommQnn));
        assert!(qnn.is_available(&device(Some(NpuKind::QualcommQnn))));
        assert!(!qnn.is_available(&device(Some(NpuKind::IntelOpenVino))));
        assert!(!qnn.is_available(&device(None)));
    }

    #[test]
    fn npu_load_reports_unavailable_with_hvci_note_for_qnn() {
        let qnn = NpuBackend::new(NpuKind::QualcommQnn);
        let manifest = ModelManifest {
            path: std::path::PathBuf::from("model.sdt.json"),
            format: vibe_local_core::quant::QuantFormat::Gguf("Q4_K_M".to_string()),
        };
        let err = qnn.load(&manifest).unwrap_err();
        match err {
            BackendError::BackendUnavailable { backend, reason } => {
                assert_eq!(backend, BackendKind::Npu(NpuKind::QualcommQnn));
                assert!(
                    reason.contains("HVCI"),
                    "QNN error must carry the HVCI hint"
                );
            }
            other => panic!("expected BackendUnavailable, got {other}"),
        }
        let dml = NpuBackend::new(NpuKind::WindowsDirectMl);
        let err = dml.load(&manifest).unwrap_err();
        assert!(matches!(err, BackendError::BackendUnavailable { .. }));
    }
}
