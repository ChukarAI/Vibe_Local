//! Qualcomm Hexagon NPU support via llama.cpp's ggml-hexagon backend.
//!
//! The only real GGUF-on-NPU path today: Snapdragon 8 Gen 2+ Hexagon
//! HTP through llama.cpp's experimental `ggml-hexagon` backend
//! (`-DGGML_HEXAGON=ON`, device selected with `--device HTP0`, HTP
//! kernel libraries `libggml-htp-vNN.so` shipped to the DSP via
//! FastRPC). MediaTek has no GGUF NPU path — those devices stay CPU
//! with no behaviour change.
//!
//! Honesty rules:
//! - No detection (no FastRPC node / not Snapdragon) = CPU, silently
//!   unchanged. A MediaTek phone never sees NPU UI or errors.
//! - Detected but unusable (unsupported quant, HTP libs not packaged,
//!   NPU load failure) = CPU fallback WITH the reason in engine
//!   status (`device_note`), never a silent pretend.
//! - On-device NPU inference is UNVERIFIED: we have no Snapdragon
//!   device. The build is produced by the `llama-server-hexagon`
//!   CI job (Hexagon SDK lives in Qualcomm's toolchain container);
//!   detection/routing/fallback are unit-tested, the DSP path is not.

use std::path::Path;

/// Quants the Hexagon backend is routed for. Conservative whitelist
/// from the approved scope (Q4_0/Q8_0/MXFP4/FP32): K-quants
/// (Q4_K_M/Q5/Q6), IQ and ternary packings stay on CPU even where
/// newer upstream kernels exist, until a Snapdragon device verifies
/// them. Widening this list is a one-line change + device test.
pub const HEXAGON_QUANTS: &[&str] = &["Q4_0", "Q8_0", "MXFP4", "F32"];

/// HTP kernel library names the backend selects between at runtime.
pub const HTP_LIBS: &[&str] = &[
    "libggml-htp-v73.so",
    "libggml-htp-v75.so",
    "libggml-htp-v79.so",
    "libggml-htp-v81.so",
];

/// What detection found on this device.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HexagonInfo {
    /// SoC model string (e.g. "SM8650"), when known.
    pub soc_model: Option<String>,
    /// Hexagon arch label ("v73"/"v75"/"v79"/"v81"), when the SoC is
    /// one we can map confidently. Unknown arch still attempts NPU:
    /// the backend picks the HTP lib by hardware version itself.
    pub arch: Option<&'static str>,
    /// FastRPC device node present (`/dev/adsprpc-sdsp`).
    pub fastrpc_present: bool,
    /// At least one packaged `libggml-htp-vNN.so` next to the server.
    pub htp_libs_present: bool,
}

impl HexagonInfo {
    pub fn none() -> Self {
        Self {
            soc_model: None,
            arch: None,
            fastrpc_present: false,
            htp_libs_present: false,
        }
    }

    /// Snapdragon/Hexagon hardware is present (regardless of libs).
    pub fn detected(&self) -> bool {
        self.fastrpc_present || self.arch.is_some()
    }

    pub fn label(&self) -> String {
        match (self.soc_model.as_deref(), self.arch) {
            (Some(soc), Some(arch)) => format!("Hexagon {arch} ({soc})"),
            (None, Some(arch)) => format!("Hexagon {arch}"),
            (Some(soc), None) => format!("Hexagon ({soc})"),
            (None, None) => "Hexagon".to_string(),
        }
    }
}

/// Map a Snapdragon SoC model to its Hexagon arch. Only mappings we
/// are confident about; anything else is None (backend auto-selects).
pub fn arch_for_soc(soc_model: &str) -> Option<&'static str> {
    let soc = soc_model.trim().to_uppercase();
    // Snapdragon 8 Gen 2 / 8s Gen 3 class: Hexagon v73.
    // Snapdragon 8 Gen 3: v75. Snapdragon 8 Elite: v79.
    if soc.starts_with("SM8550") || soc.starts_with("SM8635") {
        Some("v73")
    } else if soc.starts_with("SM8650") || soc.starts_with("SM7675") {
        Some("v75")
    } else if soc.starts_with("SM8750") {
        Some("v79")
    } else {
        None
    }
}

/// Pure classification from raw probe values (unit-testable; the
/// Android probe below only gathers the inputs).
pub fn classify(
    soc_model: Option<String>,
    fastrpc_present: bool,
    htp_libs_present: bool,
) -> HexagonInfo {
    let arch = soc_model.as_deref().and_then(arch_for_soc);
    // A non-Snapdragon SoC with no FastRPC node is not Hexagon, even
    // if a stray lib is packaged: MediaTek stays CPU, unchanged.
    if !fastrpc_present && arch.is_none() {
        return HexagonInfo::none();
    }
    HexagonInfo {
        soc_model,
        arch,
        fastrpc_present,
        htp_libs_present,
    }
}

/// Probe the current device. Android: FastRPC node + `ro.soc.model`
/// via getprop + packaged HTP libs in `android_lib_dir`. Elsewhere:
/// only the `VIBE_HEXAGON_SOC` override (tests/dev), else none.
pub fn detect(android_lib_dir: Option<&Path>) -> HexagonInfo {
    let htp_libs_present =
        android_lib_dir.is_some_and(|dir| HTP_LIBS.iter().any(|lib| dir.join(lib).is_file()));
    #[cfg(target_os = "android")]
    {
        let fastrpc_present = Path::new("/dev/adsprpc-sdsp").exists();
        let soc = std::process::Command::new("getprop")
            .arg("ro.soc.model")
            .output()
            .ok()
            .and_then(|o| String::from_utf8(o.stdout).ok())
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        classify(soc, fastrpc_present, htp_libs_present)
    }
    #[cfg(not(target_os = "android"))]
    {
        let soc = std::env::var("VIBE_HEXAGON_SOC")
            .ok()
            .filter(|s| !s.is_empty());
        let fastrpc = soc.is_some();
        classify(soc, fastrpc, htp_libs_present)
    }
}

/// Routing decision for one model load.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum NpuDecision {
    /// Launch llama-server with `--device HTP0`.
    UseHexagon,
    /// CPU. `note` is the user-visible reason when Hexagon hardware
    /// was detected but not used; None = no Hexagon, unchanged CPU.
    UseCpu { note: Option<String> },
}

pub fn decide(enabled: bool, info: &HexagonInfo, quant: &str) -> NpuDecision {
    if !info.detected() {
        return NpuDecision::UseCpu { note: None };
    }
    if !enabled {
        return NpuDecision::UseCpu {
            note: Some(format!(
                "{} detected; NPU use is off in Settings, running on CPU",
                info.label()
            )),
        };
    }
    if !info.htp_libs_present {
        return NpuDecision::UseCpu {
            note: Some(format!(
                "{} detected, but the Hexagon kernel libraries are not \
                 packaged in this build; running on CPU",
                info.label()
            )),
        };
    }
    if !HEXAGON_QUANTS.contains(&quant.to_uppercase().as_str()) {
        return NpuDecision::UseCpu {
            note: Some(format!(
                "{} detected, but quant {quant} is not supported on the \
                 Hexagon backend ({}); running on CPU",
                info.label(),
                HEXAGON_QUANTS.join("/")
            )),
        };
    }
    NpuDecision::UseHexagon
}

#[cfg(test)]
mod tests {
    use super::*;

    fn info(soc: &str, libs: bool) -> HexagonInfo {
        classify(Some(soc.to_string()), true, libs)
    }

    #[test]
    fn soc_arch_mapping() {
        assert_eq!(arch_for_soc("SM8550"), Some("v73"));
        assert_eq!(arch_for_soc("SM8650-AB"), Some("v75"));
        assert_eq!(arch_for_soc("SM8750"), Some("v79"));
        assert_eq!(arch_for_soc("MT6989"), None); // MediaTek Dimensity
        assert_eq!(arch_for_soc(""), None);
    }

    #[test]
    fn mediatek_is_not_detected() {
        // Nothing Phone 2a class: MediaTek, no FastRPC node.
        let info = classify(Some("MT6878".into()), false, false);
        assert!(!info.detected());
        assert_eq!(
            decide(true, &info, "Q4_0"),
            NpuDecision::UseCpu { note: None },
            "no detection = CPU unchanged, no note"
        );
    }

    #[test]
    fn supported_quant_uses_hexagon() {
        for q in ["Q4_0", "Q8_0", "MXFP4", "F32"] {
            assert_eq!(
                decide(true, &info("SM8650", true), q),
                NpuDecision::UseHexagon,
                "{q}"
            );
        }
    }

    #[test]
    fn unsupported_quant_falls_back_with_reason() {
        for q in ["Q4_K_M", "Q5_K_M", "Q6_K", "IQ4_XS", "TQ1_0", "UNKNOWN"] {
            match decide(true, &info("SM8750", true), q) {
                NpuDecision::UseCpu { note: Some(note) } => {
                    assert!(note.contains(q), "{note}");
                    assert!(note.contains("v79"), "{note}");
                }
                other => panic!("{q}: expected CPU+note, got {other:?}"),
            }
        }
    }

    #[test]
    fn missing_libs_and_disabled_fall_back_with_reason() {
        match decide(true, &info("SM8650", false), "Q4_0") {
            NpuDecision::UseCpu { note: Some(n) } => assert!(n.contains("not packaged"), "{n}"),
            other => panic!("{other:?}"),
        }
        match decide(false, &info("SM8650", true), "Q4_0") {
            NpuDecision::UseCpu { note: Some(n) } => assert!(n.contains("off in Settings"), "{n}"),
            other => panic!("{other:?}"),
        }
    }

    #[test]
    fn unknown_snapdragon_arch_still_detected_via_fastrpc() {
        let info = classify(Some("SM9999".into()), true, true);
        assert!(info.detected());
        assert_eq!(info.arch, None);
        assert_eq!(decide(true, &info, "Q8_0"), NpuDecision::UseHexagon);
    }
}
