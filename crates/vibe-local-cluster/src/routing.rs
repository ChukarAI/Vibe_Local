//! Placement scoring for Vibe Grid leasing.
//!
//! The scheduler's hard gates (`can_execute` + the job's
//! `required_capability` label check in `lease_batch`) decide *whether* a
//! node may take a task. This module scores *how well* a node fits a
//! capability-tagged task, so the lease scan prefers the best node instead
//! of the first eligible one. Scores are 0.0 (no opinion) unless the task
//! requires a capability this module knows how to place.
//!
//! SDT / ternary rule (spec): ternary LLMs prefer high-bandwidth CPU-LUT
//! or compatible NPU nodes when discrete VRAM is scarce, deliberately
//! freeing PC GPU VRAM for Vision / Image / TTS / Audio workloads. So a
//! CPU/NPU-only node scores above a VRAM-backed node for the same ternary
//! task, and free RAM breaks ties (large ternary weights + KV cache).

use crate::proto::Caps;

/// Score of this node for a task requiring `required_capability`
/// (`None` = the job stamps no capability). Higher is better; 0.0 means
/// "no opinion, keep existing queue order".
pub fn score_node_for_capability(caps: &Caps, required_capability: Option<&str>) -> f32 {
    match required_capability {
        Some("sdt") | Some("ternary") => score_ternary_node(caps),
        _ => 0.0,
    }
}

/// Whether this node can serve SDT work at all: it advertises the label
/// and its structured device caps back the claim (ternary LUT or NPU).
pub fn node_supports_sdt(caps: &Caps) -> bool {
    if !caps.capabilities.iter().any(|c| c == "sdt") {
        return false;
    }
    match &caps.device {
        Some(dev) => dev.supports_ternary_lut || dev.npu_backend.is_some(),
        None => false,
    }
}

fn score_ternary_node(caps: &Caps) -> f32 {
    let Some(dev) = &caps.device else {
        // No structured caps (old agent): no opinion.
        return 0.0;
    };
    let mut score = 0.0f32;
    if dev.supports_ternary_lut {
        score += 100.0;
    }
    if dev.npu_backend.is_some() {
        score += 80.0;
    }
    // Prefer nodes with no discrete VRAM so PC GPU VRAM stays free for
    // vision / image / TTS work.
    if dev.available_vram_mb == 0 {
        score += 10.0;
    } else {
        score -= 10.0;
    }
    // More free RAM helps large ternary weights + KV; capped so RAM never
    // outweighs the LUT/NPU fit.
    score += (dev.available_ram_mb as f32 / 1024.0).min(16.0);
    score
}

#[cfg(test)]
mod tests {
    use super::*;
    use vibe_local_core::device::{CpuSimdCaps, DeviceCapabilities, NpuKind};

    fn caps_for(lut: bool, npu: Option<NpuKind>, ram_mb: u64, vram_mb: u64) -> Caps {
        Caps {
            cores: 8,
            mem_mb: ram_mb,
            score: 0.0,
            battery_pct: -1,
            on_battery: false,
            temp_c: -1.0,
            arch: "x86_64".to_string(),
            os: "windows".to_string(),
            version: "0.7.0".to_string(),
            has_local_llm: true,
            local_llm_models: vec![],
            capabilities: vec!["llm".to_string(), "sdt".to_string(), "ternary".to_string()],
            device: Some(DeviceCapabilities {
                cpu_simd: CpuSimdCaps {
                    avx2: lut,
                    avx512: false,
                    neon: false,
                    neon_dotprod: false,
                    neon_i8mm: false,
                },
                supports_ternary_lut: lut,
                supports_int8_activations: false,
                npu_backend: npu,
                available_ram_mb: ram_mb,
                available_vram_mb: vram_mb,
                is_mobile_battery: false,
                npu_diagnostics: vec![],
            }),
            loaded_models: vec![],
        }
    }

    #[test]
    fn sdt_task_prefers_cpu_only_node_over_vram_node() {
        // Spec example: 16GB RAM + 6GB VRAM Windows PC vs 8GB Android
        // phone (NEON LUT, no VRAM). The phone wins the SDT task so the
        // PC's VRAM stays free for vision work — even though the PC has
        // more RAM.
        let pc = caps_for(true, None, 16384, 6144);
        let phone = caps_for(true, None, 8192, 0);
        let pc_score = score_node_for_capability(&pc, Some("sdt"));
        let phone_score = score_node_for_capability(&phone, Some("sdt"));
        assert!(
            phone_score > pc_score,
            "phone {phone_score} vs PC {pc_score}"
        );
        // Both still beat a node with no ternary support at all.
        let mut no_lut = caps_for(false, None, 32768, 0);
        no_lut.capabilities.retain(|c| c != "sdt" && c != "ternary");
        assert!(score_node_for_capability(&no_lut, Some("sdt")) < pc_score);
    }

    #[test]
    fn npu_node_scores_above_unsupported_node_for_ternary() {
        // CPU LUT is the primary target (100) and NPU secondary (80):
        // both beat a node with neither, and LUT still outranks NPU.
        let cpu = caps_for(true, None, 8192, 0);
        let npu = caps_for(false, Some(NpuKind::QualcommQnn), 8192, 0);
        let plain = caps_for(false, None, 8192, 0);
        let npu_score = score_node_for_capability(&npu, Some("ternary"));
        assert!(npu_score > score_node_for_capability(&plain, Some("ternary")));
        assert!(
            score_node_for_capability(&cpu, Some("ternary")) > npu_score,
            "CPU LUT is the primary ternary target, NPU secondary"
        );
    }

    #[test]
    fn scorer_has_no_opinion_without_device_caps_or_other_caps() {
        let mut pc = caps_for(true, None, 16384, 6144);
        assert_eq!(score_node_for_capability(&pc, Some("vision")), 0.0);
        assert_eq!(score_node_for_capability(&pc, None), 0.0);
        pc.device = None;
        assert_eq!(score_node_for_capability(&pc, Some("sdt")), 0.0);
    }

    #[test]
    fn node_supports_sdt_needs_label_and_device() {
        let pc = caps_for(true, None, 16384, 6144);
        assert!(node_supports_sdt(&pc));
        let mut no_label = caps_for(true, None, 16384, 6144);
        no_label.capabilities.retain(|c| c != "sdt");
        assert!(!node_supports_sdt(&no_label));
        let mut no_device = caps_for(true, None, 16384, 6144);
        no_device.device = None;
        assert!(!node_supports_sdt(&no_device));
    }
}
