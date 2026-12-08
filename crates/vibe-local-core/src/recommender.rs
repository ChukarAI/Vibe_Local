//! Phone RAM-bucket recommender.
//!
//! A single unified-RAM ladder for phones — there is no VRAM pool on a
//! phone, no `cpu_only` tier, and nothing spills anywhere: overshoot the
//! load ceiling and Android's low-memory killer ends the process.
//!
//! | Tier | Total RAM | Models offered (file size) |
//! |---|---|---|
//! | `ram_4` | < 4.5 GiB | ≤ ~2 GiB |
//! | `ram_6` | < 6.5 GiB | ≤ ~3 GiB |
//! | `ram_8` | < 8.5 GiB | ≤ ~4 GiB — mainstream |
//! | `ram_12` | < 12.5 GiB | ≤ ~6 GiB |
//! | `ram_16` | < 16.5 GiB | ≤ ~8 GiB |
//! | `ram_16_plus` | ≥ 16.5 GiB | same offering as `ram_16` |
//!
//! The caps are [`COMFORTABLE_MEMORY_SHARE`] (0.5) of each bucket's nominal
//! RAM: a model is "comfortable" when it occupies at most half the pool, so
//! the KV cache and the runtime's working buffers fit alongside it.
//!
//! Below ~3.5 GiB of total RAM there is no tier at all
//! ([`classify_tier`] returns `None`): onboarding shows "no
//! recommendation" instead of offering a model that cannot run.
//!
//! Two different moments, two different checks — do not conflate them:
//!
//! - **Recommendation time** (this module, total RAM): which bucket the
//!   phone sits in, and which models are comfortable in it.
//! - **Load time** (`LmkdMemoryGuard` on Android, avail RAM + 512 MiB):
//!   a tier-"comfortable" model can still be refused at load when free RAM
//!   has dropped, and the UI surfaces that verdict at the load site.
//!
//! [`ANDROID_LOAD_CEILING`] (0.85) is **PROVISIONAL**: it was measured on
//! macOS Metal (load success falls off a cliff past 0.85 of unified
//! memory), not on Android. Freeze the value only after phone
//! load-success measurement; do not present it as measured on Android.

use serde::{Deserialize, Serialize};

use crate::hardware::HardwareReport;
use crate::quant::SdtMetadata;

/// Fraction of the memory pool a model may occupy and still leave room
/// for the KV cache and the runtime's working buffers at a normal context
/// length. This is the *recommendation* rule; [`ANDROID_LOAD_CEILING`] is
/// only the "will it load at all" line.
pub const COMFORTABLE_MEMORY_SHARE: f64 = 0.5;

/// Fraction of total RAM a model may occupy and still load.
///
/// **PROVISIONAL — measured on macOS Metal, not on Android.** On macOS
/// the load-success rate is flat at ~85% below this ratio, drops to 69%
/// in the 0.85–1.00 bucket and to 16% at 1.5–2.0×. Android overshoot ends
/// in an LMKD kill rather than a refused allocation, so the phone number
/// may differ; freeze this value only after phone load-success
/// measurement.
pub const ANDROID_LOAD_CEILING: f64 = 0.85;

/// Total RAM below this (MiB) gets no tier: ~3.5 GiB.
pub const ANDROID_MIN_RAM_MIB: u64 = 3584;

/// MiB in a GiB — every bound below is written in these units.
const GIB_MIB: u64 = 1024;

/// Which rung of the phone RAM ladder this device sits on.
///
/// Named by total RAM, not by the OS: a phone has one unified pool, so
/// the numeric suffix is the bucket's nominal size in GiB. The
/// vocabulary is a release-time contract: the tier ids sort the way the
/// ladder reads, and `ram_16_plus` offers the same models as `ram_16`.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum Tier {
    Ram4,
    Ram6,
    Ram8,
    Ram12,
    Ram16,
    Ram16Plus,
}

impl Tier {
    pub fn id(&self) -> &'static str {
        match self {
            Tier::Ram4 => "ram_4",
            Tier::Ram6 => "ram_6",
            Tier::Ram8 => "ram_8",
            Tier::Ram12 => "ram_12",
            Tier::Ram16 => "ram_16",
            Tier::Ram16Plus => "ram_16_plus",
        }
    }

    /// Every tier, in ladder order. Used by [`step_down_tier`] so a new
    /// rung cannot be left off the ladder.
    pub fn all() -> [Tier; 6] {
        [
            Tier::Ram4,
            Tier::Ram6,
            Tier::Ram8,
            Tier::Ram12,
            Tier::Ram16,
            Tier::Ram16Plus,
        ]
    }

    /// Largest model file this tier offers, in MiB — the table cap:
    /// [`COMFORTABLE_MEMORY_SHARE`] of the bucket's nominal RAM.
    /// `ram_16_plus` offers the same as `ram_16`.
    pub fn max_model_mib(&self) -> u64 {
        match self {
            Tier::Ram4 => 2048,
            Tier::Ram6 => 3072,
            Tier::Ram8 => 4096,
            Tier::Ram12 => 6144,
            Tier::Ram16 | Tier::Ram16Plus => 8192,
        }
    }

    /// [`max_model_mib`](Tier::max_model_mib) in bytes.
    pub fn max_model_bytes(&self) -> u64 {
        self.max_model_mib() * GIB_MIB * GIB_MIB
    }
}

/// RAM bucket bounds: exclusive upper edge in MiB, mirroring the table
/// above. Each edge sits half a GiB above the nominal size so a phone
/// that reports slightly under its badge (firmware reservations) still
/// lands in the bucket its owner would name.
const RAM_TIER_BOUNDS: &[(u64, Tier)] = &[
    (4608, Tier::Ram4),   // < 4.5 GiB
    (6656, Tier::Ram6),   // < 6.5 GiB
    (8704, Tier::Ram8),   // < 8.5 GiB
    (12800, Tier::Ram12), // < 12.5 GiB
    (16896, Tier::Ram16), // < 16.5 GiB
];

/// The RAM ladder rung for this hardware, or `None` when total RAM is
/// below the ~3.5 GiB floor ([`ANDROID_MIN_RAM_MIB`]) — the device gets
/// no tier and no recommendation. Total RAM is the only input: phones
/// have one unified pool, so VRAM (and its absence) is irrelevant.
pub fn classify_tier(hw: &HardwareReport) -> Option<Tier> {
    if hw.ram_total_mb < ANDROID_MIN_RAM_MIB {
        return None;
    }
    Some(
        RAM_TIER_BOUNDS
            .iter()
            .find(|(edge, _)| hw.ram_total_mb < *edge)
            .map(|(_, tier)| *tier)
            .unwrap_or(Tier::Ram16Plus),
    )
}

/// The next rung down the ladder. Stops at `ram_4` — there is no lighter
/// rung to fall into, and `ram_4` already offers the smallest model.
/// Used when the rung's own recommendation fails [`judge_memory_fit`],
/// so the first screen never leads with a model this phone cannot load.
pub fn step_down_tier(tier: Tier) -> Option<Tier> {
    let ladder = Tier::all();
    let index = ladder.iter().position(|t| *t == tier)?;
    if index == 0 {
        None
    } else {
        Some(ladder[index - 1])
    }
}

/// Which pool the weights are budgeted against.
///
/// Phones have exactly one: `unified` — one pool shared by CPU and GPU.
/// The desktop kinds (`vram`, `system`) were deliberately NOT ported:
/// a phone has no discrete VRAM to budget on and no spill target.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum MemoryKind {
    Unified,
}

impl MemoryKind {
    pub fn id(&self) -> &'static str {
        match self {
            MemoryKind::Unified => "unified",
        }
    }
}

/// Everything the recommender needs about this phone.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub struct HardwareProfile {
    /// `None` below the ~3.5 GiB floor — no tier, no recommendation.
    pub tier: Option<Tier>,
    /// Always [`MemoryKind::Unified`] on a phone.
    pub memory_kind: MemoryKind,
    /// MiB of the pool the weights will actually occupy: total RAM.
    pub budget_mib: u64,
    /// System RAM in MiB — the same pool on a phone.
    pub system_ram_mib: u64,
    /// Always 0 on a phone: no discrete VRAM exists.
    pub vram_mib: u64,
    /// Always `true` on Android: overshooting
    /// [`ANDROID_LOAD_CEILING`] fails the load outright (LMKD kill)
    /// rather than merely slowing it down.
    pub hard_ceiling: bool,
}

/// Everything the recommender needs about this phone, or `None` when
/// total RAM is unknown (hardware has not been enumerated yet) — callers
/// must not turn "we don't know" into a recommendation.
pub fn describe_hardware(hw: &HardwareReport) -> Option<HardwareProfile> {
    if hw.ram_total_mb == 0 {
        return None;
    }
    Some(HardwareProfile {
        tier: classify_tier(hw),
        memory_kind: MemoryKind::Unified,
        budget_mib: hw.ram_total_mb,
        system_ram_mib: hw.ram_total_mb,
        vram_mib: 0,
        hard_ceiling: true,
    })
}

/// How a model of this size sits in this phone's memory.
///
/// `comfortable` — under half the budget, so the KV cache and working
/// buffers fit alongside it at a normal context length.
/// `tight`       — it fits, but the context window is what pays for it.
/// `wont_load`   — past [`ANDROID_LOAD_CEILING`]: on Android the load
///                 ends in an LMKD kill, not a graceful refusal.
///
/// There is no `spills` band: on a phone there is nowhere to spill to.
/// `null` when either figure is unknown — callers must not turn "we
/// don't know" into a warning.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum MemoryFit {
    Comfortable,
    Tight,
    WontLoad,
}

impl MemoryFit {
    pub fn id(&self) -> &'static str {
        match self {
            MemoryFit::Comfortable => "comfortable",
            MemoryFit::Tight => "tight",
            MemoryFit::WontLoad => "wont_load",
        }
    }
}

pub fn judge_memory_fit(size_bytes: u64, profile: &HardwareProfile) -> Option<MemoryFit> {
    if size_bytes == 0 || profile.budget_mib == 0 {
        return None;
    }
    let ratio = size_bytes as f64 / (profile.budget_mib * GIB_MIB * GIB_MIB) as f64;
    if ratio <= COMFORTABLE_MEMORY_SHARE {
        return Some(MemoryFit::Comfortable);
    }
    if profile.hard_ceiling {
        return Some(if ratio <= ANDROID_LOAD_CEILING {
            MemoryFit::Tight
        } else {
            MemoryFit::WontLoad
        });
    }
    Some(MemoryFit::Tight)
}

/// Largest model file this phone will load at all, in bytes.
///
/// On Android the ceiling is a real limit ([`ANDROID_LOAD_CEILING`] of
/// the unified pool, **PROVISIONAL** — see the constant), because
/// overshoot ends in an LMKD kill rather than a slowdown.
pub fn memory_ceiling_bytes(profile: &HardwareProfile) -> u64 {
    if profile.budget_mib == 0 {
        return 0;
    }
    let budget = profile.budget_mib * GIB_MIB * GIB_MIB;
    if profile.hard_ceiling {
        (budget as f64 * ANDROID_LOAD_CEILING) as u64
    } else {
        budget
    }
}

/// Bits per weight for common GGUF quantizations (llama.cpp k-quant
/// mixes). Ternary values are the exact llama.cpp packings: TQ1_0
/// 1.6875 bpw and TQ2_0 2.0625 bpw (BitNet b1.58, weights in {-1, 0,
/// +1}); IQ1_S 1.5625 and IQ1_M 1.75 bpw.
pub fn bits_per_weight(quant: &str) -> Option<f64> {
    Some(match quant {
        "IQ1_S" => 1.56,
        "TQ1_0" => 1.69,
        "IQ1_M" => 1.75,
        "TQ2_0" => 2.06,
        "Q2_K" => 2.6,
        "Q3_K_S" => 3.4,
        "Q3_K_M" => 3.9,
        "Q3_K_L" => 4.3,
        "IQ4_XS" => 4.25,
        "IQ4_NL" => 4.5,
        "Q4_K_S" => 4.6,
        "Q4_K_M" => 4.85,
        "Q5_K_S" => 5.5,
        "Q5_K_M" => 5.7,
        "Q6_K" => 6.6,
        "Q8_0" => 8.5,
        "F16" | "BF16" => 16.0,
        _ => return None,
    })
}

/// Estimated GGUF file size for a model at a quantization.
pub fn estimate_size_bytes(total_params_b: f64, quant: &str) -> Option<u64> {
    let bpw = bits_per_weight(quant)?;
    Some((total_params_b * 1e9 * bpw / 8.0) as u64)
}

/// SDT memory footprint estimate (weights + KV cache) in MiB.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub struct SdtMemoryEstimate {
    /// Weights in MiB (body + non-body, plus the T2 delta when
    /// `include_t2` is set in Elastic mode).
    pub weights_mb: u64,
    /// KV cache in MiB for the requested context length.
    pub kv_mb: u64,
    /// `weights_mb + kv_mb`.
    pub total_mb: u64,
    /// False when the manifest carries no `kv_bytes_per_token`: the KV
    /// figure is then 0 because it is unknown, not because it is free.
    pub kv_known: bool,
}

/// Estimate the runtime memory of an SDT model from its metadata — never
/// from naive GGUF file-size heuristics.
///
/// - Joint mode: body weights use `body_bpw`.
/// - Elastic mode, `include_t2 = false`: base T1 only, using the derived
///   `t1_bpw()` (body_bpw / (1 + t2_ratio)).
/// - Elastic mode, `include_t2 = true`: base + T2 delta, `body_bpw`.
/// - Non-body tensors (embeddings / lm_head) always use `non_body_bpw`.
/// - KV cache is `ctx_tokens * kv_bytes_per_token` when the manifest
///   knows it; otherwise `kv_known` is false and KV is reported as 0.
pub fn estimate_sdt_memory_bytes(
    meta: &SdtMetadata,
    ctx_tokens: u32,
    include_t2: bool,
) -> SdtMemoryEstimate {
    use crate::quant::SdtMode;
    let body_bpw = match meta.mode {
        SdtMode::Joint => meta.body_bpw as f64,
        SdtMode::Elastic if include_t2 => meta.body_bpw as f64,
        SdtMode::Elastic => meta.t1_bpw() as f64,
    };
    let weights_bytes = meta.body_params_b * 1e9 * body_bpw / 8.0
        + meta.non_body_params_b() * 1e9 * meta.non_body_bpw as f64 / 8.0;
    let weights_mb = (weights_bytes / 1_048_576.0).round() as u64;
    let (kv_mb, kv_known) = match meta.kv_bytes_per_token {
        Some(per_token) => (
            ((u64::from(ctx_tokens) * per_token) as f64 / 1_048_576.0).round() as u64,
            true,
        ),
        None => (0, false),
    };
    SdtMemoryEstimate {
        weights_mb,
        kv_mb,
        total_mb: weights_mb + kv_mb,
        kv_known,
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModelSpec {
    pub model_id: String,
    pub hf_repo: String,
    pub family: String, // "moe" | "dense"
    pub architecture: String,
    pub total_params_b: f64,
    pub active_params_b: f64,
    pub context_length: u64,
    pub quants: Vec<String>,
    /// Catalog-verified files: quant tag, exact GGUF filename, measured
    /// file size in bytes. Empty for the PC-era entries below: their
    /// sizes are bits-per-weight estimates and their filenames/URLs are
    /// built by naming convention, never verified against a file list.
    pub measured_files: Vec<MeasuredFile>,
    /// Vision projector file (exact filename + measured size) when the
    /// catalog lists one. `None` for text-only entries and for every
    /// PC-era entry (no mmproj data in the registry).
    pub mmproj_filename: Option<String>,
    pub mmproj_size_bytes: Option<u64>,
    /// Catalog badges (`vision`, `fast`, `thinking`, …); empty for the
    /// PC-era entries, which carry no badge data.
    pub badges: Vec<String>,
    /// The catalog forces this model onto CPU (mobile QAT builds).
    pub force_cpu: bool,
    /// What the model is good for, verbatim from the catalog when the
    /// entry is catalog-verified; empty for the PC-era entries.
    pub description: String,
}

/// One catalog-verified file: the quant tag, the exact GGUF filename,
/// and the file size in bytes as published in the reference's mobile
/// catalog (`AtomicBot-ai/atomic-chat-conf`, `models/mobile.json`,
/// HEAD `b3830c6`, `updated_at` 2026-11-18). Measured, never estimated
/// from bits-per-weight.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MeasuredFile {
    pub quant: String,
    pub filename: String,
    pub size_bytes: u64,
}

/// Curated registry of well-known instruct models with public parameter
/// counts, PLUS the reference's published mobile catalog (curated
/// first). Two provenances, kept apart on purpose:
///
/// * **Measured** (16 entries): the Android `llama` entries of
///   `models/mobile.json` — exact filenames, measured file sizes,
///   mmproj files, badges, `force_cpu`. Parameter counts are NOT in
///   that catalog, so `total_params_b` / `active_params_b` are 0.0
///   ("unknown", never shown as a count) and `architecture` /
///   `context_length` are unknown too. The MTP draft entry
///   (`Qwen3.5-0.8B-MTP-GGUF`) is deliberately NOT here: draft weights
///   are not a standalone chat model.
/// * **Estimated** (11 entries): the PC-era specs — sizes derived from
///   quant bits-per-weight, filenames/URLs built as
///   `{model_id}-{quant}.gguf` under the repo's resolve path by naming
///   convention, no mmproj, no badges. `size_source` on the candidate
///   says which one a recommendation is, so an estimate is never
///   mistaken for a measurement.
pub fn model_registry() -> Vec<ModelSpec> {
    let mobile = |id: &str,
                  repo: &str,
                  filename: &str,
                  quant: &str,
                  size: u64,
                  description: &str,
                  mmproj: Option<(&str, u64)>,
                  badges: &[&str],
                  force_cpu: bool| ModelSpec {
        model_id: id.into(),
        hf_repo: repo.into(),
        family: "dense".into(),
        architecture: String::new(),
        total_params_b: 0.0,
        active_params_b: 0.0,
        context_length: 0,
        quants: vec![quant.into()],
        measured_files: vec![MeasuredFile {
            quant: quant.into(),
            filename: filename.into(),
            size_bytes: size,
        }],
        mmproj_filename: mmproj.map(|(f, _)| f.into()),
        mmproj_size_bytes: mmproj.map(|(_, s)| s),
        badges: badges.iter().map(|b| b.to_string()).collect(),
        force_cpu,
        description: description.into(),
    };
    let moe = |id: &str, repo: &str, arch: &str, total: f64, active: f64, ctx: u64| ModelSpec {
        model_id: id.into(),
        hf_repo: repo.into(),
        family: "moe".into(),
        architecture: arch.into(),
        total_params_b: total,
        active_params_b: active,
        context_length: ctx,
        quants: vec![
            "Q3_K_M".into(),
            "IQ4_XS".into(),
            "Q4_K_M".into(),
            "Q5_K_M".into(),
            "Q8_0".into(),
        ],
        measured_files: vec![],
        mmproj_filename: None,
        mmproj_size_bytes: None,
        badges: vec![],
        force_cpu: false,
        description: String::new(),
    };
    let dense = |id: &str, repo: &str, arch: &str, total: f64, ctx: u64| ModelSpec {
        model_id: id.into(),
        hf_repo: repo.into(),
        family: "dense".into(),
        architecture: arch.into(),
        total_params_b: total,
        active_params_b: total,
        context_length: ctx,
        quants: vec![
            "IQ4_XS".into(),
            "Q4_K_M".into(),
            "Q5_K_M".into(),
            "Q6_K".into(),
            "Q8_0".into(),
        ],
        measured_files: vec![],
        mmproj_filename: None,
        mmproj_size_bytes: None,
        badges: vec![],
        force_cpu: false,
        description: String::new(),
    };
    vec![
        // Measured mobile catalog first (curated first): Android
        // `llama` entries of `models/mobile.json`, in file order.
        mobile(
            "LFM2.5-VL-3B",
            "LiquidAI/LFM2.5-VL-3B-GGUF",
            "LFM2.5-VL-3B-Q4_0.gguf",
            "Q4_0",
            1593894112,
            "A lightweight vision-language model that reads screens, documents and the physical world",
            Some(("mmproj-LFM2.5-VL-3B-Q8_0.gguf", 583109120)),
            &["vision", "fast"],
            false,
        ),
        mobile(
            "LFM2.5-2.6B",
            "LiquidAI/LFM2.5-2.6B-GGUF",
            "LFM2.5-2.6B-Q4_K_M.gguf",
            "Q4_K_M",
            1674454848,
            "On-device agentic model: plans, calls tools, handles multi-step tasks on your phone.",
            None,
            &["thinking", "agentic"],
            false,
        ),
        mobile(
            "LFM 2.5 VL (1.6B)",
            "LiquidAI/LFM2.5-VL-1.6B-GGUF",
            "LFM2.5-VL-1.6B-Q4_0.gguf",
            "Q4_0",
            695752480,
            "An updated vision-language model with enhanced multilingual vision understanding.",
            Some(("mmproj-LFM2.5-VL-1.6b-Q8_0.gguf", 583109888)),
            &["vision"],
            false,
        ),
        mobile(
            "LFM 2.5 Thinking (1.2B)",
            "LiquidAI/LFM2.5-1.2B-Thinking-GGUF",
            "LFM2.5-1.2B-Thinking-Q4_K_M.gguf",
            "Q4_K_M",
            730895360,
            "A reasoning model optimized for math, programming, and complex problem-solving.",
            None,
            &["thinking"],
            false,
        ),
        mobile(
            "LFM 2 (700M)",
            "LiquidAI/LFM2-700M-GGUF",
            "LFM2-700M-Q4_K_M.gguf",
            "Q4_K_M",
            468624320,
            "Hybrid model for fast everyday chat and lightweight tasks. Onboarding default.",
            None,
            &["fast", "everyday"],
            false,
        ),
        mobile(
            "Gemma 4 E2B IT",
            "unsloth/gemma-4-E2B-it-GGUF",
            "gemma-4-E2B-it-Q4_K_M.gguf",
            "Q4_K_M",
            3106736256,
            "A smaller, faster Gemma 4. Same multimodal abilities — text, photos, audio.",
            Some(("mmproj-F16.gguf", 985654080)),
            &["vision", "fast", "thinking"],
            false,
        ),
        mobile(
            "Gemma 4 E4B IT (QAT)",
            "unsloth/gemma-4-E4B-it-qat-mobile-GGUF",
            "gemma-4-E4B-it-qat-UD-Q2_K_XL.gguf",
            "UD-Q2_K_XL",
            3219530176,
            "The most powerful on-device Gemma 4. Quantization-aware, mobile-tuned build with multimodal vision.",
            Some(("mmproj-F16.gguf", 990372672)),
            &["vision", "thinking"],
            true,
        ),
        mobile(
            "Gemma 4 E2B IT (QAT)",
            "unsloth/gemma-4-E2B-it-qat-mobile-GGUF",
            "gemma-4-E2B-it-qat-UD-Q2_K_XL.gguf",
            "UD-Q2_K_XL",
            2186184768,
            "A smaller, faster Gemma 4. Quantization-aware, mobile-tuned build with multimodal vision.",
            Some(("mmproj-F16.gguf", 985654080)),
            &["vision", "fast", "thinking"],
            true,
        ),
        mobile(
            "Gemma 3 (1B)",
            "ggml-org/gemma-3-1b-it-GGUF",
            "gemma-3-1b-it-Q4_K_M.gguf",
            "Q4_K_M",
            806058240,
            "A fast model with improved memory consumption. Optimized for basic dialogue tasks. Onboarding default.",
            None,
            &["fast", "everyday"],
            false,
        ),
        mobile(
            "Qwen 3.5 (4B)",
            "unsloth/Qwen3.5-4B-GGUF",
            "Qwen3.5-4B-Q4_K_M.gguf",
            "Q4_K_M",
            2740937888,
            "Powerful hybrid reasoning with vision. Best Qwen for demanding tasks.",
            Some(("mmproj-F16.gguf", 672423616)),
            &["thinking", "vision"],
            false,
        ),
        mobile(
            "Qwen 3.5 (2B)",
            "unsloth/Qwen3.5-2B-GGUF",
            "Qwen3.5-2B-Q4_K_M.gguf",
            "Q4_K_M",
            1280835840,
            "Lightweight model with strong vision and hybrid reasoning. Great for general-purpose conversation.",
            Some(("mmproj-F16.gguf", 668227264)),
            &["thinking", "vision"],
            false,
        ),
        mobile(
            "Qwen 3.5 (0.8B)",
            "unsloth/Qwen3.5-0.8B-GGUF",
            "Qwen3.5-0.8B-Q4_K_M.gguf",
            "Q4_K_M",
            532517120,
            "Small model with good vision and hybrid reasoning. Great for simple conversation and fast answers.",
            Some(("mmproj-F16.gguf", 204987232)),
            &["thinking", "vision"],
            false,
        ),
        mobile(
            "SmolLM 3 (3B)",
            "ggml-org/SmolLM3-3B-GGUF",
            "SmolLM3-Q4_K_M.gguf",
            "Q4_K_M",
            1915305312,
            "Great for complex reasoning, long conversations, and use in English, French, Spanish, German, Italian, and Portuguese.",
            None,
            &["thinking", "multilingual"],
            false,
        ),
        mobile(
            "Ternary Bonsai (8B)",
            "prism-ml/Ternary-Bonsai-8B-gguf",
            "Ternary-Bonsai-8B-Q2_0_g64.gguf",
            "Q2_0_g64",
            2310125920,
            "Ternary-weight 8B model. Compact 8B-class reasoning at a fraction of the memory.",
            None,
            &["efficient"],
            false,
        ),
        mobile(
            "Bonsai (8B)",
            "prism-ml/Bonsai-8B-gguf",
            "Bonsai-8B-Q1_0.gguf",
            "Q1_0",
            1158654496,
            "1-bit quantized 8B model. Extremely lightweight for an 8B-class network.",
            None,
            &["fast", "everyday"],
            false,
        ),
        mobile(
            "Bonsai (27B)",
            "prism-ml/Bonsai-27B-gguf",
            "Bonsai-27B-Q1_0.gguf",
            "Q1_0",
            3803452480,
            "1-bit quantized 27B model with vision. Full 27B-class reasoning in under 4 GB.",
            Some(("Bonsai-27B-mmproj-Q8_0.gguf", 629246880)),
            &["vision", "thinking", "efficient"],
            false,
        ),
        // Sparse MoE candidates (active params per token in brackets).
        moe(
            "OLMoE-1B-7B-0924-Instruct",
            "bartowski/OLMoE-1B-7B-0924-Instruct-GGUF",
            "olmoe",
            6.9,
            1.3,
            4096,
        ),
        moe(
            "Granite-3.1-3B-A800M-Instruct",
            "bartowski/granite-3.1-3b-a800m-instruct-GGUF",
            "granitemoe",
            3.3,
            0.8,
            131072,
        ),
        moe(
            "Qwen1.5-MoE-A2.7B-Chat",
            "bartowski/Qwen1.5-MoE-A2.7B-Chat-GGUF",
            "qwen2moe",
            14.3,
            2.7,
            8192,
        ),
        // Dense GPU-tier candidates.
        dense(
            "Qwen2.5-Coder-7B-Instruct",
            "bartowski/Qwen2.5-Coder-7B-Instruct-GGUF",
            "qwen2",
            7.6,
            32768,
        ),
        dense(
            "DeepSeek-R1-Distill-Qwen-7B",
            "bartowski/DeepSeek-R1-Distill-Qwen-7B-GGUF",
            "qwen2",
            7.6,
            131072,
        ),
        dense(
            "Llama-3.1-8B-Instruct",
            "unsloth/Llama-3.1-8B-Instruct-GGUF",
            "llama",
            8.0,
            131072,
        ),
        // Mid-size dense.
        dense(
            "Qwen2.5-Coder-3B-Instruct",
            "bartowski/Qwen2.5-Coder-3B-Instruct-GGUF",
            "qwen2",
            3.1,
            32768,
        ),
        dense(
            "Llama-3.2-3B-Instruct",
            "bartowski/Llama-3.2-3B-Instruct-GGUF",
            "llama",
            3.2,
            131072,
        ),
        // Compact edge candidates.
        dense(
            "Qwen2.5-Coder-1.5B-Instruct",
            "bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF",
            "qwen2",
            1.5,
            32768,
        ),
        dense(
            "DeepSeek-R1-Distill-Qwen-1.5B",
            "unsloth/DeepSeek-R1-Distill-Qwen-1.5B-GGUF",
            "qwen2",
            1.5,
            131072,
        ),
        dense(
            "SmolLM2-1.7B-Instruct",
            "bartowski/SmolLM2-1.7B-Instruct-GGUF",
            "llama",
            1.7,
            8192,
        ),
    ]
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Candidate {
    pub model_id: String,
    pub hf_repo: String,
    pub filename: String,
    pub quant: String,
    pub family: String,
    pub total_params_b: f64,
    pub active_params_b: f64,
    pub size_bytes: u64,
    pub download_url: String,
    pub est_ram_mb: u64,
    pub fit: String, // "vram" | "ram"
    pub ngl: u32,
    pub reasons: Vec<String>,
    pub est_speedup_vs_dense_7b: f64,
    /// "measured" when `size_bytes` is a catalog file size, "estimated"
    /// when it is derived from bits-per-weight. The phone UI shows this
    /// next to the size so an estimate is never mistaken for a
    /// measurement.
    pub size_source: String,
    /// Vision projector file for this model, when the catalog lists one.
    pub mmproj_filename: Option<String>,
    pub mmproj_size_bytes: Option<u64>,
    /// Catalog badges (`vision`, `fast`, `thinking`, …); empty for the
    /// PC-era entries, which carry no badge data.
    pub badges: Vec<String>,
    /// The catalog forces this model onto CPU (mobile QAT builds).
    pub force_cpu: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Recommendation {
    pub tier: String,
    pub rationale: String,
    pub candidates: Vec<Candidate>,
}

/// KV-cache + compute overhead estimate (MiB) for a context length.
pub fn runtime_overhead_mb(spec: &ModelSpec, ctx: u64) -> u64 {
    // Conservative: 2 bytes/elem f16 KV, ~32 layers scaled by size, plus
    // compute buffers. Deliberately generous so fits are safe.
    let layers = (spec.total_params_b * 4.0).clamp(16.0, 48.0);
    let kv_per_token = 2.0 * layers * 1024.0 * 2.0; // bytes, ~1024 kv dim
    let kv_mb = kv_per_token * ctx as f64 / (1024.0 * 1024.0);
    (kv_mb + 384.0) as u64
}

/// The single ordering for the top-12 candidate list — the one place
/// the ranking rule lives, so swapping it is one change in this function,
/// not a hunt through [`recommend()`].
///
/// Rule (user-approved 2026-12-08, "measured-first"): within the
/// comfortable-fit set, measured catalog entries rank ahead of PC-era
/// estimates — a file whose size was verified against a real file list
/// outranks a larger file whose size is only estimated from
/// bits-per-weight — and within each group the biggest file ranks first
/// (`size_bytes` descending, the approved biggest-first rule). Tight-fit
/// candidates (if any are ever admitted) follow the same source-then-size
/// order after comfortable; `wont_load` candidates sort last and never
/// belong in the list. Today [`recommend()`] admits only comfortable
/// candidates, so on 12/16 GiB phones the top 12 is the 12 biggest
/// measured entries, and a PC-era estimate — however large — ranks below
/// every measured entry (e.g. Qwen2.5-Coder-7B Q6_K, ~6.3 GB estimated,
/// sits below Bonsai 27B, 3.80 GB measured).
///
/// Ties in `size_bytes` keep registry order (stable sort).
///
/// Planned direction: Vibe Bench `vibe_quality_score` overall ranking —
/// once the user connects it, this function's key changes and nothing
/// else does. See ARCHITECTURE.md §2.2.
pub fn order_candidates(candidates: &mut [Candidate], profile: &HardwareProfile) {
    candidates.sort_by_key(|a| candidate_sort_key(a, profile));
}

/// Sort key for [`order_candidates`]: fit band first (comfortable 0,
/// tight 1, wont_load / unknown 2), then size source (measured 0,
/// estimated 1), then file size descending.
fn candidate_sort_key(
    c: &Candidate,
    profile: &HardwareProfile,
) -> (u8, u8, std::cmp::Reverse<u64>) {
    let fit_rank = match judge_memory_fit(c.size_bytes, profile) {
        Some(MemoryFit::Comfortable) => 0,
        Some(MemoryFit::Tight) => 1,
        // WontLoad (or unknown size) sorts last; recommend() never
        // admits it, so this arm is a guard, not a path.
        _ => 2,
    };
    let source_rank = if c.size_source == "measured" { 0 } else { 1 };
    (fit_rank, source_rank, std::cmp::Reverse(c.size_bytes))
}

pub fn recommend(hw: &HardwareReport) -> Recommendation {
    let Some(profile) = describe_hardware(hw) else {
        return Recommendation {
            tier: String::new(),
            rationale: "Hardware scan reported no total RAM, so no RAM tier \
                could be assigned and no model can be recommended."
                .into(),
            candidates: Vec::new(),
        };
    };
    let Some(tier) = profile.tier else {
        return Recommendation {
            tier: String::new(),
            rationale: format!(
                "Only {}MB total RAM (< ~3.5 GiB): below the lowest RAM tier, \
                so no model is recommended. A phone this small cannot hold a \
                useful model alongside the OS.",
                hw.ram_total_mb
            ),
            candidates: Vec::new(),
        };
    };
    // One ladder, one rule: a candidate is offered only when its file is a
    // comfortable fit against this phone's actual total RAM (at most half
    // the pool, so the KV cache and working buffers fit alongside it).
    // MoE at Q8_0 stays out: on a bandwidth-bound phone it buys nothing
    // over the leaner quants. Everything runs on the unified pool, so
    // `fit` is always "ram" and `ngl` is always 0 — there is no GPU
    // offload tier on a phone.
    let mut candidates = Vec::new();
    for spec in model_registry().iter() {
        for quant in &spec.quants {
            if spec.family == "moe" && quant == "Q8_0" {
                continue;
            }
            // Measured wins: the catalog's exact filename + file size.
            // Estimated falls back to bits-per-weight and the naming
            // convention `{model_id}-{quant}.gguf` — never verified
            // against a file list, and `size_source` says so.
            let measured = spec.measured_files.iter().find(|f| f.quant == *quant);
            let (size, size_source) = match measured {
                Some(f) => (f.size_bytes, "measured"),
                None => match estimate_size_bytes(spec.total_params_b, quant) {
                    Some(s) => (s, "estimated"),
                    None => continue,
                },
            };
            if judge_memory_fit(size, &profile) != Some(MemoryFit::Comfortable) {
                continue;
            }
            let size_mb = size / (1024 * 1024);
            let overhead = runtime_overhead_mb(spec, 4096);
            // No parameter counts in the mobile catalog: no speedup
            // claim either (0.0 = unknown, and the phone UI hides it).
            let speedup = if spec.active_params_b > 0.0 {
                (7.6 / spec.active_params_b).clamp(1.0, 3.0)
            } else {
                0.0
            };
            let filename = match measured {
                Some(f) => f.filename.clone(),
                None => format!("{}-{quant}.gguf", spec.model_id),
            };
            let reasons = if measured.is_some() {
                vec![
                    spec.description.clone(),
                    format!("{quant} file: {size_mb}MB (measured catalog size)"),
                    format!(
                        "{quant} footprint: {size_mb}MB weights + {overhead}MB KV/compute (estimated)"
                    ),
                ]
            } else {
                let family_note = if spec.family == "moe" {
                    format!(
                        "Sparse MoE: {:.1}B total weights fit in RAM, only {:.1}B active per token",
                        spec.total_params_b, spec.active_params_b
                    )
                } else {
                    format!(
                        "{:.1}B dense model at {quant} fits comfortably in {}MB total RAM",
                        spec.total_params_b, hw.ram_total_mb
                    )
                };
                vec![
                    family_note,
                    format!("{quant} footprint: {size_mb}MB weights + {overhead}MB KV/compute"),
                    format!("~{speedup:.1}x faster decode vs dense 7B on bandwidth-bound hardware"),
                ]
            };
            candidates.push(Candidate {
                filename: filename.clone(),
                download_url: format!(
                    "https://huggingface.co/{}/resolve/main/{filename}",
                    spec.hf_repo
                ),
                est_ram_mb: size_mb + overhead,
                fit: "ram".into(),
                ngl: 0,
                reasons,
                est_speedup_vs_dense_7b: speedup,
                size_source: size_source.into(),
                mmproj_filename: spec.mmproj_filename.clone(),
                mmproj_size_bytes: spec.mmproj_size_bytes,
                badges: spec.badges.clone(),
                force_cpu: spec.force_cpu,
                model_id: spec.model_id.clone(),
                hf_repo: spec.hf_repo.clone(),
                quant: quant.clone(),
                family: spec.family.clone(),
                total_params_b: spec.total_params_b,
                active_params_b: spec.active_params_b,
                size_bytes: size,
            });
        }
    }
    // Measured-first (see order_candidates): measured entries on top,
    // biggest first within each source group, tight fits after (none
    // admitted today), never wont_load. Then the top 12.
    order_candidates(&mut candidates, &profile);
    candidates.truncate(12);
    Recommendation {
        tier: tier.id().into(),
        rationale: format!(
            "RAM tier {} ({}MB total, {}MB free, unified memory — no VRAM pool): \
            models up to ~{} GiB load comfortably (at most half of total RAM). \
            The load-time guard can still refuse a model when free RAM drops \
            below its size + 512 MB.",
            tier.id(),
            hw.ram_total_mb,
            hw.ram_free_mb,
            tier.max_model_mib() / 1024
        ),
        candidates,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::hardware::{GpuInfo, PortableInfo};

    fn hw(ram_total: u64, ram_free: u64, gpus: Vec<GpuInfo>, backend: &str) -> HardwareReport {
        HardwareReport {
            os: "linux".into(),
            arch: "x86_64".into(),
            cpu_model: "test".into(),
            cpu_cores: 8,
            cpu_flags: vec!["avx2".into()],
            ram_total_mb: ram_total,
            ram_free_mb: ram_free,
            gpus,
            preferred_backend: backend.into(),
            tier: String::new(),
            portable: PortableInfo {
                available: false,
                root: None,
            },
        }
    }

    fn gpu(vram: u64, backend: &str) -> GpuInfo {
        GpuInfo {
            name: "Test GPU".into(),
            vendor: "amd".into(),
            vram_mb: Some(vram),
            backend: backend.into(),
        }
    }

    #[test]
    fn ladder_boundaries() {
        // (total RAM in MiB, expected tier). Every edge is probed just
        // below / at / just above: edges are exclusive upper bounds, so
        // the value AT the edge already belongs to the next rung.
        let cases: &[(u64, Option<Tier>)] = &[
            (0, None),
            (1000, None),
            (3583, None),             // just below the ~3.5 GiB floor
            (3584, Some(Tier::Ram4)), // at the floor
            (4000, Some(Tier::Ram4)),
            (4607, Some(Tier::Ram4)), // just below 4.5 GiB
            (4608, Some(Tier::Ram6)), // at 4.5 GiB
            (6000, Some(Tier::Ram6)),
            (6655, Some(Tier::Ram6)), // just below 6.5 GiB
            (6656, Some(Tier::Ram8)), // at 6.5 GiB
            (8192, Some(Tier::Ram8)),
            (8703, Some(Tier::Ram8)),  // just below 8.5 GiB
            (8704, Some(Tier::Ram12)), // at 8.5 GiB
            (12288, Some(Tier::Ram12)),
            (12799, Some(Tier::Ram12)), // just below 12.5 GiB
            (12800, Some(Tier::Ram16)), // at 12.5 GiB
            (16384, Some(Tier::Ram16)),
            (16895, Some(Tier::Ram16)),     // just below 16.5 GiB
            (16896, Some(Tier::Ram16Plus)), // at 16.5 GiB
            (32768, Some(Tier::Ram16Plus)),
        ];
        for (total, want) in cases {
            let report = hw(*total, total / 2, vec![], "cpu");
            assert_eq!(classify_tier(&report), *want, "total {total} MiB");
        }
    }

    #[test]
    fn tier_model_caps() {
        assert_eq!(Tier::Ram4.max_model_mib(), 2048);
        assert_eq!(Tier::Ram6.max_model_mib(), 3072);
        assert_eq!(Tier::Ram8.max_model_mib(), 4096);
        assert_eq!(Tier::Ram12.max_model_mib(), 6144);
        assert_eq!(Tier::Ram16.max_model_mib(), 8192);
        // ram_16_plus offers the same as ram_16.
        assert_eq!(Tier::Ram16Plus.max_model_mib(), 8192);
        assert_eq!(Tier::Ram8.max_model_bytes(), 4 * 1024 * 1024 * 1024);
        assert_eq!(
            Tier::all(),
            [
                Tier::Ram4,
                Tier::Ram6,
                Tier::Ram8,
                Tier::Ram12,
                Tier::Ram16,
                Tier::Ram16Plus,
            ]
        );
        assert_eq!(Tier::Ram12.id(), "ram_12");
    }

    fn profile_for(budget_mib: u64) -> HardwareProfile {
        HardwareProfile {
            tier: None,
            memory_kind: MemoryKind::Unified,
            budget_mib,
            system_ram_mib: budget_mib,
            vram_mib: 0,
            hard_ceiling: true,
        }
    }

    #[test]
    fn judge_memory_fit_band_edges() {
        // 10 GiB budget: 0.5 -> 5120 MiB exactly, 0.85 -> 8704 MiB exactly.
        let profile = profile_for(10240);
        let mib = |m: u64| m * 1024 * 1024;
        assert_eq!(
            judge_memory_fit(mib(5120), &profile),
            Some(MemoryFit::Comfortable),
            "ratio exactly 0.5 is comfortable"
        );
        assert_eq!(
            judge_memory_fit(mib(5121), &profile),
            Some(MemoryFit::Tight),
            "just above 0.5 is tight"
        );
        assert_eq!(
            judge_memory_fit(mib(8704), &profile),
            Some(MemoryFit::Tight),
            "ratio exactly 0.85 is tight"
        );
        assert_eq!(
            judge_memory_fit(mib(8705), &profile),
            Some(MemoryFit::WontLoad),
            "just above 0.85 will not load (hard ceiling)"
        );
        assert_eq!(judge_memory_fit(0, &profile), None);
        assert_eq!(judge_memory_fit(mib(100), &profile_for(0)), None);
    }

    #[test]
    fn step_down_tier_walks_to_ram_4() {
        assert_eq!(step_down_tier(Tier::Ram16Plus), Some(Tier::Ram16));
        assert_eq!(step_down_tier(Tier::Ram16), Some(Tier::Ram12));
        assert_eq!(step_down_tier(Tier::Ram12), Some(Tier::Ram8));
        assert_eq!(step_down_tier(Tier::Ram8), Some(Tier::Ram6));
        assert_eq!(step_down_tier(Tier::Ram6), Some(Tier::Ram4));
        assert_eq!(step_down_tier(Tier::Ram4), None);
    }

    #[test]
    fn describe_hardware_is_unified_only() {
        let report = hw(12288, 7000, vec![gpu(8192, "vulkan")], "vulkan");
        let profile = describe_hardware(&report).expect("12 GiB phone has a profile");
        assert_eq!(profile.tier, Some(Tier::Ram12));
        assert_eq!(profile.memory_kind, MemoryKind::Unified);
        assert_eq!(profile.memory_kind.id(), "unified");
        assert_eq!(profile.vram_mib, 0, "phones have no VRAM pool");
        assert!(profile.hard_ceiling, "Android overshoot is an LMKD kill");
        assert_eq!(profile.budget_mib, 12288);
        assert_eq!(profile.system_ram_mib, 12288);
        // Unknown RAM -> no profile at all, not a guessed tier.
        assert_eq!(describe_hardware(&hw(0, 0, vec![], "cpu")), None);
        // The provisional load ceiling: 0.85 of the pool.
        assert_eq!(
            memory_ceiling_bytes(&profile),
            12288 * 1024 * 1024 * 85 / 100
        );
    }

    #[test]
    fn registry_is_measured_mobile_first_then_estimated_pc_era() {
        // 16 measured mobile-catalog entries (curated first), then the
        // 11 PC-era specs. The MTP draft is not a standalone chat model
        // and has no registry entry.
        let registry = model_registry();
        assert_eq!(registry.len(), 27);
        let (measured, estimated): (Vec<_>, Vec<_>) =
            registry.iter().partition(|s| !s.measured_files.is_empty());
        assert_eq!(measured.len(), 16);
        assert_eq!(estimated.len(), 11);
        assert!(
            registry.iter().all(|s| !s.model_id.contains("MTP")),
            "the MTP draft must not be offered as a chat model"
        );
        // Every measured entry: one quant, one measured file, exact
        // filename, measured size, a description from the catalog, and
        // unknown (0.0) parameter counts — the catalog carries none.
        for spec in &measured {
            assert_eq!(spec.quants.len(), 1);
            assert_eq!(spec.measured_files.len(), 1);
            let file = &spec.measured_files[0];
            assert_eq!(file.quant, spec.quants[0]);
            assert!(file.filename.ends_with(".gguf"));
            assert!(file.size_bytes > 0);
            assert!(!spec.description.is_empty());
            assert_eq!(spec.total_params_b, 0.0);
            assert_eq!(spec.active_params_b, 0.0);
        }
        // Spot-checks against models/mobile.json (HEAD b3830c6): exact
        // filenames, sizes, mmproj, badges, forceCpu.
        let bonsai27 = registry
            .iter()
            .find(|s| s.model_id == "Bonsai (27B)")
            .expect("Bonsai 27B is in the mobile catalog");
        assert_eq!(bonsai27.measured_files[0].size_bytes, 3803452480);
        assert_eq!(
            bonsai27.mmproj_filename.as_deref(),
            Some("Bonsai-27B-mmproj-Q8_0.gguf")
        );
        assert_eq!(bonsai27.mmproj_size_bytes, Some(629246880));
        assert!(bonsai27.badges.contains(&"vision".to_string()));
        assert!(!bonsai27.force_cpu);
        let qat = registry
            .iter()
            .find(|s| s.model_id == "Gemma 4 E4B IT (QAT)")
            .expect("Gemma 4 E4B QAT is in the mobile catalog");
        assert_eq!(qat.measured_files[0].size_bytes, 3219530176);
        assert_eq!(qat.measured_files[0].quant, "UD-Q2_K_XL");
        assert!(qat.force_cpu, "QAT mobile builds are CPU-forced");
        let lfm700 = registry
            .iter()
            .find(|s| s.model_id == "LFM 2 (700M)")
            .expect("LFM 2 700M is in the mobile catalog");
        assert_eq!(lfm700.measured_files[0].size_bytes, 468624320);
        assert_eq!(lfm700.mmproj_filename, None);
        // Every PC-era entry is estimated-only: no measured file, no
        // mmproj, no badges, no description — and its candidates say so.
        for spec in &estimated {
            assert!(spec.measured_files.is_empty());
            assert_eq!(spec.mmproj_filename, None);
            assert!(spec.badges.is_empty());
            assert!(spec.description.is_empty());
            assert!(spec.total_params_b > 0.0);
        }
    }

    #[test]
    fn eight_gib_top_12_includes_measured_entries() {
        // 8 GiB phone: all 16 measured entries fit comfortably (≤ 4 GiB),
        // so under the measured-first rule the top 12 is the 12 biggest
        // measured entries — no PC-era estimate makes the list, however
        // large it is.
        let report = hw(8192, 5000, vec![], "cpu");
        let rec = recommend(&report);
        assert_eq!(rec.tier, "ram_8");
        assert_eq!(rec.candidates.len(), 12);
        assert!(
            rec.candidates.iter().all(|c| c.size_source == "measured"),
            "the 8 GiB top 12 is all-measured under the measured-first rule"
        );
        assert!(
            rec.candidates
                .windows(2)
                .all(|w| w[0].size_bytes >= w[1].size_bytes),
            "measured-first: biggest measured first, non-increasing in size"
        );
        let bonsai = rec
            .candidates
            .iter()
            .find(|c| c.model_id == "Bonsai (27B)")
            .expect("Bonsai 27B (3.80 GB measured) makes the 8 GiB top 12");
        assert_eq!(bonsai.size_source, "measured");
        assert_eq!(bonsai.size_bytes, 3803452480);
        assert_eq!(
            bonsai.mmproj_filename.as_deref(),
            Some("Bonsai-27B-mmproj-Q8_0.gguf")
        );
        assert_eq!(bonsai.mmproj_size_bytes, Some(629246880));
        assert!(bonsai.badges.contains(&"vision".to_string()));
        assert!(!bonsai.force_cpu);
        assert_eq!(bonsai.total_params_b, 0.0, "params unknown, not 0.0B");
        assert_eq!(bonsai.est_speedup_vs_dense_7b, 0.0, "no speedup claim");
        assert!(
            bonsai.reasons[0].contains("1-bit quantized 27B"),
            "first reason is the catalog description"
        );
        let qat = rec
            .candidates
            .iter()
            .find(|c| c.model_id == "Gemma 4 E4B IT (QAT)")
            .expect("Gemma 4 E4B QAT makes the 8 GiB top 12");
        assert_eq!(qat.size_source, "measured");
        assert!(qat.force_cpu);
        // PC-era estimates are crowded OUT of the top 12 by measured
        // entries, even when the estimate is bigger: Qwen2.5-Coder-7B
        // IQ4_XS (~4.04 GB estimated) is a comfortable fit on 8 GiB and
        // bigger than 11 of the 12 measured entries, but ranks below
        // every one of them.
        let profile = describe_hardware(&report).unwrap();
        let iq4_7b = estimate_size_bytes(7.6, "IQ4_XS").unwrap();
        assert_eq!(
            judge_memory_fit(iq4_7b, &profile),
            Some(MemoryFit::Comfortable)
        );
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id == "Qwen2.5-Coder-7B-Instruct" && c.quant == "IQ4_XS"),
            "7B IQ4_XS fits but ranks below all measured entries"
        );
        // The cut falls after the 12th-biggest measured entry: Gemma 3
        // (1B), 806,058,240 bytes — the four smaller measured entries
        // (LFM 2.5 Thinking, LFM 2.5 VL 1.6B, Qwen 3.5 0.8B, LFM 2 700M)
        // sit below it.
        assert_eq!(rec.candidates[11].model_id, "Gemma 3 (1B)");
        assert_eq!(rec.candidates[11].size_bytes, 806058240);
    }

    #[test]
    fn nothing_phone_2a_gets_ram_12() {
        // Nothing Phone 2a: 12GB LPDDR5, no discrete GPU, CPU NEON.
        let report = hw(12288, 7000, vec![], "cpu");
        assert_eq!(classify_tier(&report), Some(Tier::Ram12));
        let rec = recommend(&report);
        assert_eq!(rec.tier, "ram_12");
        // Every candidate is a comfortable fit: at most half of total RAM.
        assert!(!rec.candidates.is_empty());
        assert!(
            rec.candidates
                .iter()
                .all(|c| c.size_bytes <= 6144 * 1024 * 1024)
        );
        assert!(rec.candidates.iter().all(|c| c.fit == "ram" && c.ngl == 0));
        // Measured-first: the biggest measured entry sits on top
        // (Bonsai 27B, 3.80 GB measured), the top 12 is all-measured and
        // non-increasing in size — the ordering is the whole point of
        // the top-12.
        assert_eq!(rec.candidates.len(), 12);
        assert_eq!(rec.candidates[0].model_id, "Bonsai (27B)");
        assert_eq!(rec.candidates[0].quant, "Q1_0");
        assert_eq!(rec.candidates[0].size_source, "measured");
        assert_eq!(rec.candidates[0].size_bytes, 3803452480);
        assert!(
            rec.candidates
                .windows(2)
                .all(|w| w[0].size_bytes >= w[1].size_bytes)
        );
        assert!(
            rec.candidates.iter().all(|c| c.size_source == "measured"),
            "the 12 GiB top 12 is all-measured under the measured-first rule"
        );
        // The size inversion, pinned: Qwen2.5-Coder-7B Q6_K (~6.3 GB
        // estimated) is a comfortable fit and bigger than every measured
        // entry, yet ranks below all of them and misses the top 12.
        let profile = describe_hardware(&report).unwrap();
        let q6_7b = estimate_size_bytes(7.6, "Q6_K").unwrap();
        assert_eq!(
            judge_memory_fit(q6_7b, &profile),
            Some(MemoryFit::Comfortable)
        );
        assert!(
            q6_7b > 3803452480,
            "the Q6_K estimate is bigger than Bonsai 27B measured"
        );
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id == "Qwen2.5-Coder-7B-Instruct" && c.quant == "Q6_K"),
            "7B Q6_K fits and is bigger, but ranks below every measured entry"
        );
        // The crowding-out now runs against estimates, not small models:
        // Granite-3.1-3B still qualifies as a comfortable fit at unit
        // level, but its biggest file (~2.35 GB estimated) no longer
        // makes the truncated list — measured entries fill it.
        let granite_q5 = estimate_size_bytes(3.3, "Q5_K_M").unwrap();
        assert_eq!(
            judge_memory_fit(granite_q5, &profile),
            Some(MemoryFit::Comfortable)
        );
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id.contains("Granite")),
            "Granite fits but is crowded out of the top-12 by measured entries"
        );
        assert!(
            !rec.candidates.iter().any(|c| c.model_id.contains("OLMoE")),
            "OLMoE fits but is crowded out of the top-12 by measured entries"
        );
        // Bonsai 27B (3.80 GB measured) is a comfortable fit and sits on
        // top of the list — the measured-first rule surfaces it, where
        // the old biggest-first rule crowded it out.
        let bonsai_size = model_registry()
            .iter()
            .find(|s| s.model_id == "Bonsai (27B)")
            .map(|s| s.measured_files[0].size_bytes)
            .expect("Bonsai 27B is in the registry");
        assert_eq!(
            judge_memory_fit(bonsai_size, &profile),
            Some(MemoryFit::Comfortable)
        );
        assert_eq!(
            rec.candidates
                .iter()
                .position(|c| c.model_id == "Bonsai (27B)"),
            Some(0),
            "Bonsai 27B tops the 12 GiB list"
        );
    }

    #[test]
    fn vram_is_ignored_on_phones() {
        // Same 16 GiB phone with and without an 8 GiB Vulkan GPU: the
        // tier is identical — there is no VRAM ladder on a phone.
        let with_gpu = hw(16384, 12000, vec![gpu(8192, "vulkan")], "vulkan");
        let without_gpu = hw(16384, 12000, vec![], "cpu");
        assert_eq!(classify_tier(&with_gpu), Some(Tier::Ram16));
        assert_eq!(classify_tier(&without_gpu), Some(Tier::Ram16));
        let rec = recommend(&with_gpu);
        assert_eq!(rec.tier, "ram_16");
        assert!(rec.candidates.iter().all(|c| c.fit == "ram" && c.ngl == 0));
        // Measured-first: the list is the 12 biggest measured entries,
        // non-increasing in size, with Bonsai 27B (3.80 GB measured) on
        // top — the largest comfortable PC-era estimate (Llama-3.1-8B
        // Q8_0, ~8.5 GB) now ranks below every measured entry.
        assert_eq!(rec.candidates.len(), 12);
        assert_eq!(rec.candidates[0].model_id, "Bonsai (27B)");
        assert_eq!(rec.candidates[0].quant, "Q1_0");
        assert_eq!(rec.candidates[0].size_source, "measured");
        assert!(
            rec.candidates
                .windows(2)
                .all(|w| w[0].size_bytes >= w[1].size_bytes)
        );
        assert!(
            rec.candidates.iter().all(|c| c.size_source == "measured"),
            "the 16 GiB top 12 is all-measured under the measured-first rule"
        );
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id == "Llama-3.1-8B-Instruct" && c.quant == "Q8_0"),
            "8B Q8_0 is comfortable and the biggest estimate, but ranks below all measured entries"
        );
        // Qwen2.5-Coder-7B Q4_K_M (~4.6GB) is a comfortable fit on 16 GiB
        // even though it still does not make this phone's top 12: the
        // measured entries rank ahead of it, so the truncation still
        // applies — measured-first surfaces verified files, not every
        // 7B quant.
        let profile = describe_hardware(&with_gpu).unwrap();
        let q4_7b = estimate_size_bytes(7.6, "Q4_K_M").unwrap();
        assert_eq!(
            judge_memory_fit(q4_7b, &profile),
            Some(MemoryFit::Comfortable)
        );
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id == "Qwen2.5-Coder-7B-Instruct" && c.quant == "Q4_K_M"),
            "7B Q4_K_M is comfortable but below all measured entries on 16 GiB — still truncated"
        );
        assert!(
            rec.candidates
                .iter()
                .all(|c| c.size_bytes <= 8192 * 1024 * 1024)
        );
    }

    fn candidate(size_bytes: u64) -> Candidate {
        candidate_src(size_bytes, "estimated")
    }

    fn candidate_src(size_bytes: u64, size_source: &str) -> Candidate {
        Candidate {
            model_id: format!("m-{size_bytes}-{size_source}"),
            hf_repo: "test/repo".into(),
            filename: format!("m-{size_bytes}.gguf"),
            quant: "Q4_K_M".into(),
            family: "dense".into(),
            total_params_b: 1.0,
            active_params_b: 1.0,
            size_bytes,
            download_url: "https://huggingface.co/test/repo/resolve/main/m.gguf".into(),
            est_ram_mb: size_bytes / (1024 * 1024),
            fit: "ram".into(),
            ngl: 0,
            reasons: vec![],
            est_speedup_vs_dense_7b: 1.0,
            size_source: size_source.into(),
            mmproj_filename: None,
            mmproj_size_bytes: None,
            badges: vec![],
            force_cpu: false,
        }
    }

    #[test]
    fn order_candidates_is_measured_first_within_fit_band() {
        // 10 GiB budget: comfortable ≤ 5120 MiB, tight ≤ 8704 MiB.
        let profile = profile_for(10240);
        let mib = |m: u64| m * 1024 * 1024;
        let mut list = vec![
            candidate(mib(5000)), // comfortable, estimated, biggest estimated
            candidate_src(mib(1000), "measured"), // comfortable, measured, small
            candidate_src(mib(9000), "measured"), // wont_load measured — sorts last
            candidate(mib(6000)), // tight, estimated, bigger
            candidate_src(mib(5000), "measured"), // comfortable, measured, biggest
            candidate_src(mib(5500), "measured"), // tight, measured, smaller
        ];
        order_candidates(&mut list, &profile);
        assert_eq!(
            list.iter()
                .map(|c| (c.size_bytes, c.size_source.as_str()))
                .collect::<Vec<_>>(),
            vec![
                (mib(5000), "measured"),
                (mib(1000), "measured"),
                (mib(5000), "estimated"),
                (mib(5500), "measured"),
                (mib(6000), "estimated"),
                (mib(9000), "measured"),
            ],
            "comfortable measured first (biggest first), then comfortable estimated, then tight measured, then tight estimated, wont_load last whatever its source"
        );
    }

    #[test]
    fn seven_b_q4_does_not_fit_on_8_gib() {
        // 8 GiB phone: comfortable cap is ~4 GiB, so 7B Q4_K_M (~4.6 GB)
        // does not fit and must not surface — while the leaner 7B
        // IQ4_XS (~4.0 GB) is a comfortable fit at unit level, but under
        // the measured-first rule it is crowded out of the top 12 by
        // measured entries.
        let report = hw(8192, 5000, vec![], "cpu");
        assert_eq!(classify_tier(&report), Some(Tier::Ram8));
        let rec = recommend(&report);
        assert_eq!(rec.tier, "ram_8");
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id == "Qwen2.5-Coder-7B-Instruct" && c.quant == "Q4_K_M"),
            "7B Q4_K_M is past the comfortable cap on 8 GiB"
        );
        let profile = describe_hardware(&report).unwrap();
        let iq4_7b = estimate_size_bytes(7.6, "IQ4_XS").unwrap();
        assert_eq!(
            judge_memory_fit(iq4_7b, &profile),
            Some(MemoryFit::Comfortable)
        );
        assert!(
            !rec.candidates
                .iter()
                .any(|c| c.model_id == "Qwen2.5-Coder-7B-Instruct" && c.quant == "IQ4_XS"),
            "7B IQ4_XS fits comfortably but ranks below all measured entries"
        );
        assert!(
            rec.candidates
                .iter()
                .all(|c| c.size_bytes <= 4096 * 1024 * 1024)
        );
    }

    #[test]
    fn small_vram_gpu_does_not_change_tier() {
        let report = hw(16384, 10000, vec![gpu(4096, "vulkan")], "vulkan");
        assert_eq!(classify_tier(&report), Some(Tier::Ram16));
    }

    #[test]
    fn low_ram_phone_gets_ram_4() {
        let report = hw(4096, 2000, vec![], "cpu");
        assert_eq!(classify_tier(&report), Some(Tier::Ram4));
        let rec = recommend(&report);
        assert_eq!(rec.tier, "ram_4");
        // Comfortable on 4 GiB means at most a ~2 GiB file.
        assert!(!rec.candidates.is_empty());
        assert!(
            rec.candidates
                .iter()
                .all(|c| c.size_bytes <= 2048 * 1024 * 1024)
        );
        assert!(rec.candidates.iter().all(|c| c.fit == "ram" && c.ngl == 0));
    }

    #[test]
    fn below_floor_gets_no_recommendation() {
        let report = hw(3072, 1500, vec![], "cpu");
        assert_eq!(classify_tier(&report), None);
        let rec = recommend(&report);
        assert_eq!(rec.tier, "");
        assert!(rec.candidates.is_empty());
        assert!(rec.rationale.contains("3.5 GiB"));
    }

    #[test]
    fn size_estimates_plausible() {
        let q4 = estimate_size_bytes(7.6, "Q4_K_M").unwrap();
        assert!(
            (4_400_000_000..5_000_000_000).contains(&q4),
            "7B Q4_K_M ~4.6GB, got {q4}"
        );
        let q8 = estimate_size_bytes(7.6, "Q8_0").unwrap();
        assert!(q8 > q4);
        assert!(estimate_size_bytes(1.5, "NOT_A_QUANT").is_none());
        // BitNet b1.58 ternary: a 2B model at TQ1_0 is ~0.42 GB of
        // weights (2.0e9 * 1.6875 / 8), far below the same model at Q4.
        let tq1 = estimate_size_bytes(2.0, "TQ1_0").unwrap();
        assert!(
            (400_000_000..450_000_000).contains(&tq1),
            "2B TQ1_0 ~0.42GB, got {tq1}"
        );
        let tq2 = estimate_size_bytes(2.0, "TQ2_0").unwrap();
        assert!(tq2 > tq1);
        assert_eq!(bits_per_weight("IQ1_S"), Some(1.56));
        assert_eq!(bits_per_weight("IQ1_M"), Some(1.75));
    }

    #[test]
    fn download_urls_are_hf() {
        let report = hw(16384, 10000, vec![], "cpu");
        for c in recommend(&report).candidates {
            assert!(c.download_url.starts_with("https://huggingface.co/"));
            assert!(c.filename.ends_with(".gguf"));
        }
    }

    fn sdt_meta(mode: crate::quant::SdtMode) -> SdtMetadata {
        SdtMetadata {
            spec_version: 1,
            group_size: 128,
            granularity: crate::quant::SdtGranularity::Row,
            mode,
            t2_ratio: 0.5,
            body_bpw: 2.6,
            total_bpw: 2.9,
            non_body_bpw: 8.0,
            act_quant: crate::quant::ActQuant::Int8PerToken,
            has_row_bias: false,
            elastic_delta_path: None,
            total_params_b: 2.0,
            body_params_b: 1.8,
            context_length: 32768,
            kv_bytes_per_token: Some(1024),
        }
    }

    #[test]
    fn sdt_memory_joint_vs_elastic() {
        // 2.0B total, 1.8B body at 2.6 bpw + 0.2B non-body at 8.0:
        // weights = 1.8e9*2.6/8 + 0.2e9*8/8 = 785,000,000 bytes
        // = 748.6 MiB -> 749 MiB. KV at ctx 2048 * 1024 B/token = 2 MiB.
        let joint = estimate_sdt_memory_bytes(&sdt_meta(crate::quant::SdtMode::Joint), 2048, false);
        assert_eq!(joint.weights_mb, 749);
        assert_eq!(joint.kv_mb, 2);
        assert_eq!(joint.total_mb, 751);
        assert!(joint.kv_known);

        // Elastic base-only: T1-only body = 2.6/1.5 = 1.733 bpw ->
        // 1.8e9*1.733/8 = 390,000,000 B + 200,000,000 B = 590,000,000 B
        // = 562.7 MiB -> 563 MiB.
        let base =
            estimate_sdt_memory_bytes(&sdt_meta(crate::quant::SdtMode::Elastic), 2048, false);
        assert_eq!(base.weights_mb, 563);
        // Elastic base + T2 delta == Joint.
        let full = estimate_sdt_memory_bytes(&sdt_meta(crate::quant::SdtMode::Elastic), 2048, true);
        assert_eq!(full.weights_mb, 749);
        assert!(base.weights_mb < full.weights_mb);
    }

    #[test]
    fn sdt_memory_unknown_kv_is_flagged() {
        let mut meta = sdt_meta(crate::quant::SdtMode::Joint);
        meta.kv_bytes_per_token = None;
        let est = estimate_sdt_memory_bytes(&meta, 32768, false);
        assert_eq!(est.kv_mb, 0);
        assert!(
            !est.kv_known,
            "unknown KV must be flagged, not zeroed silently"
        );
    }
}
