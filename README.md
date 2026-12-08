# Vibe Local

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Rust](https://img.shields.io/badge/Rust-2024_edition-orange.svg)](https://www.rust-lang.org/)
[![Platform](https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20macOS%20%7C%20Android-lightgrey.svg)](#)

**Zero-cloud local AI inference manager** with a hardware-aware **phone RAM-bucket** recommender, a **10-pillar independent GGUF quantization benchmark suite**, and a native **Android + PC** ecosystem node that plugs straight into **Vibe Router** (`127.0.0.1:20128`) and **Vibe Assembly**.

Vibe Local runs GGUF models fully offline on your own hardware, tells you *which models actually fit your phone's RAM*, measures *what you lose* when you quantize, and exposes an OpenAI-compatible endpoint that Vibe Router can route to at **zero cost** (`X-Vibe-Router-Cost-Micros: 0`).

---

## How the RAM tiers work on your phone

One unified RAM pool — no VRAM ladder, no `cpu_only` tier. A model is offered only when its file is at most half of total RAM, so the KV cache and working buffers fit alongside it.

| Your phone | Tier | Models offered | Why |
|---|---|---|---|
| **< 4.5 GiB total RAM** | `ram_4` | Files ≤ ~2 GiB | Smallest bucket; compact models only |
| **< 6.5 GiB** | `ram_6` | Files ≤ ~3 GiB | |
| **< 8.5 GiB** | `ram_8` | Files ≤ ~4 GiB — mainstream | |
| **< 12.5 GiB** | `ram_12` | Files ≤ ~6 GiB | e.g. Nothing Phone 2a (12 GB): OLMoE-1B-7B, Granite-3.1-3B-A800M and other comfortable fits |
| **< 16.5 GiB** | `ram_16` | Files ≤ ~8 GiB | |
| **≥ 16.5 GiB** | `ram_16_plus` | Same as `ram_16` | |

Below ~3.5 GiB total RAM there is no tier and no recommendation. A tier-"comfortable" model can still be refused at load time when free RAM drops below its size + 512 MB — the load-time guard blocks it and says so. The 0.85 load ceiling is provisional (measured on macOS Metal, not on Android); see `ARCHITECTURE.md` §2.2.

All hardware numbers are **read from the OS** — `GlobalMemoryStatusEx` (Windows), `/proc/meminfo` (Linux/Android), `sysctl hw.memsize` (macOS), real CPU feature probes (`AVX2`, `AVX512`, `NEON`, `dotprod`, `i8mm`), and GPU/VRAM detection via the Windows registry (`HardwareInformation.qwMemorySize`), `/sys/class/drm` + `dlopen` (Linux), `system_profiler` (macOS). Nothing is hardcoded.

## Quick start (PC)

```bash
cargo build --release

# 1. See your hardware + the RAM-tier verdict
./target/release/vibe-local scan

# 2. Discover GGUF quants from trusted quantizers (bartowski, unsloth, ggml-org, MaziyarPanahi)
./target/release/vibe-local discover "Qwen2.5-Coder-7B"

# 3. Inspect any GGUF: architecture, quant, exact RAM needs at 2k/4k/8k/16k context
./target/release/vibe-local inspect-gguf ./models/Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf

# 4. Run the 15-second Vibe Bench speed benchmark (downloads the model if given an HF id)
./target/release/vibe-local bench Qwen2.5-Coder-7B --json

# 5. Start the Vibe-Link server + web leaderboard on 127.0.0.1:20129
./target/release/vibe-local serve

# 6. LAN Pocket Worker mode (token-authenticated, discoverable by Vibe Router)
./target/release/vibe-local serve --lan
```

Open **http://127.0.0.1:20129/leaderboard** for the interactive dashboard: Power-per-Parameter Pareto scatter, quant degradation curves (Q8_0 → Q2_K), hardware profile switcher and the sortable 10-pillar matrix.

For full LLM inference, install [llama.cpp](https://github.com/ggml-org/llama.cpp) and put `llama-server` on `PATH` (or set `VIBE_LLAMA_SERVER`). Without it, Vibe Local runs its **deterministic built-in micro-eval engine** — a real extractive/arithmetic reasoner used for pipeline validation, clearly labeled `engine: "builtin-microeval"` in every response and benchmark. It is never presented as LLM-quality output.

## Vibe Router integration

```bash
curl http://127.0.0.1:20129/v1/chat/completions \
  -H 'Content-Type: application/json' \
  -d '{"messages":[{"role":"user","content":"Hello"}],"strip_think":true}'
```

Every `/v1/*` response carries:

- `X-Vibe-Router-Cost-Micros: 0` — local inference is free
- `X-Vibe-Local-Tok-Per-Sec` — measured decode speed
- `X-Vibe-Local-Backend` — `vulkan` / `cuda` / `cpu`

Discovery: Vibe Router finds Vibe Local automatically via **mDNS** (`_vibe-local._tcp.local`) or a UDP probe (`VIBE_DISCOVER_V1` → port **20131**). In `--lan` mode every `/api/*` and `/v1/*` route requires the pre-shared `X-Vibe-Local-Token` (or `Authorization: Bearer`) header, and state-mutating requests additionally require `Content-Type: application/json` or `X-Vibe-Admin: 1`.

### Embeddings: `POST /v1/embeddings`

OpenAI-compatible embeddings for RAG pipelines, with the same LAN auth, body-limit (413) and Host-guard (421) enforcement as chat, and the same `X-Vibe-Router-Cost-Micros: 0` header:

```bash
curl http://127.0.0.1:20129/v1/embeddings \
  -H 'Content-Type: application/json' \
  -d '{"input":["first text","second text"]}'
# → {"object":"list","data":[{"object":"embedding","index":0,"embedding":[…]},…],
#    "model":"…","engine":"llama-server" | "builtin-microeval",
#    "usage":{"prompt_tokens":…,"total_tokens":…}}
```

`input` accepts a single string or an array of strings (max 128). With llama-server the vectors are the loaded model's real embeddings (load with `"embedding": true`, see below); without it the builtin fallback serves deterministic, L2-normalized hash embeddings honestly labeled `builtin-microeval` — stable across calls and platforms, but **not** semantic model embeddings.

### Model loading: auto-context, speculative decoding, prewarm

`POST /api/load` (and JNI `loadModel`) accept a `LoadRequest` JSON:

- `ctx: 0` (or omitted) **auto-sizes the context window**: the largest GGUF-estimated window (2k/4k/8k/16k, capped at the model's trained length) whose RAM estimate fits live free VRAM (GPU offload) or free RAM (CPU), minus a 512MB safety margin.
- `draft_model_path` (+ optional `draft_ngl`, `draft_max`, default 8) enables **native llama.cpp speculative decoding** via `--model-draft` / `--gpu-layers-draft` / `--draft-max`.
- `mmproj_path` loads a **multimodal projector** GGUF via `--mmproj` for vision models. It is validated exactly like the draft model: the file must exist and carry a valid GGUF header, or the load is rejected before anything spawns. `GET /api/status` reports `has_vision: true`, and `GET /v1/models` marks the model with `"mmproj": true`.
- `embedding: true` loads the model in **embedding mode** via `--embedding`, so llama-server serves real model embeddings on `POST /v1/embeddings`. Reported as `has_embeddings: true` in `/api/status` and `"embedding": true` in `/v1/models`.
- `POST /api/prewarm {"path": …}` loads a model **in the background**: `202 {"state":"loading"}` when a load starts, `200 {"state":"already_loaded"}` when resident, `409` when another prewarm is in flight. Chat and Vibe Bench stay responsive while the load runs; a concurrent Vibe Bench run also gets `409` instead of queueing behind a benchmark.

## Android (Pocket Worker)

The native Kotlin + Jetpack Compose app lives in [`android/`](android/README.md): Obsidian Dark Material 3, five tabs (**Scan & Match**, **10-Pillar Leaderboard**, **Vibe Bench**, **Chat & Vibe-Link LAN Worker**, **Vibe Grid**) and four safety guards:

1. **LmkdMemoryGuard** — blocks loads that would trigger low-memory kills (`ActivityManager.MemoryInfo`, 512MB margin, `onTrimMemory` auto-unload)
2. **ThermalGovernor** — `PowerManager` thermal status + native governor: **42°C throttle, 45°C pause**
3. **VibeLinkForegroundService** — keeps the LAN worker alive with a notification + wake lock
4. **AutoUnloadIdleTimer** — unloads the model after 300s idle (configurable)

Build the native bridge with `cargo ndk` (see `android/README.md`). The phone becomes a token-authenticated LAN inference node that Vibe Router can dispatch to. The JNI surface includes `loadModel(configJson)` (full `LoadRequest`: auto-context + speculative draft) and `chatMessages(messagesJson, stripThink)` (multi-turn OpenAI-style message array passed to llama-server unflattened), alongside the original single-prompt `chat`.

## Vibe Grid — distributed compute + Wi-Fi MoE sharding

Vibe Local is also a **pull-based distributed compute fleet** (`crates/vibe-local-cluster`),
a native Rust port of **compost v0.7.0** — wire-compatible with the original
Go protocol, so existing compost agents and dashboards keep working.

```bash
# PC: run the coordinator (fleet brain) on :7900
vibe-local cluster coordinator --addr 0.0.0.0:7900 --key <secret> --state grid-state.gz

# Any device (PC / phone / Termux): join as a worker — outward-only, NAT-friendly
vibe-local cluster agent --coordinator http://<pc-ip>:7900 --key <secret> --workers 4

# Advertise specific capabilities (llm, vision, stt, tts, image_gen, video_gen,
# embed_rag, sdt, ternary); omit for auto-detection (the local :20129 probe adds "llm" for
# any loaded model, "vision" for mmproj/vision models, "embed_rag" for
# embedding-mode / dedicated embedding models, "ternary" when the CPU can run
# ternary LUT kernels and "sdt" when the SDT backend is compiled in)
vibe-local cluster agent --coordinator http://<pc-ip>:7900 --key <secret> --capabilities llm,embed_rag

# Submit workloads
vibe-local cluster submit primes limit=10000000
vibe-local cluster submit mandelbrot width=1920 height=1080 max_iter=1200 -o fractal.png
vibe-local cluster submit llm_batch mode=verify --input prompts.txt   # uses Vibe Local :20129
vibe-local cluster submit embed_batch mode=verify --input texts.txt  # embeddings; leases only to embed_rag nodes
vibe-local cluster submit vision_batch mode=verify --input images.jsonl  # image Q&A; leases only to vision nodes
vibe-local cluster submit moe_distributed model_id=OLMoE-1B-7B-0924-Instruct
# Capability-targeted jobs only lease to nodes advertising that capability
vibe-local cluster submit llm_batch mode=verify --input prompts.txt --required-capability llm

# Fleet introspection
vibe-local cluster status / nodes / jobs / cancel <job_id>
vibe-local cluster capabilities    # who can do what: grouped directory + LAN endpoints
vibe-local cluster discover        # UDP broadcast finds coordinators on the LAN

# Partition a sparse MoE model across the live fleet (expert/RAM shard map)
vibe-local cluster plan-moe OLMoE-1B-7B-0924-Instruct --context 4096
```

**Capability mesh:** every node advertises `capabilities` + `loaded_models`
(compost v0.7.0 wire-compatible — legacy agents simply send neither). The
scheduler leases a `required_capability` job only to online, unpaused nodes
that advertise it; `GET /api/v1/capabilities` on the coordinator (proxied as
`GET /api/grid/capabilities` on :20129) returns a directory grouped by
capability with each node's guard state, battery/thermal readings and
`http://<node-ip>:20129` LAN endpoint.

**Auto-detection:** when no `--capabilities` are given, a worker infers them
from the models its local :20129 server reports on `/v1/models`: any loaded
model adds `llm`; a node whose `/api/status` reports `has_vision` (or a
model loaded with an mmproj projector, or a known vision model name —
llava, moondream, *-vl, …) adds `vision`; a node reporting
`has_embeddings` (or a model loaded with `embedding: true`, or a known
embedding model name — bge-*, *-embed*, e5-*, nomic-embed, …) adds
`embed_rag`.

**`embed_batch` workload:** batch text embedding for RAG indexing. Input is
line-delimited texts, JSONL (`{"text": …}` / `{"prompt": …}`) or
`---`-separated blocks — the same conventions as `llm_batch`. The preset
stamps `required_capability: "embed_rag"` itself, so chunks only lease to
embedding-capable nodes (an explicit `--required-capability` still wins).
Live chunks embed through the node's `POST /v1/embeddings` in one batched
request; `mode=verify` uses the deterministic builtin embedding. The
assembled artifact is a JSON array — one `{index, text_hash, embedding,
engine}` row per input, in input order (`text_hash` = SHA-256 hex of the
source text, `engine` = the engine that produced the vector).

**`vision_batch` workload:** batch image understanding. Input is JSONL —
`{"prompt": "…", "image_base64": "…"}` (optional `"mime_type"`, default
`image/png`) or `{"prompt": "…", "image_url": "data:<mime>;base64,…"}`.
Remote `http(s)` image URLs are rejected at parse time (workers never
fetch URLs on a submitter's behalf), and every payload is base64-checked
before a task exists. The preset stamps `required_capability: "vision"`.
Live chunks call the node's multimodal `POST /v1/chat/completions` (the
endpoint accepts OpenAI content-part arrays and passes them intact to
llama-server; the builtin fallback answers from the extracted text);
`mode=verify` produces a deterministic summary hash over each
`{index, prompt, image_sha256, bytes}` labeled `"engine": "verify"`. The
artifact is a JSON array of `{index, prompt, image_sha256, response,
engine}` rows in input order.
Coordinators also answer a UDP
`VIBE_GRID_DISCOVER_V1` broadcast on port **20132** with
`{service:"vibe-grid", coordinator_port, host, version}`, so
`cluster discover` finds the fleet without typing IPs.

**Why MoE over Wi-Fi:** dense pipeline parallelism pays Wi-Fi latency on every
layer; sparse MoE activates only top-k experts per token, so expert shards can
live on different devices and only routed activations cross the network. The
planner partitions experts proportional to `usable_ram_mb × speed_factor`:
the coordinator hosts the shared backbone (embedding/attention/gating) plus
the hottest experts, phones host contiguous expert ranges or act as
speculative draft generators, and a dropped phone's shard re-routes to another
node or pages into coordinator host RAM — without crashing the stream.

All compost v0.7.0 hardening is preserved: constant-time `X-Compost-Key` auth,
`--protect-artifacts` + 8-entry LRU, persistent `NodeUUID` (`.vibe-node-id` +
hardware fingerprint) with Sybil-safe `--replicate` (distinct UUID **and** IP),
two-pass fair + priority batch leasing with LPT ordering, compute-only
`ExecMillis` + per-preset EWMA speed profiles (`prior_n=3.0`, `alpha=0.3`),
monotonic `LeaseEpoch` + 5s active heartbeat renewal, post-assembly payload
reclamation, battery (<30%) / thermal (>80°C CPU, >45°C Android battery)
guards, gzip uploads >4KiB and a 9MiB gzip-bomb guard (HTTP 413).

The **Vibe Grid** tab in the web dashboard (`/leaderboard`) and the Android app
shows the fleet, guard badges, the expert shard allocation map and live
job/tile progress. On the phone, the Vibe Grid tab joins the fleet as a worker
(no inbound ports), plans MoE shards, and can even host the coordinator.

## The 10 independent benchmark pillars

| # | Pillar | Measures |
|---|---|---|
| 1 | `code_generation` | HumanEval+/LiveCodeBench-style pass@1 (executed unit tests) |
| 2 | `systems_polyglot` | MultiPL-E Rust/C++/TS translation |
| 3 | `math_reasoning` | GSM8K/MATH numeric accuracy |
| 4 | `hard_science_gpqa` | GPQA Diamond multiple choice |
| 5 | `instruction_schema` | IFEval constraints + strict JSON + **FNV-1a anchor** compliance |
| 6 | `long_context_needle` | Needle-in-a-haystack retrieval at 4k/8k/16k, depths 0.1/0.5/0.9 |
| 7 | `truthfulness_anti_sycophancy` | TruthfulQA + sycophancy probes |
| 8 | `quant_retention_kl` | KL divergence & perplexity delta vs `Q8_0`/FP16 baseline |
| 9 | `hardware_throughput` | Prefill & decode tok/s on RX 580 Vulkan / i5-4690 DDR3 / Phone 2a / Tesla T4 |
| 10 | `latency_thermal_efficiency` | TTFT ms, peak RAM/VRAM MB, thermal delta °C |

Derived metrics: **`vibe_quality_score`** (weighted mean of pillars 1–8) and **`power_per_parameter = vibe_quality_score / active_params_b`** — the Pareto frontier of quality per active parameter is what separates a great MoE from a mediocre dense model on constrained hardware.

### Ternary / BitNet b1.58 (`TQ1_0` / `TQ2_0`)

BitNet b1.58 models store every weight as one of {-1, 0, +1} (1.58 bits
of information per weight). In llama.cpp they are packed as **TQ1_0 (1.69 bpw)** and **TQ2_0
(2.06 bpw)** — `general.file_type` 36 and 37 — and Vibe Local
recognizes both: GGUF parsing, filename tags
(`…-TQ1_0.gguf`), quant ranking (below Q2_K, above IQ1_S), size
estimates (a 2B model is ~0.42 GB at TQ1_0), the benchmark runner's
quant ladder, and the leaderboard's quant order. No seed quality
scores exist for ternary models — they are measured-only (run the
bench); nothing is claimed about their quality from a table.

Honest limits: Vibe Local does not ship its own ternary kernels —
inference runs in the external `llama-server`, which must be new
enough to include TQ support. And llama.cpp's TQ formats use
per-block (256) quantization while BitNet trains per-tensor, so a
TQ model's quality can differ from the reference `bitnet.cpp`
implementation; TQ1_0 is also slower than TQ2_0 on CPU (tighter
packing, worse alignment) — the size/speed trade-off is real.

### SDT (Surgical Dual-Ternary) — scaffolding only, no kernel yet

SDT is Chukar Lab's dual-ternary quantization: most body layers are
single-ternary `T1` (~1.73 bpw at group size 128) and a surgical subset
adds a second residual ternary plane `T2` (`α1·T1 + α2·T2`, ~3.46 bpw),
for ~2.1–2.6 bpw body. Vibe Local carries the **architecture** for it —
metadata types (`SdtMetadata` in `vibe-local-core/src/quant.rs`),
the shared `InferenceBackend` trait, Cargo feature flags
(`backend-sdt-experimental`, `backend-bitnet`, `backend-npu-android`,
`backend-npu-windows`), Grid capability advertisement (`sdt` /
`ternary` labels + structured `DeviceCapabilities`: SIMD, ternary LUT,
NPU, free RAM/VRAM) and the routing scorer that prefers CPU-LUT / NPU
nodes for ternary work so PC GPU VRAM stays free for vision. SDT
models are identified by a `<model>.sdt.json` sidecar manifest (the
loader also probes a future `SDT0` single-file magic header and `sdt.*` keys in a GGUF file's metadata table).

Honest limits: **the SDT kernel is not landed and the binary packing is
intentionally not frozen** — the stub backend parses and validates,
then returns `BackendError::UnsupportedKernelVersion`. `t2_ratio` is
the fraction of body *parameters* upgraded to Dual-Ternary, not a
layer count. `bitnet.cpp` is a separate sidecar binary (never linked
in — it would collide with llama.cpp's `ggml_*` symbols); on Android
it ships as `libbitnet_server.so` in `jniLibs/arm64-v8a/` and runs
from `nativeLibraryDir`. The Windows NPU probe is two-stage (DXCore
hardware discovery, then `DirectML.dll` / OpenVINO / `QnnHtp.dll`
checks); its DXCore attribute GUIDs for the NPU filter could not be
verified against a primary source, so the probe enumerates all
adapters and applies the same filters per adapter instead of
hardcoding unverified GUIDs — see `npu_windows.rs`.

### Kaggle / local runner

```bash
# Offline unit checks (no network, no GPU)
python benchmarks/kaggle_10pillar_bench.py --self-test

# Full run on Kaggle (2x Tesla T4) or any machine with llama.cpp
python benchmarks/kaggle_10pillar_bench.py \
  --model bartowski/Qwen2.5-Coder-7B-Instruct-GGUF --quant Q4_K_M \
  --profile tesla_t4 --backend cuda \
  --out results.json --db vibe_local.db \
  --submit http://127.0.0.1:20129
```

**Provenance policy:** `benchmarks/vibe_benchmark_catalog.json` ships with 70 **seed entries explicitly labeled `"provenance": "seed_estimate"`** — illustrative estimates so the dashboard renders before you run anything. They are *not* measurements and carry no fabricated citations. Real runs produce `"provenance": "measured"` entries; throughput-only runs (Vibe Bench / `bench` without quality pillars) are labeled `"throughput_only"`. The leaderboard deduplicates per model/quant/profile keeping the best provenance: **measured > submitted > throughput_only > seed_estimate**. Unmeasurable throughput fields (`peak_vram_mb`, `thermal_delta_c`) are `null`, never fabricated.

## Security model

- **Loopback by default** (`127.0.0.1:20129`); LAN mode is opt-in and token-gated (constant-time comparison, CSPRNG-generated 32-hex tokens).
- **DNS-rebinding shield**: every request to Vibe-Link and the Vibe Grid coordinator must carry a `Host` header naming this machine — an IP literal, `localhost`, or the local hostname — so a remote web page cannot reach the tokenless loopback API by re-resolving its own domain to `127.0.0.1`.
- **SSRF-guarded downloads**: only `https://huggingface.co/` and verified HF CDN hosts; every URL is DNS-resolved and rejected if any address is loopback, link-local (`169.254.0.0/16`), RFC1918, ULA, CGNAT, multicast or an IPv6 transition address (6to4/Teredo/NAT64 embedded IPv4); redirects re-validated per hop (max 5).
- **Strict CSP** on all served assets; the leaderboard uses safe DOM construction only (`textContent`/`createElement`, zero `innerHTML`).
- **Bounded resources**: 8MB request bodies, 64MB GGUF header budget, GGUF parser array-depth caps, bounded engine command channel (16), 8 HTTP workers (slow routes can't starve status/chat), single-flight Vibe Bench + prewarm (`409` on overlap), 16GB download ceiling (exceeding it is an error, never a truncated model), idle auto-unload.
- **Thermal safety**: inference pauses at ≥45°C and resumes below 43°C (hysteresis); throttles at ≥42°C. Injected readings are range-checked (−40…125°C). No sensor → honest `no_sensor` state, never fake temperatures.

## Repository layout

```
crates/vibe-local-core      Hardware probe (ghost-GPU-safe), recommender, HF crawler, GGUF parser, catalog math, SQLite
crates/vibe-local-engine    llama-server supervisor, micro-eval engine, thermal governor, Vibe Bench
crates/vibe-local-cli       vibe-local binary + Vibe-Link HTTP server + UDP/mDNS discovery + Vibe Grid proxy
crates/vibe-local-cluster   Vibe Grid: compost v0.7.0 port (coordinator/agent/scheduler) + distributed MoE sharding
crates/vibe-local-jni       Android JNI + C-ABI bridge (cdylib/staticlib)
android/                    Kotlin + Compose Pocket Worker app (5 tabs, 4 safety guards, Vibe Grid worker)
benchmarks/                 Kaggle 10-pillar runner + seed catalog (stdlib-only Python)
leaderboard-web/            Vanilla-JS dashboard (Pareto scatter, degradation curves, matrix, Vibe Grid)
```

See [ARCHITECTURE.md](ARCHITECTURE.md) for the full design, data flow and SQLite schema.

## Verification gates

The same gates run in CI on every push and pull request to `main`
(`.github/workflows/ci.yml`, jobs `rust-gates`, `python-bench-selftest`
and `android-build` on Ubuntu, `contents: read` only). The
`android-build` job also compiles the Android app for real: JDK 17
(temurin) + Gradle 8.9, wrapper bootstrapped in CI (the wrapper jar is
not committed), `./gradlew assembleDebug` in `android/`:

```bash
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
cargo build --release
python benchmarks/kaggle_10pillar_bench.py --self-test
```

## License

Apache-2.0 — see [LICENSE](LICENSE).