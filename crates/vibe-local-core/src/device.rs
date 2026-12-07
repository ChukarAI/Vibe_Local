//! Structured per-node device capabilities for Vibe Grid routing.
//!
//! Unlike the string capability labels in `proto::CAPABILITIES`, this
//! struct carries the hardware facts the routing scorer needs: CPU SIMD
//! support (for multiplier-free ternary LUT kernels), NPU presence, and
//! free RAM/VRAM. Built from a `HardwareReport` so it never invents a
//! number the OS did not report.

use serde::{Deserialize, Serialize};

use crate::hardware::{HardwareReport, detect_npu};

/// CPU SIMD features relevant to ternary / SDT kernels.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct CpuSimdCaps {
    /// x86 AVX2 (Windows CPU LUT kernels).
    pub avx2: bool,
    /// x86 AVX-512 (any of avx512f / avx512bw).
    pub avx512: bool,
    /// ARM64 NEON / ASIMD (Android CPU LUT kernels).
    pub neon: bool,
    /// ARM64 dot-product extension (int8 dot products).
    pub neon_dotprod: bool,
    /// ARM64 int8 matrix-multiply extension.
    pub neon_i8mm: bool,
}

/// NPU runtime a node can serve inference on.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum NpuKind {
    /// Qualcomm Hexagon Tensor Processor via QNN (Android Snapdragon,
    /// Windows on Snapdragon).
    QualcommQnn,
    /// Windows DirectML NPU path (Win11 24H2+, DirectML >= 1.15.2).
    WindowsDirectMl,
    /// Intel NPU via OpenVINO.
    IntelOpenVino,
}

impl NpuKind {
    /// Short stable label for logs and diagnostics.
    pub fn as_str(&self) -> &'static str {
        match self {
            NpuKind::QualcommQnn => "qualcomm_qnn",
            NpuKind::WindowsDirectMl => "windows_directml",
            NpuKind::IntelOpenVino => "intel_openvino",
        }
    }
}

/// Structured device capabilities advertised by a Grid node. Optional on
/// the wire (`Caps.device`): older agents simply do not send it.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct DeviceCapabilities {
    /// CPU SIMD features for ternary LUT kernels.
    pub cpu_simd: CpuSimdCaps,
    /// True when a ternary CPU backend is compiled in AND the CPU has the
    /// SIMD the LUT kernels need.
    pub supports_ternary_lut: bool,
    /// True when the CPU can do int8 activations efficiently (ARM i8mm /
    /// dotprod, or x86 AVX-512 VNNI).
    pub supports_int8_activations: bool,
    /// NPU backend available on this node, if any.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub npu_backend: Option<NpuKind>,
    /// Free system RAM in MiB.
    pub available_ram_mb: u64,
    /// Free VRAM in MiB (0 on CPU/NPU-only nodes).
    pub available_vram_mb: u64,
    /// True on battery-powered mobile devices (Android).
    pub is_mobile_battery: bool,
    /// Structured diagnostics from the NPU probe (e.g. NPU hardware found
    /// but no runtime DLL). Empty means nothing to report.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub npu_diagnostics: Vec<String>,
}

impl DeviceCapabilities {
    /// Build from a hardware report. `ternary_backend_compiled` is passed
    /// in by the caller (the engine crate knows which backends its Cargo
    /// features compiled; core itself has no feature flags).
    pub fn from_report(report: &HardwareReport, ternary_backend_compiled: bool) -> Self {
        let has = |flag: &str| report.cpu_flags.iter().any(|f| f == flag);
        let cpu_simd = CpuSimdCaps {
            avx2: has("avx2"),
            avx512: has("avx512f") || has("avx512bw"),
            neon: has("neon") || has("asimd"),
            neon_dotprod: has("dotprod"),
            neon_i8mm: has("i8mm"),
        };
        let simd_for_lut = cpu_simd.avx2 || cpu_simd.avx512 || cpu_simd.neon;
        let (npu_backend, npu_diagnostics) = detect_npu();
        DeviceCapabilities {
            cpu_simd,
            supports_ternary_lut: ternary_backend_compiled && simd_for_lut,
            supports_int8_activations: cpu_simd.neon_i8mm
                || cpu_simd.neon_dotprod
                || has("avx512vnni"),
            npu_backend,
            available_ram_mb: report.ram_free_mb,
            available_vram_mb: report
                .gpus
                .iter()
                .filter_map(|g| g.vram_mb)
                .max()
                .unwrap_or(0),
            // Phones are battery-powered by definition; desktops are not.
            is_mobile_battery: cfg!(target_os = "android"),
            npu_diagnostics,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::hardware::{GpuInfo, HardwareReport, PortableInfo};

    fn report() -> HardwareReport {
        HardwareReport {
            os: "linux".to_string(),
            arch: "x86_64".to_string(),
            cpu_model: "Test CPU".to_string(),
            cpu_cores: 8,
            cpu_flags: vec![
                "avx2".to_string(),
                "avx512f".to_string(),
                "avx512vnni".to_string(),
            ],
            ram_total_mb: 16384,
            ram_free_mb: 12288,
            gpus: vec![GpuInfo {
                name: "Test GPU".to_string(),
                vendor: "Test".to_string(),
                vram_mb: Some(6144),
                backend: "vulkan".to_string(),
            }],
            preferred_backend: "vulkan".to_string(),
            tier: "mid".to_string(),
            portable: PortableInfo {
                available: false,
                root: None,
            },
        }
    }

    #[test]
    fn from_report_maps_simd_and_memory() {
        let dev = DeviceCapabilities::from_report(&report(), true);
        assert!(dev.cpu_simd.avx2);
        assert!(dev.cpu_simd.avx512);
        assert!(!dev.cpu_simd.neon);
        assert!(dev.supports_ternary_lut);
        assert!(dev.supports_int8_activations);
        assert_eq!(dev.available_ram_mb, 12288);
        assert_eq!(dev.available_vram_mb, 6144);
        assert!(!dev.is_mobile_battery);
    }

    #[test]
    fn ternary_lut_needs_a_compiled_backend() {
        // Same SIMD, but no ternary backend compiled in: not advertised.
        let dev = DeviceCapabilities::from_report(&report(), false);
        assert!(!dev.supports_ternary_lut);
        assert!(dev.supports_int8_activations, "int8 is hardware-only");
    }

    #[test]
    fn device_capabilities_serde_roundtrip() {
        let dev = DeviceCapabilities::from_report(&report(), true);
        let json = serde_json::to_string(&dev).unwrap();
        let back: DeviceCapabilities = serde_json::from_str(&json).unwrap();
        assert_eq!(dev, back);
    }
}
