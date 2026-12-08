//! Decision models: paths, download task ids, engine readiness, and host
//! support — ported from the reference app.
//!
//! Ported from `web-app/src/lib/decision/` (reference clone at HEAD
//! `2c4f6d2`) as Wave H, by rust-anything. End state is `replace`: the sync
//! core is deterministic pure logic; no TypeScript caller survives in this
//! app (the consumer is Kotlin/JNI via the Rust engine), exactly like the
//! `core/src/types/*` and sampling-defaults precedents. Note: the plan's
//! §B1.4 does not name `decision/` explicitly — `replace` was chosen on the
//! task's landing pattern plus the embedding/types/sampling precedent, and
//! is flagged for the parent to confirm. The async shell stays in the
//! caller — see "What stays in the caller" below.
//!
//! # How it was verified
//!
//! The unit's three files were bridged with `rust-anything` (napi
//! scaffolding, kind re-decided per unit: the consumer is Kotlin/JNI via
//! the Rust engine, not JS — the napi bindings are throwaway verification
//! scaffolding and are NOT in this crate) and gated in
//! `~/workspace/.scratch/ra-orig-decision/rust/` — one bridge crate per
//! file, merged here into one crate because the engine consumes them as
//! one decision module:
//!
//! * `engine-rs`: `record --inputs engine-inputs.jsonl` — 1109 cases
//!   (4 threw, all `TypeError`s from null model/error reads), 100% line
//!   coverage; `diff` 1109/1109 exact; `gate` passed (held-out: 182 fresh
//!   + 150 perturbed inputs match, seed 954942170; 22 generated inputs
//!     outside the declared parameter types left out).
//! * `platform-rs`: `record --inputs platform-inputs.jsonl` — 732 cases
//!   (0 threw), 100% line coverage; `diff` 732/732 exact; `gate` passed
//!   (held-out: 56 fresh + 150 perturbed inputs match, seed 829953448;
//!   24 generated inputs outside the declared parameter types left out).
//! * `models-rs`: `record --inputs models-inputs.jsonl` — 2837 cases
//!   (7 threw, all `TypeError`s from null model reads), 100% line
//!   coverage; `diff` 2837/2837 exact; `gate` passed (held-out: 363 fresh
//!   + 350 perturbed inputs match, seed 985520080; 45 generated inputs
//!     outside the declared parameter types left out).
//!
//! `bench` on the napi bridge says 13.0x / 5.8x / 18.7x slower overall
//! (engine / platform / models) — that is the bridge-crossing cost on
//! nanosecond string functions, not the Rust code: in the engine these
//! functions run natively with no crossing at all. Do not read the bench
//! numbers as the cost of calling them from Rust.
//!
//! The port modules here are byte-identical copies of the gated
//! `port.rs` files (modulo the crate-root `#![forbid(unsafe_code)]`,
//! which lives here, and the bridge-stub header paragraph); the same
//! unit tests run here. `js.rs` is the generated helper module the
//! ports use (`undefined` / `$num` / `$utf16` markers, JS number
//! printing).
//!
//! # The extraction
//!
//! `bridge` follows one file per crate, and the unit mixes a pure sync
//! core with an async shell, so the sync core was extracted at file
//! level in the scratch dir before bridging:
//!
//! * `engine-sync.ts` is `engine.ts` verbatim except its imports,
//!   replaced by minimal local type declarations.
//! * `platform-sync.ts` is `platform.ts` with one adaptation, call shape
//!   only: the original reads the build-defined globals `IS_MACOS` /
//!   `IS_WINDOWS` / `IS_LINUX`, which cannot be an input to a recorded
//!   case. The extraction takes the OS as an explicit parameter
//!   (`"macos" | "windows" | "linux" | "other"`); the truth table is
//!   unchanged, and `'other'` is any host where none of the three flags
//!   is set — including Android, where the original falls through to
//!   `return false` (except for an unreported arch, which counts as
//!   supported). `isArmArch` is inlined verbatim from
//!   `lib/hardware-tier.ts`.
//! * `models-sync.ts` is the sync helpers of `models.ts` plus, inlined
//!   verbatim, `decisionModelFile` / `decisionProjectorFile` from
//!   `services/decision-catalog-registry.ts` and `sanitizeTaskId` from
//!   `services/diffusion/transfer.ts`. The module-private `baseName` and
//!   `isFirstShardOrWhole` are exported there so the folder-scan rules
//!   are recorded.
//!
//! # Behaviour notes (ported as-is, bugs included)
//!
//! * `upstreamBuildOf` matches ASCII digits only (`/^b(\d+)(?:\/|$)/`);
//!   `Number(...)` of the digits is an `f64` parse, which rounds and
//!   overflows to infinity exactly as JS does.
//! * Rust `str::trim` also trims U+0085 (NEL), which JS `trim` does not.
//!   No recorded input contains it.
//! * `decisionEngineReadiness` reads `min_engine` through
//!   `min_engine_text`, which reproduces the original's falsy check
//!   (`!minEngine`: missing, `null`, `false`, `""`, `0`, `NaN` all take
//!   the `ready` branch) and the `.trim()` throw a truthy non-string
//!   would hit.
//! * `CONFIGURATION_CODES` map to `'none'`; `DECISION_ENGINE_UNSUPPORTED`
//!   maps to `'install'` unless the error is unchecked (some `\n`-split
//!   details line contains `': probe failed: '`), in which case it maps
//!   to `'retry'` like every other code.
//! * Host support: macOS arm-only; Windows `llamacpp` x64-only, upstream
//!   x64+arm64; Linux x64-only; `'other'` is never supported; an
//!   unreported arch (`""` or missing) counts as supported.
//! * `decisionModelPath` is the folder for a checkpoint model and the
//!   folder plus the `-m` file for a GGUF model — there is no `files[0]`
//!   fallback here (unlike the embedding unit's `!` lie).
//! * `decisionStartupTimeoutSecs` is 600 for `llamacpp-upstream`, 60
//!   otherwise.
//! * `sanitizeTaskId` replaces per UTF-16 code unit, as the JS regex
//!   does: one astral character (an emoji) becomes `"__"`, not `"_"`.
//! * `baseName` splits on `/` or `\`, filters empties, and takes the
//!   last segment — or the path itself when there is none.
//! * `isFirstShardOrWhole` matches `/-(\d+)-of-\d+\.gguf$/i` with
//!   ASCII-only `\d`; the captured shard number must be exactly 1
//!   (leading zeros are fine, e.g. `00001`).
//! * `decisionModelFile` / `decisionProjectorFile` return `undefined`
//!   for a checkpoint model and for a GGUF with no file of that role.
//! * `isActiveDecisionModel` / `isActiveLocalDecisionModel` compare with
//!   JS `===`: a missing `model_path` on both sides is `undefined ===
//!   undefined`, i.e. `true` — including for a non-object model or a
//!   `null` config.
//! * `isArmArch` lowercases with Rust's Unicode `to_lowercase`, as JS
//!   `toLowerCase` does; the recorded regex-trap cases (Turkish i, Kelvin
//!   sign) pin the shared cases.
//! * `DECISION_ENGINE_UI` and `DECISION_MODELS_DIR` are const exports:
//!   the bridge records no cases for consts, so their values are pinned
//!   by the unit tests instead.
//!
//! # Duplication with `vibe-local-embedding`
//!
//! `upstreamBuildOf`, `upstreamEngineReadiness`,
//! `isDecisionHostSupported`, and `isArmArch` were already ported into
//! `vibe-local-embedding` (`engine.rs`), inlined there because embedding
//! reuses them. They are re-ported here as this unit's native exports;
//! the two copies agree in behaviour but live in two crates. Dedup
//! (e.g. a shared home for them) is a later decision — do not refactor
//! embedding in this wave.
//!
//! # What stays in the caller (async shell, not ported)
//!
//! Everything in `models.ts` that touches the filesystem, the
//! downloader, or the service hub stays in Kotlin/JNI via the Rust
//! engine. Its rules, read from the clone, for the reimplementation:
//!
//! * A file that exists on disk is a verified one: the downloader writes
//!   each file under a temporary name and renames it only after its size
//!   and sha256 check, so `missingDecisionFiles` treats a failed
//!   existence check as a missing file.
//! * `downloadDecisionModel` downloads only the missing files, under
//!   `decisionDownloadTaskId`, with the proxy setting passed through,
//!   `resume` defaulting to `false`, and the HF token only when given.
//!   It emits progress `0/total` first, success with the total bytes at
//!   the end, a validation failure when the transfer reports one, and a
//!   transfer error otherwise — and rethrows the error in both failure
//!   cases. It does nothing when every file is on disk.
//! * `activateDecisionModel` points the core at the GGUF, its projector
//!   (cleared to `''` for a model without one, so a previous model's
//!   never leaks in), the model's context for upstream (`ctx_size` 0
//!   otherwise), with `startup_timeout_secs` from
//!   `decisionStartupTimeoutSecs` — then starts it. One decision model
//!   runs at a time; another running model is replaced.
//! * `retryDecisionModel` starts the configured model again (`load()`);
//!   the core checks again every engine it could not check before.
//! * `stopDecisionModel` turns the model off (`{ enabled: false }`).
//! * `deleteDecisionModel` first clears an active model from the core
//!   (`enabled: false`, empty paths and id) — the process must let go of
//!   the files — then removes the folder, if it exists.
//! * `readDecisionFolderModels` lists the models in `decision/models`
//!   folders the catalog does not own: a laya checkpoint folder
//!   (`rl_agent_config.json` present) or a GGUF (its projector beside it
//!   when the folder has one); a folder with neither is left out. The
//!   weights file is the first non-`mmproj` first-shard-or-whole GGUF in
//!   sorted order; the projector is the first `mmproj` GGUF. Whether the
//!   file really is a decision model is the core's to say on start.
//! * `activateLocalDecisionModel` points the core at a model the catalog
//!   does not name and starts it, with `ctx_size` 0 (the core's default
//!   — no catalog entry names one) and `startup_timeout_secs` 600.
//!
//! # The `services/decision/` unit is NOT this crate
//!
//! `web-app/src/services/decision/` (the decision service) is a separate
//! unit and is not ported here. This crate is only the `lib/decision/`
//! sync core.

#![forbid(unsafe_code)]

pub mod engine;
pub mod js;
pub mod models;
pub mod platform;

pub use engine::{
    DECISION_ENGINE_UI_LLAMACPP, DECISION_ENGINE_UI_LLAMACPP_UPSTREAM, DecisionEngineUi,
    UseBackendUpdaterConfig, decision_engine_readiness, decision_error_action,
    is_unchecked_engine_error, upstream_build_of, upstream_engine_readiness,
};
pub use models::{
    DECISION_MODELS_DIR, base_name, decision_download_task_id, decision_model_dir,
    decision_model_file, decision_model_path, decision_projector_file,
    decision_startup_timeout_secs, is_active_decision_model, is_active_local_decision_model,
    is_decision_download_task_id, is_first_shard_or_whole, local_decision_key, sanitize_task_id,
};
pub use platform::{is_any_decision_host_supported, is_arm_arch, is_decision_host_supported};
