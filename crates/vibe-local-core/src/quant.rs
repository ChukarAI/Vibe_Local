//! Quantization format types, including the reserved SDT (Surgical
//! Dual-Ternary) metadata.
//!
//! SDT's binary packing is deliberately NOT frozen here: Phase-1 research
//! ablations are still finalizing matrix-level vs row-level T2 surgery and
//! exact scale/bias packing. This module carries only the architecture —
//! metadata types, validation, and memory estimation inputs — so the
//! finalized kernel can drop in later without refactoring.
//!
//! `t2_ratio` is the fraction of target body parameters upgraded to
//! Dual-Ternary (`upgraded_body_fraction`), NOT a layer count: attention
//! projections are much smaller than MLP projections, so a layer fraction
//! would misstate the upgraded parameter share. `granularity` says how
//! those upgraded parameters are distributed (whole matrices or individual
//! output rows); memory estimation always computes from the parameter
//! fraction and `body_bpw`.

use std::path::PathBuf;

use serde::{Deserialize, Serialize};

/// Default SDT quantization group size (spec: 128).
pub fn default_group_size() -> u16 {
    128
}

/// Default precision for non-body tensors (embeddings / lm_head): 8 bit.
pub fn default_non_body_bpw() -> f32 {
    8.0
}

/// How the upgraded (Dual-Ternary) parameters are distributed.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SdtGranularity {
    /// Whole matrices are either T1-only or T1+T2.
    Matrix,
    /// Individual output-channel rows are either T1-only or T1+T2.
    Row,
}

/// Structural mode of an SDT artifact.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SdtMode {
    /// Single self-contained quantized artifact per target BPW
    /// (e.g. `SDT-2.2`, `SDT-2.6`).
    Joint,
    /// Base T1 file + optional T2 delta payload, enabled/disabled by
    /// device RAM/thermals.
    Elastic,
}

/// Activation quantization the SDT kernel is built around.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ActQuant {
    /// Dynamic per-token int8 activations (validated for CPU LUT kernels
    /// and NPU W2A8/W4A8 targets).
    Int8PerToken,
    /// fp16 fallback.
    Fp16,
}

/// Reserved SDT metadata. Serialized as JSON in the `<model>.sdt.json`
/// sidecar manifest (Phase 1), and readable from `sdt.*` keys in a GGUF
/// file's metadata KV table when a future single-file artifact carries
/// them. The binary weight layout itself is NOT described here.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct SdtMetadata {
    /// Metadata spec version; the loader rejects versions it does not know.
    pub spec_version: u16,
    /// Quantization group size (default 128).
    #[serde(default = "default_group_size")]
    pub group_size: u16,
    /// How upgraded parameters are distributed.
    pub granularity: SdtGranularity,
    /// Joint (single artifact) or Elastic (base + delta).
    pub mode: SdtMode,
    /// Fraction of target body parameters upgraded to Dual-Ternary
    /// (0.0..=1.0). See the module docs: this is a parameter fraction,
    /// not a layer count.
    pub t2_ratio: f32,
    /// Average bits per weight of the body (e.g. ~2.1–2.6 for
    /// t2_ratio 0.2–0.5 at group_size 128).
    pub body_bpw: f32,
    /// Average bits per weight of the whole model (body + embeddings /
    /// lm_head).
    pub total_bpw: f32,
    /// Bits per weight of non-body tensors (default 8.0).
    #[serde(default = "default_non_body_bpw")]
    pub non_body_bpw: f32,
    /// Activation quantization.
    pub act_quant: ActQuant,
    /// Whether a per-row bias (`beta_i`) is present.
    #[serde(default)]
    pub has_row_bias: bool,
    /// Elastic mode only: path of the T2 delta payload
    /// (`<model>.sdt.delta`).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub elastic_delta_path: Option<PathBuf>,
    /// Total model parameters, in billions.
    pub total_params_b: f64,
    /// Body parameters (everything except embeddings / lm_head),
    /// in billions.
    pub body_params_b: f64,
    /// Trained context length, 0 when unknown.
    #[serde(default)]
    pub context_length: u32,
    /// KV-cache bytes per context token, when the manifest knows it.
    /// Absent means the memory estimator reports KV as unknown instead
    /// of inventing a number.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub kv_bytes_per_token: Option<u64>,
}

impl SdtMetadata {
    /// Sanity-check the metadata. Returns the first problem found.
    pub fn validate(&self) -> Result<(), String> {
        if !(0.0..=1.0).contains(&self.t2_ratio) {
            return Err(format!("t2_ratio {} out of range 0.0..=1.0", self.t2_ratio));
        }
        if self.group_size == 0 {
            return Err("group_size must be > 0".to_string());
        }
        if !(self.body_bpw > 0.0 && self.body_bpw <= 16.0) {
            return Err(format!("body_bpw {} out of range (0, 16]", self.body_bpw));
        }
        if !(self.total_bpw > 0.0 && self.total_bpw <= 16.0) {
            return Err(format!("total_bpw {} out of range (0, 16]", self.total_bpw));
        }
        if !(self.non_body_bpw > 0.0 && self.non_body_bpw <= 32.0) {
            return Err(format!(
                "non_body_bpw {} out of range (0, 32]",
                self.non_body_bpw
            ));
        }
        if self.total_params_b <= 0.0 {
            return Err("total_params_b must be > 0".to_string());
        }
        if self.body_params_b <= 0.0 || self.body_params_b > self.total_params_b {
            return Err(format!(
                "body_params_b {} must be in (0, total_params_b]",
                self.body_params_b
            ));
        }
        if self.mode == SdtMode::Elastic && self.t2_ratio == 0.0 {
            return Err("Elastic mode with t2_ratio 0.0 carries no T2 delta".to_string());
        }
        Ok(())
    }

    /// T1-only body bits per weight, derived from the average body bpw and
    /// the upgraded fraction. Each ternary plane costs the same at a fixed
    /// group size, so `body_bpw = t1_bpw * (1 + t2_ratio)`; this matches
    /// the spec's own numbers (t2_ratio 0.2 -> ~2.08 bpw, 0.5 -> ~2.6 bpw
    /// at group_size 128).
    pub fn t1_bpw(&self) -> f32 {
        self.body_bpw / (1.0 + self.t2_ratio)
    }

    /// Non-body parameters, in billions.
    pub fn non_body_params_b(&self) -> f64 {
        (self.total_params_b - self.body_params_b).max(0.0)
    }
}

/// Quantization format of a model artifact.
///
/// GGUF models keep their existing string label (`Q4_K_M`, `TQ1_0`, ...);
/// SDT models carry structured metadata instead of a GGUF file type.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum QuantFormat {
    /// Standard GGUF model, identified by its quant label.
    Gguf(String),
    /// SDT model, identified by its metadata (sidecar manifest or
    /// `sdt.*` GGUF metadata keys).
    Sdt(SdtMetadata),
}

impl QuantFormat {
    /// Bits per weight for the whole model, when the format knows it.
    /// GGUF labels defer to the recommender's `bits_per_weight` table.
    pub fn total_bpw(&self) -> Option<f32> {
        match self {
            QuantFormat::Gguf(_) => None,
            QuantFormat::Sdt(meta) => Some(meta.total_bpw),
        }
    }

    /// True for SDT models.
    pub fn is_sdt(&self) -> bool {
        matches!(self, QuantFormat::Sdt(_))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn meta() -> SdtMetadata {
        SdtMetadata {
            spec_version: 1,
            group_size: 128,
            granularity: SdtGranularity::Row,
            mode: SdtMode::Joint,
            t2_ratio: 0.5,
            body_bpw: 2.6,
            total_bpw: 2.9,
            non_body_bpw: 8.0,
            act_quant: ActQuant::Int8PerToken,
            has_row_bias: true,
            elastic_delta_path: None,
            total_params_b: 2.0,
            body_params_b: 1.8,
            context_length: 32768,
            kv_bytes_per_token: Some(1024),
        }
    }

    #[test]
    fn sdt_metadata_serde_roundtrip() {
        let m = meta();
        let json = serde_json::to_string(&m).unwrap();
        let back: SdtMetadata = serde_json::from_str(&json).unwrap();
        assert_eq!(m, back);
    }

    #[test]
    fn sdt_metadata_defaults() {
        // group_size / non_body_bpw / has_row_bias / elastic_delta_path /
        // context_length / kv_bytes_per_token all default when absent.
        let json = r#"{
            "spec_version": 1,
            "granularity": "matrix",
            "mode": "elastic",
            "t2_ratio": 0.2,
            "body_bpw": 2.08,
            "total_bpw": 2.4,
            "act_quant": "fp16",
            "total_params_b": 2.0,
            "body_params_b": 1.8
        }"#;
        let m: SdtMetadata = serde_json::from_str(json).unwrap();
        assert_eq!(m.group_size, 128);
        assert_eq!(m.non_body_bpw, 8.0);
        assert!(!m.has_row_bias);
        assert_eq!(m.elastic_delta_path, None);
        assert_eq!(m.context_length, 0);
        assert_eq!(m.kv_bytes_per_token, None);
        assert!(m.validate().is_ok());
    }

    #[test]
    fn sdt_metadata_validate_rejects_bad_values() {
        let mut m = meta();
        m.t2_ratio = 1.5;
        assert!(m.validate().is_err());
        let mut m = meta();
        m.body_params_b = 2.5;
        assert!(m.validate().is_err());
        let mut m = meta();
        m.mode = SdtMode::Elastic;
        m.t2_ratio = 0.0;
        assert!(m.validate().is_err());
    }

    #[test]
    fn t1_bpw_matches_spec_numbers() {
        // Spec: t2_ratio 0.5 -> body ~2.6 bpw, so T1-only is ~1.73.
        let m = meta();
        assert!((m.t1_bpw() - 1.7333).abs() < 0.001);
        let mut m = meta();
        m.t2_ratio = 0.2;
        m.body_bpw = 2.08;
        assert!((m.t1_bpw() - 1.7333).abs() < 0.001);
    }

    #[test]
    fn quant_format_total_bpw() {
        assert_eq!(QuantFormat::Gguf("Q4_K_M".to_string()).total_bpw(), None);
        assert_eq!(
            QuantFormat::Sdt(meta()).total_bpw(),
            Some(2.9),
            "SDT total_bpw comes from metadata"
        );
        assert!(QuantFormat::Sdt(meta()).is_sdt());
        assert!(!QuantFormat::Gguf("TQ1_0".to_string()).is_sdt());
    }
}
