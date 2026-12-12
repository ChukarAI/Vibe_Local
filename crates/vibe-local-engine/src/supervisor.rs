//! Inference engine supervisor: manages a `llama-server` child process with
//! backend selection (Vulkan / CUDA / CPU), falls back to the deterministic
//! built-in micro-eval engine when the binary is absent, enforces the idle
//! auto-unload timer (default 300s) and the thermal governor. All commands
//! flow through a bounded channel (capacity 16).

use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{RecvTimeoutError, SyncSender, sync_channel};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};

use vibe_local_core::util;
use vibe_local_sampling::{default_parameters, with_recommended_sampling};
use vibe_local_types::{
    ChatCompletionMessage, ChatCompletionMessageContent, ChatCompletionMessageContentPart,
    ChatCompletionRole,
};

use crate::backend::BackendKind;
use crate::microeval::{MicroEval, strip_think, think_tokens, tokenize, truncate_to_tokens};
use crate::thermal::{ThermalGovernor, ThermalState};
use crate::vibebench::{self, ProbeOutcome, VibeBenchResult};

pub const DEFAULT_IDLE_SECS: u64 = 300;
pub const DEFAULT_INTERNAL_PORT: u16 = 20130;
const COMMAND_CHANNEL_CAPACITY: usize = 16;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LoadRequest {
    pub path: String,
    #[serde(default = "default_backend")]
    pub backend: String,
    #[serde(default = "default_ngl")]
    pub ngl: u32,
    /// 0 = auto-size from the GGUF RAM estimates against live VRAM/RAM,
    /// preserving a 512MB safety margin.
    #[serde(default)]
    pub ctx: u32,
    /// Small draft GGUF for native speculative decoding (`--model-draft`).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub draft_model_path: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub draft_ngl: Option<i32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub draft_max: Option<u32>,
    /// Multimodal projector GGUF for vision models (`--mmproj`). Validated
    /// like the draft model: the file must exist and carry a GGUF header.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub mmproj_path: Option<String>,
    /// Load the model in embedding mode (`--embedding`): llama-server then
    /// serves `POST /v1/embeddings` with real model embeddings. The builtin
    /// fallback serves deterministic hash embeddings either way (labeled
    /// `builtin-microeval`), so this flag is a no-op without llama-server.
    #[serde(default, skip_serializing_if = "is_false")]
    pub embedding: bool,
    /// Pooling for embedding loads (`--pooling`): "mean" | "cls" | "last".
    /// None = the model's own pooling (llama-server default). Set only by
    /// the embedding activation (`crate::embedding::load_request`); chat
    /// loads never set it.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub pooling: Option<String>,
    /// Which runtime serves this model. `None` (default) = auto-route
    /// from the GGUF (BitNet models to bitnet.cpp, everything else to
    /// llama.cpp — see `crate::bitnet::route_backend`). An explicit
    /// `Bitnet`/`Llama` forces that engine; other kinds are rejected
    /// honestly until their execution is wired.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub backend_kind: Option<BackendKind>,
    /// Prompt batch size (`--batch-size`, 1..=4096). None = llama-server
    /// default. A larger batch uses more memory but speeds up prompt
    /// processing.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub n_batch: Option<u32>,
    /// Physical (micro) batch size (`--ubatch-size`, 1..=4096). Must not
    /// exceed `n_batch` when both are set. None = llama-server default.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub n_ubatch: Option<u32>,
    /// CPU threads for prompt processing (`--threads`, 1..=256).
    /// None = llama-server default (all cores).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub n_threads: Option<u32>,
    /// Lock the model in RAM (`--mlock`). None = llama-server default
    /// (off). Locking can fail on memory-constrained devices; the load
    /// then fails honestly instead of silently paging.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub use_mlock: Option<bool>,
    /// Memory-map the model file (`--no-mmap` when false). None =
    /// llama-server default (mmap on). Disabling mmap loads slower but
    /// avoids mmap failures on some filesystems.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub use_mmap: Option<bool>,
    /// Flash attention (`--flash-attn`): "auto" | "on" | "off".
    /// None = llama-server default.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub flash_attn: Option<String>,
    /// KV cache quantization (`--cache-type-k` / `--cache-type-v`).
    /// None = llama-server default (f16).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub cache_type_k: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub cache_type_v: Option<String>,
    /// Snapdragon Hexagon NPU use (Settings toggle). None/true = use
    /// the NPU when detected and the quant is supported; false =
    /// always CPU. No Hexagon detected = CPU either way, unchanged.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub use_npu: Option<bool>,
}

/// Cache types llama.cpp accepts for `--cache-type-k` / `--cache-type-v`.
pub const CACHE_TYPES: &[&str] = &["f32", "f16", "bf16", "q8_0", "q4_0", "q4_1", "iq4_nl"];
/// Flash-attention modes llama-server accepts for `--flash-attn`.
pub const FLASH_ATTN_MODES: &[&str] = &["auto", "on", "off"];
/// Pooling modes the embedding activation forwards for `--pooling`.
pub const POOLING_MODES: &[&str] = &["mean", "cls", "last"];

impl LoadRequest {
    /// Rejects out-of-range or unknown advanced parameters with a
    /// field-naming error. Called by `load_model` before anything is
    /// spawned, so every load path (JNI, CLI `/api/load`, prewarm,
    /// Vibe Bench) gets the same check. Absent fields are always valid.
    pub fn validate(&self) -> anyhow::Result<()> {
        if let Some(n) = self.n_batch {
            anyhow::ensure!((1..=4096).contains(&n), "n_batch must be 1..=4096, got {n}");
        }
        if let Some(n) = self.n_ubatch {
            anyhow::ensure!(
                (1..=4096).contains(&n),
                "n_ubatch must be 1..=4096, got {n}"
            );
        }
        if let (Some(batch), Some(ubatch)) = (self.n_batch, self.n_ubatch) {
            anyhow::ensure!(
                ubatch <= batch,
                "n_ubatch ({ubatch}) must not exceed n_batch ({batch})"
            );
        }
        if let Some(n) = self.n_threads {
            anyhow::ensure!((1..=256).contains(&n), "n_threads must be 1..=256, got {n}");
        }
        if let Some(mode) = &self.flash_attn {
            anyhow::ensure!(
                FLASH_ATTN_MODES.contains(&mode.as_str()),
                "flash_attn must be one of auto|on|off, got {mode}"
            );
        }
        for (field, value) in [
            ("cache_type_k", &self.cache_type_k),
            ("cache_type_v", &self.cache_type_v),
        ] {
            if let Some(t) = value {
                anyhow::ensure!(
                    CACHE_TYPES.contains(&t.as_str()),
                    "{field} must be one of f32|f16|bf16|q8_0|q4_0|q4_1|iq4_nl, got {t}"
                );
            }
        }
        if let Some(p) = &self.pooling {
            anyhow::ensure!(
                POOLING_MODES.contains(&p.as_str()),
                "pooling must be one of mean|cls|last, got {p}"
            );
        }
        Ok(())
    }

    /// Lenient construction from a JSON object, for the CLI routes that
    /// build a request field-by-field (Vibe Bench, prewarm): absent fields
    /// take the serde defaults and wrong-typed fields fall back to the
    /// default instead of failing the whole request. The strict
    /// `/api/load` path keeps using `serde_json::from_str`, which
    /// rejects wrong types.
    pub fn from_json_value(value: &serde_json::Value) -> LoadRequest {
        LoadRequest {
            path: value["path"].as_str().unwrap_or("").to_string(),
            backend: value["backend"].as_str().unwrap_or("cpu").to_string(),
            ngl: value["ngl"].as_u64().unwrap_or(0) as u32,
            ctx: value["ctx"].as_u64().unwrap_or(0) as u32,
            draft_model_path: value["draft_model_path"].as_str().map(String::from),
            draft_ngl: value["draft_ngl"].as_i64().map(|v| v as i32),
            draft_max: value["draft_max"].as_u64().map(|v| v as u32),
            mmproj_path: value["mmproj_path"].as_str().map(String::from),
            embedding: value["embedding"].as_bool().unwrap_or(false),
            pooling: value["pooling"].as_str().map(String::from),
            backend_kind: serde_json::from_value::<Option<BackendKind>>(
                value["backend_kind"].clone(),
            )
            .unwrap_or(None),
            n_batch: value["n_batch"].as_u64().map(|v| v as u32),
            n_ubatch: value["n_ubatch"].as_u64().map(|v| v as u32),
            n_threads: value["n_threads"].as_u64().map(|v| v as u32),
            use_mlock: value["use_mlock"].as_bool(),
            use_mmap: value["use_mmap"].as_bool(),
            flash_attn: value["flash_attn"].as_str().map(String::from),
            cache_type_k: value["cache_type_k"].as_str().map(String::from),
            cache_type_v: value["cache_type_v"].as_str().map(String::from),
            use_npu: value["use_npu"].as_bool(),
        }
    }
}

fn is_false(v: &bool) -> bool {
    !*v
}

fn default_backend() -> String {
    "cpu".into()
}
fn default_ngl() -> u32 {
    0
}

pub const CTX_SAFETY_MARGIN_MB: f64 = 512.0;
pub const DEFAULT_DRAFT_MAX: u32 = 8;

/// Pick the largest GGUF-estimated context window that fits live memory
/// (VRAM when offloading, else free RAM) minus a 512MB safety margin,
/// capped at the model's trained context length.
pub fn auto_context(
    info: &vibe_local_core::gguf::GgufInfo,
    req: &LoadRequest,
    hw: &vibe_local_core::HardwareReport,
) -> u32 {
    let vram = if req.ngl > 0 && req.backend != "cpu" {
        hw.gpus.iter().filter_map(|g| g.vram_mb).max()
    } else {
        None
    };
    let budget_mb = vram.unwrap_or(hw.ram_free_mb) as f64 - CTX_SAFETY_MARGIN_MB;
    let mut estimates: Vec<_> = info.ram.iter().collect();
    estimates.sort_by_key(|r| r.ctx);
    let cap = info.context_length.unwrap_or(u64::MAX);
    let mut chosen: Option<u64> = None;
    for r in &estimates {
        if r.ctx <= cap && r.total_mb <= budget_mb {
            chosen = Some(r.ctx);
        }
    }
    // Nothing fits: fall back to the smallest estimated window (or 2048
    // when the GGUF carries no estimates) rather than inventing capacity.
    let pick = chosen
        .or_else(|| estimates.first().map(|r| r.ctx))
        .unwrap_or(2048);
    pick.min(cap) as u32
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChatReply {
    pub text: String,
    pub tokens_generated: u64,
    pub elapsed_secs: f64,
    pub tok_per_sec: f64,
    /// Prompt tokens for this turn: llama-server's `usage.prompt_tokens`
    /// when it reports one, else the same whitespace-token estimate the
    /// builtin path uses (see [`parse_llama_chat_usage`]).
    #[serde(default)]
    pub prompt_tokens: u64,
    /// Prompt-processing speed in tokens/second from llama-server's
    /// `timings` (`prompt_n` / `prompt_ms`); 0.0 when the server reports
    /// no timings (and always for the builtin fallback, which has no
    /// timed prompt pass — it tokenizes, it does not process a prompt).
    #[serde(default)]
    pub prompt_tok_per_sec: f64,
    pub backend: String,
    pub engine: String,
    /// Path of the model that produced this reply (captured at inference
    /// time, so callers never need a racy follow-up status query).
    #[serde(default)]
    pub model: String,
    /// Tokens spent thinking, for thinking models: the tokens inside
    /// `<think>...</think>` blocks of the pre-strip reply. 0 when the
    /// model did not think (or the reply has no think block). The
    /// visible reply is `tokens_generated`; the server's completion
    /// count is `tokens_generated + thinking_tokens`.
    #[serde(default)]
    pub thinking_tokens: u64,
}

/// Token usage + prompt speed out of a llama-server
/// `/v1/chat/completions` response body.
///
/// llama-server answers non-streaming requests with
/// `usage: {prompt_tokens, completion_tokens, total_tokens}` and
/// `timings: {prompt_n, prompt_ms, predicted_n, predicted_ms, ...}`.
/// Either object may be absent (older servers, error shapes), so both
/// fall back honestly instead of failing the turn: prompt tokens fall
/// back to the whitespace-token estimate of the flattened prompt text,
/// prompt speed falls back to 0.0 (unknown, not zero-measured).
///
/// Time-to-first-token is NOT here and cannot be: this path is
/// non-streaming (`"stream": false`), so the first token arrives with
/// the whole reply. Measuring it needs a streaming engine + server
/// path; the activity log records it as absent, never as 0.
fn parse_llama_chat_usage(json: &serde_json::Value, prompt_text: &str) -> (u64, u64, f64) {
    let completion = json["usage"]["completion_tokens"].as_u64().unwrap_or(0);
    let prompt = json["usage"]["prompt_tokens"]
        .as_u64()
        .unwrap_or_else(|| tokenize(prompt_text).len() as u64);
    let prompt_speed = match (
        json["timings"]["prompt_n"].as_u64(),
        json["timings"]["prompt_ms"].as_f64(),
    ) {
        (Some(n), Some(ms)) if ms > 0.0 => n as f64 / (ms / 1000.0),
        _ => 0.0,
    };
    (prompt, completion, prompt_speed)
}

/// The builtin fallback's prompt text: `System: ...` + user turns,
/// the same flatten the Vibe-Link server's `extract_prompt` uses, so
/// the token estimate matches the server's `usage.prompt_tokens` for
/// builtin replies.
fn flatten_prompt_text(messages: &[ChatMessage]) -> String {
    let mut parts = Vec::new();
    for m in messages {
        if m.role == "system" {
            parts.push(format!("System: {}", m.content));
        } else if m.role == "user" {
            parts.push(m.content.clone());
        }
    }
    parts.join("\n")
}

/// OpenAI-style chat message, passed through to llama-server unflattened.
///
/// `content` may arrive either as a plain string or as a multimodal
/// content-part array (`[{"type":"text","text":...},{"type":"image_url",
/// ...}]`). The array form is preserved verbatim in `content_parts` and
/// re-serialized as the message `content`, so llama-server receives the
/// multimodal payload intact; `content` then holds the concatenated
/// text parts, which is what the builtin fallback (and token accounting)
/// consumes. Images never reach the builtin — it is a text-only engine
/// and stays labeled `builtin-microeval`.
#[derive(Debug, Clone)]
pub struct ChatMessage {
    pub role: String,
    pub content: String,
    /// Raw OpenAI content-part array when the message arrived in
    /// multimodal form; `None` for plain-string messages.
    pub content_parts: Option<serde_json::Value>,
}

impl ChatMessage {
    /// Plain-text message constructor.
    pub fn text(role: &str, content: &str) -> Self {
        ChatMessage {
            role: role.to_string(),
            content: content.to_string(),
            content_parts: None,
        }
    }

    /// Parse one OpenAI message object (`{"role": ..., "content": ...}`),
    /// accepting string or content-part-array content. Returns `None`
    /// when the role is missing.
    pub fn from_openai(value: &serde_json::Value) -> Option<Self> {
        let role = value["role"].as_str()?.to_string();
        Some(match &value["content"] {
            serde_json::Value::String(s) => ChatMessage {
                role,
                content: s.clone(),
                content_parts: None,
            },
            parts @ serde_json::Value::Array(_) => ChatMessage {
                role,
                content: extract_content_text(parts),
                content_parts: Some(parts.clone()),
            },
            _ => ChatMessage {
                role,
                content: String::new(),
                content_parts: None,
            },
        })
    }

    /// Convert to the canonical `vibe-local-types` message. Returns `None`
    /// when the message does not map onto the canonical types: an unknown
    /// role, or content parts the union cannot represent. The union form
    /// (`ChatCompletionMessageContentPart`) is what makes this possible for
    /// single-modality parts — the old intersection form could not parse
    /// a text-only part at all.
    pub fn to_canonical(&self) -> Option<ChatCompletionMessage> {
        let role = match self.role.as_str() {
            "system" => ChatCompletionRole::System,
            "assistant" => ChatCompletionRole::Assistant,
            "user" => ChatCompletionRole::User,
            "tool" => ChatCompletionRole::Tool,
            _ => return None,
        };
        let content = match &self.content_parts {
            Some(parts) => {
                let parts: Vec<ChatCompletionMessageContentPart> =
                    serde_json::from_value(parts.clone()).ok()?;
                ChatCompletionMessageContent::Parts(parts)
            }
            None => ChatCompletionMessageContent::Text(self.content.clone()),
        };
        Some(ChatCompletionMessage {
            content: Some(content),
            role,
            r#type: None,
            output: None,
            tool_call_id: None,
        })
    }

    /// The wire JSON for this message in a `/v1/chat/completions` body:
    /// `{"role": ..., "content": ...}`, role first, exactly as before.
    /// The content goes through the canonical type and is used only when
    /// it round-trips exactly — a part carrying fields of more than one
    /// modality parses as the variant its `type` selects and the other
    /// fields would be dropped, so such a message falls back to the
    /// verbatim serialization and still reaches the server intact.
    pub fn to_wire_value(&self) -> serde_json::Value {
        if let Some(canonical) = self.to_canonical()
            && let Some(content) = &canonical.content
            && let Ok(round_tripped) = serde_json::to_value(content)
        {
            let original = match &self.content_parts {
                Some(parts) => parts.clone(),
                None => serde_json::Value::String(self.content.clone()),
            };
            if round_tripped == original {
                return serde_json::json!({"role": self.role, "content": round_tripped});
            }
        }
        serde_json::to_value(self)
            .unwrap_or_else(|_| serde_json::json!({"role": self.role, "content": self.content}))
    }
}

/// Concatenate the text of OpenAI content parts: every
/// `{"type":"text","text":...}` part contributes its text (parts without
/// a `type` but with a string `text` field count too); image and other
/// parts contribute nothing. Never panics on malformed parts.
pub fn extract_content_text(parts: &serde_json::Value) -> String {
    let Some(arr) = parts.as_array() else {
        return String::new();
    };
    let mut out = Vec::new();
    for part in arr {
        if let Some(text) = part["text"].as_str()
            && !text.is_empty()
        {
            out.push(text.to_string());
        }
    }
    out.join("\n")
}

impl serde::Serialize for ChatMessage {
    fn serialize<S: serde::Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        use serde::ser::SerializeStruct;
        let mut st = serializer.serialize_struct("ChatMessage", 2)?;
        st.serialize_field("role", &self.role)?;
        match &self.content_parts {
            Some(parts) => st.serialize_field("content", parts)?,
            None => st.serialize_field("content", &self.content)?,
        }
        st.end()
    }
}

impl<'de> serde::Deserialize<'de> for ChatMessage {
    fn deserialize<D: serde::Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        #[derive(serde::Deserialize)]
        struct Wire {
            role: String,
            #[serde(default)]
            content: Option<serde_json::Value>,
        }
        let wire = Wire::deserialize(deserializer)?;
        Ok(match &wire.content {
            Some(parts @ serde_json::Value::Array(_)) => ChatMessage {
                role: wire.role,
                content: extract_content_text(parts),
                content_parts: Some(parts.clone()),
            },
            Some(serde_json::Value::String(s)) => ChatMessage {
                role: wire.role,
                content: s.clone(),
                content_parts: None,
            },
            _ => ChatMessage {
                role: wire.role,
                content: String::new(),
                content_parts: None,
            },
        })
    }
}

/// Sampling controls for one chat generation.
///
/// Every field is optional: absent means "the canonical default", resolved
/// at request time by [`SamplingParams::resolve_for_model`] against
/// `vibe-local-sampling` (temperature 0.7, top_p 0.8, top_k 20,
/// repeat_penalty 1.12 — the reference's verified built-in assistant
/// parameters). Min P and the two OpenAI-style penalties stay unset unless
/// explicitly set: the canonical default leaves them unset. The Kotlin
/// `GenerationSettings` object serializes to the same field names
/// (`temperature`, `top_p`, `top_k`, `min_p`, `repeat_penalty`,
/// `presence_penalty`, `frequency_penalty`, `seed`), and its preset already
/// sends the verified defaults explicitly, so explicit values always win
/// over the resolution below.
///
/// `max_tokens` is deliberately NOT part of this struct: it already
/// travels as its own parameter on `chat_messages` / `EngineCommand::Chat`
/// (and the thermal governor halves it under throttle), so it stays the
/// single source of truth there.
///
/// The builtin-microeval fallback ignores these fields — it is a
/// deterministic template engine and cannot sample. It does honour
/// `max_tokens` (its reply is truncated to the token cap). Sampling is
/// only ever forwarded to a real llama-server.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
pub struct SamplingParams {
    /// 0.0..=2.0.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub temperature: Option<f64>,
    /// 0.0 < top_p <= 1.0.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub top_p: Option<f64>,
    /// 0..=1000 (0 = disabled, per llama.cpp).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub top_k: Option<i64>,
    /// 0.0..=1.0.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub min_p: Option<f64>,
    /// 0.0..=2.0.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub repeat_penalty: Option<f64>,
    /// -2.0..=2.0.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub presence_penalty: Option<f64>,
    /// -2.0..=2.0.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub frequency_penalty: Option<f64>,
    /// -1 = random, otherwise 0..=u32::MAX.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub seed: Option<i64>,
}

impl SamplingParams {
    /// Validate every set field against the ranges llama-server accepts.
    /// Rejects out-of-range / non-finite values with a field-naming error;
    /// absent fields are never an error. (A range check on f64 already
    /// rejects NaN and infinities: neither is contained in any range.)
    pub fn validate(&self) -> anyhow::Result<()> {
        if let Some(t) = self.temperature {
            anyhow::ensure!(
                (0.0..=2.0).contains(&t),
                "temperature {t} is out of range (0.0..=2.0)"
            );
        }
        if let Some(p) = self.top_p {
            anyhow::ensure!(
                p > 0.0 && p <= 1.0,
                "top_p {p} is out of range (0.0 < top_p <= 1.0)"
            );
        }
        if let Some(k) = self.top_k {
            anyhow::ensure!(
                (0..=1000).contains(&k),
                "top_k {k} is out of range (0..=1000)"
            );
        }
        if let Some(p) = self.min_p {
            anyhow::ensure!(
                (0.0..=1.0).contains(&p),
                "min_p {p} is out of range (0.0..=1.0)"
            );
        }
        if let Some(p) = self.repeat_penalty {
            anyhow::ensure!(
                (0.0..=2.0).contains(&p),
                "repeat_penalty {p} is out of range (0.0..=2.0)"
            );
        }
        if let Some(p) = self.presence_penalty {
            anyhow::ensure!(
                (-2.0..=2.0).contains(&p),
                "presence_penalty {p} is out of range (-2.0..=2.0)"
            );
        }
        if let Some(p) = self.frequency_penalty {
            anyhow::ensure!(
                (-2.0..=2.0).contains(&p),
                "frequency_penalty {p} is out of range (-2.0..=2.0)"
            );
        }
        if let Some(s) = self.seed {
            anyhow::ensure!(
                s == -1 || (0..=i64::from(u32::MAX)).contains(&s),
                "seed {s} is out of range (-1 = random, otherwise 0..=4294967295)"
            );
        }
        Ok(())
    }

    /// Parse from a JSON object (extra keys, e.g. `max_tokens`, are
    /// ignored) and validate. An empty/blank string is the default.
    pub fn from_json_str(raw: &str) -> anyhow::Result<Self> {
        let trimmed = raw.trim();
        if trimmed.is_empty() {
            return Ok(Self::default());
        }
        let params: Self = serde_json::from_str(trimmed)
            .map_err(|e| anyhow::anyhow!("invalid sampling JSON: {e}"))?;
        params.validate()?;
        Ok(params)
    }

    /// Parse from an already-decoded JSON value (a request body: extra
    /// keys are ignored) and validate.
    pub fn from_json_value(value: &serde_json::Value) -> anyhow::Result<Self> {
        let params: Self = serde_json::from_value(value.clone())
            .map_err(|e| anyhow::anyhow!("invalid sampling fields: {e}"))?;
        params.validate()?;
        Ok(params)
    }

    /// Whether the caller tuned sampling themselves, in the canonical
    /// `has_custom_sampling` sense: any knob off its canonical default,
    /// or any value at all for a knob the default leaves unset (Min P,
    /// the two OpenAI-style penalties). An explicitly-set value that
    /// equals the default does NOT count — so the Kotlin preset, which
    /// sends the verified defaults explicitly, still lets the Gemma 4
    /// QAT overlay apply.
    pub fn has_custom_sampling(&self) -> bool {
        if self.min_p.is_some()
            || self.presence_penalty.is_some()
            || self.frequency_penalty.is_some()
        {
            return true;
        }
        for (key, value) in default_parameters() {
            let Some(n) = value.as_f64() else {
                continue;
            };
            let off_default = match key {
                "temperature" => self.temperature.is_some_and(|v| v != n),
                "top_k" => self.top_k.is_some_and(|v| v as f64 != n),
                "top_p" => self.top_p.is_some_and(|v| v != n),
                "repeat_penalty" => self.repeat_penalty.is_some_and(|v| v != n),
                _ => false,
            };
            if off_default {
                return true;
            }
        }
        false
    }

    /// Resolve absent fields against the canonical defaults
    /// (`vibe-local-sampling`: temperature 0.7, top_k 20, top_p 0.8,
    /// repeat_penalty 1.12), then layer the Gemma 4 QAT recommended
    /// sampler for matching models when the caller did not tune sampling
    /// themselves. Explicit fields always win. Min P and the two
    /// OpenAI-style penalties stay unset unless explicitly set — the
    /// canonical default leaves them unset. The overlay goes through the
    /// canonical `with_recommended_sampling`, so its exact semantics
    /// (including the integer `1` temperature) apply.
    pub fn resolve_for_model(&self, model_id: &str) -> Self {
        let mut resolved = self.clone();
        for (key, value) in default_parameters() {
            let Some(n) = value.as_f64() else {
                continue;
            };
            match key {
                "temperature" if resolved.temperature.is_none() => {
                    resolved.temperature = Some(n);
                }
                "top_k" if resolved.top_k.is_none() => resolved.top_k = Some(n as i64),
                "top_p" if resolved.top_p.is_none() => resolved.top_p = Some(n),
                "repeat_penalty" if resolved.repeat_penalty.is_none() => {
                    resolved.repeat_penalty = Some(n);
                }
                _ => {}
            }
        }
        let user_overridden = self.has_custom_sampling();
        let bag = serde_json::to_value(&resolved).unwrap_or(serde_json::json!({}));
        if let Ok(overlaid) =
            with_recommended_sampling(Some(model_id.to_string()), bag, user_overridden)
            && let Ok(back) = Self::from_json_value(&overlaid)
        {
            return back;
        }
        resolved
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineStatus {
    pub loaded_model: Option<String>,
    pub backend: String,
    pub engine: String,
    pub idle_timeout_secs: u64,
    pub thermal_celsius: Option<f64>,
    pub thermal_state: ThermalState,
    pub internal_port: u16,
    /// PID of the `llama-server` child process when a model is
    /// loaded (None for the builtin-microeval fallback, which runs
    /// in-process). Lets the app read the child's own
    /// `/proc/<pid>/stat` for honest Vibe Local CPU usage —
    /// system-wide `/proc/stat` is SELinux-denied to apps.
    #[serde(default)]
    pub server_pid: Option<u32>,
    /// A multimodal projector (`mmproj_path`) is loaded with the model.
    #[serde(default, alias = "mmproj_loaded")]
    pub has_vision: bool,
    /// The model was loaded with the `embedding` flag (`--embedding`).
    #[serde(default, alias = "embedding")]
    pub has_embeddings: bool,
    /// Context window the loaded model runs with, in tokens
    /// (`--ctx-size` passed to llama-server; auto-picked at load from
    /// the GGUF estimates and free memory when the request asked for
    /// 0). None when no model is loaded. This is the limit the
    /// context-usage bar in the chat more menu measures against.
    #[serde(default)]
    pub context_tokens: Option<u32>,
    /// Compute device the loaded model runs on: "HTP0" (Snapdragon
    /// Hexagon NPU) or "CPU". None when no model is loaded.
    #[serde(default)]
    pub device: Option<String>,
    /// Why the NPU was not used although Hexagon hardware was
    /// detected (unsupported quant, libs not packaged, toggle off,
    /// NPU load failure). None = no Hexagon or NPU in use. Shown in
    /// Settings/System Monitor so fallback is never silent.
    #[serde(default)]
    pub device_note: Option<String>,
}

/// Result of an embeddings request: one vector per input, in input order.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EmbeddingReply {
    pub vectors: Vec<Vec<f32>>,
    pub prompt_tokens: usize,
    pub backend: String,
    pub engine: String,
    /// Path of the model that produced these vectors (captured at
    /// inference time, like `ChatReply::model`).
    #[serde(default)]
    pub model: String,
}

/// Maximum inputs accepted in one embeddings request.
pub const MAX_EMBED_INPUTS: usize = 128;

enum EngineCommand {
    Load(LoadRequest, SyncSender<anyhow::Result<()>>),
    Unload(SyncSender<()>),
    Chat {
        messages: Vec<ChatMessage>,
        strip: bool,
        max_tokens: u32,
        sampling: SamplingParams,
        resp: SyncSender<anyhow::Result<ChatReply>>,
    },
    VibeBench {
        budget_secs: u64,
        resp: SyncSender<anyhow::Result<VibeBenchResult>>,
    },
    Embeddings {
        inputs: Vec<String>,
        resp: SyncSender<anyhow::Result<EmbeddingReply>>,
    },
    Status(SyncSender<EngineStatus>),
    SetIdle(u64),
    Shutdown,
}

pub struct EngineConfig {
    pub llama_server_path: Option<PathBuf>,
    /// Explicit bitnet.cpp sidecar path. Resolution mirrors llama:
    /// explicit > `VIBE_BITNET_SERVER` env > packaged
    /// `nativeLibraryDir/libbitnet_server.so` > `PATH`.
    pub bitnet_server_path: Option<PathBuf>,
    /// Android app's `nativeLibraryDir` (None on desktop). When set, the
    /// packaged `libllama_server.so` is the Android default: explicit path
    /// and `VIBE_LLAMA_SERVER` still win, but the packaged binary is
    /// preferred over anything on `PATH`. Set from JNI via
    /// `setNativeLibraryDir` before the first engine use.
    pub android_lib_dir: Option<PathBuf>,
    pub internal_port: u16,
    pub idle_secs: u64,
}

impl Default for EngineConfig {
    fn default() -> Self {
        Self {
            llama_server_path: None,
            bitnet_server_path: None,
            android_lib_dir: None,
            internal_port: DEFAULT_INTERNAL_PORT,
            idle_secs: DEFAULT_IDLE_SECS,
        }
    }
}

pub struct Engine {
    tx: SyncSender<EngineCommand>,
    thermal: Arc<ThermalGovernor>,
    stopped: Arc<AtomicBool>,
    worker: Mutex<Option<std::thread::JoinHandle<()>>>,
}

struct LoadedModel {
    req: LoadRequest,
    child: Option<Child>,
    device: Option<String>,
    device_note: Option<String>,
    /// "llama-server", "bitnet-server" or "builtin-microeval"
    engine: String,
    last_activity: Instant,
}

impl Engine {
    pub fn start(config: EngineConfig) -> Arc<Engine> {
        let (tx, rx) = sync_channel::<EngineCommand>(COMMAND_CHANNEL_CAPACITY);
        let thermal = Arc::new(ThermalGovernor::new());
        let stopped = Arc::new(AtomicBool::new(false));
        let worker = {
            let thermal = Arc::clone(&thermal);
            let stopped = Arc::clone(&stopped);
            std::thread::Builder::new()
                .name("vibe-engine".into())
                .spawn(move || {
                    worker_loop(rx, config, thermal, stopped);
                })
                .expect("spawn engine worker")
        };
        Arc::new(Engine {
            tx,
            thermal,
            stopped,
            worker: Mutex::new(Some(worker)),
        })
    }

    pub fn thermal(&self) -> Arc<ThermalGovernor> {
        Arc::clone(&self.thermal)
    }

    fn call<T>(
        &self,
        make: impl FnOnce(SyncSender<anyhow::Result<T>>) -> EngineCommand,
        timeout: Duration,
    ) -> anyhow::Result<T> {
        let (resp_tx, resp_rx) = sync_channel(1);
        self.tx
            .send(make(resp_tx))
            .map_err(|_| anyhow::anyhow!("engine worker is not running"))?;
        resp_rx
            .recv_timeout(timeout)
            .map_err(|_| anyhow::anyhow!("engine request timed out"))?
    }

    pub fn load(&self, req: LoadRequest) -> anyhow::Result<()> {
        self.call(|tx| EngineCommand::Load(req, tx), Duration::from_secs(180))
    }

    /// Load a catalog embedding model: refuse first when the model's
    /// `min_engine` is newer than the installed engine build, then build
    /// the request from the catalog entry and load it. `data_dir` is the
    /// folder the `embedding/models/<id>/` tree lives under;
    /// `version_backend` is the installed engine's build tag (e.g.
    /// `b11454/macos-arm64`), or `None` when it is not known (unknown
    /// reads as ready — the ported floor only bites when both sides are
    /// known). See `crate::embedding`.
    pub fn load_embedding_model(
        &self,
        model: serde_json::Value,
        data_dir: &Path,
        version_backend: Option<String>,
    ) -> anyhow::Result<()> {
        crate::embedding::check_readiness(&model, version_backend.as_deref())?;
        let req = crate::embedding::load_request(&model, data_dir)?;
        self.load(req)
    }

    /// Load a catalog decision model: same shape as
    /// [`load_embedding_model`](Self::load_embedding_model). A checkpoint
    /// model resolves to its folder, which the stock engine cannot load —
    /// that fails honestly in `load_model` (see `crate::decision`).
    pub fn load_decision_model(
        &self,
        model: serde_json::Value,
        data_dir: &Path,
        version_backend: Option<String>,
    ) -> anyhow::Result<()> {
        crate::decision::check_readiness(&model, version_backend.as_deref())?;
        let req = crate::decision::load_request(&model, data_dir)?;
        self.load(req)
    }

    pub fn unload(&self) {
        let (tx, rx) = sync_channel(1);
        if self.tx.send(EngineCommand::Unload(tx)).is_ok() {
            let _ = rx.recv_timeout(Duration::from_secs(30));
        }
    }

    pub fn chat(&self, prompt: &str, strip: bool, max_tokens: u32) -> anyhow::Result<ChatReply> {
        self.chat_with_sampling(prompt, strip, max_tokens, SamplingParams::default())
    }

    /// Single-turn chat with explicit sampling controls.
    pub fn chat_with_sampling(
        &self,
        prompt: &str,
        strip: bool,
        max_tokens: u32,
        sampling: SamplingParams,
    ) -> anyhow::Result<ChatReply> {
        self.chat_messages_with_sampling(
            vec![ChatMessage::text("user", prompt)],
            strip,
            max_tokens,
            sampling,
        )
    }

    /// Multi-turn chat: the full OpenAI message array reaches llama-server
    /// intact; the builtin fallback flattens it (labeled builtin-microeval).
    /// Uses the canonical default sampling (temperature 0.7, top_p 0.8,
    /// top_k 20, repeat_penalty 1.12), resolved at request time.
    pub fn chat_messages(
        &self,
        messages: Vec<ChatMessage>,
        strip: bool,
        max_tokens: u32,
    ) -> anyhow::Result<ChatReply> {
        self.chat_messages_with_sampling(messages, strip, max_tokens, SamplingParams::default())
    }

    /// Multi-turn chat with explicit sampling controls. Boundary validation
    /// (messages, roles, sampling ranges) happens before the worker is
    /// touched, so an invalid request fails fast without queueing.
    pub fn chat_messages_with_sampling(
        &self,
        messages: Vec<ChatMessage>,
        strip: bool,
        max_tokens: u32,
        sampling: SamplingParams,
    ) -> anyhow::Result<ChatReply> {
        anyhow::ensure!(!messages.is_empty(), "messages must not be empty");
        for m in &messages {
            anyhow::ensure!(
                matches!(m.role.as_str(), "system" | "user" | "assistant"),
                "unsupported message role {:?} (system/user/assistant)",
                m.role
            );
        }
        sampling.validate()?;
        self.call(
            |tx| EngineCommand::Chat {
                messages,
                strip,
                max_tokens,
                sampling,
                resp: tx,
            },
            Duration::from_secs(300),
        )
    }

    /// Embed a batch of texts with the loaded model. llama-server serves
    /// real model embeddings; the builtin fallback serves deterministic
    /// hash embeddings labeled `builtin-microeval`.
    pub fn embeddings(&self, inputs: Vec<String>) -> anyhow::Result<EmbeddingReply> {
        anyhow::ensure!(!inputs.is_empty(), "input must not be empty");
        anyhow::ensure!(
            inputs.len() <= MAX_EMBED_INPUTS,
            "input is limited to {MAX_EMBED_INPUTS} texts per request"
        );
        for input in &inputs {
            anyhow::ensure!(!input.trim().is_empty(), "input texts must not be empty");
        }
        self.call(
            |tx| EngineCommand::Embeddings { inputs, resp: tx },
            Duration::from_secs(300),
        )
    }

    pub fn vibebench(&self, budget_secs: u64) -> anyhow::Result<VibeBenchResult> {
        self.call(
            |tx| EngineCommand::VibeBench {
                budget_secs,
                resp: tx,
            },
            Duration::from_secs(budget_secs + 120),
        )
    }

    pub fn status(&self) -> anyhow::Result<EngineStatus> {
        let (tx, rx) = sync_channel(1);
        self.tx
            .send(EngineCommand::Status(tx))
            .map_err(|_| anyhow::anyhow!("engine worker is not running"))?;
        rx.recv_timeout(Duration::from_secs(10))
            .map_err(|_| anyhow::anyhow!("engine status timed out"))
    }

    pub fn set_idle_secs(&self, secs: u64) {
        let _ = self.tx.send(EngineCommand::SetIdle(secs.clamp(10, 86_400)));
    }

    pub fn shutdown(&self) {
        if self.stopped.swap(true, Ordering::SeqCst) {
            return;
        }
        let _ = self.tx.send(EngineCommand::Shutdown);
        if let Some(handle) = self.worker.lock().unwrap().take() {
            let _ = handle.join();
        }
    }
}

impl Drop for Engine {
    fn drop(&mut self) {
        self.shutdown();
    }
}

/// Android library name for the packaged llama-server inside
/// `jniLibs/arm64-v8a/` (same sidecar pattern as bitnet's
/// `libbitnet_server.so`).
pub const LLAMA_SERVER_ANDROID_LIB: &str = "libllama_server.so";

/// Locate a llama-server binary: explicit path > VIBE_LLAMA_SERVER env >
/// Android packaged `libllama_server.so` (when `android_lib_dir` is the
/// app's `nativeLibraryDir`) > PATH > common local build locations.
///
/// The packaged binary sits after the env override on purpose: an
/// explicit path or `VIBE_LLAMA_SERVER` always wins, so a developer or a
/// test can still point the engine at a different server.
pub fn find_llama_server(
    explicit: Option<&PathBuf>,
    android_lib_dir: Option<&Path>,
) -> Option<PathBuf> {
    if let Some(p) = explicit
        && p.is_file()
    {
        return Some(p.clone());
    }
    if let Ok(p) = std::env::var("VIBE_LLAMA_SERVER") {
        let path = PathBuf::from(p);
        if path.is_file() {
            return Some(path);
        }
    }
    if let Some(dir) = android_lib_dir {
        let lib = dir.join(LLAMA_SERVER_ANDROID_LIB);
        if lib.is_file() {
            return Some(lib);
        }
    }
    let exe_name = if cfg!(windows) {
        "llama-server.exe"
    } else {
        "llama-server"
    };
    if let Some(path) = std::env::var_os("PATH") {
        let found = std::env::split_paths(&path)
            .map(|dir| dir.join(exe_name))
            .find(|candidate| candidate.is_file());
        if found.is_some() {
            return found;
        }
    }
    [
        PathBuf::from("llama.cpp/build/bin").join(exe_name),
        PathBuf::from("llama.cpp").join(exe_name),
        PathBuf::from(exe_name),
    ]
    .into_iter()
    .find(|candidate| candidate.is_file())
}

/// Best-effort: make sure `path` is executable before spawning it.
///
/// On Android the package installer extracts native libraries with mode
/// 0755 (the manifest sets `android:extractNativeLibs="true"` exactly so
/// the packaged server can be executed from `nativeLibraryDir`), so this
/// is normally a no-op. It is belt-and-braces for app-owned copies — and
/// it silently does nothing when the file is system-owned and cannot be
/// chmod'ed; the spawn then reports the real error instead.
#[cfg(unix)]
fn ensure_executable(path: &Path) {
    use std::os::unix::fs::PermissionsExt;
    if let Ok(md) = std::fs::metadata(path) {
        let mode = md.permissions().mode();
        if mode & 0o111 == 0 {
            let _ = std::fs::set_permissions(path, std::fs::Permissions::from_mode(mode | 0o755));
        }
    }
}

fn worker_loop(
    rx: std::sync::mpsc::Receiver<EngineCommand>,
    config: EngineConfig,
    thermal: Arc<ThermalGovernor>,
    stopped: Arc<AtomicBool>,
) {
    let mut loaded: Option<LoadedModel> = None;
    let mut idle_secs = config.idle_secs;
    let mut last_thermal_poll = Instant::now();
    let micro = MicroEval::default();

    loop {
        if stopped.load(Ordering::SeqCst) {
            break;
        }
        match rx.recv_timeout(Duration::from_secs(1)) {
            Ok(cmd) => match cmd {
                EngineCommand::Shutdown => break,
                EngineCommand::SetIdle(secs) => idle_secs = secs,
                EngineCommand::Status(tx) => {
                    let _ = tx.send(status_of(
                        &loaded,
                        idle_secs,
                        &thermal,
                        config.internal_port,
                    ));
                }
                EngineCommand::Unload(tx) => {
                    unload_model(&mut loaded);
                    let _ = tx.send(());
                }
                EngineCommand::Load(req, tx) => {
                    unload_model(&mut loaded);
                    let result = load_model(&req, &config, &micro);
                    match result {
                        Ok(model) => {
                            loaded = Some(model);
                            let _ = tx.send(Ok(()));
                        }
                        Err(e) => {
                            let _ = tx.send(Err(e));
                        }
                    }
                }
                EngineCommand::Chat {
                    messages,
                    strip,
                    max_tokens,
                    sampling,
                    resp,
                } => {
                    thermal.poll();
                    let result = match loaded.as_mut() {
                        None => Err(anyhow::anyhow!("no model loaded; POST /api/load first")),
                        Some(_) if !thermal.allows_inference() => Err(anyhow::anyhow!(
                            "thermal pause: device at >=45°C; inference resumes below 43°C"
                        )),
                        Some(model) => {
                            model.last_activity = Instant::now();
                            let delay = thermal.throttle_delay_ms();
                            if delay > 0 {
                                std::thread::sleep(Duration::from_millis(delay));
                            }
                            let effective_max = if thermal.state() == ThermalState::Throttled {
                                max_tokens / 2
                            } else {
                                max_tokens
                            };
                            chat_with(
                                model,
                                &messages,
                                strip,
                                effective_max.max(16),
                                &sampling,
                                &micro,
                                config.internal_port,
                            )
                        }
                    };
                    let _ = resp.send(result);
                }
                EngineCommand::VibeBench { budget_secs, resp } => {
                    thermal.poll();
                    let result = match loaded.as_mut() {
                        None => Err(anyhow::anyhow!(
                            "no model loaded; load a GGUF before benchmarking"
                        )),
                        Some(_) if !thermal.allows_inference() => Err(anyhow::anyhow!(
                            "thermal pause: benchmark blocked at >=45°C"
                        )),
                        Some(model) => {
                            model.last_activity = Instant::now();
                            run_vibebench(model, budget_secs, &micro, config.internal_port)
                        }
                    };
                    let _ = resp.send(result);
                }
                EngineCommand::Embeddings { inputs, resp } => {
                    thermal.poll();
                    let result = match loaded.as_mut() {
                        None => Err(anyhow::anyhow!("no model loaded; POST /api/load first")),
                        Some(_) if !thermal.allows_inference() => Err(anyhow::anyhow!(
                            "thermal pause: device at >=45°C; inference resumes below 43°C"
                        )),
                        Some(model) => {
                            model.last_activity = Instant::now();
                            embed_with(model, &inputs, config.internal_port)
                        }
                    };
                    let _ = resp.send(result);
                }
            },
            Err(RecvTimeoutError::Timeout) => {
                if last_thermal_poll.elapsed() >= Duration::from_secs(5) {
                    thermal.poll();
                    last_thermal_poll = Instant::now();
                }
                let idle_expired = loaded.as_ref().is_some_and(|model| {
                    model.last_activity.elapsed() >= Duration::from_secs(idle_secs)
                });
                if idle_expired {
                    eprintln!(
                        "[vibe-engine] idle {}s reached, auto-unloading model",
                        idle_secs
                    );
                    unload_model(&mut loaded);
                }
            }
            Err(RecvTimeoutError::Disconnected) => break,
        }
    }
    unload_model(&mut loaded);
}

fn status_of(
    loaded: &Option<LoadedModel>,
    idle_secs: u64,
    thermal: &ThermalGovernor,
    port: u16,
) -> EngineStatus {
    EngineStatus {
        loaded_model: loaded.as_ref().map(|m| m.req.path.clone()),
        backend: loaded
            .as_ref()
            .map(|m| m.req.backend.clone())
            .unwrap_or_else(|| "none".into()),
        engine: loaded
            .as_ref()
            .map(|m| m.engine.clone())
            .unwrap_or_else(|| "none".into()),
        idle_timeout_secs: idle_secs,
        thermal_celsius: thermal.current_reading(),
        thermal_state: thermal.state(),
        internal_port: port,
        server_pid: loaded
            .as_ref()
            .and_then(|m| m.child.as_ref().map(|c| c.id())),
        has_vision: loaded.as_ref().is_some_and(|m| m.req.mmproj_path.is_some()),
        has_embeddings: loaded.as_ref().is_some_and(|m| m.req.embedding),
        context_tokens: loaded.as_ref().map(|m| m.req.ctx),
        device: loaded.as_ref().and_then(|m| m.device.clone()),
        device_note: loaded.as_ref().and_then(|m| m.device_note.clone()),
    }
}

fn unload_model(loaded: &mut Option<LoadedModel>) {
    if let Some(mut model) = loaded.take()
        && let Some(child) = model.child.as_mut()
    {
        let _ = child.kill();
        let _ = child.wait();
    }
}

/// Build the llama-server command-line arguments for a load. Pure, so
/// tests can assert the forwarding without spawning a server. A request
/// with no advanced fields set produces exactly today's argument list.
fn server_args(req: &LoadRequest, internal_port: u16) -> Vec<String> {
    let mut args = vec![
        "-m".to_string(),
        req.path.clone(),
        "--host".to_string(),
        "127.0.0.1".to_string(),
        "--port".to_string(),
        internal_port.to_string(),
        "-ngl".to_string(),
        req.ngl.to_string(),
        "-c".to_string(),
        req.ctx.to_string(),
        "-np".to_string(),
        "1".to_string(),
    ];
    if let Some(n) = req.n_batch {
        args.push("--batch-size".into());
        args.push(n.to_string());
    }
    if let Some(n) = req.n_ubatch {
        args.push("--ubatch-size".into());
        args.push(n.to_string());
    }
    if let Some(n) = req.n_threads {
        args.push("--threads".into());
        args.push(n.to_string());
    }
    if req.use_mlock == Some(true) {
        args.push("--mlock".into());
    }
    if req.use_mmap == Some(false) {
        args.push("--no-mmap".into());
    }
    if let Some(mode) = &req.flash_attn {
        args.push("--flash-attn".into());
        args.push(mode.clone());
    }
    if let Some(t) = &req.cache_type_k {
        args.push("--cache-type-k".into());
        args.push(t.clone());
    }
    if let Some(t) = &req.cache_type_v {
        args.push("--cache-type-v".into());
        args.push(t.clone());
    }
    if let Some(draft) = &req.draft_model_path {
        args.push("--model-draft".into());
        args.push(draft.clone());
        args.push("--gpu-layers-draft".into());
        args.push(req.draft_ngl.unwrap_or(0).to_string());
        args.push("--draft-max".into());
        args.push(req.draft_max.unwrap_or(DEFAULT_DRAFT_MAX).to_string());
    }
    if let Some(mmproj) = &req.mmproj_path {
        args.push("--mmproj".into());
        args.push(mmproj.clone());
    }
    if req.embedding {
        args.push("--embedding".into());
    }
    if let Some(pooling) = &req.pooling {
        args.push("--pooling".into());
        args.push(pooling.clone());
    }
    args
}

fn load_model(
    req: &LoadRequest,
    config: &EngineConfig,
    micro: &MicroEval,
) -> anyhow::Result<LoadedModel> {
    // Fail fast on a bad advanced parameter before touching the disk.
    req.validate()?;
    // SDT/NPU kinds are a configuration error here, not a fallback:
    // silently serving a model on the wrong runtime would produce
    // wrong results. Llama and Bitnet are both real sidecar engines.
    if let Some(kind) = &req.backend_kind
        && !matches!(kind, BackendKind::Llama | BackendKind::Bitnet)
    {
        anyhow::bail!(
            "backend {kind} execution is not wired yet; only llama.cpp and bitnet.cpp serve models"
        );
    }
    let path = PathBuf::from(&req.path);
    anyhow::ensure!(path.is_file(), "model file not found: {}", req.path);
    // Validate the GGUF header before committing to a load.
    let info = vibe_local_core::gguf::parse_file(&path)?;
    // Auto-route when the caller did not force an engine: BitNet
    // models to bitnet.cpp, everything else (incl. ternary TQ/Bonsai
    // llama.cpp packings) to llama.cpp.
    let kind = req
        .backend_kind
        .unwrap_or_else(|| crate::bitnet::route_backend(&info, &path));
    let mut req = req.clone();
    if req.ctx == 0 {
        req.ctx = auto_context(
            &info,
            &req,
            &vibe_local_core::hardware::HardwareProbe::scan(),
        );
        eprintln!("[vibe-engine] auto context window: {} tokens", req.ctx);
    }
    if let Some(draft) = &req.draft_model_path {
        let draft_path = PathBuf::from(draft);
        anyhow::ensure!(draft_path.is_file(), "draft model file not found: {draft}");
        vibe_local_core::gguf::parse_file(&draft_path)?;
    }
    if let Some(mmproj) = &req.mmproj_path {
        let mmproj_path = PathBuf::from(mmproj);
        anyhow::ensure!(mmproj_path.is_file(), "mmproj file not found: {mmproj}");
        vibe_local_core::gguf::parse_file(&mmproj_path)?;
    }
    let _ = micro.ingest(&info.architecture);

    if kind == BackendKind::Bitnet {
        return load_bitnet_model(req, config);
    }

    let Some(binary) = find_llama_server(
        config.llama_server_path.as_ref(),
        config.android_lib_dir.as_deref(),
    ) else {
        return Ok(LoadedModel {
            req,
            child: None,
            device: Some("CPU".into()),
            device_note: None,
            engine: "builtin-microeval".into(),
            last_activity: Instant::now(),
        });
    };

    // Snapdragon Hexagon NPU routing: detected + enabled + supported
    // quant + packaged HTP libs -> --device HTP0. Anything else is CPU
    // with the reason in status when hardware was detected. No
    // detection (e.g. MediaTek) = CPU unchanged, no note.
    let hexagon = crate::hexagon::detect(config.android_lib_dir.as_deref());
    let decision = crate::hexagon::decide(req.use_npu.unwrap_or(true), &hexagon, &info.quant);
    let (child, device, device_note) = match decision {
        crate::hexagon::NpuDecision::UseHexagon => {
            match spawn_llama_server(&req, config, &binary, true) {
                Ok(child) => (child, Some("HTP0".to_string()), None),
                Err(e) => {
                    // Honest CPU fallback: the reason stays visible
                    // in engine status, never a silent pretend.
                    eprintln!("[vibe-engine] Hexagon NPU load failed, CPU fallback: {e}");
                    let note = format!("{} load failed ({e}); running on CPU", hexagon.label());
                    let child = spawn_llama_server(&req, config, &binary, false)?;
                    (child, Some("CPU".to_string()), Some(note))
                }
            }
        }
        crate::hexagon::NpuDecision::UseCpu { note } => {
            let child = spawn_llama_server(&req, config, &binary, false)?;
            (child, Some("CPU".to_string()), note)
        }
    };
    Ok(LoadedModel {
        req,
        child: Some(child),
        device,
        device_note,
        engine: "llama-server".into(),
        last_activity: Instant::now(),
    })
}

/// Spawn llama-server (CPU, or Hexagon NPU with `--device HTP0`) and
/// poll /health until the model is resident. Hexagon behaves as a
/// GPU device for `-ngl`, so an unset ngl becomes full offload; the
/// HTP kernel libraries are found by FastRPC via ADSP_LIBRARY_PATH
/// pointing at the app's nativeLibraryDir.
fn spawn_llama_server(
    req: &LoadRequest,
    config: &EngineConfig,
    binary: &Path,
    use_hexagon: bool,
) -> anyhow::Result<Child> {
    #[cfg(unix)]
    ensure_executable(binary);
    let mut effective = req.clone();
    if use_hexagon && effective.ngl == 0 {
        effective.ngl = 99;
    }
    let mut cmd = Command::new(binary);
    for arg in server_args(&effective, config.internal_port) {
        cmd.arg(arg);
    }
    if use_hexagon {
        cmd.arg("--device").arg("HTP0");
        if let Some(dir) = &config.android_lib_dir {
            cmd.env("ADSP_LIBRARY_PATH", dir);
        }
    }
    cmd.stdout(Stdio::null()).stderr(Stdio::null());
    match req.backend.as_str() {
        "cuda" => {
            cmd.env("CUDA_VISIBLE_DEVICES", "0");
        }
        "vulkan" => {
            cmd.env("GGML_VK_DEVICE", "0");
        }
        _ => {
            cmd.env("CUDA_VISIBLE_DEVICES", "");
        }
    }
    let mut child = cmd
        .spawn()
        .map_err(|e| anyhow::anyhow!("failed to spawn llama-server: {e}"))?;
    let health_url = format!("http://127.0.0.1:{}/health", config.internal_port);
    let deadline = Instant::now() + Duration::from_secs(150);
    let agent = ureq::AgentBuilder::new()
        .timeout(Duration::from_secs(3))
        .build();
    let mut healthy = false;
    while Instant::now() < deadline {
        if let Some(status) = child.try_wait().ok().flatten() {
            anyhow::bail!("llama-server exited during load (status {status})");
        }
        if let Ok(resp) = agent.get(&health_url).call()
            && resp.status() == 200
        {
            healthy = true;
            break;
        }
        std::thread::sleep(Duration::from_millis(500));
    }
    if !healthy {
        let _ = child.kill();
        let _ = child.wait();
        anyhow::bail!("llama-server did not become healthy within 150s");
    }
    Ok(child)
}

/// Load a BitNet model on the bitnet.cpp sidecar. Same spawn/health
/// pattern as llama-server (bitnet.cpp's server speaks the same
/// OpenAI-compatible API), with honest failure: no binary, an
/// unsupported request shape, or an unhealthy server is a load
/// error — never a fallback to llama-server or micro-eval.
fn load_bitnet_model(mut req: LoadRequest, config: &EngineConfig) -> anyhow::Result<LoadedModel> {
    if req.mmproj_path.is_some() || req.draft_model_path.is_some() || req.embedding {
        anyhow::bail!(
            "bitnet.cpp does not serve vision/draft/embedding loads;              load this model on llama.cpp instead"
        );
    }
    let Some(binary) = crate::bitnet::resolve_server_path(
        config.bitnet_server_path.as_ref(),
        config.android_lib_dir.as_deref(),
    ) else {
        anyhow::bail!(
            "bitnet.cpp server binary not found: this is a BitNet model and              only bitnet.cpp can serve it. Set {}, put {} on PATH, or use              an APK with the packaged {}",
            crate::bitnet::BITNET_SERVER_ENV,
            crate::bitnet::BITNET_SERVER_BIN,
            crate::bitnet::BITNET_SERVER_ANDROID_LIB
        );
    };
    #[cfg(unix)]
    ensure_executable(&binary);
    let mut cmd = Command::new(&binary);
    for arg in crate::bitnet::server_args(&req.path, config.internal_port, req.ctx, req.n_threads) {
        cmd.arg(arg);
    }
    cmd.stdout(Stdio::null()).stderr(Stdio::null());
    let mut child = cmd
        .spawn()
        .map_err(|e| anyhow::anyhow!("failed to spawn bitnet.cpp server: {e}"))?;
    let health_url = format!("http://127.0.0.1:{}/health", config.internal_port);
    let deadline = Instant::now() + Duration::from_secs(150);
    let agent = ureq::AgentBuilder::new()
        .timeout(Duration::from_secs(3))
        .build();
    let mut healthy = false;
    while Instant::now() < deadline {
        if let Some(status) = child.try_wait().ok().flatten() {
            anyhow::bail!("bitnet.cpp server exited during load (status {status})");
        }
        if let Ok(resp) = agent.get(&health_url).call()
            && resp.status() == 200
        {
            healthy = true;
            break;
        }
        std::thread::sleep(Duration::from_millis(500));
    }
    if !healthy {
        let _ = child.kill();
        let _ = child.wait();
        anyhow::bail!("bitnet.cpp server did not become healthy within 150s");
    }
    // Status/chat surfaces read `backend` + `engine`: name the real
    // engine so Settings/System Monitor show bitnet, not llama.
    req.backend = "bitnet".into();
    req.backend_kind = Some(BackendKind::Bitnet);
    Ok(LoadedModel {
        req,
        child: Some(child),
        device: Some("CPU".into()),
        device_note: None,
        engine: "bitnet-server".into(),
        last_activity: Instant::now(),
    })
}

/// Build the llama-server `/v1/chat/completions` request body for one
/// generation. Kept as a pure function so tests can assert the forwarding
/// without a live server.
///
/// Sampling: absent fields resolve against the canonical defaults
/// (temperature 0.7, top_p 0.8, top_k 20, repeat_penalty 1.12), with the
/// Gemma 4 QAT overlay for matching models — see
/// [`SamplingParams::resolve_for_model`]. This is an INTENTIONAL change
/// from the old default body (`temperature: 0.0`, no other sampling
/// keys): the old body is reproduced only when the caller explicitly
/// passes those values. Min P and the two OpenAI-style penalties are
/// sent only when explicitly set. Messages go through the canonical
/// `vibe-local-types` form and serialize back role-first, so the
/// `messages` array is byte-identical to the old body for every message
/// the canonical types represent exactly.
fn chat_completions_body(
    messages: &[ChatMessage],
    max_tokens: u32,
    sampling: &SamplingParams,
    model_id: &str,
) -> serde_json::Value {
    let resolved = sampling.resolve_for_model(model_id);
    let wire_messages: Vec<serde_json::Value> =
        messages.iter().map(ChatMessage::to_wire_value).collect();
    let mut body = serde_json::json!({
        "messages": wire_messages,
        "max_tokens": max_tokens,
        // Unreachable fallback: resolution always sets temperature from
        // the canonical defaults. It mirrors that default so the body
        // stays well-formed if the table ever shrinks.
        "temperature": resolved.temperature.unwrap_or(0.7),
        "stream": false,
    });
    if let Some(v) = resolved.top_p {
        body["top_p"] = serde_json::json!(v);
    }
    if let Some(v) = resolved.top_k {
        body["top_k"] = serde_json::json!(v);
    }
    if let Some(v) = resolved.min_p {
        body["min_p"] = serde_json::json!(v);
    }
    if let Some(v) = resolved.repeat_penalty {
        body["repeat_penalty"] = serde_json::json!(v);
    }
    if let Some(v) = resolved.presence_penalty {
        body["presence_penalty"] = serde_json::json!(v);
    }
    if let Some(v) = resolved.frequency_penalty {
        body["frequency_penalty"] = serde_json::json!(v);
    }
    if let Some(v) = resolved.seed {
        body["seed"] = serde_json::json!(v);
    }
    body
}

fn chat_with(
    model: &mut LoadedModel,
    messages: &[ChatMessage],
    strip: bool,
    max_tokens: u32,
    sampling: &SamplingParams,
    micro: &MicroEval,
    port: u16,
) -> anyhow::Result<ChatReply> {
    let start = Instant::now();
    // (reply text, completion tokens, prompt tokens, prompt tok/s).
    let (text, tokens, prompt_tokens, prompt_speed) = if model.engine != "builtin-microeval" {
        let url = format!("http://127.0.0.1:{port}/v1/chat/completions");
        // The model id for the Gemma 4 QAT overlay is the file stem of
        // the loaded model (e.g. `gemma-4-4b-it-qat-Q4_0`); the full
        // path is the fallback when the stem is unavailable.
        let model_id = Path::new(&model.req.path)
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or(model.req.path.as_str());
        let body = chat_completions_body(messages, max_tokens, sampling, model_id);
        let resp = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(240))
            .build()
            .post(&url)
            .send_json(body)?;
        let json: serde_json::Value = resp.into_json()?;
        let text = json["choices"][0]["message"]["content"]
            .as_str()
            .unwrap_or("")
            .to_string();
        let (prompt_tokens, tokens, prompt_speed) =
            parse_llama_chat_usage(&json, &flatten_prompt_text(messages));
        (text, tokens, prompt_tokens, prompt_speed)
    } else {
        // Builtin fallback has no chat template: flatten like the Vibe-Link
        // server's extract_prompt (System: prefix + user turns). It is
        // deterministic, so the sampling fields cannot apply and are
        // ignored — never pretend it samples. It does honour max_tokens:
        // the reply is truncated to the token cap.
        let prompt_flat = flatten_prompt_text(messages);
        let text = truncate_to_tokens(&micro.generate_text(&prompt_flat), max_tokens as usize);
        let tokens = tokenize(&text).len() as u64;
        let prompt_tokens = tokenize(&prompt_flat).len() as u64;
        (text, tokens, prompt_tokens, 0.0)
    };
    let elapsed = start.elapsed().as_secs_f64();
    // Count the thinking before stripping removes it — the visible
    // reply below no longer contains the think block.
    let thinking_tokens = think_tokens(&text);
    let text = if strip { strip_think(&text) } else { text };
    let tokens = if strip {
        tokenize(&text).len() as u64
    } else {
        tokens
    };
    Ok(ChatReply {
        tok_per_sec: if elapsed > 0.0 {
            tokens as f64 / elapsed
        } else {
            0.0
        },
        text,
        tokens_generated: tokens,
        prompt_tokens,
        prompt_tok_per_sec: prompt_speed,
        elapsed_secs: elapsed,
        backend: model.req.backend.clone(),
        engine: model.engine.clone(),
        model: model.req.path.clone(),
        thinking_tokens,
    })
}

/// One inference probe used by Vibe Bench. `stream` requests TTFT measurement.
fn probe(
    model: &LoadedModel,
    prompt: &str,
    n_predict: u32,
    stream: bool,
    micro: &MicroEval,
    port: u16,
) -> anyhow::Result<ProbeOutcome> {
    if model.engine != "builtin-microeval" {
        let url = format!("http://127.0.0.1:{port}/completion");
        let body = serde_json::json!({
            "prompt": prompt,
            "n_predict": n_predict,
            "stream": stream,
            "cache_prompt": false,
            "temperature": 0.0,
        });
        let agent = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(240))
            .build();
        let start = Instant::now();
        let resp = agent.post(&url).send_json(body)?;
        if stream {
            // Read the SSE stream until the first content chunk (TTFT),
            // then drain the rest to let the server finish cleanly.
            use std::io::{BufRead, BufReader};
            let mut reader = BufReader::new(resp.into_reader());
            let mut ttft_ms = None;
            let mut predicted: u64 = 0;
            let mut line = String::new();
            loop {
                line.clear();
                if reader.read_line(&mut line)? == 0 {
                    break;
                }
                let trimmed = line.trim();
                let Some(data) = trimmed.strip_prefix("data: ") else {
                    continue;
                };
                if data == "[DONE]" {
                    break;
                }
                if let Ok(json) = serde_json::from_str::<serde_json::Value>(data) {
                    let content = json["content"].as_str().unwrap_or("");
                    if !content.is_empty() {
                        if ttft_ms.is_none() {
                            ttft_ms = Some(start.elapsed().as_secs_f64() * 1000.0);
                        }
                        predicted += tokenize(content).len() as u64;
                    }
                    if json["stop"].as_bool() == Some(true) {
                        break;
                    }
                }
            }
            let total_ms = start.elapsed().as_secs_f64() * 1000.0;
            let ttft = ttft_ms.unwrap_or(total_ms);
            Ok(ProbeOutcome {
                prompt_tokens: tokenize(prompt).len() as u64,
                prompt_ms: ttft,
                predicted_tokens: predicted.max(1),
                predicted_ms: (total_ms - ttft).max(0.001),
                ttft_ms: Some(ttft),
                text: String::new(),
            })
        } else {
            let json: serde_json::Value = resp.into_json()?;
            let timings = &json["timings"];
            let prompt_n = timings["prompt_n"]
                .as_u64()
                .unwrap_or_else(|| tokenize(prompt).len() as u64);
            let prompt_ms = timings["prompt_ms"].as_f64().unwrap_or(0.0);
            let predicted_n = timings["predicted_n"].as_u64().unwrap_or(0);
            let predicted_ms = timings["predicted_ms"].as_f64().unwrap_or(0.0);
            Ok(ProbeOutcome {
                prompt_tokens: prompt_n,
                prompt_ms: prompt_ms.max(0.001),
                predicted_tokens: predicted_n,
                predicted_ms: predicted_ms.max(0.001),
                ttft_ms: None,
                text: json["content"].as_str().unwrap_or("").to_string(),
            })
        }
    } else {
        // Builtin micro-eval: real measured work (ingest + generation).
        let t0 = Instant::now();
        let prompt_tokens = micro.ingest(prompt) as u64;
        let prompt_ms = t0.elapsed().as_secs_f64() * 1000.0;
        let t1 = Instant::now();
        let tokens = micro.generate(prompt, n_predict as usize);
        let predicted_ms = t1.elapsed().as_secs_f64() * 1000.0;
        let text = tokens.join(" ");
        Ok(ProbeOutcome {
            prompt_tokens,
            prompt_ms: prompt_ms.max(0.001),
            predicted_tokens: tokens.len() as u64,
            predicted_ms: predicted_ms.max(0.001),
            ttft_ms: Some(prompt_ms + predicted_ms / tokens.len().max(1) as f64),
            text,
        })
    }
}

fn embed_with(model: &LoadedModel, inputs: &[String], port: u16) -> anyhow::Result<EmbeddingReply> {
    if model.engine == "bitnet-server" {
        anyhow::bail!("embeddings are not served by bitnet.cpp; load the model on llama.cpp");
    }
    let prompt_tokens: usize = inputs.iter().map(|t| tokenize(t).len()).sum();
    let vectors = if model.engine == "llama-server" {
        let url = format!("http://127.0.0.1:{port}/v1/embeddings");
        let body = serde_json::json!({ "input": inputs });
        let resp = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(240))
            .build()
            .post(&url)
            .send_json(body)?;
        let json: serde_json::Value = resp.into_json()?;
        let data = json["data"]
            .as_array()
            .ok_or_else(|| anyhow::anyhow!("embeddings: response has no data array"))?;
        anyhow::ensure!(
            data.len() == inputs.len(),
            "embeddings: got {} vectors for {} inputs",
            data.len(),
            inputs.len()
        );
        let mut ordered: Vec<Option<Vec<f32>>> = vec![None; inputs.len()];
        for item in data {
            let idx = item["index"].as_u64().unwrap_or(0) as usize;
            anyhow::ensure!(idx < inputs.len(), "embeddings: index {idx} out of range");
            let vec: Vec<f32> = item["embedding"]
                .as_array()
                .ok_or_else(|| anyhow::anyhow!("embeddings: missing embedding array"))?
                .iter()
                .map(|v| v.as_f64().unwrap_or(0.0) as f32)
                .collect();
            anyhow::ensure!(!vec.is_empty(), "embeddings: empty vector at index {idx}");
            ordered[idx] = Some(vec);
        }
        ordered
            .into_iter()
            .collect::<Option<Vec<_>>>()
            .ok_or_else(|| anyhow::anyhow!("embeddings: missing vector in response"))?
    } else {
        inputs
            .iter()
            .map(|t| crate::microeval::deterministic_embedding(t, crate::microeval::DET_EMBED_DIM))
            .collect()
    };
    Ok(EmbeddingReply {
        vectors,
        prompt_tokens,
        backend: model.req.backend.clone(),
        engine: model.engine.clone(),
        model: model.req.path.clone(),
    })
}

fn run_vibebench(
    model: &mut LoadedModel,
    budget_secs: u64,
    micro: &MicroEval,
    port: u16,
) -> anyhow::Result<VibeBenchResult> {
    let model_name = std::path::Path::new(&model.req.path)
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| model.req.path.clone());
    let pid = model.child.as_ref().map(|c| c.id());
    let engine = model.engine.clone();
    let backend = model.req.backend.clone();
    let sampler = move || -> Option<f64> {
        match pid {
            Some(pid) => util::process_rss_mb(pid),
            None => util::process_rss_mb(std::process::id()),
        }
    };
    let result = vibebench::run(
        budget_secs,
        &model_name,
        &backend,
        &engine,
        |prompt, n, stream| probe(model, prompt, n, stream, micro, port),
        sampler,
    )?;
    model.last_activity = Instant::now();
    Ok(result)
}

#[cfg(test)]
mod tests {
    use super::*;
    use vibe_local_types::{ChatCompletionMessageContentText, ChatCompletionMessageContentType};

    #[test]
    fn engine_lifecycle_builtin() {
        // Create a tiny synthetic GGUF so load validates the header.
        let dir = tempfile::tempdir().unwrap();
        let model_path = dir.path().join("tiny-Q4_K_M.gguf");
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        bytes.extend_from_slice(&(key.len() as u64).to_le_bytes());
        bytes.extend_from_slice(key);
        bytes.extend_from_slice(&8u32.to_le_bytes());
        let val = b"llama";
        bytes.extend_from_slice(&(val.len() as u64).to_le_bytes());
        bytes.extend_from_slice(val);
        std::fs::write(&model_path, bytes).unwrap();

        let engine = Engine::start(EngineConfig {
            // Force builtin mode even if llama-server exists on PATH.
            llama_server_path: None,
            bitnet_server_path: None,
            android_lib_dir: None,
            internal_port: 20199,
            idle_secs: 300,
        });
        // Without a llama-server binary the engine uses builtin micro-eval.
        // If one IS installed this test still passes via the real server path
        // only when the model is valid; tiny synthetic file would fail there,
        // so gate on binary presence.
        if find_llama_server(None, None).is_some() {
            engine.shutdown();
            return;
        }
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(2048, 0, "cpu")
            })
            .unwrap();
        let status = engine.status().unwrap();
        assert_eq!(status.engine, "builtin-microeval");
        assert!(status.loaded_model.is_some());

        let reply = engine.chat("What is 21 * 2?", true, 128).unwrap();
        assert!(reply.text.contains("42"), "got {}", reply.text);
        assert!(reply.tok_per_sec > 0.0);
        assert_eq!(reply.engine, "builtin-microeval");

        engine.unload();
        assert!(engine.status().unwrap().loaded_model.is_none());
        assert!(engine.chat("hello", false, 32).is_err());
        engine.shutdown();
    }

    #[test]
    fn chat_messages_multi_turn_builtin() {
        let engine = Engine::start(EngineConfig::default());
        // Boundary validation happens before the worker is touched.
        assert!(engine.chat_messages(vec![], true, 64).is_err());
        assert!(
            engine
                .chat_messages(vec![ChatMessage::text("tool", "x")], true, 64)
                .is_err()
        );
        if find_llama_server(None, None).is_some() {
            engine.shutdown();
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        let model_path = dir.path().join("tiny-Q4_K_M.gguf");
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        bytes.extend_from_slice(&(key.len() as u64).to_le_bytes());
        bytes.extend_from_slice(key);
        bytes.extend_from_slice(&8u32.to_le_bytes());
        let val = b"llama";
        bytes.extend_from_slice(&(val.len() as u64).to_le_bytes());
        bytes.extend_from_slice(val);
        std::fs::write(&model_path, bytes).unwrap();
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(0, 0, "cpu")
            })
            .unwrap();
        let reply = engine
            .chat_messages(
                vec![
                    ChatMessage::text("system", "You are a calculator."),
                    ChatMessage::text("user", "What is 21 * 2?"),
                ],
                true,
                128,
            )
            .unwrap();
        // The builtin fallback flattens turns; with a System prefix the
        // pure-arithmetic path no longer applies, but a reply must exist.
        assert!(!reply.text.is_empty());
        assert_eq!(reply.engine, "builtin-microeval");
        // A single user turn behaves exactly like chat().
        let single = engine
            .chat_messages(
                vec![ChatMessage::text("user", "What is 21 * 2?")],
                true,
                128,
            )
            .unwrap();
        assert!(single.text.contains("42"), "got {}", single.text);
        engine.shutdown();
    }

    #[test]
    fn chat_message_multimodal_parsing_and_serialization() {
        // OpenAI multimodal content array: text extracted, parts kept.
        let payload = serde_json::json!({
            "role": "user",
            "content": [
                {"type": "text", "text": "What is in this image?"},
                {"type": "image_url", "image_url": {"url": "data:image/png;base64,iVBORw0KGgo="}}
            ]
        });
        let msg = ChatMessage::from_openai(&payload).unwrap();
        assert_eq!(msg.role, "user");
        assert_eq!(msg.content, "What is in this image?");
        assert!(msg.content_parts.is_some());
        // Serialization restores the array intact for llama-server.
        let wire = serde_json::to_value(&msg).unwrap();
        assert_eq!(wire["content"], payload["content"]);
        // Deserialization (the JNI chatMessages path) behaves identically.
        let back: ChatMessage = serde_json::from_value(payload.clone()).unwrap();
        assert_eq!(back.content, "What is in this image?");
        assert_eq!(back.content_parts, msg.content_parts);
        // Plain strings stay plain strings end to end.
        let plain = ChatMessage::text("user", "hello");
        let wire = serde_json::to_value(&plain).unwrap();
        assert_eq!(wire["content"], serde_json::json!("hello"));
        let back: ChatMessage = serde_json::from_value(wire).unwrap();
        assert!(back.content_parts.is_none());
        // Malformed parts never panic and contribute no text.
        assert_eq!(
            extract_content_text(&serde_json::json!([
                {"type": "image_url"},
                {"text": 42},
                "junk",
                {"type": "text", "text": "kept"}
            ])),
            "kept"
        );
        assert_eq!(extract_content_text(&serde_json::json!("nope")), "");
    }

    #[test]
    fn sampling_params_validation_ranges() {
        // Boundaries are valid.
        let ok = SamplingParams {
            temperature: Some(0.0),
            top_p: Some(1.0),
            top_k: Some(0),
            min_p: Some(0.0),
            repeat_penalty: Some(2.0),
            presence_penalty: Some(-2.0),
            frequency_penalty: Some(2.0),
            seed: Some(-1),
        };
        assert!(ok.validate().is_ok());
        let ok = SamplingParams {
            temperature: Some(2.0),
            top_p: Some(0.5),
            top_k: Some(1000),
            min_p: Some(1.0),
            repeat_penalty: Some(0.0),
            presence_penalty: Some(2.0),
            frequency_penalty: Some(-2.0),
            seed: Some(i64::from(u32::MAX)),
        };
        assert!(ok.validate().is_ok());
        // Default (everything absent) is valid.
        assert!(SamplingParams::default().validate().is_ok());
        // Each field rejects out-of-range values with a field-naming error.
        for (params, field) in [
            (
                SamplingParams {
                    temperature: Some(2.5),
                    ..Default::default()
                },
                "temperature",
            ),
            (
                SamplingParams {
                    temperature: Some(-0.1),
                    ..Default::default()
                },
                "temperature",
            ),
            (
                SamplingParams {
                    temperature: Some(f64::NAN),
                    ..Default::default()
                },
                "temperature",
            ),
            (
                SamplingParams {
                    temperature: Some(f64::INFINITY),
                    ..Default::default()
                },
                "temperature",
            ),
            (
                SamplingParams {
                    top_p: Some(0.0),
                    ..Default::default()
                },
                "top_p",
            ),
            (
                SamplingParams {
                    top_p: Some(1.5),
                    ..Default::default()
                },
                "top_p",
            ),
            (
                SamplingParams {
                    top_k: Some(-1),
                    ..Default::default()
                },
                "top_k",
            ),
            (
                SamplingParams {
                    top_k: Some(1001),
                    ..Default::default()
                },
                "top_k",
            ),
            (
                SamplingParams {
                    min_p: Some(-0.1),
                    ..Default::default()
                },
                "min_p",
            ),
            (
                SamplingParams {
                    min_p: Some(1.1),
                    ..Default::default()
                },
                "min_p",
            ),
            (
                SamplingParams {
                    repeat_penalty: Some(2.1),
                    ..Default::default()
                },
                "repeat_penalty",
            ),
            (
                SamplingParams {
                    presence_penalty: Some(2.1),
                    ..Default::default()
                },
                "presence_penalty",
            ),
            (
                SamplingParams {
                    frequency_penalty: Some(-2.1),
                    ..Default::default()
                },
                "frequency_penalty",
            ),
            (
                SamplingParams {
                    seed: Some(-2),
                    ..Default::default()
                },
                "seed",
            ),
            (
                SamplingParams {
                    seed: Some(i64::from(u32::MAX) + 1),
                    ..Default::default()
                },
                "seed",
            ),
        ] {
            let err = params.validate().unwrap_err();
            assert!(
                err.to_string().contains(field),
                "error for {field} should name it, got {err}"
            );
        }
    }

    #[test]
    fn sampling_params_json_round_trip() {
        // Default serializes to an empty object: absence = today's behavior.
        assert_eq!(
            serde_json::to_value(SamplingParams::default()).unwrap(),
            serde_json::json!({})
        );
        let full = SamplingParams {
            temperature: Some(0.7),
            top_p: Some(0.9),
            top_k: Some(40),
            min_p: Some(0.05),
            repeat_penalty: Some(1.1),
            presence_penalty: Some(0.3),
            frequency_penalty: Some(-0.2),
            seed: Some(42),
        };
        let wire = serde_json::to_value(&full).unwrap();
        let back: SamplingParams = serde_json::from_value(wire).unwrap();
        assert_eq!(back, full);
        // Extra keys (e.g. max_tokens from the Kotlin object) are ignored.
        let parsed = SamplingParams::from_json_value(
            &serde_json::json!({"temperature": 0.7, "max_tokens": 256, "unknown": 1}),
        )
        .unwrap();
        assert_eq!(parsed.temperature, Some(0.7));
        // Empty/blank input is the default; malformed input is an error.
        assert_eq!(
            SamplingParams::from_json_str("").unwrap(),
            SamplingParams::default()
        );
        assert_eq!(
            SamplingParams::from_json_str("   ").unwrap(),
            SamplingParams::default()
        );
        assert!(SamplingParams::from_json_str("{not json").is_err());
        assert!(SamplingParams::from_json_str(r#"{"temperature": "hot"}"#).is_err());
        assert!(SamplingParams::from_json_str(r#"{"temperature": 5.0}"#).is_err());
    }

    #[test]
    fn chat_completions_body_defaults_are_canonical() {
        let body = chat_completions_body(
            &[ChatMessage::text("user", "hi")],
            512,
            &SamplingParams::default(),
            "tiny-model",
        );
        // The old default body was `temperature: 0.0` with no other
        // sampling keys. The wired body intentionally differs in exactly
        // four keys: the canonical defaults (0.7/0.8/20/1.12). Min P and
        // the two OpenAI-style penalties stay unset, as the canonical
        // default leaves them unset.
        assert_eq!(
            body,
            serde_json::json!({
                "messages": [{"role": "user", "content": "hi"}],
                "max_tokens": 512,
                "temperature": 0.7,
                "stream": false,
                "top_p": 0.8,
                "top_k": 20,
                "repeat_penalty": 1.12,
            })
        );
        assert!(body.get("min_p").is_none());
        assert!(body.get("presence_penalty").is_none());
        assert!(body.get("frequency_penalty").is_none());
        assert!(body.get("seed").is_none());
    }

    #[test]
    fn chat_completions_body_forwards_sampling() {
        let body = chat_completions_body(
            &[ChatMessage::text("user", "hi")],
            256,
            &SamplingParams {
                temperature: Some(0.7),
                top_p: Some(0.9),
                top_k: Some(40),
                min_p: Some(0.05),
                repeat_penalty: Some(1.1),
                presence_penalty: Some(0.3),
                frequency_penalty: Some(-0.2),
                seed: Some(42),
            },
            "tiny-model",
        );
        assert_eq!(body["temperature"], serde_json::json!(0.7));
        assert_eq!(body["top_p"], serde_json::json!(0.9));
        assert_eq!(body["top_k"], serde_json::json!(40));
        assert_eq!(body["min_p"], serde_json::json!(0.05));
        assert_eq!(body["repeat_penalty"], serde_json::json!(1.1));
        assert_eq!(body["presence_penalty"], serde_json::json!(0.3));
        assert_eq!(body["frequency_penalty"], serde_json::json!(-0.2));
        assert_eq!(body["seed"], serde_json::json!(42));
        assert_eq!(body["max_tokens"], serde_json::json!(256));
    }

    #[test]
    fn chat_completions_body_gemma4_qat_overlay() {
        // Default sampling + a Gemma 4 QAT model: the recommended
        // sampler (1.0/0.95/64) layers over the canonical defaults.
        // repeat_penalty is not a recommended key, so it keeps 1.12.
        let body = chat_completions_body(
            &[ChatMessage::text("user", "hi")],
            256,
            &SamplingParams::default(),
            "gemma-4-4b-it-qat-Q4_0",
        );
        assert_eq!(body["temperature"], serde_json::json!(1.0));
        assert_eq!(body["top_p"], serde_json::json!(0.95));
        assert_eq!(body["top_k"], serde_json::json!(64));
        assert_eq!(body["repeat_penalty"], serde_json::json!(1.12));
    }

    #[test]
    fn chat_completions_body_gemma4_qat_skipped_when_tuned() {
        // A tuned temperature counts as user-overridden: the overlay is
        // skipped entirely, and the other keys resolve to the canonical
        // defaults, not the recommended ones.
        let body = chat_completions_body(
            &[ChatMessage::text("user", "hi")],
            256,
            &SamplingParams {
                temperature: Some(1.5),
                ..Default::default()
            },
            "gemma-4-4b-it-qat-Q4_0",
        );
        assert_eq!(body["temperature"], serde_json::json!(1.5));
        assert_eq!(body["top_p"], serde_json::json!(0.8));
        assert_eq!(body["top_k"], serde_json::json!(20));
    }

    #[test]
    fn chat_completions_body_gemma4_qat_applies_for_explicit_defaults() {
        // Explicitly passing exactly the canonical defaults is NOT
        // tuning (has_custom_sampling is false), so the overlay still
        // applies — this is the Kotlin preset's case: it sends the
        // verified defaults explicitly.
        let body = chat_completions_body(
            &[ChatMessage::text("user", "hi")],
            256,
            &SamplingParams {
                temperature: Some(0.7),
                top_p: Some(0.8),
                top_k: Some(20),
                repeat_penalty: Some(1.12),
                ..Default::default()
            },
            "gemma-4-4b-it-qat-Q4_0",
        );
        assert_eq!(body["temperature"], serde_json::json!(1.0));
        assert_eq!(body["top_p"], serde_json::json!(0.95));
        assert_eq!(body["top_k"], serde_json::json!(64));
    }

    #[test]
    fn chat_message_to_canonical_parses_single_modality_part() {
        // The union fix: a text-only part parses into the canonical
        // Text variant (the old intersection form could not).
        let msg = ChatMessage::from_openai(&serde_json::json!({
            "role": "user",
            "content": [{"type": "text", "text": "hi"}],
        }))
        .unwrap();
        let canonical = msg.to_canonical().expect("text part parses");
        assert_eq!(canonical.role, ChatCompletionRole::User);
        assert_eq!(
            canonical.content,
            Some(ChatCompletionMessageContent::Parts(vec![
                ChatCompletionMessageContentPart::Text(ChatCompletionMessageContentText {
                    content_type: ChatCompletionMessageContentType::Text,
                    text: "hi".to_string(),
                })
            ]))
        );
    }

    #[test]
    fn chat_completions_body_messages_are_byte_identical() {
        // Canonical round-trip keeps the wire form: plain strings,
        // single-modality text and image parts serialize back exactly.
        let parts = serde_json::json!([
            {"type": "text", "text": "Look at this"},
            {"type": "image_url", "image_url": {"url": "https://example.invalid/cat.png"}},
        ]);
        let msg = ChatMessage::from_openai(&serde_json::json!({
            "role": "user", "content": parts,
        }))
        .unwrap();
        let body = chat_completions_body(&[msg], 256, &SamplingParams::default(), "tiny-model");
        assert_eq!(body["messages"][0]["content"], parts);
        assert_eq!(body["messages"][0]["role"], serde_json::json!("user"));
    }

    #[test]
    fn chat_completions_body_multi_field_part_stays_verbatim() {
        // A part carrying fields of more than one modality parses as the
        // variant its `type` selects, which would drop the other fields
        // — so the wire form falls back to the verbatim array.
        let parts = serde_json::json!([
            {"type": "text", "text": "Look at this",
             "image_url": {"url": "https://example.invalid/cat.png"}},
        ]);
        let msg = ChatMessage::from_openai(&serde_json::json!({
            "role": "user", "content": parts,
        }))
        .unwrap();
        let body = chat_completions_body(&[msg], 256, &SamplingParams::default(), "tiny-model");
        assert_eq!(body["messages"][0]["content"], parts);
    }

    #[test]
    fn chat_completions_body_unknown_role_stays_verbatim() {
        // No canonical role exists for "developer": the message passes
        // through exactly as before.
        let msg = ChatMessage {
            role: "developer".to_string(),
            content: "hi".to_string(),
            content_parts: None,
        };
        let body = chat_completions_body(&[msg], 256, &SamplingParams::default(), "tiny-model");
        assert_eq!(
            body["messages"][0],
            serde_json::json!({"role": "developer", "content": "hi"})
        );
    }

    #[test]
    fn chat_messages_with_sampling_builtin() {
        let engine = Engine::start(EngineConfig::default());
        // Invalid sampling fails fast, before the worker is touched: no
        // model is loaded here, yet the error names the field.
        let err = engine
            .chat_messages_with_sampling(
                vec![ChatMessage::text("user", "hi")],
                true,
                64,
                SamplingParams {
                    temperature: Some(5.0),
                    ..Default::default()
                },
            )
            .unwrap_err();
        assert!(err.to_string().contains("temperature"), "got {err}");
        if find_llama_server(None, None).is_some() {
            engine.shutdown();
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        let model_path = dir.path().join("tiny-Q4_K_M.gguf");
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        bytes.extend_from_slice(&(key.len() as u64).to_le_bytes());
        bytes.extend_from_slice(key);
        bytes.extend_from_slice(&8u32.to_le_bytes());
        let val = b"llama";
        bytes.extend_from_slice(&(val.len() as u64).to_le_bytes());
        bytes.extend_from_slice(val);
        std::fs::write(&model_path, bytes).unwrap();
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(0, 0, "cpu")
            })
            .unwrap();
        // Valid sampling is accepted; the builtin stays deterministic and
        // labeled, and the arithmetic path still works.
        let reply = engine
            .chat_messages_with_sampling(
                vec![ChatMessage::text("user", "What is 21 * 2?")],
                true,
                128,
                SamplingParams {
                    temperature: Some(0.7),
                    top_p: Some(0.9),
                    seed: Some(42),
                    ..Default::default()
                },
            )
            .unwrap();
        assert!(reply.text.contains("42"), "got {}", reply.text);
        assert_eq!(reply.engine, "builtin-microeval");
        // max_tokens IS honoured by the builtin: a long echo reply is cut
        // to the token cap (the worker clamps the floor at 16).
        let long_prompt = "The quick brown fox jumps over the lazy dog. \
            Pack my box with five dozen liquor jugs. \
            How vexingly quick daft zebras jump! \
            What is the weather today?";
        let reply = engine
            .chat_messages_with_sampling(
                vec![ChatMessage::text("user", long_prompt)],
                true,
                16,
                SamplingParams::default(),
            )
            .unwrap();
        assert_eq!(reply.engine, "builtin-microeval");
        assert!(
            tokenize(&reply.text).len() <= 16,
            "reply has {} tokens: {}",
            tokenize(&reply.text).len(),
            reply.text
        );
        assert_eq!(reply.tokens_generated, tokenize(&reply.text).len() as u64);
        engine.shutdown();
    }

    #[test]
    fn parse_llama_chat_usage_reads_usage_and_timings() {
        let json = serde_json::json!({
            "usage": {"prompt_tokens": 17, "completion_tokens": 42, "total_tokens": 59},
            "timings": {"prompt_n": 17, "prompt_ms": 85.0, "predicted_n": 42, "predicted_ms": 4200.0},
        });
        let (prompt, completion, prompt_speed) =
            parse_llama_chat_usage(&json, "fallback text here");
        assert_eq!(prompt, 17);
        assert_eq!(completion, 42);
        assert!((prompt_speed - 200.0).abs() < 1e-6, "got {prompt_speed}");
    }

    #[test]
    fn parse_llama_chat_usage_falls_back_without_usage_or_timings() {
        // No usage object: prompt tokens fall back to the whitespace
        // estimate of the prompt text; no timings: prompt speed is 0.0
        // (unknown), never a fabricated measurement.
        let json = serde_json::json!({"choices": []});
        let (prompt, completion, prompt_speed) =
            parse_llama_chat_usage(&json, "one two three four");
        assert_eq!(prompt, 4);
        assert_eq!(completion, 0);
        assert_eq!(prompt_speed, 0.0);
        // Timings present but prompt_ms is 0: still 0.0, no division.
        let json = serde_json::json!({
            "usage": {"prompt_tokens": 9, "completion_tokens": 3},
            "timings": {"prompt_n": 9, "prompt_ms": 0.0},
        });
        let (prompt, completion, prompt_speed) = parse_llama_chat_usage(&json, "ignored");
        assert_eq!((prompt, completion, prompt_speed), (9, 3, 0.0));
    }

    #[test]
    fn builtin_chat_reply_carries_prompt_tokens() {
        if find_llama_server(None, None).is_some() {
            return; // builtin-only assertion
        }
        let engine = Engine::start(EngineConfig::default());
        let dir = tempfile::tempdir().unwrap();
        let model_path = dir.path().join("tiny-Q4_K_M.gguf");
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        bytes.extend_from_slice(&(key.len() as u64).to_le_bytes());
        bytes.extend_from_slice(key);
        bytes.extend_from_slice(&8u32.to_le_bytes());
        let val = b"llama";
        bytes.extend_from_slice(&(val.len() as u64).to_le_bytes());
        bytes.extend_from_slice(val);
        std::fs::write(&model_path, bytes).unwrap();
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(0, 0, "cpu")
            })
            .unwrap();
        let reply = engine
            .chat_messages_with_sampling(
                vec![ChatMessage::text("user", "What is 21 * 2?")],
                true,
                128,
                SamplingParams::default(),
            )
            .unwrap();
        assert_eq!(reply.engine, "builtin-microeval");
        // "What is 21 * 2?" tokenizes to What/is/21/*/2/? — 6 tokens
        // (the estimator emits each punctuation char as its own token).
        assert_eq!(reply.prompt_tokens, 6);
        // The builtin has no timed prompt pass: unknown, reported 0.0.
        assert_eq!(reply.prompt_tok_per_sec, 0.0);
        assert!(reply.tokens_generated > 0);
        assert!(reply.tok_per_sec > 0.0);
        engine.shutdown();
    }

    #[test]
    fn chat_messages_multimodal_builtin_uses_text_part() {
        if find_llama_server(None, None).is_some() {
            return; // builtin-only assertion
        }
        let engine = Engine::start(EngineConfig::default());
        let dir = tempfile::tempdir().unwrap();
        let model_path = dir.path().join("tiny-Q4_K_M.gguf");
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        bytes.extend_from_slice(&(key.len() as u64).to_le_bytes());
        bytes.extend_from_slice(key);
        bytes.extend_from_slice(&8u32.to_le_bytes());
        let val = b"llama";
        bytes.extend_from_slice(&(val.len() as u64).to_le_bytes());
        bytes.extend_from_slice(val);
        std::fs::write(&model_path, bytes).unwrap();
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(0, 0, "cpu")
            })
            .unwrap();
        let msg = ChatMessage::from_openai(&serde_json::json!({
            "role": "user",
            "content": [
                {"type": "text", "text": "What is 21 * 2?"},
                {"type": "image_url", "image_url": {"url": "data:image/png;base64,iVBORw0KGgo="}}
            ]
        }))
        .unwrap();
        let reply = engine.chat_messages(vec![msg], true, 128).unwrap();
        // The builtin answered from the extracted text part alone.
        assert!(reply.text.contains("42"), "got {}", reply.text);
        assert_eq!(reply.engine, "builtin-microeval");
        engine.shutdown();
    }

    #[test]
    fn load_missing_file_fails() {
        let engine = Engine::start(EngineConfig::default());
        let err = engine
            .load(LoadRequest {
                path: "/nonexistent/model.gguf".into(),
                ..req_for(2048, 0, "cpu")
            })
            .unwrap_err();
        assert!(err.to_string().contains("not found"));
        engine.shutdown();
    }

    #[test]
    fn idle_timeout_config() {
        let engine = Engine::start(EngineConfig {
            idle_secs: 42,
            ..Default::default()
        });
        assert_eq!(engine.status().unwrap().idle_timeout_secs, 42);
        engine.set_idle_secs(600);
        std::thread::sleep(Duration::from_millis(100));
        assert_eq!(engine.status().unwrap().idle_timeout_secs, 600);
        engine.shutdown();
    }

    fn synthetic_info() -> vibe_local_core::gguf::GgufInfo {
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        let mut info = vibe_local_core::gguf::parse_reader(std::io::Cursor::new(bytes)).unwrap();
        info.ram = vec![
            vibe_local_core::gguf::ContextRam {
                ctx: 2048,
                weights_mb: 4000.0,
                kv_cache_mb: 100.0,
                compute_mb: 200.0,
                total_mb: 4300.0,
            },
            vibe_local_core::gguf::ContextRam {
                ctx: 4096,
                weights_mb: 4000.0,
                kv_cache_mb: 200.0,
                compute_mb: 200.0,
                total_mb: 4400.0,
            },
            vibe_local_core::gguf::ContextRam {
                ctx: 8192,
                weights_mb: 4000.0,
                kv_cache_mb: 400.0,
                compute_mb: 200.0,
                total_mb: 4600.0,
            },
            vibe_local_core::gguf::ContextRam {
                ctx: 16384,
                weights_mb: 4000.0,
                kv_cache_mb: 800.0,
                compute_mb: 200.0,
                total_mb: 5000.0,
            },
        ];
        info
    }

    fn synthetic_gguf(dir: &Path, name: &str, arch: &str) -> PathBuf {
        let model_path = dir.join(name);
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&1u64.to_le_bytes());
        let key = b"general.architecture";
        bytes.extend_from_slice(&(key.len() as u64).to_le_bytes());
        bytes.extend_from_slice(key);
        bytes.extend_from_slice(&8u32.to_le_bytes());
        bytes.extend_from_slice(&(arch.len() as u64).to_le_bytes());
        bytes.extend_from_slice(arch.as_bytes());
        std::fs::write(&model_path, bytes).unwrap();
        model_path
    }

    #[test]
    fn bitnet_model_without_binary_fails_honestly() {
        let dir = tempfile::tempdir().unwrap();
        let model_path = synthetic_gguf(dir.path(), "ggml-model-i2_s.gguf", "bitnet");
        let engine = Engine::start(EngineConfig {
            llama_server_path: None,
            bitnet_server_path: Some(dir.path().join("no-such-bitnet-server")),
            android_lib_dir: Some(dir.path().join("no-lib-dir")),
            internal_port: 20197,
            idle_secs: 300,
        });
        // PATH could theoretically carry a real bitnet-server on a dev
        // machine; the honest-error path only applies when none resolves.
        if crate::bitnet::resolve_server_path(
            Some(&dir.path().join("no-such-bitnet-server")),
            Some(&dir.path().join("no-lib-dir")),
        )
        .is_some()
        {
            engine.shutdown();
            return;
        }
        let err = engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(2048, 0, "cpu")
            })
            .unwrap_err();
        assert!(
            err.to_string()
                .contains("bitnet.cpp server binary not found"),
            "got {err}"
        );
        // Never silently loaded on micro-eval/llama.
        assert!(engine.status().unwrap().loaded_model.is_none());
        engine.shutdown();
    }

    /// Spawn/health/chat wiring against a fake bitnet server speaking
    /// the same HTTP API: proves routing, spawn, /health polling and
    /// the chat proxy without the real ARM binary.
    #[cfg(unix)]
    #[test]
    fn bitnet_model_spawns_sidecar_and_chats() {
        use std::os::unix::fs::PermissionsExt;
        let dir = tempfile::tempdir().unwrap();
        let model_path = synthetic_gguf(dir.path(), "ggml-model-i2_s.gguf", "bitnet");
        let fake = dir.path().join("bitnet-server");
        std::fs::write(
            &fake,
            "#!/usr/bin/env python3\n\
             import sys, json\n\
             from http.server import BaseHTTPRequestHandler, HTTPServer\n\
             port = int(sys.argv[sys.argv.index('--port') + 1])\n\
             class H(BaseHTTPRequestHandler):\n\
             \x20   def log_message(self, *a): pass\n\
             \x20   def do_GET(self):\n\
             \x20       body = b'{\"status\":\"ok\"}'\n\
             \x20       self.send_response(200); self.send_header('Content-Type','application/json')\n\
             \x20       self.send_header('Content-Length', str(len(body))); self.end_headers()\n\
             \x20       self.wfile.write(body)\n\
             \x20   def do_POST(self):\n\
             \x20       n = int(self.headers.get('Content-Length', 0)); self.rfile.read(n)\n\
             \x20       body = json.dumps({'choices':[{'message':{'content':'bitnet hello'}}],\n\
             \x20           'usage':{'prompt_tokens':3,'completion_tokens':2}}).encode()\n\
             \x20       self.send_response(200); self.send_header('Content-Type','application/json')\n\
             \x20       self.send_header('Content-Length', str(len(body))); self.end_headers()\n\
             \x20       self.wfile.write(body)\n\
             HTTPServer(('127.0.0.1', port), H).serve_forever()\n",
        )
        .unwrap();
        std::fs::set_permissions(&fake, std::fs::Permissions::from_mode(0o755)).unwrap();
        let engine = Engine::start(EngineConfig {
            llama_server_path: None,
            bitnet_server_path: Some(fake),
            android_lib_dir: None,
            internal_port: 20196,
            idle_secs: 300,
        });
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                ..req_for(2048, 0, "cpu")
            })
            .unwrap();
        let status = engine.status().unwrap();
        assert_eq!(status.engine, "bitnet-server");
        assert_eq!(status.backend, "bitnet");
        assert!(status.server_pid.is_some());
        let reply = engine.chat("hi", true, 32).unwrap();
        assert_eq!(reply.text, "bitnet hello");
        assert_eq!(reply.engine, "bitnet-server");
        engine.shutdown();
    }

    fn req_for(ctx: u32, ngl: u32, backend: &str) -> LoadRequest {
        LoadRequest {
            path: "m.gguf".into(),
            backend: backend.into(),
            ngl,
            ctx,
            draft_model_path: None,
            draft_ngl: None,
            draft_max: None,
            mmproj_path: None,
            embedding: false,
            pooling: None,
            backend_kind: None,
            n_batch: None,
            n_ubatch: None,
            n_threads: None,
            use_mlock: None,
            use_mmap: None,
            flash_attn: None,
            cache_type_k: None,
            cache_type_v: None,
            use_npu: None,
        }
    }

    #[test]
    fn auto_context_picks_largest_safe_window() {
        let info = synthetic_info();
        let mut hw = vibe_local_core::hardware::HardwareProbe::scan();
        hw.ram_free_mb = 5200; // 5200 - 512 margin = 4688 -> 8192 fits, 16384 not
        hw.gpus.clear();
        assert_eq!(auto_context(&info, &req_for(0, 0, "cpu"), &hw), 8192);
        // VRAM path: 8GB card offloading -> 16384 (5000MB) fits in 8192-512.
        hw.gpus.push(vibe_local_core::hardware::GpuInfo {
            name: "Test GPU".into(),
            vendor: "test".into(),
            vram_mb: Some(8192),
            backend: "vulkan".into(),
        });
        assert_eq!(auto_context(&info, &req_for(0, 99, "vulkan"), &hw), 16384);
        // Tiny budget: nothing fits -> smallest estimate, never a fake big ctx.
        hw.ram_free_mb = 1024;
        hw.gpus.clear();
        assert_eq!(auto_context(&info, &req_for(0, 0, "cpu"), &hw), 2048);
        // Trained context cap is respected.
        let mut capped = synthetic_info();
        capped.context_length = Some(4096);
        hw.ram_free_mb = 32000;
        assert_eq!(auto_context(&capped, &req_for(0, 0, "cpu"), &hw), 4096);
        // No estimates at all -> conservative 2048.
        let mut empty = synthetic_info();
        empty.ram.clear();
        assert_eq!(auto_context(&empty, &req_for(0, 0, "cpu"), &hw), 2048);
    }

    #[test]
    fn load_request_serde_defaults() {
        let req: LoadRequest = serde_json::from_str(r#"{"path":"m.gguf"}"#).unwrap();
        assert_eq!(req.ctx, 0, "omitted ctx must mean auto-size");
        assert_eq!(req.backend, "cpu");
        assert!(req.draft_model_path.is_none());
        let full: LoadRequest = serde_json::from_str(
            r#"{"path":"m.gguf","ctx":8192,"draft_model_path":"d.gguf","draft_ngl":99,"draft_max":16}"#,
        )
        .unwrap();
        assert_eq!(full.draft_max, Some(16));
        assert_eq!(full.draft_ngl, Some(99));
        // mmproj / embedding default to absent/false when omitted.
        assert!(req.mmproj_path.is_none());
        assert!(!req.embedding);
        let vision: LoadRequest = serde_json::from_str(
            r#"{"path":"m.gguf","mmproj_path":"mmproj.gguf","embedding":true}"#,
        )
        .unwrap();
        assert_eq!(vision.mmproj_path.as_deref(), Some("mmproj.gguf"));
        assert!(vision.embedding);
        // And they serialize back only when set.
        let plain = serde_json::to_string(&req).unwrap();
        assert!(!plain.contains("mmproj_path"));
        assert!(!plain.contains("embedding"));
        let vision_json = serde_json::to_string(&vision).unwrap();
        assert!(vision_json.contains("\"mmproj_path\":\"mmproj.gguf\""));
        assert!(vision_json.contains("\"embedding\":true"));
        // backend_kind defaults to None (legacy llama-server path) and
        // round-trips when set.
        assert!(req.backend_kind.is_none());
        let sdt: LoadRequest =
            serde_json::from_str(r#"{"path":"m.sdt.json","backend_kind":"sdt"}"#).unwrap();
        assert_eq!(sdt.backend_kind, Some(BackendKind::Sdt));
        assert!(
            serde_json::to_string(&sdt)
                .unwrap()
                .contains("\"backend_kind\":\"sdt\"")
        );
        // Advanced load fields default to None and round-trip when set.
        assert!(req.n_batch.is_none());
        assert!(req.flash_attn.is_none());
        let adv: LoadRequest = serde_json::from_str(
            r#"{"path":"m.gguf","n_batch":1024,"n_ubatch":512,"n_threads":4,"use_mlock":true,"use_mmap":false,"flash_attn":"on","cache_type_k":"q8_0","cache_type_v":"q4_0"}"#,
        )
        .unwrap();
        assert_eq!(adv.n_batch, Some(1024));
        assert_eq!(adv.n_ubatch, Some(512));
        assert_eq!(adv.n_threads, Some(4));
        assert_eq!(adv.use_mlock, Some(true));
        assert_eq!(adv.use_mmap, Some(false));
        assert_eq!(adv.flash_attn.as_deref(), Some("on"));
        assert_eq!(adv.cache_type_k.as_deref(), Some("q8_0"));
        assert_eq!(adv.cache_type_v.as_deref(), Some("q4_0"));
        let adv_json = serde_json::to_string(&adv).unwrap();
        assert!(adv_json.contains("\"n_batch\":1024"));
        assert!(adv_json.contains("\"flash_attn\":\"on\""));
        assert!(!plain.contains("n_batch"));
    }

    #[test]
    fn load_request_validate_rejects_bad_advanced_params() {
        let mut req = req_for(2048, 0, "cpu");
        assert!(req.validate().is_ok(), "all-absent must validate");
        req.n_batch = Some(0);
        assert!(req.validate().unwrap_err().to_string().contains("n_batch"));
        req.n_batch = Some(4097);
        assert!(req.validate().unwrap_err().to_string().contains("n_batch"));
        req.n_batch = Some(512);
        req.n_ubatch = Some(0);
        assert!(req.validate().unwrap_err().to_string().contains("n_ubatch"));
        req.n_ubatch = Some(1024);
        assert!(
            req.validate().unwrap_err().to_string().contains("n_ubatch"),
            "ubatch above batch must fail"
        );
        req.n_ubatch = Some(512);
        req.n_threads = Some(0);
        assert!(
            req.validate()
                .unwrap_err()
                .to_string()
                .contains("n_threads")
        );
        req.n_threads = Some(257);
        assert!(
            req.validate()
                .unwrap_err()
                .to_string()
                .contains("n_threads")
        );
        req.n_threads = Some(4);
        req.flash_attn = Some("maybe".into());
        assert!(
            req.validate()
                .unwrap_err()
                .to_string()
                .contains("flash_attn")
        );
        req.flash_attn = Some("auto".into());
        req.cache_type_k = Some("q8_1".into());
        assert!(
            req.validate()
                .unwrap_err()
                .to_string()
                .contains("cache_type_k")
        );
        req.cache_type_k = Some("q8_0".into());
        req.cache_type_v = Some("fp8".into());
        assert!(
            req.validate()
                .unwrap_err()
                .to_string()
                .contains("cache_type_v")
        );
        req.cache_type_v = Some("f16".into());
        assert!(req.validate().is_ok(), "a full valid set must validate");
        req.pooling = Some("rank".into());
        assert!(req.validate().unwrap_err().to_string().contains("pooling"));
        req.pooling = Some("mean".into());
        assert!(req.validate().is_ok(), "mean is a valid pooling");
    }

    #[test]
    fn server_args_defaults_match_today() {
        let args = server_args(&req_for(4096, 99, "cpu"), 20129);
        assert_eq!(
            args,
            vec![
                "-m",
                "m.gguf",
                "--host",
                "127.0.0.1",
                "--port",
                "20129",
                "-ngl",
                "99",
                "-c",
                "4096",
                "-np",
                "1",
            ],
            "no advanced fields set must produce exactly today's args"
        );
    }

    #[test]
    fn server_args_forward_advanced_params() {
        let mut req = req_for(4096, 0, "cpu");
        req.n_batch = Some(1024);
        req.n_ubatch = Some(512);
        req.n_threads = Some(4);
        req.use_mlock = Some(true);
        req.use_mmap = Some(false);
        req.flash_attn = Some("on".into());
        req.cache_type_k = Some("q8_0".into());
        req.cache_type_v = Some("q4_0".into());
        req.pooling = Some("mean".into());
        let args = server_args(&req, 20129);
        let joined = args.join(" ");
        assert!(joined.contains("--batch-size 1024"), "{joined}");
        assert!(joined.contains("--ubatch-size 512"), "{joined}");
        assert!(joined.contains("--threads 4"), "{joined}");
        assert!(joined.contains("--mlock"), "{joined}");
        assert!(joined.contains("--no-mmap"), "{joined}");
        assert!(joined.contains("--flash-attn on"), "{joined}");
        assert!(joined.contains("--cache-type-k q8_0"), "{joined}");
        assert!(joined.contains("--cache-type-v q4_0"), "{joined}");
        assert!(joined.contains("--pooling mean"), "{joined}");
        // Explicit false/true the other way round must NOT emit the flags.
        let mut req2 = req_for(4096, 0, "cpu");
        req2.use_mlock = Some(false);
        req2.use_mmap = Some(true);
        let joined2 = server_args(&req2, 20129).join(" ");
        assert!(!joined2.contains("--mlock"), "{joined2}");
        assert!(!joined2.contains("--no-mmap"), "{joined2}");
    }

    #[test]
    fn load_request_from_json_value_is_lenient() {
        let value = serde_json::json!({
            "path": "m.gguf",
            "n_batch": 512,
            "n_threads": "not-a-number",
            "flash_attn": "off",
        });
        let req = LoadRequest::from_json_value(&value);
        assert_eq!(req.path, "m.gguf");
        assert_eq!(req.n_batch, Some(512));
        assert_eq!(req.n_threads, None, "wrong-typed falls back to None");
        assert_eq!(req.flash_attn.as_deref(), Some("off"));
        assert!(req.n_ubatch.is_none());
    }

    #[test]
    fn non_llama_backend_kind_rejected_before_file_checks() {
        // The guard runs before the model-file check, so no fixture file
        // is needed: the error must name the backend, not the missing file.
        let engine = Engine::start(EngineConfig::default());
        let mut req = req_for(0, 0, "cpu");
        req.path = "does-not-exist.sdt.json".into();
        req.backend_kind = Some(BackendKind::Sdt);
        let err = engine.load(req).unwrap_err();
        assert!(
            err.to_string().contains("execution is not wired yet"),
            "expected backend rejection, got {err}"
        );
        engine.shutdown();
    }

    #[test]
    fn draft_model_validated_on_load() {
        let dir = tempfile::tempdir().unwrap();
        let model_path = dir.path().join("tiny-Q4_K_M.gguf");
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        std::fs::write(&model_path, &bytes).unwrap();

        let engine = Engine::start(EngineConfig::default());
        // Missing draft file is rejected before any spawn.
        let err = engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                draft_model_path: Some(dir.path().join("nope.gguf").to_string_lossy().into_owned()),
                ..req_for(2048, 0, "cpu")
            })
            .unwrap_err();
        assert!(err.to_string().contains("draft model file not found"));
        // Invalid draft header is rejected too.
        let bad_draft = dir.path().join("bad.gguf");
        std::fs::write(&bad_draft, b"not a gguf").unwrap();
        assert!(
            engine
                .load(LoadRequest {
                    path: model_path.to_string_lossy().into_owned(),
                    draft_model_path: Some(bad_draft.to_string_lossy().into_owned()),
                    ..req_for(2048, 0, "cpu")
                })
                .is_err()
        );
        if find_llama_server(None, None).is_none() {
            // Valid draft loads in builtin mode; ctx 0 auto-resolves.
            let draft = dir.path().join("draft-Q4_K_M.gguf");
            std::fs::write(&draft, &bytes).unwrap();
            engine
                .load(LoadRequest {
                    path: model_path.to_string_lossy().into_owned(),
                    draft_model_path: Some(draft.to_string_lossy().into_owned()),
                    draft_max: Some(16),
                    ..req_for(0, 0, "cpu")
                })
                .unwrap();
            assert!(engine.status().unwrap().loaded_model.is_some());
            engine.unload();
        }
        engine.shutdown();
    }

    fn tiny_gguf(dir: &std::path::Path, name: &str) -> PathBuf {
        let path = dir.join(name);
        let mut bytes = Vec::new();
        bytes.extend_from_slice(&vibe_local_core::gguf::GGUF_MAGIC.to_le_bytes());
        bytes.extend_from_slice(&3u32.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        bytes.extend_from_slice(&0u64.to_le_bytes());
        std::fs::write(&path, &bytes).unwrap();
        path
    }

    #[test]
    fn mmproj_validated_on_load() {
        let dir = tempfile::tempdir().unwrap();
        let model_path = tiny_gguf(dir.path(), "tiny-Q4_K_M.gguf");
        let engine = Engine::start(EngineConfig::default());
        // Missing mmproj file is rejected before any spawn.
        let err = engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                mmproj_path: Some(
                    dir.path()
                        .join("no-mmproj.gguf")
                        .to_string_lossy()
                        .into_owned(),
                ),
                ..req_for(2048, 0, "cpu")
            })
            .unwrap_err();
        assert!(err.to_string().contains("mmproj file not found"), "{err}");
        // Invalid mmproj header is rejected too.
        let bad = dir.path().join("bad-mmproj.gguf");
        std::fs::write(&bad, b"not a gguf").unwrap();
        assert!(
            engine
                .load(LoadRequest {
                    path: model_path.to_string_lossy().into_owned(),
                    mmproj_path: Some(bad.to_string_lossy().into_owned()),
                    ..req_for(2048, 0, "cpu")
                })
                .is_err()
        );
        if find_llama_server(None, None).is_none() {
            // Valid mmproj + embedding flag load in builtin mode and are
            // reported in the engine status.
            let mmproj = tiny_gguf(dir.path(), "mmproj-F16.gguf");
            engine
                .load(LoadRequest {
                    path: model_path.to_string_lossy().into_owned(),
                    mmproj_path: Some(mmproj.to_string_lossy().into_owned()),
                    embedding: true,
                    backend_kind: None,
                    ..req_for(2048, 0, "cpu")
                })
                .unwrap();
            let status = engine.status().unwrap();
            assert!(status.has_vision);
            assert!(status.has_embeddings);
            engine.unload();
            let status = engine.status().unwrap();
            assert!(!status.has_vision);
            assert!(!status.has_embeddings);
        }
        engine.shutdown();
    }

    #[test]
    fn load_embedding_model_builtin() {
        let dir = tempfile::tempdir().unwrap();
        let model = serde_json::json!({
            "id": "bge-m3",
            "context": 1024,
            "pooling": "mean",
            "min_engine": "b11454",
            "engine": "llamacpp-upstream",
            "format": "gguf",
            "files": [
                {"path": "bge-m3-q8_0.gguf", "role": "model", "bytes": 600,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            ],
        });
        let engine = Engine::start(EngineConfig::default());
        // The readiness floor refuses before anything is spawned.
        let err = engine
            .load_embedding_model(model.clone(), dir.path(), Some("b11443".into()))
            .unwrap_err();
        assert!(err.to_string().contains("b11454"), "{err}");
        if find_llama_server(None, None).is_some() {
            engine.shutdown();
            return;
        }
        // The model file must exist for the load to proceed.
        let err = engine
            .load_embedding_model(model.clone(), dir.path(), Some("b11454".into()))
            .unwrap_err();
        assert!(err.to_string().contains("model file not found"), "{err}");
        // With the file in place the catalog load succeeds in builtin
        // mode and the status reports the embedding flag.
        let model_dir = dir.path().join("embedding/models/bge-m3");
        std::fs::create_dir_all(&model_dir).unwrap();
        tiny_gguf(&model_dir, "bge-m3-q8_0.gguf");
        engine
            .load_embedding_model(model.clone(), dir.path(), Some("b11454".into()))
            .unwrap();
        let status = engine.status().unwrap();
        assert!(status.has_embeddings);
        assert!(
            status
                .loaded_model
                .as_deref()
                .unwrap()
                .ends_with("embedding/models/bge-m3/bge-m3-q8_0.gguf")
        );
        assert!(crate::embedding::is_active(
            status.loaded_model.as_deref(),
            &model,
            dir.path()
        ));
        engine.shutdown();
    }

    #[test]
    fn load_decision_model_builtin() {
        let dir = tempfile::tempdir().unwrap();
        let model = serde_json::json!({
            "id": "clef-flash",
            "engine": "llamacpp-upstream",
            "format": "gguf",
            "context": 8192,
            "min_engine": "b11418",
            "files": [
                {"path": "Clef-Flash-Q4_K_M.gguf", "role": "model", "bytes": 6000,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
                {"path": "mmproj-Clef-Flash-Q8_0.gguf", "role": "mmproj", "bytes": 600,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            ],
        });
        let checkpoint = serde_json::json!({
            "id": "laya-multilingual",
            "engine": "llamacpp",
            "format": "checkpoint",
            "context": 1024,
            "min_engine": "b10269-1.7.0",
            "files": [],
        });
        let engine = Engine::start(EngineConfig::default());
        // The readiness floor refuses before anything is spawned.
        let err = engine
            .load_decision_model(model.clone(), dir.path(), Some("b11370".into()))
            .unwrap_err();
        assert!(err.to_string().contains("b11418"), "{err}");
        if find_llama_server(None, None).is_some() {
            engine.shutdown();
            return;
        }
        // A checkpoint model resolves to its folder, which the stock
        // engine cannot load as a file.
        let err = engine
            .load_decision_model(checkpoint, dir.path(), None)
            .unwrap_err();
        assert!(err.to_string().contains("model file not found"), "{err}");
        // The model file must exist for the load to proceed.
        let err = engine
            .load_decision_model(model.clone(), dir.path(), Some("b11418".into()))
            .unwrap_err();
        assert!(err.to_string().contains("model file not found"), "{err}");
        // With both files in place the catalog load succeeds in builtin
        // mode, with the projector reported as vision.
        let model_dir = dir.path().join("decision/models/clef-flash");
        std::fs::create_dir_all(&model_dir).unwrap();
        tiny_gguf(&model_dir, "Clef-Flash-Q4_K_M.gguf");
        tiny_gguf(&model_dir, "mmproj-Clef-Flash-Q8_0.gguf");
        engine
            .load_decision_model(model.clone(), dir.path(), Some("b11418".into()))
            .unwrap();
        let status = engine.status().unwrap();
        assert!(status.has_vision);
        assert!(!status.has_embeddings);
        assert!(
            status
                .loaded_model
                .as_deref()
                .unwrap()
                .ends_with("decision/models/clef-flash/Clef-Flash-Q4_K_M.gguf")
        );
        assert!(crate::decision::is_active(
            status.loaded_model.as_deref(),
            &model,
            dir.path()
        ));
        engine.shutdown();
    }

    #[test]
    fn embeddings_builtin_deterministic() {
        let engine = Engine::start(EngineConfig::default());
        // No model loaded yet.
        assert!(engine.embeddings(vec!["hello".into()]).is_err());
        // Boundary validation happens before the worker is touched.
        assert!(engine.embeddings(vec![]).is_err());
        assert!(engine.embeddings(vec!["  ".into()]).is_err());
        assert!(
            engine
                .embeddings(vec!["x".to_string(); MAX_EMBED_INPUTS + 1])
                .is_err()
        );
        if find_llama_server(None, None).is_some() {
            engine.shutdown();
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        let model_path = tiny_gguf(dir.path(), "tiny-Q4_K_M.gguf");
        engine
            .load(LoadRequest {
                path: model_path.to_string_lossy().into_owned(),
                embedding: true,
                backend_kind: None,
                ..req_for(2048, 0, "cpu")
            })
            .unwrap();
        let reply = engine
            .embeddings(vec!["hello world".into(), "another text".into()])
            .unwrap();
        assert_eq!(reply.engine, "builtin-microeval");
        assert_eq!(reply.vectors.len(), 2);
        assert_eq!(reply.vectors[0].len(), crate::microeval::DET_EMBED_DIM);
        assert_ne!(reply.vectors[0], reply.vectors[1]);
        assert!(reply.prompt_tokens > 0);
        // Deterministic across calls.
        let again = engine.embeddings(vec!["hello world".into()]).unwrap();
        assert_eq!(again.vectors[0], reply.vectors[0]);
        engine.shutdown();
    }

    #[test]
    fn find_llama_server_android_lib_dir() {
        // Skip if the ambient environment already resolves a server (env
        // var or PATH): the lib-dir assertions below assume nothing else
        // wins over the packaged binary.
        if std::env::var_os("VIBE_LLAMA_SERVER").is_some()
            || find_llama_server(None, None).is_some()
        {
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        // An empty lib dir changes nothing.
        assert_eq!(find_llama_server(None, Some(dir.path())), None);
        // A packaged libllama_server.so is found.
        let lib = dir.path().join(LLAMA_SERVER_ANDROID_LIB);
        std::fs::write(&lib, b"fake").unwrap();
        assert_eq!(find_llama_server(None, Some(dir.path())), Some(lib.clone()));
        // An explicit path still wins over the packaged binary.
        let explicit = dir.path().join("my-server");
        std::fs::write(&explicit, b"fake").unwrap();
        assert_eq!(
            find_llama_server(Some(&explicit), Some(dir.path())),
            Some(explicit)
        );
        // A missing lib dir is ignored, like an empty one.
        assert_eq!(
            find_llama_server(None, Some(&dir.path().join("missing"))),
            None
        );
    }

    #[test]
    fn ensure_executable_adds_exec_bit() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("llama-server");
        std::fs::write(&path, b"fake").unwrap();
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o644)).unwrap();
            ensure_executable(&path);
            assert_ne!(
                std::fs::metadata(&path).unwrap().permissions().mode() & 0o111,
                0
            );
        }
    }
}
