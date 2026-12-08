//! Canonical sampling defaults and model-family recommended samplers.
//!
//! Ported from the reference app's `web-app/src/lib/sampling-defaults.ts` +
//! `predefinedParams.ts` (reference clone at HEAD `2c4f6d2`) as Wave C
//! Job 2, by file-level extraction (see below). End state is `replace`:
//! these defaults become Rust constants/defaults in the engine, and
//! Kotlin mirrors them for the UI sliders. No TypeScript caller survives
//! in this app.
//!
//! # How it was verified
//!
//! The two files were bridged with `rust-anything` (napi scaffolding,
//! kind re-decided per unit: the consumer is Kotlin/JNI via the Rust
//! engine, not JS — the napi bindings are throwaway verification
//! scaffolding and are NOT in this crate) and gated in
//! `~/workspace/.scratch/ra-orig-sampling/rust/`:
//!
//! * `sampling-defaults-rs`: `diff` 417/417 cases, `gate` passed
//!   (held-out: 73 fresh inputs match, seed 9264257).
//! * `predefinedparams-rs`: `diff` 464/464 cases, `gate` passed
//!   (held-out: 55 fresh + 100 perturbed inputs match, seed 485179613).
//!
//! `bench` on the napi bridge says 5.1x / 11.5x slower overall — that is
//! the bridge-crossing cost on nanosecond functions, not the Rust code:
//! in the engine these functions run natively with no crossing at all.
//! Do not read the bench numbers as the cost of calling them from Rust.
//!
//! The port modules here are byte-identical copies of the gated
//! `port.rs` files (modulo the crate-root `#![forbid(unsafe_code)]`,
//! which lives here, and the two `pub` items noted below); the same unit
//! tests run here. The data tables (`PARAM_SETTINGS` etc.) are the files'
//! constants, ported by hand because `bridge` only bridges functions,
//! and pinned by tests against the TypeScript source values.
//!
//! # The extraction
//!
//! `sampling-defaults.ts` imports `defaultAssistant` from the zustand
//! store `useAssistant.ts` and `paramGroups` from `predefinedParams.ts`
//! (via the `@/` tsconfig alias). The extraction, in the scratch dir,
//! rewrote those two imports to relative ones, carried over only the
//! `defaultAssistant.parameters` literal (temperature 0.7, top_k 20,
//! top_p 0.8, repeat_penalty 1.12 — `defaultAssistant` is never mutated
//! in place, so the literal is constant), and declared the `Assistant`
//! type explicitly with just the two fields the unit reads
//! (`parameters`, `sampling_overridden`), because the bridge could not
//! see through the original's global `.d.ts` declaration. `bridge`
//! follows one file per crate, so the unit gated as two crates; they are
//! merged into this one crate because the engine consumes them as one
//! sampling module.
//!
//! # Behaviour notes (ported as-is, bugs included)
//!
//! * `withDefaultSampling` drops the knobs the default leaves unset
//!   (Min P, the two OpenAI-style penalties) rather than pinning them.
//! * `hasCustomSampling` reports custom for ANY Min P / frequency /
//!   presence penalty value, because the default leaves those unset
//!   (`undefined !== value` is always true for them).
//! * `isGemma4Qat`'s `/gemma[-_ ]?4/` is unanchored, so `gemma-40-qat`
//!   counts as Gemma 4 QAT. Pinned by test, not fixed.
//! * `withDefaultSampling` takes a plain `serde_json::Value`, not
//!   `Option<Value>`: the bridge's `Option` mapping collapses JS
//!   `undefined` and `null` to the same `None` on the binary wire, but
//!   the original distinguishes them (`undefined` takes the `= {}`
//!   default, `null` throws `TypeError`). See the port's docs.

#![forbid(unsafe_code)]

pub mod js;
pub mod predefined_params;
pub mod sampling_defaults;

pub use predefined_params::{
    PARAM_CATEGORIES, PARAM_SETTINGS, ParamCategory, ParamControllerType, ParamDefault,
    ParamSetting, SAMPLING_PARAM_KEYS, is_gemma4_qat, param_group, with_recommended_sampling,
};
pub use sampling_defaults::{
    RUN_SETTINGS_SAMPLING_KEYS, default_parameters, has_custom_sampling, with_default_sampling,
};
