//! SDT (Surgical Dual-Ternary) stub backend.
//!
//! Compiled only under `backend-sdt-experimental`. This is scaffolding,
//! not inference: it parses `SdtMetadata` from a model manifest, validates
//! device compatibility, and returns
//! `BackendError::UnsupportedKernelVersion` from `load()` until the
//! Phase-2 C++/Rust SIMD/bit-packing kernel lands. The binary packing is
//! intentionally NOT frozen here.
//!
//! Manifest resolution order (locked):
//! 1. `SDT0` magic header — a future single-file artifact. Recognized
//!    but rejected: the binary layout is not finalized.
//! 2. GGUF file carrying `sdt.*` metadata keys — metadata is read from
//!    the KV table.
//! 3. `<model>.sdt.json` sidecar manifest (Phase 1), either passed
//!    directly or found next to the weight file. Elastic mode references
//!    the optional `<model>.sdt.delta` payload.

use std::collections::BTreeMap;
use std::path::{Path, PathBuf};

use vibe_local_core::device::DeviceCapabilities;
use vibe_local_core::gguf::{GgufValue, parse_file as parse_gguf_file};
use vibe_local_core::quant::{ActQuant, QuantFormat, SdtGranularity, SdtMetadata, SdtMode};

use crate::backend::{BackendError, BackendKind, InferenceBackend, ModelManifest};

/// Magic bytes of a future single-file SDT artifact.
pub const SDT_MAGIC: &[u8; 4] = b"SDT0";
/// Sidecar manifest suffix (Phase 1).
pub const SIDECAR_SUFFIX: &str = ".sdt.json";
/// Elastic-mode T2 delta payload suffix.
pub const ELASTIC_DELTA_SUFFIX: &str = ".sdt.delta";
/// GGUF magic bytes.
const GGUF_MAGIC: &[u8; 4] = b"GGUF";

fn invalid(reason: impl Into<String>) -> BackendError {
    BackendError::ManifestInvalid {
        reason: reason.into(),
    }
}

fn unsupported(spec_version: u16, detail: impl Into<String>) -> BackendError {
    BackendError::UnsupportedKernelVersion {
        spec_version,
        detail: detail.into(),
    }
}

// ---------------------------------------------------------------------------
// GGUF `sdt.*` KV extraction
// ---------------------------------------------------------------------------

fn kv_u64(kv: &BTreeMap<String, GgufValue>, key: &str) -> Result<u64, BackendError> {
    kv.get(key)
        .and_then(GgufValue::as_u64)
        .ok_or_else(|| invalid(format!("missing or non-integer GGUF key `{key}`")))
}

fn kv_f32(kv: &BTreeMap<String, GgufValue>, key: &str) -> Result<f32, BackendError> {
    match kv.get(key) {
        Some(GgufValue::F32(v)) => Ok(*v),
        Some(GgufValue::F64(v)) => Ok(*v as f32),
        Some(GgufValue::U32(v)) => Ok(*v as f32),
        Some(GgufValue::U64(v)) => Ok(*v as f32),
        Some(GgufValue::I32(v)) => Ok(*v as f32),
        Some(GgufValue::I64(v)) => Ok(*v as f32),
        _ => Err(invalid(format!("missing or non-numeric GGUF key `{key}`"))),
    }
}

fn kv_f64(kv: &BTreeMap<String, GgufValue>, key: &str) -> Result<f64, BackendError> {
    match kv.get(key) {
        Some(GgufValue::F64(v)) => Ok(*v),
        Some(GgufValue::F32(v)) => Ok(f64::from(*v)),
        Some(GgufValue::U32(v)) => Ok(f64::from(*v)),
        Some(GgufValue::U64(v)) => Ok(*v as f64),
        Some(GgufValue::I32(v)) => Ok(f64::from(*v)),
        Some(GgufValue::I64(v)) => Ok(*v as f64),
        _ => Err(invalid(format!("missing or non-numeric GGUF key `{key}`"))),
    }
}

fn kv_str<'a>(kv: &'a BTreeMap<String, GgufValue>, key: &str) -> Result<&'a str, BackendError> {
    kv.get(key)
        .and_then(GgufValue::as_str)
        .ok_or_else(|| invalid(format!("missing or non-string GGUF key `{key}`")))
}

/// Build `SdtMetadata` from a GGUF file's `sdt.*` metadata keys.
pub fn metadata_from_gguf_kv(
    kv: &BTreeMap<String, GgufValue>,
) -> Result<SdtMetadata, BackendError> {
    if !kv.keys().any(|k| k.starts_with("sdt.")) {
        return Err(invalid("GGUF file carries no `sdt.*` metadata keys"));
    }
    let granularity = match kv_str(kv, "sdt.granularity")? {
        "matrix" => SdtGranularity::Matrix,
        "row" => SdtGranularity::Row,
        other => {
            return Err(invalid(format!(
                "unknown sdt.granularity `{other}` (want matrix|row)"
            )));
        }
    };
    let mode = match kv_str(kv, "sdt.mode")? {
        "joint" => SdtMode::Joint,
        "elastic" => SdtMode::Elastic,
        other => {
            return Err(invalid(format!(
                "unknown sdt.mode `{other}` (want joint|elastic)"
            )));
        }
    };
    let act_quant = match kv_str(kv, "sdt.act_quant")? {
        "int8_per_token" => ActQuant::Int8PerToken,
        "fp16" => ActQuant::Fp16,
        other => {
            return Err(invalid(format!(
                "unknown sdt.act_quant `{other}` (want int8_per_token|fp16)"
            )));
        }
    };
    let meta = SdtMetadata {
        spec_version: kv_u64(kv, "sdt.spec_version")? as u16,
        group_size: kv
            .get("sdt.group_size")
            .and_then(GgufValue::as_u64)
            .map(|v| v as u16)
            .unwrap_or_else(vibe_local_core::quant::default_group_size),
        granularity,
        mode,
        t2_ratio: kv_f32(kv, "sdt.t2_ratio")?,
        body_bpw: kv_f32(kv, "sdt.body_bpw")?,
        total_bpw: kv_f32(kv, "sdt.total_bpw")?,
        non_body_bpw: kv
            .get("sdt.non_body_bpw")
            .map(|v| match v {
                GgufValue::F32(x) => *x,
                GgufValue::F64(x) => *x as f32,
                _ => vibe_local_core::quant::default_non_body_bpw(),
            })
            .unwrap_or_else(vibe_local_core::quant::default_non_body_bpw),
        act_quant,
        has_row_bias: kv
            .get("sdt.has_row_bias")
            .map(|v| matches!(v, GgufValue::Bool(true)))
            .unwrap_or(false),
        elastic_delta_path: kv
            .get("sdt.elastic_delta_path")
            .and_then(GgufValue::as_str)
            .map(PathBuf::from),
        total_params_b: kv_f64(kv, "sdt.total_params_b")?,
        body_params_b: kv_f64(kv, "sdt.body_params_b")?,
        context_length: kv
            .get("sdt.context_length")
            .and_then(GgufValue::as_u64)
            .map(|v| v as u32)
            .unwrap_or(0),
        kv_bytes_per_token: kv.get("sdt.kv_bytes_per_token").and_then(GgufValue::as_u64),
    };
    meta.validate().map_err(invalid)?;
    Ok(meta)
}

// ---------------------------------------------------------------------------
// Manifest resolution
// ---------------------------------------------------------------------------

fn read_magic(path: &Path) -> std::io::Result<[u8; 4]> {
    use std::io::Read;
    let mut file = std::fs::File::open(path)?;
    let mut magic = [0u8; 4];
    file.read_exact(&mut magic)?;
    Ok(magic)
}

/// Resolve the sidecar manifest for a weight file:
/// `<model>.sdt.json` next to `<model>.<anything>`.
fn sidecar_for(weight_path: &Path) -> PathBuf {
    let stem = weight_path
        .file_stem()
        .map(|s| s.to_string_lossy().into_owned())
        .unwrap_or_default();
    weight_path.with_file_name(format!("{stem}{SIDECAR_SUFFIX}"))
}

/// Parse `SdtMetadata` from a manifest path: a `.sdt.json` sidecar, a
/// weight file with a sidecar next to it, a GGUF file with `sdt.*` keys,
/// or a future `SDT0` single-file artifact (recognized, rejected).
pub fn parse_manifest_file(path: &Path) -> Result<SdtMetadata, BackendError> {
    let magic = read_magic(path)
        .map_err(|e| invalid(format!("cannot read manifest {}: {e}", path.display())))?;
    if &magic == SDT_MAGIC {
        return Err(unsupported(
            0,
            "single-file SDT0 artifact recognized but its binary layout is \
             not finalized (Phase-1 ablations still open); use a \
             <model>.sdt.json sidecar manifest",
        ));
    }
    if &magic == GGUF_MAGIC {
        let info = parse_gguf_file(path)
            .map_err(|e| invalid(format!("cannot parse GGUF {}: {e}", path.display())))?;
        return metadata_from_gguf_kv(&info.kv);
    }
    // JSON sidecar: the path itself, or the sidecar next to a weight file.
    let sidecar = if path
        .file_name()
        .map(|n| n.to_string_lossy().ends_with(SIDECAR_SUFFIX))
        .unwrap_or(false)
    {
        path.to_path_buf()
    } else {
        sidecar_for(path)
    };
    let text = std::fs::read_to_string(&sidecar).map_err(|e| {
        invalid(format!(
            "cannot read SDT sidecar manifest {}: {e}",
            sidecar.display()
        ))
    })?;
    let meta: SdtMetadata = serde_json::from_str(&text).map_err(|e| {
        invalid(format!(
            "invalid SDT sidecar JSON {}: {e}",
            sidecar.display()
        ))
    })?;
    meta.validate().map_err(invalid)?;
    Ok(meta)
}

/// Check that this device can run the SDT model described by `meta`.
/// Does not check for the kernel itself — `load()` reports that.
pub fn validate_compatibility(
    meta: &SdtMetadata,
    device: &DeviceCapabilities,
) -> Result<(), BackendError> {
    if meta.act_quant == ActQuant::Int8PerToken
        && !device.supports_int8_activations
        && device.npu_backend.is_none()
    {
        return Err(BackendError::IncompatibleDevice {
            reason: "model uses int8_per_token activations but this node has \
                     no int8 activation path (ARM i8mm/dotprod, x86 AVX-512 \
                     VNNI, or a compatible NPU for W2A8/W4A8)"
                .to_string(),
        });
    }
    if !device.supports_ternary_lut && device.npu_backend.is_none() {
        return Err(BackendError::IncompatibleDevice {
            reason: "SDT needs a ternary LUT CPU backend or a compatible NPU; \
                     this node has neither"
                .to_string(),
        });
    }
    if let Some(delta) = &meta.elastic_delta_path
        && !delta.exists()
    {
        return Err(invalid(format!(
            "Elastic T2 delta payload not found: {}",
            delta.display()
        )));
    }
    Ok(())
}

/// SDT stub backend: parses + validates, never executes.
pub struct SdtBackendStub;

impl InferenceBackend for SdtBackendStub {
    fn kind(&self) -> BackendKind {
        BackendKind::Sdt
    }

    fn is_available(&self, device: &DeviceCapabilities) -> bool {
        device.supports_ternary_lut || device.npu_backend.is_some()
    }

    fn load(&self, manifest: &ModelManifest) -> Result<(), BackendError> {
        let meta = match &manifest.format {
            QuantFormat::Sdt(meta) => {
                meta.validate().map_err(invalid)?;
                meta.clone()
            }
            QuantFormat::Gguf(_) => parse_manifest_file(&manifest.path)?,
        };
        // Compatibility is checked first so a device problem is reported
        // as such, not masked by the missing kernel.
        let device = DeviceCapabilities::from_report(
            &vibe_local_core::hardware::HardwareProbe::scan(),
            crate::backend::ternary_lut_compiled(),
        );
        validate_compatibility(&meta, &device)?;
        Err(unsupported(
            meta.spec_version,
            "SDT Phase-2 SIMD/bit-packing kernel is not landed yet; binary \
             packing is intentionally not frozen",
        ))
    }

    fn describe(&self) -> String {
        "sdt (stub: metadata + validation only, kernel not landed)".to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use vibe_local_core::device::CpuSimdCaps;
    use vibe_local_core::quant::default_group_size;

    fn device(lut: bool, int8: bool) -> DeviceCapabilities {
        DeviceCapabilities {
            cpu_simd: CpuSimdCaps {
                avx2: lut,
                avx512: false,
                neon: false,
                neon_dotprod: int8,
                neon_i8mm: int8,
            },
            supports_ternary_lut: lut,
            supports_int8_activations: int8,
            npu_backend: None,
            available_ram_mb: 16384,
            available_vram_mb: 0,
            is_mobile_battery: false,
            npu_diagnostics: Vec::new(),
        }
    }

    fn meta_json() -> String {
        serde_json::json!({
            "spec_version": 1,
            "group_size": 128,
            "granularity": "row",
            "mode": "joint",
            "t2_ratio": 0.5,
            "body_bpw": 2.6,
            "total_bpw": 2.9,
            "act_quant": "int8_per_token",
            "has_row_bias": true,
            "total_params_b": 2.0,
            "body_params_b": 1.8,
            "context_length": 32768
        })
        .to_string()
    }

    fn write_temp(dir: &tempfile::TempDir, name: &str, bytes: &[u8]) -> PathBuf {
        let path = dir.path().join(name);
        std::fs::write(&path, bytes).unwrap();
        path
    }

    #[test]
    fn sidecar_manifest_parses() {
        let dir = tempfile::tempdir().unwrap();
        let path = write_temp(&dir, "model.sdt.json", meta_json().as_bytes());
        let meta = parse_manifest_file(&path).unwrap();
        assert_eq!(meta.spec_version, 1);
        assert_eq!(meta.group_size, 128);
        assert_eq!(meta.granularity, SdtGranularity::Row);
        assert_eq!(meta.mode, SdtMode::Joint);
        assert!((meta.t2_ratio - 0.5).abs() < f32::EPSILON);
        assert!(meta.has_row_bias);
    }

    #[test]
    fn sidecar_found_next_to_weight_file() {
        let dir = tempfile::tempdir().unwrap();
        // The SDT weight file is `<model>.sdt`; its manifest is the
        // `<model>.sdt.json` sidecar next to it.
        let weights = write_temp(&dir, "model.sdt", b"not a real artifact");
        write_temp(&dir, "model.sdt.json", meta_json().as_bytes());
        // The weight file itself is not SDT0/GGUF, so the loader falls
        // back to the sidecar next to it.
        let meta = parse_manifest_file(&weights).unwrap();
        assert_eq!(meta.total_params_b, 2.0);
    }

    #[test]
    fn sdt0_magic_is_recognized_but_rejected() {
        let dir = tempfile::tempdir().unwrap();
        let path = write_temp(&dir, "model.sdt", b"SDT0xxxx");
        let err = parse_manifest_file(&path).unwrap_err();
        assert!(
            matches!(err, BackendError::UnsupportedKernelVersion { .. }),
            "SDT0 must surface as UnsupportedKernelVersion, got {err}"
        );
    }

    /// Minimal GGUF writer for tests: magic, version 3, tensor count 0,
    /// then KV entries (u64 key len + key + u32 type + value).
    fn synthetic_gguf_with_sdt_keys() -> Vec<u8> {
        let mut buf = Vec::new();
        buf.extend_from_slice(b"GGUF");
        buf.extend_from_slice(&3u32.to_le_bytes());
        buf.extend_from_slice(&0u64.to_le_bytes()); // tensor count
        let kvs: Vec<(&str, u32, Vec<u8>)> = vec![
            ("sdt.spec_version", 4, 1u32.to_le_bytes().to_vec()),
            ("sdt.group_size", 4, 128u32.to_le_bytes().to_vec()),
            {
                let s = b"row";
                let mut v = (s.len() as u64).to_le_bytes().to_vec();
                v.extend_from_slice(s);
                ("sdt.granularity", 8, v)
            },
            {
                let s = b"joint";
                let mut v = (s.len() as u64).to_le_bytes().to_vec();
                v.extend_from_slice(s);
                ("sdt.mode", 8, v)
            },
            ("sdt.t2_ratio", 6, 0.5f32.to_le_bytes().to_vec()),
            ("sdt.body_bpw", 6, 2.6f32.to_le_bytes().to_vec()),
            ("sdt.total_bpw", 6, 2.9f32.to_le_bytes().to_vec()),
            {
                let s = b"int8_per_token";
                let mut v = (s.len() as u64).to_le_bytes().to_vec();
                v.extend_from_slice(s);
                ("sdt.act_quant", 8, v)
            },
            ("sdt.total_params_b", 12, 2.0f64.to_le_bytes().to_vec()),
            ("sdt.body_params_b", 12, 1.8f64.to_le_bytes().to_vec()),
        ];
        buf.extend_from_slice(&(kvs.len() as u64).to_le_bytes());
        for (key, ty, value) in kvs {
            buf.extend_from_slice(&(key.len() as u64).to_le_bytes());
            buf.extend_from_slice(key.as_bytes());
            buf.extend_from_slice(&ty.to_le_bytes());
            buf.extend_from_slice(&value);
        }
        buf
    }

    #[test]
    fn gguf_sdt_keys_parse() {
        let dir = tempfile::tempdir().unwrap();
        let path = write_temp(&dir, "model.gguf", &synthetic_gguf_with_sdt_keys());
        let meta = parse_manifest_file(&path).unwrap();
        assert_eq!(meta.spec_version, 1);
        assert_eq!(meta.group_size, 128);
        assert_eq!(meta.granularity, SdtGranularity::Row);
        assert_eq!(meta.mode, SdtMode::Joint);
        assert!((meta.body_bpw - 2.6).abs() < 0.001);
        assert_eq!(meta.total_params_b, 2.0);
    }

    #[test]
    fn gguf_without_sdt_keys_is_invalid() {
        let dir = tempfile::tempdir().unwrap();
        // A valid GGUF header with a non-SDT key.
        let mut buf = Vec::new();
        buf.extend_from_slice(b"GGUF");
        buf.extend_from_slice(&3u32.to_le_bytes());
        buf.extend_from_slice(&0u64.to_le_bytes());
        buf.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        buf.extend_from_slice(&(key.len() as u64).to_le_bytes());
        buf.extend_from_slice(key);
        buf.extend_from_slice(&8u32.to_le_bytes());
        let s = b"qwen2";
        buf.extend_from_slice(&(s.len() as u64).to_le_bytes());
        buf.extend_from_slice(s);
        let path = write_temp(&dir, "model.gguf", &buf);
        let err = parse_manifest_file(&path).unwrap_err();
        assert!(matches!(err, BackendError::ManifestInvalid { .. }));
    }

    #[test]
    fn compatibility_checks() {
        let dir = tempfile::tempdir().unwrap();
        let path = write_temp(&dir, "model.sdt.json", meta_json().as_bytes());
        let meta = parse_manifest_file(&path).unwrap();
        // LUT + int8: compatible.
        assert!(validate_compatibility(&meta, &device(true, true)).is_ok());
        // No LUT and no NPU: incompatible.
        assert!(matches!(
            validate_compatibility(&meta, &device(false, true)),
            Err(BackendError::IncompatibleDevice { .. })
        ));
        // int8 activations without int8 support: incompatible.
        assert!(matches!(
            validate_compatibility(&meta, &device(true, false)),
            Err(BackendError::IncompatibleDevice { .. })
        ));
        // fp16 fallback works without int8 support.
        let mut fp16 = meta.clone();
        fp16.act_quant = ActQuant::Fp16;
        assert!(validate_compatibility(&fp16, &device(true, false)).is_ok());
        // NPU alone is enough.
        let mut npu_dev = device(false, false);
        npu_dev.npu_backend = Some(vibe_local_core::device::NpuKind::QualcommQnn);
        assert!(validate_compatibility(&meta, &npu_dev).is_ok());
    }

    #[test]
    fn stub_load_reports_unsupported_kernel() {
        let stub = SdtBackendStub;
        assert_eq!(stub.kind(), BackendKind::Sdt);
        assert!(stub.is_available(&device(true, true)));
        assert!(!stub.is_available(&device(false, false)));
        let manifest = ModelManifest {
            path: PathBuf::from("model.sdt.json"),
            format: QuantFormat::Sdt(serde_json::from_str(&meta_json()).unwrap()),
        };
        // The sandbox CPU has no ternary LUT compiled in by default, so
        // load() reports incompatibility before the kernel error; either
        // way it must NOT succeed.
        let err = stub.load(&manifest).unwrap_err();
        assert!(
            matches!(
                err,
                BackendError::IncompatibleDevice { .. }
                    | BackendError::UnsupportedKernelVersion { .. }
            ),
            "stub load must fail honestly, got {err}"
        );
    }

    #[test]
    fn default_group_size_is_128() {
        assert_eq!(default_group_size(), 128);
    }
}
