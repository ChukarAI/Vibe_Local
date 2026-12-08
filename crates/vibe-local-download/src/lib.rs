//! Download-extension auth rules, ported from Atomic Chat.
//!
//! Ported from `extensions/download-extension/src/index.ts` (reference clone
//! at HEAD `2c4f6d2`) as Wave D Job 2, by rust-anything. End state is
//! `scaffold`: the bridge existed only to record the reference's behaviour
//! (the HF-token host rule and the resume handoff), and is deleted once the
//! native Kotlin reimplementation against `DownloadController` lands. The
//! Kotlin controller stays the owner; this crate is the recorded oracle for
//! the two pure functions, kept so the rule stays pinned and reusable.
//!
//! # How it was verified
//!
//! The unit was bridged with `rust-anything` (napi scaffolding — the
//! consumer is Kotlin, not JS, so the bindings are throwaway verification
//! scaffolding and are NOT in this crate) and gated in
//! `~/workspace/.scratch/ra-orig-download/rust/index-rs/`:
//!
//! * `record --from-tests --inputs inputs.jsonl` (with `--node-arg=--import=tsx`,
//!   needed because the real `@janhq/core` files the unit imports pull in a
//!   JSON import plain node refuses): 483 cases (237 `buildAuthHeaders` +
//!   246 `isHuggingFaceUrl`, 17 of them recorded `TypeError`s), 0 dropped.
//!   The test suite's 23 tests pass in the scratch harness against the real
//!   core files, and `--from-tests` captured 23 calls.
//! * `diff` 483/483 cases, exact.
//! * `bench`: `isHuggingFaceUrl` 10.8x faster, `buildAuthHeaders` 2.3x
//!   faster, overall 5.0x — verdict "Ship it". (Nanosecond functions, so
//!   the absolute gain is bridge-crossing cost; the engine calls these
//!   natively with no crossing.)
//! * `gate` passed (held-out: 56 fresh + 100 perturbed inputs match,
//!   seed 868819316; 5 generated inputs outside the declared parameter
//!   types left out).
//!
//! The port module here is a byte-identical copy of the gated `port.rs`,
//! modulo the crate-root `#![forbid(unsafe_code)]` (which lives here), one
//! doc reference (`crate README` → `lib.rs`), and one doc bullet
//! reworded for this crate (the final crate has no generated wrapper —
//! the port raises the non-array-`items` `TypeError` itself). The same
//! unit tests run here. `js.rs` vendors only the one helper the port
//! uses (`is_undefined`).
//!
//! # What the bridge did NOT cover
//!
//! The bridge exports only the two pure functions. `DownloadManager`'s
//! methods (`downloadFile(s)`, `cancelDownload`, `onLoad`) are async Tauri
//! IPC with progress/stage callbacks, so no class surface was bridged and
//! their test calls became no recorded cases. The resume behaviour is
//! therefore recorded as oracle text, not as cases — see "Resume oracle"
//! below. The one exception: the `downloadFiles` test's call to the
//! private `_getHeaders` surfaces in the recording as a `buildAuthHeaders`
//! case whose item carries a `resume_key`.
//!
//! # Resume oracle (from the reference, for the Kotlin reimplementation)
//!
//! Three layers, all read from the clone:
//!
//! * `download-extension/src/index.ts` — `downloadFiles(items, taskId,
//!   onProgress, resume, onStage)`: emits `onStage({kind: 'connecting',
//!   attempt: 0, maxAttempts: 5})` first; calls `atomicDownloadFiles(taskId,
//!   items, resume, {token, signal})` and passes the returned items —
//!   `resume_key` included, verbatim — to the Rust `download_files`
//!   command with `headers` from `buildAuthHeaders` and the same `resume`
//!   flag; stage events (`connecting` / `retrying` / `stalled`, no byte
//!   counts) go to `onStage`, byte events to `onProgress` (a staged event
//!   must NOT be routed through `onProgress` — it would publish
//!   transferred=0/total=0 and rewind the bar); abort → `Error('Download
//!   cancelled')`. `cancelDownload`: a `llamacpp-backend-*` task this
//!   extension did NOT start is cancelled through the core control route
//!   (`POST /downloads/<taskId>/cancel`); anything else through the Rust
//!   `cancel_download_task` command.
//! * `core/src/browser/modelDownloads.ts` — `atomicDownloadFiles(id,
//!   items, resume, options)`: with `resume` and a stored plan, return the
//!   stored files (re-attaching only `proxy` from the new items) — never
//!   re-resolve. Without an HF URL in the items, pass through unchanged.
//!   If every item is already planned (pinned commit revision + size +
//!   valid sha256), save the plan as-is and return it. With `resume` and
//!   an HF URL whose revision is not a pinned commit (e.g. `main`) and no
//!   stored plan, throw `Error('This download has no recorded model
//!   commit. Start a new download; partial files were kept.')`. Otherwise
//!   resolve via the HF API (pin the commit, fill size/sha256, reject on
//!   size/hash disagreement) and save the plan. The saved plan is
//!   `{version: 1, files: [...]}` under localStorage key
//!   `atomic_model_download_plan_v1:<id>`, keeping ONLY `url, save_path,
//!   size, sha256, source, purpose, resume_key, model_id` per file — no
//!   headers, tokens or proxy credentials. `readAtomicDownloadPlan`
//!   validates strictly (version 1, non-empty files, integer sizes, HF
//!   items must be fully planned) and returns `undefined` for anything
//!   else. `AtomicTransferItem.source` is `{repo, revision, path}` parsed
//!   from `huggingface.co/<repo>/resolve/<rev>/<path>`.
//! * `web-app/src/lib/interrupted-downloads.ts` — the relaunch record:
//!   `InterruptedDownload {id, name, current, total, progress 0..1,
//!   resume?: {modelPath, mmprojPath?, provider?, modelSha256?,
//!   mmprojSha256?, modelSize?, mmprojSize?, skipVerification?}}` in
//!   localStorage; `parseInterruptedDownloads` JSON-parses `raw`, drops
//!   malformed records, drops records with no resume (unless a diffusion
//!   task id), clamps progress to ≤ 1 and non-finite/negative numbers to
//!   0; the HF token is never stored. Restored downloads come back paused
//!   with Resume; the list is rewritten at most once per percent of
//!   progress.
//!
//! # Behaviour notes (ported as-is, bugs included)
//!
//! * `isHuggingFaceUrl` is scheme-agnostic: `ftp://huggingface.co/x`
//!   counts. Pinned by test, not fixed.
//! * `buildAuthHeaders` takes `items` as a raw JSON value, not a `Vec`:
//!   the bridge's `Option` mapping collapses JS `undefined` and `null`
//!   to the same `None` on the binary wire, but the original
//!   distinguishes them — except here it does not matter for the token
//!   (both are falsy), while for `items` the token is checked BEFORE
//!   `items.length` is read, so `buildAuthHeaders(null, undefined)`
//!   returns `{}` and `buildAuthHeaders(null, "token")` throws
//!   `TypeError`. See the port's docs.

#![forbid(unsafe_code)]

pub mod download;
pub mod js;

pub use download::{build_auth_headers, is_hugging_face_url};
