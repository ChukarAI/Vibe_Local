//! Embedding models: paths, download task ids, engine readiness, and the
//! API-page example commands — ported from the reference app.
//!
//! Ported from `web-app/src/lib/embedding/` (reference clone at HEAD
//! `2c4f6d2`) as Wave G, by rust-anything. End state is `replace`: the sync
//! chunking/path/readiness core is deterministic pure logic; no TypeScript
//! caller survives in this app (the consumer is Kotlin/JNI via the Rust
//! engine), exactly like the `core/src/types/*` and sampling-defaults
//! precedents. The async shell stays in the caller — see "What stays in
//! the caller" below.
//!
//! # How it was verified
//!
//! The unit's three files were bridged with `rust-anything` (napi
//! scaffolding, kind re-decided per unit: the consumer is Kotlin/JNI via
//! the Rust engine, not JS — the napi bindings are throwaway verification
//! scaffolding and are NOT in this crate) and gated in
//! `~/workspace/.scratch/ra-orig-embedding/rust/` — one bridge crate per
//! file, merged here into one crate because the engine consumes them as
//! one embedding module:
//!
//! * `examples-rs`: `record --inputs examples-inputs.jsonl` — 783 cases
//!   (0 threw), 100% line coverage; `diff` 783/783 exact; `gate` passed
//!   (held-out: 115 fresh + 150 perturbed inputs match, seed 348009505).
//! * `models-rs`: `record --inputs models-inputs.jsonl` — 2127 cases
//!   (157 threw, all `TypeError`s from null/missing model fields),
//!   100% line coverage; `diff` 2127/2127 exact; `gate` passed
//!   (held-out: 326 fresh + 200 perturbed inputs match, seed 637409526;
//!   42 generated inputs outside the declared parameter types left out).
//! * `engine-rs`: `record --inputs engine-inputs.jsonl` — 1428 cases
//!   (3 threw), 100% line coverage; `diff` 1428/1428 exact; `gate`
//!   passed (held-out: 124 fresh + 300 perturbed inputs match, seed
//!   714574302; 33 generated inputs outside the declared parameter types
//!   left out).
//!
//! `bench` on the napi bridge says 4.5x / 8.4x / 8.2x slower overall —
//! that is the bridge-crossing cost on nanosecond string functions, not
//! the Rust code: in the engine these functions run natively with no
//! crossing at all. Do not read the bench numbers as the cost of calling
//! them from Rust.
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
//! * `examples.ts` is verbatim — it has no imports at all.
//! * `models-sync.ts` is the sync helpers of `models.ts` plus, inlined
//!   verbatim, `embeddingModelFile` / `embeddingProjectorFile` from
//!   `services/embedding-catalog-registry.ts` and `sanitizeTaskId` from
//!   `services/diffusion/transfer.ts`. One correction: the original
//!   annotates `embeddingModelFile`'s return `EmbeddingCatalogFile`, but
//!   `model.files[0]!` is `undefined` for a model with no files — the
//!   `!` lies. The extraction annotates `| undefined` so the bridge
//!   records that runtime return (39 recorded cases return it).
//! * `engine-sync.ts` is `engine.ts` plus, inlined verbatim,
//!   `upstreamBuildOf` / `upstreamEngineReadiness` from
//!   `lib/decision/engine.ts`, `isDecisionHostSupported` from
//!   `lib/decision/platform.ts`, and `isArmArch` from
//!   `lib/hardware-tier.ts`. One adaptation, call shape only: the
//!   original `isDecisionHostSupported` reads the build-defined globals
//!   `IS_MACOS` / `IS_WINDOWS` / `IS_LINUX`, which cannot be an input to
//!   a recorded case. The extraction takes the OS as an explicit
//!   parameter (`"macos" | "windows" | "linux" | "other"`); the truth
//!   table is unchanged, and `'other'` is any host where none of the
//!   three flags is set — including Android, where the original falls
//!   through to `return false` (except for an unreported arch, which
//!   counts as supported).
//!
//! # Behaviour notes (ported as-is, bugs included)
//!
//! * `embeddingModelFile` falls back to the model's first file when no
//!   file has `role: 'model'`; a model with no files at all makes
//!   `embeddingModelPath` throw reading `'path'` of `undefined`.
//! * `sanitizeTaskId` replaces per UTF-16 code unit, as the JS regex
//!   does: one astral character (an emoji) becomes `"__"`, not `"_"`.
//! * `isActiveLocalEmbeddingModel` compares with JS `===`: a missing
//!   `model_path` on both sides is `undefined === undefined`, i.e.
//!   `true` — including for a non-object model or a `null` config.
//! * `upstreamBuildOf` matches ASCII digits only (`/^b(\d+)(?:\/|$)/`);
//!   a fork or legacy tag such as `b10269-1.7.0/macos-arm64` is not a
//!   build, so the model is left to the core (`ready`).
//! * `JSON.stringify` in the example commands passes U+2028 / U+2029
//!   through raw (well-formed `JSON.stringify`, ES2019+); the first
//!   port escaped them and `diff` caught it (3 cases).
//! * Rust `str::trim` also trims U+0085 (NEL), which JS `trim` does not.
//!   No recorded input contains it.
//!
//! # What stays in the caller (async shell, not ported)
//!
//! Everything in `models.ts` that touches the filesystem, the
//! downloader, or the service hub stays in Kotlin/JNI via the Rust
//! engine. Its rules, read from the clone, for the reimplementation:
//!
//! * A file that exists on disk is a verified one: the downloader writes
//!   each file under a temporary name and renames it only after its size
//!   and sha256 check, so `missingEmbeddingFiles` treats a failed
//!   existence check as a missing file.
//! * `downloadEmbeddingModel` downloads only the missing files, under
//!   `embeddingDownloadTaskId`, with the proxy setting passed through,
//!   `resume` defaulting to `false`, and the HF token only when given.
//!   It emits progress `0/total` first, success with the total bytes at
//!   the end, a validation failure when the transfer reports one, and a
//!   transfer error otherwise — and rethrows the error in both failure
//!   cases. It does nothing when every file is on disk.
//! * `activateEmbeddingModel` points the core at the GGUF, its projector
//!   (cleared to `''` for a text model, so a previous model's never
//!   leaks in), the model's context, pooling and image budget
//!   (`image_max_tokens`, `0` for a text model), with
//!   `startup_timeout_secs` 300 — then starts it. One embedding model
//!   runs at a time; another running model is replaced.
//! * `stopEmbeddingModel` turns the model off (`{ enabled: false }`).
//! * `deleteEmbeddingModel` first clears an active model from the core
//!   (`enabled: false`, empty paths and id) — the process must let go of
//!   the files — then removes the folder, if it exists.
//! * `readLocalEmbeddingModel` reads `llamacpp/models/<id>/model.yml`
//!   and returns `null` when it is gone, unreadable, or names no model
//!   file; `mmproj_path` defaults to `''`. A local model is served with
//!   `ctx_size` 0, empty pooling and image budget 0 — its own settings,
//!   of which there is no catalog entry.
//!
//! # The `services/embedding/` unit is NOT this crate
//!
//! `web-app/src/services/embedding/` (the embedding service: sessions,
//! progress callbacks, the `/v1/embeddings` request path) is a separate
//! Tier A unit and is not ported here. This crate is only the
//! `lib/embedding/` sync core.

#![forbid(unsafe_code)]

pub mod engine;
pub mod examples;
pub mod js;
pub mod models;

pub use engine::{
    EMBEDDING_ENGINE, EMBEDDING_ENGINE_UI, EmbeddingEngineUi, embedding_engine_readiness,
    is_arm_arch, is_decision_host_supported, is_embedding_host_supported, upstream_build_of,
    upstream_engine_readiness,
};
pub use examples::{
    API_KEY_PLACEHOLDER, EMBEDDING_EXAMPLE_TEXT_DOCUMENT, EMBEDDING_EXAMPLE_TEXT_QUERY,
    IMAGE_FILE_PLACEHOLDER, embedding_image_command, embedding_text_command, shell_quote,
};
pub use models::{
    EMBEDDING_MODELS_DIR, EMBEDDING_STARTUP_TIMEOUT_SECS, embedding_download_task_id,
    embedding_model_dir, embedding_model_file, embedding_model_path, embedding_projector_file,
    embedding_projector_path, is_active_embedding_model, is_active_local_embedding_model,
    is_embedding_download_task_id, sanitize_task_id,
};
