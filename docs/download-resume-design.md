# Download resume: saved-file-plan design (Wave E)

Status: **design only — not implemented.** `DownloadController` today
deletes the partial file and restarts from byte 0 on every retry
(`DownloadController.kt`, `start()`). This doc is the concrete plan
for resuming interrupted downloads the way the reference does, adapted
to Android's `DownloadManager`-free path (see §4 for why a manual
downloader is required).

## 1. What the reference does (oracle)

All three layers were read from the reference clone at HEAD `2c4f6d2`
(see also the recorded oracle in
`crates/vibe-local-download/src/lib.rs`, "Resume oracle"):

- `extensions/download-extension/src/index.ts` — `downloadFiles(items,
  taskId, onProgress, resume, onStage)`: emits `onStage({kind:
  'connecting', attempt: 0, maxAttempts: 5})` first, then calls the
  core's `atomicDownloadFiles` and hands the returned items —
  `resume_key` included, verbatim — to the Rust `download_files`
  command with `headers` from `buildAuthHeaders` and the same `resume`
  flag. Stage events (`connecting` / `retrying` / `stalled`, no byte
  counts) go to `onStage`; byte events go to `onProgress` (a staged
  event must NOT be routed through `onProgress` — it would publish
  transferred=0/total=0 and rewind the bar). Abort →
  `Error('Download cancelled')`.
- `core/src/browser/modelDownloads.ts` — `atomicDownloadFiles(id,
  items, resume, options)`: with `resume` and a stored plan, return
  the stored files (re-attaching only `proxy` from the new items) —
  never re-resolve. Without an HF URL in the items, pass through
  unchanged. If every item is already planned (pinned commit revision
  + size + valid sha256), save the plan as-is and return it. With
  `resume` and an HF URL whose revision is not a pinned commit (e.g.
  `main`) and no stored plan, throw `Error('This download has no
  recorded model commit. Start a new download; partial files were
  kept.')`. Otherwise resolve via the HF API (pin the commit, fill
  size/sha256, reject on size/hash disagreement) and save the plan.
  The saved plan is `{version: 1, files: [...]}` under localStorage
  key `atomic_model_download_plan_v1:<id>` (`modelDownloads.ts:216`),
  keeping ONLY `url, save_path, size, sha256, source, purpose,
  resume_key, model_id` per file (`modelDownloads.ts:264`) — no
  headers, tokens or proxy credentials. `readAtomicDownloadPlan`
  validates strictly (version 1, non-empty files, integer sizes, HF
  items must be fully planned) and returns `undefined` for anything
  else. `AtomicTransferItem.source` is `{repo, revision, path}`
  parsed from `huggingface.co/<repo>/resolve/<rev>/<path>`.
- `web-app/src/lib/interrupted-downloads.ts` — the relaunch record:
  `InterruptedDownload {id, name, current, total, progress 0..1,
  resume?: {modelPath, mmprojPath?, provider?, modelSha256?,
  mmprojSha256?, modelSize?, mmprojSize?, skipVerification?}}` in
  localStorage; `parseInterruptedDownloads` JSON-parses `raw`, drops
  malformed records, drops records with no resume (unless a diffusion
  task id), clamps progress to ≤ 1 and non-finite/negative numbers to
  0; the HF token is never stored. Restored downloads come back paused
  with Resume; the list is rewritten at most once per percent of
  progress.
- `src-tauri/src/core/downloads/helpers.rs` — the Rust downloader the
  plan feeds: a streaming downloader with a read idle timeout (a dead
  connection is dropped and reopened from the durable offset with a
  Range request), `Content-Range` validation on resume responses
  (`validate_content_range`, lines 425–485: missing/invalid range,
  wrong start, range exceeding the declared total are all hard
  errors), and — for large files from a server that honours ranges —
  segmented multi-connection fetching with a persisted segment map
  (`TransferTuning`, lines 48–80). The segmented path is OUT of scope
  for the v1 design below; single-connection Range resume first.

## 2. Data structures (Kotlin)

```kotlin
/** One file in a saved download plan. Mirrors the reference's kept
 *  fields exactly (modelDownloads.ts:264) — no headers, tokens or
 *  proxy credentials are ever stored. */
data class PlannedFile(
    val url: String,            // https://huggingface.co/<repo>/resolve/<rev>/<path>
    val savePath: String,       // filename inside the staging dir
    val size: Long,             // expected total bytes, > 0
    val sha256: String,         // expected hex digest, lowercase
    val source: PlanSource,     // {repo, revision, path}
    val purpose: String,        // "model" | "mmproj"
    val resumeKey: String?,     // opaque resume key from the plan, if any
    val modelId: String,        // repo id, e.g. "Qwen/Qwen3-0.6B-GGUF"
)

data class PlanSource(val repo: String, val revision: String, val path: String)

/** The saved plan for one download id. Mirrors
 *  `{version: 1, files: [...]}` (modelDownloads.ts:216). */
data class DownloadPlan(val version: Int = 1, val files: List<PlannedFile>)

/** The relaunch record, mirroring InterruptedDownload. `resume` is
 *  null when the download has nothing resumable. */
data class InterruptedDownload(
    val id: String,             // sanitized filename
    val name: String,
    val current: Long,
    val total: Long,
    val progress: Float,        // 0..1, clamped
    val resume: ResumeInfo?,
)

data class ResumeInfo(
    val modelPath: String,
    val mmprojPath: String?,
    val modelSha256: String?,
    val mmprojSha256: String?,
    val modelSize: Long?,
    val mmprojSize: Long?,
)
```

## 3. Where the plan store lives

- New `DownloadPlanStore` (`data/DownloadPlanStore.kt`), backed by
  one JSON file per download id under
  `<dataDir>/download_plans/<sanitized-id>.json` — the file analogue
  of the reference's localStorage key
  `atomic_model_download_plan_v1:<id>`. The id is the sanitized
  filename (`DataDirManager.sanitizeModelFilename`, same as the
  download state key), so a plan can never escape its directory.
- `InterruptedDownload` records live in one JSON file,
  `<dataDir>/interrupted_downloads.json`, rewritten at most once per
  percent of progress (mirrors the reference's write throttle).
- Both stores validate strictly on read, mirroring
  `readAtomicDownloadPlan`: version must be 1, `files` non-empty,
  sizes positive integers, sha256 a 64-hex string, HF items fully
  planned (url + size + sha256 + pinned revision). Anything else is
  discarded and treated as "no plan" — never repaired in place.
- The HF token is NEVER stored in either file (it is read fresh from
  `AppPrefs` on every download, as today).

## 4. Range re-download flow

`DownloadManager` cannot do this: it has no Range API, and a new
`Request` for the same URL restarts from byte 0 (which is why
`start()` deletes the partial today). Resume therefore needs a manual
downloader alongside it — fresh downloads keep using
`DownloadManager`; resumed downloads use `ResumableDownloader`
(`HttpURLConnection`, no new dependency):

1. **Start with resume.** `DownloadController.resume(filename)` loads
   the plan for the id. No plan → fall back to a fresh
   `DownloadManager` download (and record why, in the UI message).
2. **Resolve, don't re-resolve.** With a stored plan, use its files
   verbatim (re-attaching nothing but the current HF token via
   `DownloadAuth`). Without a plan, resolve via the HF API first:
   pin the commit revision, fill size/sha256, reject on size/hash
   disagreement — and refuse outright when the URL's revision is
   not a pinned commit, with the reference's error: "This download
   has no recorded model commit. Start a new download; partial files
   were kept." (This is the reference's rule for `main`-revision
   URLs: the file at `main` may have changed since the partial was
   written, so resuming onto it could mix two revisions.)
3. **Probe the partial.** `have = partial.length()` in the staging
   dir. `have > planned.size` → discard the partial, restart from 0.
   `have == planned.size` → skip the network, go straight to step 5.
4. **Range GET.** `GET <url>` with `Range: bytes=<have>-` and the
   `Authorization` header from `DownloadAuth` (same rule as today).
   - `206` + `Content-Range: bytes <have>-<end>/<total>` with
     matching start and total → append to the partial.
   - `200` (server ignored Range) → delete the partial, restart
     from 0.
   - `416` → treat as complete, go to step 5.
   - `401`/`403` → fail with the gated-model message (token missing
     or rejected); keep the partial and the plan.
   - `404` → fail; keep the partial and the plan (the file may have
     moved; a fresh download re-resolves).
   - Read idle timeout (30 s with no byte, mirroring the
     reference's `idle_timeout`): drop the connection and re-issue
     the Range GET from the new durable offset; max 5 attempts
     (mirrors `MAX_STREAM_RETRIES` / `maxAttempts: 5`), then fail
     with the partial kept.
   - Progress events carry bytes only; stage events (connecting /
     retrying / stalled) are separate — a stage event must never
     publish transferred=0/total=0 (reference rule, §1).
5. **Verify, then import.** On completion, SHA-256 the file and
   compare with the plan. Match → import via `DataDirManager`
   (same path as today's `STATUS_SUCCESSFUL` branch) and delete the
   plan + interrupted record. Mismatch → delete the file AND the
   plan, fail with a hash-mismatch message (never import a file
   whose hash disagrees — a mixed-revision or truncated file must
   not reach the models folder).
6. **Cancel / kill.** Cancelling writes an `InterruptedDownload`
   record (paused, with Resume) and keeps the partial + plan.
   A process kill mid-write is safe: the file is append-only and
   hash-verified on completion, so a torn tail is caught by the
   size check (step 3) or the hash check (step 5).

Multi-file downloads (GGUF + mmproj) resume per file: each file has
its own plan entry and partial; the mmproj resumes independently of
the model file.

## 5. Edge cases (checklist for the implementation)

- [ ] Partial file exists but no plan → fresh download (plan is the
      only source of the expected size/hash; a bare partial is
      unverifiable).
- [ ] Plan exists but partial is gone → Range from 0 (equivalent to
      a fresh download, but the plan still pins the revision/hash).
- [ ] Revision is `main` (or any unpinned ref) + no plan → refuse
      with the reference's error, keep partials.
- [ ] HF API resolve disagrees on size or hash → reject, do not
      save the plan, do not start.
- [ ] `Content-Range` start/total mismatch → hard error, keep
      partial, do not append (reference `validate_content_range`).
- [ ] Hash mismatch after completion → delete file + plan, error.
- [ ] Storage fills mid-resume → fail, keep partial + plan
      (resumable after freeing space).
- [ ] Token removed/changed between attempts → the new token is
      read fresh on every attempt (as today); a 401 keeps the plan.
- [ ] A `DownloadManager` download already in flight for the same
      file is NOT resumable by the new downloader — only
      plan-tracked downloads resume. (DownloadManager keeps its own
      internal resume for its own interruptions.)
- [ ] The interrupted list drops malformed records and records with
      no resume info on read; progress is clamped to 0..1.
- [ ] Restored downloads come back **paused** with a Resume action,
      never auto-started (reference behaviour).

## 6. What stays unchanged

- `DownloadAuth` (`isHuggingFaceUrl` / `buildAuthHeaders`) and the
  `isDownloadUrlTrusted` gate: the resume path sends the token under
  exactly the same rules as a fresh download. No widening (see the
  Wave E report's recommendation).
- `DownloadManager` for fresh downloads; `DataDirManager` import
  (GGUF magic check) and filename sanitisation.
- `DownloadController.Status` / `DownloadState` shape: resume adds
  a `PAUSED` display state for restored interrupted downloads, not
  a new status enum value in v1 (map paused → `QUEUED` with a
  "Paused — tap Resume" message if a new enum value is unwanted;
  prefer a real `PAUSED` value — decide at implementation time).

## 7. Open verification item (NOT done — needs a real phone)

**Does the HF `Authorization` header survive DownloadManager's CDN
redirect for a gated model?** The controller already notes this as
an unverified caveat (`DownloadController.kt`, `start()`). It cannot
be checked in the sandbox (no real phone, no CI APK) — record only:

1. Build the debug APK (CI `android-build` artifact) and install it
   on a real phone.
2. In Settings, add a Hugging Face token for an account that has
   accepted the licence of a gated GGUF repo (e.g. a Meta Llama
   gated repo with a GGUF file).
3. In Hub, search the repo, open its detail, start the GGUF
   download.
4. Expected if the header survives: the download completes
   (HTTP 200 through the `huggingface.co/resolve` → CDN redirect).
   Expected if it does not: the download fails (HTTP 401 from the
   CDN) while the same token works for the HF API file list.
5. Confirm from the download state / logcat which happened, and
   record the outcome here. If the header does NOT survive, the
   fix is to route gated downloads through `ResumableDownloader`
   (§4, which controls its own redirect handling) instead of
   `DownloadManager` — do not weaken the trust gate to work around
   it.

## 8. TODO (implementation order)

1. `DownloadPlanStore` + `InterruptedDownload` store with strict
   validation + unit tests (plan round-trip, malformed-plan
   rejection, clamping). — **DONE Wave F** (see §9).
2. HF resolve step: pin commit revision, fill size/sha256, reject
   on disagreement; the unpinned-revision refusal error. — **DONE
   Wave F** (`HfApi.resolveFile` + `parseResolveResponse`; a file
   with no LFS record fails — no plan is better than an unverifiable
   one).
3. `ResumableDownloader`: Range GET, `Content-Range` validation,
   idle-timeout retry (max 5), stage vs progress events, hash
   verification, import on success. — **DONE Wave F** (see §9).
4. `DownloadController.resume()` + paused/restored UI in Hub and
   Downloads (Resume action on interrupted entries). — **DONE Wave
   F** (see §9; Scan & Match also shows Resume on a paused
   candidate).
5. Device check (§7) on a real phone, then record the outcome.
6. Later, if measured slow on large files: segmented
   multi-connection fetching with a persisted segment map, mirroring
   the reference's `TransferTuning` (§1) — explicitly out of scope
   for v1.

## 9. Wave F implementation notes (2026-12-08)

Steps 1–4 are implemented; §7 stays open (real phone + CI APK +
gated-model token).

- **Plan store** (`data/DownloadPlanStore.kt`): plans under
  `<dataDir>/download_plans/<id>.json`, interrupted list in
  `interrupted_downloads.json`. Strict parse: version 1, non-empty
  files, size > 0, SHA-256 64-hex, HF URL, pinned 40-hex revision,
  no `/` in savePath. The URL itself must be the pinned form and
  agree with `source` (repo/revision/path) — a plan whose URL points
  at `resolve/main/...` while `source.revision` is pinned is dropped
  (found by the harness: the revision was validated but the URL was
  not). Plan ids must already be bare filenames: `planFile`
  rejects ids sanitization would change (`../x` no longer silently
  collides with the bare file's plan). Interrupted records clamp
  progress 0..1 and `current` to `total`.
- **Resolve** (`data/HfApi.kt`): `resolveFile(repo, filename,
  token)` GETs `/api/models/<repo>?blobs=true` and reads the pinned
  `sha` + the sibling's `lfs {oid, size}`. `parseResolveResponse`
  is the pure, harness-tested half.
- **Downloader** (`data/ResumableDownloader.kt`): up to 5 attempts,
  30 s read-idle timeout (stall → `STALLED` stage → retry from the
  new offset), manual redirects (max 5, `Authorization` re-attached
  only on HF hosts), `206` + `Content-Range` validation (start must
  equal bytes held, total must equal the plan), `200` restarts from
  0, `416` counts as complete only when the partial is whole (a
  short partial fails fast — retrying cannot help), `401`/`403` /
  `404` fail keeping partial + plan, SHA-256 verified on completion
  (mismatch deletes the file, `hashMismatch=true`). Cancellation is
  never swallowed (`CancellationException` rethrown). The connection
  is opened through an injectable `openConnection` seam (default: a
  real `HttpURLConnection`) — see the sandbox note below.
- **Controller** (`data/DownloadController.kt`): `Status.PAUSED`;
  `start()` resolves + saves the plan in the background (a failed
  resolve leaves no plan — resume falls back to a fresh download);
  `cancel()` and a `STATUS_FAILED` poll write an interrupted record
  when a plan exists and show PAUSED ("Paused — tap Resume") instead
  of FAILED; a post-download import failure deletes the plan (no
  resume can fix a non-GGUF); `resume(filename)` runs the plan
  verbatim — never re-resolved — then imports, deletes the plan +
  record, or pauses again on failure (hash mismatch also deletes
  the plan). `interrupted` flow is loaded at init, pruning records
  whose plan is gone. Restored downloads never auto-start.
- **UI**: `DownloadsScreen` (paused rows + an "Interrupted" section
  with Resume for records restored after a restart), `HubScreen`
  `DownloadRow`, `ScanMatchScreen` `CandidateCard` (paused branch)
  all handle `PAUSED`; the three ViewModels expose
  `resumeDownload(filename)`.
- **Tests**: `~/workspace/.scratch/ra-orig-agent/kotlin-check/` now
  covers `DownloadPlanStore`, `ResumableDownloader`, `HfApi`
  (51 checks, 0 failed): plan round-trip, malformed-plan rejection,
  interrupted clamping/dropping, resolve parsing, and the
  downloader against a scripted fake connection (fresh 200, 206
  resume, 200 fallback, Content-Range mismatch, hash mismatch,
  404-keeps-partial, 416-short, stall retry, redirect token drop).
- **Sandbox limit (recorded, not a code gap):** this VM blocks JVM
  TCP outright (`other_tcp` denied — a Java socket to 127.0.0.1
  receives the runtime's policy message as its "response", while
  curl/python connect fine). The downloader therefore cannot be
  tested against a live local server here, and the real-network
  behaviour (a true HF `resolve` redirect, a true stall) is verified
  only by the scripted fake + CI build. A real-phone run (§7) is
  still the honest end-to-end proof.
