# Vibe Local — Architecture

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

This document describes the system design of Vibe Local: a zero-cloud local inference manager, hardware-aware phone RAM-bucket recommender, 10-pillar GGUF quantization benchmark suite and Android/PC ecosystem node for **Vibe Router** and **Vibe Assembly**.

## 1. Workspace topology

```
                        ┌────────────────────────────────────────────┐
                        │                vibe-local-cli              │
                        │  main.rs (clap)   server.rs (Vibe-Link)    │
                        │  discovery.rs (UDP + mDNS)   commands.rs   │
                        └──────────────┬─────────────────────────────┘
                                       │ depends on
                 ┌─────────────────────┴──────────────────────┐
                 ▼                                            ▼
   ┌──────────────────────────┐              ┌──────────────────────────────┐
   │     vibe-local-engine    │              │        vibe-local-core       │
   │ supervisor (llama-server)│─────────────▶│ hardware  recommender        │
   │ microeval (deterministic)│  depends on  │ hf_crawler  gguf parser      │
   │ thermal governor         │              │ catalog math  db (SQLite)    │
   │ vibebench (15s benchmark) │              │ util (FNV-1a, time, RSS)     │
   └──────────────────────────┘              └──────────────────────────────┘
                 ▲                                            ▲
                 │              ┌─────────────────────────────┘
                 │              │
   ┌─────────────┴──────────────┴───┐
   │        vibe-local-jni          │   cdylib / staticlib / rlib
   │ JNI: Java_com_vibelocal_app_   │   Kotlin ↔ JSON string contract
   │ core_VibeLocalBridge_*         │   C-ABI: vibe_local_* + free_string
   └────────────────────────────────┘
                 ▲
                 │ System.loadLibrary("vibe_local_jni")
   ┌─────────────┴──────────────────┐
   │  android/ (Kotlin + Compose)   │   5 tabs · 4 safety guards
   └────────────────────────────────┘

   benchmarks/kaggle_10pillar_bench.py ──▶ SQLite (same schema) + POST /api/leaderboard/submit
   leaderboard-web/ (vanilla JS)       ◀── GET /api/leaderboard · /catalog.json
```

Every crate declares `license = "Apache-2.0"` and `edition = "2024"` via `[workspace.package]` inheritance.

> **Wave 2** adds a fifth crate, `vibe-local-cluster` (Vibe Grid): the compost
> v0.7.0 coordinator/agent port plus distributed MoE Wi-Fi sharding. It
> depends on `vibe-local-core` (hardware, GGUF, util) and `vibe-local-engine`
> (thermal reads); `vibe-local-cli` embeds it for the `cluster` subcommands
> and the same-origin `/api/grid/*` proxy; `vibe-local-jni` exposes it to
> Android. See §§11–15 below.

## 2. Core crate (`vibe-local-core`)

### 2.1 HardwareProbe (`hardware.rs`)

Real OS reads, no hardcoded fallbacks:

| Signal | Windows | Linux / Android | macOS |
|---|---|---|---|
| RAM total/free | `GlobalMemoryStatusEx` (kernel32 FFI) | `/proc/meminfo` (`MemAvailable`, fallback `MemFree+Buffers+Cached`) | `sysctl hw.memsize` + `vm_stat` pages |
| CPU model | Registry `ProcessorNameString` | `/proc/cpuinfo` | `sysctl machdep.cpu.brand_string` |
| CPU flags | `is_x86_feature_detected!` (SSE4.2/AVX/AVX2/FMA/AVX512F/BW/VL) | same + aarch64 `neon/asimd/dotprod/i8mm/fp16` | same |
| GPU + VRAM | Registry display-class `DriverDesc` + `HardwareInformation.qwMemorySize` (QWORD — avoids the 32-bit `AdapterRAM` truncation); `LoadLibraryW` probes for `vulkan-1.dll` / `nvcuda.dll` | `/sys/class/drm/card*/device/{vendor,device,mem_info_vram_total}`, `lspci`, `nvidia-smi`, `dlopen(libvulkan/libcuda)`; Android Adreno/Mali sysfs paths | `system_profiler SPDisplaysDataType -json`, Metal always |
| Portable USB | `GetLogicalDrives` + `GetDriveTypeW == DRIVE_REMOVABLE` | `/media`, `/run/media`, `/mnt`, `/storage` cross-checked against `/proc/mounts` | `/Volumes` |

`VIBE_PORTABLE_ROOT` overrides the portable locator on every platform. Portable layout: `<usb>/portable_data/models/` and `<usb>/portable_data/vibe_local.db`. Non-portable default: `%LOCALAPPDATA%/vibe-local`, `$XDG_DATA_HOME/vibe-local`, or `~/Library/Application Support/vibe-local` (override: `VIBE_DATA_DIR`).

### 2.2 Recommender (`recommender.rs`)

Phone RAM-bucket ladder — one unified pool, no VRAM ladder, no
`cpu_only` tier. The tier is decided at recommendation time from **total
RAM** only; VRAM (and its absence) is irrelevant on a phone.

| Tier | Total RAM | Models offered (file size) |
|---|---|---|
| `ram_4` | < 4.5 GiB | ≤ ~2 GiB |
| `ram_6` | < 6.5 GiB | ≤ ~3 GiB |
| `ram_8` | < 8.5 GiB | ≤ ~4 GiB — mainstream |
| `ram_12` | < 12.5 GiB | ≤ ~6 GiB |
| `ram_16` | < 16.5 GiB | ≤ ~8 GiB |
| `ram_16_plus` | ≥ 16.5 GiB | same offering as `ram_16` |

- Caps are `COMFORTABLE_MEMORY_SHARE` (0.5) of each bucket's nominal RAM.
  `recommend()` offers only candidates whose file is a **comfortable**
  fit against the phone's actual total RAM (ratio ≤ 0.5), always with
  `fit: "ram"` and `ngl: 0` — there is no GPU-offload tier on a phone.
- **Candidate ordering (user-approved 2026-12-08, the user's explicit
  choice):** measured-first. `order_candidates()` is the single swappable
  ordering function `recommend()` calls: within the comfortable-fit set,
  measured catalog entries first, PC-era estimates after — a verified
  file size outranks a larger estimated one — and within each group the
  biggest file first (`size_bytes` descending, the approved biggest-first
  rule); then tight-fit candidates (if any are ever admitted), same
  source-then-size order; `wont_load` never belongs in the list. Today
  only comfortable candidates are admitted, so on 8/12/16 GiB phones the
  top-12 is the 12 biggest measured entries (Bonsai 27B, 3.80 GB measured,
  on top), and a PC-era estimate — however large — ranks below every
  measured entry (e.g. Qwen2.5-Coder-7B Q6_K, ~6.3 GB estimated, misses
  the 12 GiB top 12). The crowding-out now runs against estimates: the
  four smallest measured entries and every estimate fall off the bottom
  of the truncated list. Ties in `size_bytes` keep registry order (stable
  sort). The Kotlin Scan screen renders `rec.candidates` in the order it
  receives them — it does not re-sort or truncate — so the Rust order is
  authoritative end to end (CLI `scan`, `GET /api/recommendations`, JNI
  `vibe_local_recommend`, Scan UI).
- **Future: Vibe Bench overall-score ranking.** The top-12 ordering will
  switch from measured-first to Vibe Bench `vibe_quality_score` overall
  ranking once the user connects it; the recommender keeps the ordering
  as the single swappable `order_candidates()` function so the switch is
  one change. No interface work, D1 reads, or worker calls exist yet —
  this is a direction note only, recorded in the contract record
  (`vibe-local-contract.md`, outside the repo) as well.
- `judge_memory_fit` bands: ratio ≤ 0.5 `comfortable`, 0.5–0.85 `tight`,
  > 0.85 `wont_load`. There is no `spills` band: on a phone there is
  nowhere to spill to.
- `ANDROID_LOAD_CEILING = 0.85` is **PROVISIONAL — measured on macOS
  Metal, not on Android** (load success falls off a cliff past 0.85 of
  unified memory there; on Android overshoot ends in an LMKD kill, so
  the phone number may differ). Freeze the value only after phone
  load-success measurement; never present it as measured on Android.
- **Floor:** total RAM < ~3.5 GiB gets no tier (`classify_tier` returns
  `None`, `HardwareReport.tier` / `Recommendation.tier` are `""`) —
  onboarding shows "no recommendation" instead of offering a model that
  cannot run.
- `step_down_tier` walks down the ladder to `ram_4`; `memoryKind` is
  always `unified`, `vramMib` is always 0, `hardCeiling` is always `true`.
- **Recommendation time vs load time are different checks.**
  Recommendation (this module, total RAM) picks the bucket and the
  comfortable models. Load time (`LmkdMemoryGuard`, avail RAM + 512 MiB)
  can still refuse a tier-"comfortable" model when free RAM has dropped,
  and the UI surfaces that verdict at the load site (Chat / Hub /
  Downloads show "Load blocked: only X MB free…").

Sizes derive from quant bits-per-weight tables; every candidate carries `reasons[]`, `est_ram_mb`, `fit`, `ngl` and an estimated decode speedup vs dense-7B (clamped 1–3×, labeled as estimate). The curated registry holds public parameter counts; HF discovery enriches it with live files.

### 2.3 HF crawler (`hf_crawler.rs`)

- `GET /api/models?search=…&filter=gguf&sort=downloads` → repos ranked with trusted quantizers first (`bartowski`, `unsloth`, `ggml-org`, `MaziyarPanahi`).
- `GET /api/models/<repo>/tree/main?recursive=true` → `.gguf` files with LFS sizes, quant tags parsed from filenames, direct `resolve/main` download URLs.
- **SSRF guard**: https-only; host allowlist (`huggingface.co`, `cdn-lfs*.huggingface.co`, `cas-bridge.xethub.hf.co`); DNS resolution with rejection of loopback / link-local / RFC1918 / ULA / CGNAT / multicast / documentation ranges (IPv4 + IPv6, incl. IPv4-mapped); redirects followed manually and re-validated per hop (≤5). Downloads stream to `*.part` then atomic rename, 16GB ceiling.

### 2.4 GGUF parser (`gguf.rs`)

Zero-dependency (`std` only) little-endian reader: magic `GGUF`, versions 1–3, tensor count, full KV metadata (all 13 value types incl. nested arrays), `general.architecture`, `<arch>.context_length / block_count / embedding_length / attention.head_count{,_kv} / expert_count / expert_used_count`, `general.file_type` → quant label map (Q2_K…Q8_0, IQ series, BF16, and
BitNet b1.58 ternary TQ1_0/TQ2_0 = ftype 36/37). Safety budgets: 64MB header, 1MB strings, 1M array elements.

RAM calculator at 2k/4k/8k/16k: `weights(file size) + KV(2·layers·ctx·kv_heads·head_dim·2 bytes f16) + compute(128MB + 24MB/1k ctx)`.

### 2.5 Catalog math (`catalog.rs`)

- 10 pillar IDs; `vibe_quality_score` = weighted mean of the 8 quality pillars (weights .16/.12/.14/.10/.12/.12/.12/.12, sum 1.0).
- `power_per_parameter = vibe_quality_score / active_params_b`.
- Pareto frontier: minimize active params, maximize quality (strict dominance).
- `CatalogEntry::validate()` enforces ranges, family, provenance enum (`seed_estimate` / `throughput_only` / `submitted` / `measured`) and HF-only download URLs — applied on every API submission and DB upsert. `Throughput.peak_vram_mb` and `thermal_delta_c` are `Option<f64>`: `null` when the platform exposes no VRAM/thermal sensor, never a fabricated number.

### 2.6 Unified SQLite (`db.rs`)

One schema for CLI, server, JNI and the Python runner:

```
hardware_scans(id, ts, os, cpu_model, ram_total_mb, ram_free_mb, preferred_backend, tier, report_json)
models(id, hf_repo, filename, quant, size_bytes, …, UNIQUE(hf_repo, filename))
gguf_inspections(id, ts, path, architecture, quant, info_json)
benchmarks(id, ts, model_id, hf_repo, filename, quant, hardware_profile, backend, pillar, score, metrics_json, provenance, source_url)
vibemark_runs(id, ts, model_id, backend, engine, prefill_tps, decode_tps, ttft_ms, peak_ram_mb, duration_s, provenance)
catalog_entries(id, model_id, quant, hardware_profile, provenance, entry_json, updated_ts, UNIQUE(model_id, quant, hardware_profile, provenance))
settings(key, value)
```

`busy_timeout = 5000`, `journal_mode = WAL` on disk, `synchronous = NORMAL`, single-owner access via `Arc<Mutex<Db>>`. Leaderboard assembly deduplicates by (model, quant, profile) keeping the best provenance: **measured > submitted > throughput_only > seed_estimate**.

## 3. Engine crate (`vibe-local-engine`)

### 3.1 Supervisor (`supervisor.rs`)

- One worker thread owns all state; commands arrive over a **bounded `sync_channel(16)`**; replies use bounded `sync_channel(1)` with timeouts.
- `Load`: validates the GGUF header, then spawns `llama-server -m … --host 127.0.0.1 --port 20130 -ngl N -c CTX -np 1` with backend env (`CUDA_VISIBLE_DEVICES` / `GGML_VK_DEVICE`), polls `/health` up to 150s, kills the child on failure. Binary resolution: explicit > `VIBE_LLAMA_SERVER` > `PATH` > `./llama.cpp/build/bin`.
- **Auto-context**: `LoadRequest.ctx == 0` picks the largest GGUF-estimated window (2k/4k/8k/16k, capped at the trained `context_length`) whose RAM estimate fits live free VRAM (when offloading) or free RAM, minus `CTX_SAFETY_MARGIN_MB = 512`. Nothing fits → smallest estimated window (or 2048), never invented capacity.
- **Speculative decoding**: `LoadRequest.draft_model_path` (+ `draft_ngl`, `draft_max` default 8) adds `--model-draft` / `--gpu-layers-draft` / `--draft-max`; the draft GGUF header is validated like the main model.
- **Vision + embedding loads**: `LoadRequest.mmproj_path` adds `--mmproj` (validated like the draft model: must exist, valid GGUF header) and `LoadRequest.embedding: bool` adds `--embedding`. Both surface in `EngineStatus` as `has_vision` / `has_embeddings`, in `GET /api/status` under the same names, and in `GET /v1/models` (`"mmproj"` / `"embedding"` per model) — the flags the cluster capability probe consumes (§16.3).
- **Embeddings**: `Engine::embeddings(Vec<String>)` (≤128 inputs, non-empty) runs through the same command channel and thermal gate as chat. llama-server mode proxies `/v1/embeddings` and re-orders vectors by their `index`; builtin mode returns `microeval::deterministic_embedding` vectors, labeled `builtin-microeval`.
- **No binary → builtin micro-eval mode** (real deterministic engine, never a stub, always labeled).
- **Idle auto-unload**: `recv_timeout(1s)` loop tracks `last_activity`; after `idle_secs` (default 300) the child is killed and state cleared.
- Chat proxies to llama-server `/v1/chat/completions` (temperature 0) or runs micro-eval; measures elapsed + token count for `X-Vibe-Local-Tok-Per-Sec`. `Engine::chat_messages(Vec<ChatMessage>, …)` passes the **full OpenAI-style message array unflattened** to llama-server (roles validated: system/user/assistant); the builtin path flattens system turns to `System: …` + user text, matching the CLI prompt extraction.

### 3.2 Micro-eval (`microeval.rs`)

Deterministic extractive reasoner: shunting-yard arithmetic evaluator (+ − × ÷ % ^, parens, unary minus), frequency-ranked keyword extraction, sentence-overlap extractive answering, structured echo fallback. Same input → same output, always. Used for pipeline validation and as a measurable Vibe Bench workload when llama.cpp is absent. `strip_think()` removes `<think>…</think>` (incl. unclosed trailing blocks).

Also hosts `deterministic_embedding(text, dim)`: an FNV-1a hash projection of the tokenized, lowercased input into `dim` buckets (splitmix64 expansion, signed updates), L2-normalized. It is the builtin fallback behind `POST /v1/embeddings` and the `embed_batch` verify mode — deterministic on every platform, and never presented as a semantic model embedding.

### 3.3 Thermal governor (`thermal.rs`)

Real sensors: Linux/Android `/sys/class/thermal/thermal_zone*/temp` (CPU/SoC zones, battery excluded), Windows WMI `MSAcpi_ThermalZoneTemperature` via PowerShell (tenths of Kelvin), macOS `osx-cpu-temp` when present. Android injects readings through JNI `setThermalReading`. States: **≥42°C Throttled** (25ms inter-token delay, halved max_tokens), **≥45°C Paused** (requests rejected), resume <43°C (hysteresis). No sensor → `NoSensor`, never fabricated values.

### 3.4 Vibe Bench (`vibebench.rs`)

15-second budget (clamped 5–120): prefill probe (~512-token fixed prompt, `n_predict=1`, llama.cpp `timings.prompt_ms`), streaming TTFT probe (time to first SSE content chunk), decode probe sized to the remaining budget. Peak RAM sampled from the child process (`K32GetProcessMemoryInfo` / `/proc/<pid>/status` VmHWM / `ps`). Output: `{prefill_tps, decode_tps, ttft_ms, peak_ram_mb, duration_s, provenance:"measured"}`.

## 4. CLI + Vibe-Link server (`vibe-local-cli`)

### 4.1 HTTP surface (`server.rs`, tiny_http, 8 workers)

| Route | Behavior |
|---|---|
| `GET /api/hardware` | fresh probe + persisted scan |
| `GET /api/recommendations` | tier + ranked candidates |
| `GET /api/status` | engine/thermal/idle/LAN state |
| `GET /api/leaderboard?profile=` | entries + derived scores + Pareto mask + profiles |
| `POST /api/leaderboard/submit` | validated entry upsert (rejects `seed_estimate`), per-pillar audit rows |
| `GET /api/discover?query=` / `GET /api/models?query=` | live HF crawl / cached DB |
| `POST /api/load` / `POST /api/unload` / `POST /api/idle` / `POST /api/thermal` | engine control (`LoadRequest`: auto-context, speculative draft fields) |
| `POST /api/prewarm` | background model load: `202 loading` / `200 already_loaded` / `409` in-flight; claims the single-flight slot **before** querying engine status so the guard holds while the worker is busy |
| `POST /api/vibemark` / `GET /api/vibemark/latest` | benchmark run + persistence; a second concurrent run gets `409` |
| `GET /api/grid/capabilities` | capability directory proxied from the coordinator (`?coordinator=` + `X-Compost-Key`) |
| `GET /v1/models`, `POST /v1/chat/completions` | OpenAI-compatible; `strip_think` body flag or `X-Vibe-Strip-Think: 1`; router headers on every response; `/v1/models` entries carry `mmproj` + `embedding` flags |
| `POST /v1/embeddings` | OpenAI-compatible embeddings: `input` = string or string array (≤128, non-empty; violations are `400`); `data[]` in input order with `usage.prompt_tokens`; router headers (`X-Vibe-Router-Cost-Micros: 0`, backend, engine) on the response; same LAN-auth / 413 / 421 middleware as every `/v1/*` route |
| `GET /`, `/leaderboard`, static assets | web UI with strict CSP + traversal protection |
| `GET /catalog.json` | bundled seed catalog (or DB-synthesized) |

**Security middleware**: LAN mode binds `0.0.0.0` and requires `X-Vibe-Local-Token` / `Bearer` (constant-time compare) on all `/api/*` + `/v1/*`; LAN without a token rejects everything; mutating POST/DELETE require `Content-Type: application/json` or `X-Vibe-Admin: 1`. Every request must carry a `Host` naming this machine (IP literal, `localhost`, or the local hostname) — the DNS-rebinding guard; the Vibe Grid coordinator enforces the same rule. Loopback mode binds `127.0.0.1` only. CSP: `default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'`. Bodies capped at 8MB.

### 4.2 Discovery (`discovery.rs`)

- **UDP probe**: port 20131, `VIBE_DISCOVER_V1` → `{service, version, http_port, lan, host}`.
- **mDNS/DNS-SD**: hand-rolled DNS wire format on 224.0.0.251:5353 — answers PTR/SRV/TXT/A for `_vibe-local._tcp.local` (instance `Vibe Local (<host>)`, TXT `path=/`, `lan=0|1`, `version=…`). Query parser validates question names; responses sent unicast to the querier and to the multicast group.

### 4.3 CLI (`main.rs`)

`scan`, `discover`, `inspect-gguf`, `bench` (resolves HF ids → trusted quant download → Vibe Bench → optional `--submit`), `serve` (`--port/--lan/--token/--idle`, global `--portable/--db`), `leaderboard` (live server first, local DB fallback), `cluster` (§14). `bench --submit` merges quality pillars from the matching seed entry **labeled per-pillar `source: seed_estimate`**, while throughput pillars are genuinely measured; entries without quality pillars carry provenance `throughput_only`.

## 5. JNI bridge (`vibe-local-jni`)

`cdylib` + `staticlib` + `rlib`. All `Java_com_vibelocal_app_core_VibeLocalBridge_*` functions return JSON strings (`{"ok":true,"data":…}` / `{"ok":false,"error":…}`), wrap panics via `catch_unwind`, and share one global `BridgeState` (DB + engine + server handle). The Android app runs the **same server code** as the PC. C-ABI mirrors (`vibe_local_*`) with explicit `vibe_local_free_string` ownership. Wave 3 adds `loadModel(configJson)` (full `LoadRequest` JSON → `engine.load`, returns `{loaded_model, backend, engine}`) and `chatMessages(messagesJson, stripThink)` (OpenAI-style message array → `engine.chat_messages`, unflattened multi-turn) with C-ABI mirrors `vibe_local_load_model` / `vibe_local_chat_messages`; every pre-existing symbol is preserved. Kotlin declarations live in `VibeLocalBridge.kt`, guarded wrappers in `SafeBridge.kt`. Wave 4 Task 2 makes the Android repository actually use them in native mode (JNI load + structured chat; HTTP is fallback-only) and extends the Grid surface: `clusterAgentStart` gains a trailing `capabilities` argument (comma-separated or JSON array, validated against `proto::CAPABILITIES`, empty = auto-detect) passed to `AgentConfig.capabilities`, and `clusterDiscoverJson(timeoutMs)` wraps `grid_discovery::discover` (UDP :20132) with C-ABI mirror `vibe_local_cluster_discover`, both returning the standard envelope.

## 6. Android app (`android/`)

Kotlin + Jetpack Compose, Material 3 Obsidian Dark (`#090A0F` / `#131620`). Tabs: Scan & Match, 10-Pillar Leaderboard, Vibe Bench, Chat & Vibe-Link LAN Worker, Vibe Grid. Guards: `LmkdMemoryGuard` (MemoryInfo polling + 512MB margin + trim-memory unload), `ThermalGovernor` (PowerManager listener → native `setThermalReading`), `VibeLinkForegroundService` (dataSync, notification, wake lock), `AutoUnloadIdleTimer` (300s default). LAN toggle generates a `SecureRandom` token and starts the token-gated server; HTTP fallback when the native lib is unavailable.

## 7. Benchmark suite (`benchmarks/`)

Stdlib-only Python (Kaggle-ready): HF resolver with the same SSRF policy, llama-server lifecycle, 10 real pillar scorers over embedded subsets (executed code tests, seeded needle haystacks, FNV-1a anchors, KL/perplexity with honest `retention_proxy` fallback), ctypes peak-RSS, WAL SQLite writes into the unified schema, `--submit` POSTs measured entries. `--self-test` runs 15 offline checks. The seed catalog (70 entries) is explicitly `seed_estimate` — illustrative, never presented as measurement.

## 8. Web leaderboard (`leaderboard-web/`)

Vanilla JS under strict CSP: zero `innerHTML`, all DOM via `createElement`/`textContent`. Canvas Pareto scatter (Power per Parameter), quant degradation curves Q8_0→Q2_K, hardware profile switcher, sortable 10-pillar matrix with provenance badges and HF download links, measured-run submission form. Live mode (`/api/leaderboard`) with bundled-catalog fallback (`/catalog.json`).

## 9. Data flow: a benchmark run

```
vibe-local bench Qwen2.5-Coder-7B
  → hf_crawler.discover (SSRF-guarded) → pick trusted Q4_K_M → download to models/
  → gguf.parse_file (header validation + RAM estimates) → gguf_inspections
  → engine.load (llama-server or builtin) → engine.vibebench(15s)
  → vibemark_runs + benchmarks(hardware_throughput, latency_thermal_efficiency)
  → catalog_entries(measured)  [quality pillars inherited from seeds, labeled]
  → optional POST /api/leaderboard/submit → remote Vibe-Link node
  → web dashboard re-renders Pareto frontier with measured > submitted > seed
```

## 10. Verification

`cargo fmt --all -- --check` · `cargo clippy --workspace --all-targets -- -D warnings` · `cargo test --workspace` · `cargo build --release` · `python benchmarks/kaggle_10pillar_bench.py --self-test`. Tests cover GGUF parsing (synthetic binaries), SSRF classification, phone RAM ladder boundary decisions (every threshold, the <3.5 GiB null floor, the 0.5/0.85 fit bands), Pareto math, DB WAL/busy-timeout, LAN auth/CSRF enforcement, router headers, think-stripping, thermal hysteresis, mDNS wire format and the JNI/C-ABI surface.

---

# Wave 2 — Vibe Grid (distributed compute + Wi-Fi MoE)

## 11. Ghost-GPU fix (`vibe-local-core`)

The Windows display-class registry key (`{4d36e968-…}`) retains **historical
driver entries** for cards no longer plugged in (e.g. an RX 470 and GT 730
that were removed, leaving only the RX 580). `windows_gpus()` now cross-checks
every registry subkey against:

1. **PnP presence** — `SetupDiGetClassDevsW(DIGCF_PRESENT)` +
   `SetupDiGetDeviceRegistryPropertyW(SPDRP_DRIVER)`; the returned
   `{guid}\000x` value is reduced to its subkey and matched.
2. **Desktop attachment** — `EnumDisplayDevicesW` with
   `DISPLAY_DEVICE_ACTIVE`, filtering present-but-inactive adapters (e.g. a
   disabled iGPU while a discrete card drives the display).

Verified on the reference host: `vibe-local scan` reports **only** the active
`Radeon RX 580 Series (8192 MB, vulkan)`; tier `ram_16` (that host has 16 GiB
total RAM — VRAM no longer tiers anything).

## 12. `vibe-local-cluster` — compost v0.7.0 port

A native Rust port of the Cluster (`compost`) architecture; **no separate Go
project is needed**. The HTTP wire protocol (`/api/v1/*`) is field-compatible
with compost v0.7.0 (JSON, base64 `[]byte`, `X-Compost-Key`), so existing
agents/dashboards interoperate. The on-disk snapshot is JSON+gzip (v4
semantics, v3 defaults) rather than Go gob.

| Module | Responsibility |
|---|---|
| `proto` | Wire types: Caps, Node, Task, ResultMsg, Job, Poll/Heartbeat/Join envelopes; `SubmitJobRequest` accepts numeric params + string options in params/meta/mode |
| `auth` | Constant-time `X-Compost-Key` + `?key=` fallback enforcer |
| `scheduler` | The queue: two-pass fair + priority `lease_batch` (pass 1 = 1/job, pass 2 = priority-weighted), LPT biggest-first, adaptive leases `15s + 4×est/speed` capped 30min, monotonic `LeaseEpoch`, `renew_leases` (5s heartbeats, ≤4×cap total hold), Sybil-safe replication (distinct session **and** NodeUUID **and** IP), poison cap 5, `reclaim_job_payloads`, reaper (offline 20s / forget 10min), EWMA speed learning (`prior_n=3.0`, `alpha=0.3`, per-preset + global), save/restore |
| `server` | Coordinator: tiny_http workers, gzip body decoding under a **9MiB cap (413)**, 8MiB job-input cap, 8 concurrent jobs, artifact assembly threads + **8-entry LRU** + disk offload, auth-before-cache (no LRU thrashing), state redaction, ETA/Waiting annotation, `/healthz`, Prometheus `/metrics` (compost metric names), 10s persistence loop, embedded CSP-safe dashboard |
| `agent` | Outward-only worker: join w/ full-jitter backoff, poll batches, worker pool (1–16), `ExecMillis` strictly around execute, inflight epoch tracking + 5s heartbeats, async upload loop (gzip >4KiB), battery/thermal pause reasons, flush on stop |
| `node` | Caps via core HardwareProbe + battery (Win `GetSystemPowerStatus`, Linux/Android sysfs, macOS pmset) + engine thermal; xorshift64 benchmark (identical kernel cross-arch); `.vibe-node-id` persistent UUIDv4 with SHA-256 hardware fingerprint fallback (hostname/os/arch/cores/MACs); `:20129` LLM probe (300ms, 10s cache) |
| `workload` | Preset SPI + `mandelbrot` (exact tile geometry/palette, PNG, ≤0.05% edge-pixel replica tolerance), `primes` (6k±1, π-verified), `wordcount` (word-aligned map/reduce), `llm_batch` (JSONL/MD/lines, verify mode, live `:20129`), `embed_batch` (same input conventions; stamps `required_capability: "embed_rag"`; live chunks = one batched `:20129/v1/embeddings` request; artifact = ordered JSON array of `{index, text_hash, embedding, engine}` with dimension-consistency check), `vision_batch` (JSONL `{prompt, image_base64|data: image_url}` — remote URLs rejected as an SSRF guard, base64 validated at parse; stamps `required_capability: "vision"`; live = per-item multimodal `:20129/v1/chat/completions`; verify = deterministic summary hash labeled `verify`; artifact = ordered JSON array of `{index, prompt, image_sha256, response, engine}`), `moe_distributed` |
| `persist` | Gzipped JSON snapshots v4 (v3-compatible defaults) |
| `moe_grid` | Distributed MoE planner + fault-tolerant shard router (below) |
| `grid_discovery` | UDP `VIBE_GRID_DISCOVER_V1` responder (port 20132) + broadcast `discover()` (Wave 3, §16) |

### Guards (agent + scheduler, both sides)

- Battery `<30%` while on battery → pause (agent-side overridable; scheduler
  always enforces).
- CPU `>80°C` → pause; **Android battery `>45°C`** → pause. Never overridable.
- Paused nodes are excluded from leasing and MoE placement; the reason is
  surfaced on dashboards.

## 13. Distributed MoE over Wi-Fi (`moe_grid.rs`)

**Why MoE:** dense pipeline parallelism pays Wi-Fi RTT on every layer; sparse
MoE activates only top-k experts per token, so expert shards can live on
different devices and only routed activations cross the network.

`MoeModelSpec` registry holds public expert topology (OLMoE 64×top-8,
Granite-3.1-3B-A800M 64×top-8, Qwen1.5-MoE 60×top-4 + 4 shared,
DeepSeek-V2-Lite 64×top-6 + 2 shared). `spec_from_gguf` refines it from a real
file's `expert_count`/`expert_used_count`.

**`plan_moe(spec, nodes, quant, ctx, rtt)`**:
1. Filter usable nodes (online, unpaused, RAM > 0); coordinator = flagged
   node or highest weight.
2. Quotas ∝ `usable_ram_mb × speed_factor`; coordinator quota includes the
   backbone (embedding/attention/gating weights + KV + overhead).
3. Capacity clamp; nodes that can't hold one expert → **speculative draft**
   role (draft N tokens, coordinator verifies in one pass).
4. Experts placed hottest-first (Zipf prior) in contiguous ranges:
   coordinator takes the hottest block, workers fastest-first. Overflow pages
   onto the coordinator.
5. Throughput estimate from the slowest holder's speed, sparsity ratio and
   Wi-Fi RTT penalty.

**Fault tolerance:** `reroute_after_drop` / `MoeGridRouter::on_node_drop`
reassign a failed node's shards to the survivor with the most headroom, or
mark them `host_paging` on the coordinator; backbone loss promotes the
strongest survivor. Coverage of all experts is invariant — the generation
stream never crashes on churn.

**Real paging:** `page_in_experts` reads the actual stacked `ffn_*_exps`
tensor slices from the GGUF (the core parser now exposes tensor infos +
`data_offset`), touching pages so the OS residents them.

**`moe_distributed` preset:** the server injects the live fleet plan at
submit time; each shard task executes real work — `weight_stream` mode
streams its expert byte range from a local GGUF (measured bandwidth), else
`routing_probe` computes deterministic top-k gating decisions (FNV-1a) over
the prompt's tokens for its expert range. Aggregate is a JSON shard report.
Cross-device token generation via llama.cpp ggml-rpc is the documented next
step; today the coordinator's engine generates while the grid validates and
measures the partition.

## 14. Integration surfaces

- **CLI:** `vibe-local cluster coordinator|agent|plan-moe|submit|status|nodes|jobs|cancel|capabilities|discover`;
  `agent --capabilities llm,embed_rag` overrides auto-detection,
  `submit --required-capability llm` targets the lease (§16).
- **Vibe-Link proxy (`grid_proxy.rs`):** same-origin `/api/grid/state|plan|jobs|cancel|tiles|artifact|capabilities`
  on :20129 forwards to the :7900 coordinator (keeps web CSP `connect-src 'self'`).
  LAN-proxy URL validation allows loopback/RFC1918 (the fleet lives there) but
  blocks link-local/multicast/unspecified; `X-Compost-Key` is forwarded.
- **Web:** fifth "Vibe Grid" tab — fleet cards with guard badges, canvas-free
  segmented expert shard map, plan controls, jobs table with progress/tiles,
  submit form; polls only while active; all safe-DOM.
- **JNI/Android:** `clusterAgentStart/Stop`, `clusterStatusJson`,
  `clusterPlanMoeJson`, `clusterCoordinatorStart/Stop`; fifth Compose tab with
  worker pairing, fleet status, MoE planner (Canvas shard bar), job submit and
  coordinator mode. The phone joins outward — no inbound ports. Wave 4 Task 2
  adds `clusterDiscoverJson` (LAN coordinator discovery from the connection
  card, one-tap URL fill) and capability chips (`llm`, `vision`, `embed_rag`,
  `stt`, `tts`) on the worker card, passed through to the agent start.

## 15. Wave 2 verification

Cluster tests (59) cover: epoch monotonicity + stale rejection, heartbeat
renewal, lease expiry → poison failure, batch fairness/priority/LPT, Sybil
UUID/IP guards (lease- and result-time), replica mismatch, EWMA prior math,
battery/thermal/Android guards, LLM gating, reclamation, save/restore,
unsupported fast-fail; coordinator end-to-end primes pipeline with persistence
+ artifact + reclaim, auth/redaction/protect-artifacts, gzip-bomb 413, ETA;
agent end-to-end primes; MoE heterogeneous partitioning (PC 8GB VRAM + 12GB/6GB
phones), draft fallback, node-drop reroute + backbone promotion, real GGUF
expert paging; JNI coordinator+agent+plan round-trip. Ghost-GPU fix verified
live on the reference host (only RX 580 reported).
---

# Wave 3 — hardening, speculative decoding, capability mesh

## 16. Wave 3 changes

### 16.1 Bug fixes & concurrency hardening

- **UTF-8-safe truncation** (`commands.rs`, `cluster_cli.rs`): display
  truncation walks char boundaries instead of slicing bytes — multibyte
  model names/prompts can no longer panic.
- **mDNS robustness** (`discovery.rs`): the 5353 socket binds with
  `SO_REUSEADDR` (coexists with a system resolver), initialization is
  best-effort (failure degrades to UDP-only discovery, never kills the
  server), and the query parser handles multi-question sections and
  compression pointers without panicking on malformed packets.
- **Offline `local_ip()`**: RFC1918 UDP-connect probes plus interface
  enumeration replace the old single probe — correct LAN IP on hosts with
  VPNs/virtual adapters, no packets actually sent.
- **Honest throughput metrics**: `Throughput.peak_vram_mb` /
  `thermal_delta_c` are `Option<f64>` (`null` without sensors);
  throughput-only entries carry provenance `throughput_only` in the
  dedup ladder **measured > submitted > throughput_only > seed_estimate**.
- **WMI thermal failure cached** (`thermal.rs`): one failed
  `MSAcpi_ThermalZoneTemperature` probe marks WMI unavailable for the
  process — no repeated multi-second PowerShell stalls per request.
- **8 HTTP workers** (was 4) so slow routes (vibemark, discover, chat)
  cannot starve `/api/status`; **single-flight guards**: a second
  concurrent Vibe Bench run or prewarm gets `409` instead of queueing.

### 16.2 Speculative decoding, auto-context, prewarm

`LoadRequest` gains `draft_model_path` / `draft_ngl` / `draft_max`
(default 8) → llama-server `--model-draft` / `--gpu-layers-draft` /
`--draft-max` (draft GGUF header validated). `ctx == 0` auto-sizes from
GGUF RAM estimates vs live VRAM/RAM minus 512MB (§3.1).
`POST /api/prewarm` loads in a background thread: the single-flight slot
is claimed **before** `engine.status()` (which queues behind a running
benchmark), so overlapping prewarms reliably get `409`; responses are
`202 {"state":"loading"}` / `200 {"state":"already_loaded"}`.

### 16.3 Heterogeneous capability routing + discovery

- `Caps` gains `capabilities: Vec<String>` + `loaded_models: Vec<String>`
  (serde defaults + skip-if-empty — legacy compost v0.7.0 agents stay
  wire-compatible). Known labels: `llm`, `vision`, `stt`, `tts`,
  `image_gen`, `video_gen`, `embed_rag`; empty = general compute.
- Auto-detection: a successful local `:20129` LLM probe advertises `llm`
  and the probed model list; `agent --capabilities a,b` overrides with
  validated, deduplicated labels. Wave 4 extends the probe
  (`node::infer_capabilities`, pure + unit-tested): the probe also reads
  `GET /api/status` — `has_vision` / `has_embeddings` are authoritative —
  and the `/v1/models` entries' `mmproj` / `embedding` flags, or vision /
  embedding model-name hints for servers that omit them, add `vision` /
  `embed_rag` (§18).
- `Job` / `SubmitJobRequest` gain `required_capability` (validated against
  the label set at submit, `400` on unknown). `lease_batch` skips nodes
  that don't advertise the required capability — capability-targeted work
  never lands on a phone without an LLM.
- `GET /api/v1/capabilities` (coordinator) / `GET /api/grid/capabilities`
  (:20129 proxy) / `cluster capabilities`: directory grouped by capability
  (`compute` for general nodes) with `node_id`, `name`, `ip`,
  `lan_endpoint` (`http://<node-ip>:20129`), `speed_factor`, guard state
  (`paused`, `available`), battery/thermal readings and `loaded_models`.
- **UDP fleet discovery** (`grid_discovery.rs`): coordinators answer
  `VIBE_GRID_DISCOVER_V1` broadcasts on port **20132** with
  `{service:"vibe-grid", coordinator_port, host, version}` (bind failure
  is a warning, never fatal); `cluster discover [--timeout-ms]`
  broadcasts to 255.255.255.255 + loopback and dedupes responders.

### 16.4 Multi-turn JNI surface

`loadModel(configJson)` and `chatMessages(messagesJson, stripThink)` (§5)
expose the full `LoadRequest` and unflattened OpenAI message arrays to
Android; `Engine::chat_messages` validates roles (system/user/assistant)
and rejects empty arrays before touching the worker. All pre-existing
JNI/C-ABI symbols are unchanged.

## 17. Wave 3 verification

182 workspace tests pass: core 49 (GGUF nesting-depth cap, saturating
tensor math, IPv6 transition-mechanism SSRF classification), engine 21
(auto-context sizing, draft validation, multi-turn builtin chat, unary
arithmetic after operators), cluster 73 (capability wire compatibility,
targeted leasing, capability directory + guards, saturated-node lease
bounds, replica speed-learning identity, monotonic-to-wall-clock last-seen
reconstruction, unreadable-battery skipping, backbone-promotion host-paging
re-pinning, percent-decoded query parameters, UDP discovery responder/probe,
end-to-end capability routing with unknown-label 400), cli 34 (prewarm
202/200/409 + concurrent Vibe Bench run 409 under a live benchmark, DNS-rebinding
Host guard, thermal plausibility window, unsafe job-id rejection,
multi-turn `/v1` chat with reply-carried model id, UTF-8 truncation, 8 MiB
body-limit 413 semantics, mDNS multi-question/compression-pointer parsing,
SO_REUSEADDR coexistence), jni 5
(loadModel/chatMessages error paths + builtin round-trip). Gates: `cargo fmt
--all -- --check`, `cargo clippy --workspace --all-targets -- -D warnings`,
`cargo test --workspace`, `python benchmarks/kaggle_10pillar_bench.py
--self-test` (15/15).

# Wave 4 — embeddings, vision loads, embed_batch, vision_batch, Android CI

## 18. Wave 4 changes

- **LoadRequest**: `mmproj_path: Option<String>` + `embedding: bool`
  (serde-defaulted, omitted from JSON when unset — existing clients and
  the JNI surface are unaffected). Validation mirrors the draft model;
  llama-server gains `--mmproj` / `--embedding` (§3.1).
- **`POST /v1/embeddings`** (§4.1): OpenAI request/response shape over the
  engine's new embeddings command; builtin fallback is the deterministic
  hash embedding (§3.2). LAN auth, the 8 MiB body cap (413) and the Host
  guard (421) apply unchanged because the route sits behind the same
  middleware; the response carries `X-Vibe-Router-Cost-Micros: 0`.
- **Capability auto-detection** (`node.rs`): the `:20129` probe reads
  `GET /api/status` (`has_vision` / `has_embeddings`, authoritative) and
  per-model `mmproj` / `embedding` flags from `/v1/models`;
  `infer_capabilities` maps the probe to `llm` / `vision` / `embed_rag`
  with name-hint fallbacks (llava, moondream, *-vl* for vision; embed,
  bge-, e5-, gte-, nomic-embed, … for embeddings).
- **`embed_batch` preset** (`workload/embed_batch.rs`): capability-filtered
  batch embedding for RAG indexing. `validate` stamps
  `required_capability: "embed_rag"` (submit may override), `split`
  chunks by `batch_size` (1–64, default 8), live `execute` sends one
  batched embeddings request per chunk, verify `execute` uses the
  deterministic builtin embedding, and `aggregate` assembles a JSON
  array of `{index, text_hash, embedding, engine}` rows after checking
  index contiguity and dimension consistency.
  Job input is required at submit like `llm_batch`, and the kind is
  treated as sensitive for artifact auth. The coordinator's Waiting
  annotation reports when no online agent advertises `embed_rag`.
- **Linux portability**: the `tiny_http::ListenAddr` matches in both
  servers gained the Unix arm (previously exhaustive only on Windows),
  `socket2` enables the `all` feature so `set_reuse_port` exists on
  Unix, and `thermal.rs` gates its Windows/macOS-only imports — the
  workspace now builds and lints clean on Linux, which is what CI runs.
- **CI**: `.github/workflows/ci.yml` runs the four verification gates on
  Ubuntu for every push / pull request to `main`, in two jobs —
  `rust-gates` (fmt, clippy `-D warnings`, workspace tests) and
  `python-bench-selftest` — with `permissions: contents: read`.
- **Android parity (Task 2)**: `VibeRepository` native mode now loads via
  JNI `loadModel` (full LoadRequest incl. `mmproj_path` / `embedding`)
  and chats via JNI `chatMessages` with the structured message array —
  the loopback-server load path and transcript flattening are gone, and
  HTTP remains only as the no-native-lib fallback. The Grid tab gains
  LAN coordinator discovery (`clusterDiscoverJson`, §5) and capability
  chips forwarded to `clusterAgentStart`. Kotlin is source-verified
  (no Android SDK in the dev sandbox); all Rust JNI/C-ABI behavior is
  covered by live host tests in `vibe-local-jni`.
- **Task 4 — ternary / BitNet b1.58 (TQ1_0 / TQ2_0)**: the GGUF
  parser maps `general.file_type` 36 → TQ1_0 (1.6875 bpw) and 37 →
  TQ2_0 (2.0625 bpw), and filename tags (`…-TQ1_0.gguf`) resolve the
  same labels. `QUANT_ORDER` (Rust, bench runner, leaderboard JS)
  ranks the sub-2-bit tail in descending bpw order — Q2_K, TQ2_0,
  IQ1_M, TQ1_0, IQ1_S — and `bits_per_weight` gains the exact
  ternary/IQ1 values, so size estimates work for ternary models (2B
  at TQ1_0 ≈ 0.42 GB). The MoE shard byte table lists TQ1_0/TQ2_0
  explicitly (rounded to 1 B/elem like every other sub-byte quant).
  Deliberately NOT added: seed quality/retention scores for ternary
  models — no measured numbers exist in this repo, so ternary rows
  are measured-only; the bench's quant ladder and the degradation
  curves stay measurement-driven. Honest limits (also in README):
  inference runs in the external `llama-server`, which must be new
  enough to include TQ support, and llama.cpp's per-block (256)
  TQ packing differs from BitNet's per-tensor training quantization,
  so TQ quality can differ from the reference `bitnet.cpp`.
- **Task 5 — SDT scaffolding + backend abstraction + NPU probe**:
  no SDT kernel is written (binary packing deliberately not frozen).
  `vibe-local-core/src/quant.rs` adds `QuantFormat::Sdt(SdtMetadata)`
  (`spec_version`, `group_size` default 128, `granularity` Matrix|Row,
  `mode` Joint|Elastic, `t2_ratio` = fraction of body *parameters*
  upgraded — not a layer count, `body_bpw`/`total_bpw`, `act_quant`
  Int8PerToken|Fp16, `has_row_bias`, `elastic_delta_path`) with
  validation and the derived `t1_bpw() = body_bpw / (1 + t2_ratio)`;
  `recommender::estimate_sdt_memory_bytes` estimates Joint vs Elastic
  (base-T1-only vs base+T2) from metadata, with KV reported as unknown
  (`kv_known: false`) when the manifest carries no per-token figure.
  `device.rs` adds `CpuSimdCaps` / `NpuKind` / `DeviceCapabilities`
  (built from `HardwareReport`; `avx512vnni` detection added) and
  `hardware::detect_npu` (Windows two-stage DXCore + DLL probe in
  `npu_windows.rs`, Android `/dev/adsprpc-sdsp`, Linux CDSP remoteproc).
  `vibe-local-engine` gains Cargo features (`backend-llama` default,
  `backend-bitnet`, `backend-sdt-experimental`, `backend-npu-android`,
  `backend-npu-windows`) and `backend.rs` (`BackendKind`,
  `BackendError::UnsupportedKernelVersion` et al, `InferenceBackend`
  trait, `ModelManifest`); `sdt.rs` is a stub that resolves the
  `<model>.sdt.json` sidecar (probing `SDT0` magic, then `sdt.*` GGUF
  keys, then the sidecar), validates device compatibility, and returns
  `UnsupportedKernelVersion` from `load()`; `bitnet.rs` resolves the
  separate `bitnet-server` sidecar binary (`VIBE_BITNET_SERVER` env,
  PATH, Android `libbitnet_server.so` in `nativeLibraryDir`);
  `npu.rs` dispatches on `NpuKind` and carries the QNN HVCI diagnostic
  hint for the future init path. `LoadRequest` gains
  `backend_kind: Option<BackendKind>` (`None` = legacy llama-server;
  non-Llama kinds are rejected by `load_model` before any file check).
  Grid: `CAPABILITIES` grows to 9 (`sdt`, `ternary`), `Caps` gains an
  optional `device: Option<DeviceCapabilities>` (wire-compatible),
  `infer_capabilities` advertises `ternary`/`sdt` from the device caps,
  and `routing.rs` scores SDT/ternary tasks toward CPU-LUT/NPU nodes
  (freeing VRAM for vision) — wired into `lease_batch`'s candidate
  order via a stable sort, so all other tasks keep queue order. CI
  `rust-gates` now runs clippy + tests with `--all-features` so the
  gated backends compile on every push.
- **Task 3 — `vision_batch` + multimodal chat + real Android CI**:
  `vision_batch` (§13) operationalizes the `vision` capability end to
  end. `ChatMessage` now accepts OpenAI multimodal content-part arrays:
  the array is preserved verbatim (`content_parts`) and re-serialized
  as the message content so llama-server receives it intact, while
  `content` holds the extracted text parts for the builtin fallback and
  token accounting — malformed parts never panic. CI gains a third
  job, `android-build`: JDK 17 (temurin) + Gradle 8.9 via
  `gradle/actions/setup-gradle`, wrapper bootstrapped in `android/`
  (the jar is not committed), `./gradlew assembleDebug` — the Android
  app is compiled on every push, closing the source-verified-only gap
  from Task 2.
- **Task 6 — Android APK with the native engine**: CI `android-build`
  now builds `libvibe_local_jni.so` for `arm64-v8a` (NDK r27 +
  `cargo-ndk`, release) into `android/app/src/main/jniLibs` before
  `./gradlew assembleDebug`, and uploads the debug APK as the
  `vibe-local-android-debug` artifact — a sideloadable (debug-signed)
  APK with the native engine inside, so the app runs in native mode
  instead of HTTP fallback. Honest limit: real on-device chat still
  needs a `llama-server` binary packaged for Android, which is not
  done yet; without it the engine answers from the labeled
  `builtin-microeval` fallback.
- **Task 7 — Android UI rewrite (navigation, models, assistants,
  settings)**: the app keeps the Obsidian Dark theme and all five bottom
  tabs, and gains a navigation drawer with nine destinations (Chat,
  Models, Assistants, Scan & Match, Leaderboard, Vibe Bench, Vibe Grid,
  Settings, App Info) plus the chat history in the drawer (grouped
  Pinned / Today / Yesterday / This week / Last week / Older; pin /
  rename / duplicate / export / delete per session, multi-select
  delete/export, JSON export-all/import). New Kotlin data stores:
  `ChatHistoryStore` (one JSON file per session under
  `<dataDir>/chats/`; error bubbles and attached images not persisted),
  `PalStore` (`pals.json`, two built-in assistants seeded on first
  launch), `BenchmarkHistoryStore` (`vibemark_history.json`, newest 50),
  `HfApi` (read-only Hub API: model search + file lists, optional
  Bearer token), `GenerationSettings` (nullable sampling controls,
  JSON-serialised, per session + default preset in `AppPrefs`).
  `VibeRepository.chatJson(messagesJson, stripThink)` is the new funnel
  for multimodal turns — a caller-built messages array (image parts
  preserved verbatim for llama-server); `chat()` keeps the old
  history-built path. Chat gains image attach (≤5, downscaled to 1024 px
  JPEG data URLs), message edit/regenerate/delete, a model/assistant
  picker sheet, and a generation-settings sheet. Models gains the HF
  browser (search + sort, per-model GGUF list with quant tags,
  "Download with vision" fetches the mmproj too), local-file import
  (SAF copy via `DataDirManager.importModel`), inspect (`inspectGguf`)
  and delete; the remote-model entry configures the single remote host
  (`VibeRepository.setRemoteHost` + token) because the engine keeps
  exactly one. Settings holds model defaults (ngl/ctx/draft), the HF
  token, idle auto-unload, remote host/token, the local API server card
  (the LAN worker), display options and storage paths. Vibe Bench gains
  saved-runs history (share/delete/clear) and a device-info card.
  Vibe Grid, the recommender, the 10-pillar benchmark and leaderboard,
  Vibe Bench, the thermal/memory guards, vision/embeddings, ternary and
  SDT scaffolding all stay first-class and unchanged by the rewrite.
  Deliberately NOT built: voice input/TTS/hands-free (needs on-device
  Whisper/TTS engines), full Markdown rendering (no library; code
  fences only), per-message timing/token stats (the engine returns no
  usage data), internet search and tool talents (external APIs + an
  agent runner), onboarding, a paywall (everything is free), per-server
  remote models (host-level fallback already exists). Honest limit
  stated in the UI at the time: sampling controls were stored per
  session but the engine still generated with a fixed temperature 0.0;
  closed by Task 8 (see below).

- **Task 8 — sampling payload on the chat path (generation settings
  take effect)**: new `SamplingParams` in `vibe-local-engine`
  (`temperature` 0.0..=2.0, `top_p` (0,1], `top_k` 0..=1000,
  `min_p` 0..=1.0, `repeat_penalty` 0..=2.0, `presence_penalty` /
  `frequency_penalty` -2.0..=2.0, `seed` -1 or 0..=u32::MAX; all
  optional, absent = today's defaults). Validation rejects out-of-range
  / non-finite values with a field-naming error, before the worker is
  touched. Threaded end to end: `Engine::chat_messages_with_sampling`
  / `chat_with_sampling` (the old `chat_messages` / `chat` delegate
  with defaults, so existing callers are unchanged) →
  `EngineCommand::Chat.sampling` → `chat_with` builds the llama-server
  `/v1/chat/completions` body through the pure `chat_completions_body`
  (default sampling reproduces byte-identical the old body) → JNI
  `api_chat_messages(messages, strip, samplingJson)` (Kotlin
  `GenerationSettings.toSamplingJson()`; `max_tokens` rides in the
  same object, default 1024, validated 1..=8192) → CLI
  `/v1/chat/completions` accepts the same fields (invalid = 400, not
  500). The builtin-microeval fallback ignores sampling (deterministic,
  never pretends to sample) but now honours `max_tokens`: its reply is
  truncated at a token boundary (`microeval::truncate_to_tokens`).

- **Task 8 follow-up — manual bug check, parity gaps, logo (same
  delivery, uncommitted)**: a line-by-line read of the Android app
  after the Task 7 rewrite + Task 8 fixed 20 bugs (sampling sheet
  ranges the engine rejects, `top_k = 0` dropped on load, dead
  `includeThinkingInContext` toggle, hardcoded `"New chat"` title
  comparison, regenerate always targeting the last user turn,
  rotation loss of composer/edit/rename text, auto-scroll yanking the
  reader, `ChatHistoryStore` path traversal via crafted session ids,
  `DataDirManager` path traversal + no GGUF magic check on import,
  broken download retry, stale prefs across screens, remote-token wipe
  on URL-only edit, dead `showMemoryUsage` toggle, pal colour never
  shown, drawer rename lost on rotation, search query lost when the
  Models list scrolled, HF search returning non-GGUF models, EXIF
  orientation ignored on attached photos). One real find: the
  `ModelsUiState.remoteToken` field referenced by the token fix never
  existed — it is now declared. A screen-by-screen comparison against
  the reference app then closed nine gaps: (A) per-chat Model Settings
  sheet (GPU layers, context, backend override, mmproj, embedding —
  wires the previously dead `ChatViewModel` setters); (B) advanced
  load params end to end — `LoadRequest` gains `n_batch` / `n_ubatch`
  / `n_threads` / `use_mlock` / `use_mmap` / `flash_attn` /
  `cache_type_k` / `cache_type_v` (validated in `LoadRequest::validate`,
  forwarded by the pure `server_args()`; Kotlin `AppPrefs` +
  `VibeRepository.loadModelWithDefaults` + a collapsed-by-default
  Settings card; Vibe Bench keeps its fixed load protocol so results
  stay comparable); (C) local-import conflict dialog (Replace / Keep
  both / Cancel — the import no longer silently overwrites); (D)
  Models refresh button; (E) Vibe Bench run-length picker (15/30/60 s,
  submitted with the run); (F) App Info copy-version button (the build
  number was already shown); (G) pal templates — Assistant / Roleplay
  (seeded system prompt, greeting, suggested prompts); (H) a single
  first-run onboarding screen (local-only, needs a model, phone-size
  safety note; shown once via an `AppPrefs` flag); (I) a hand-rolled
  Markdown subset in chat (headers, bullet/numbered lists, bold,
  italic, inline code, code fences — no links in v1, a URL stays plain
  text). Deliberate differences kept: single remote host (engine
  design), English-only, Obsidian Dark only, no voice/TTS/ASR/video
  (no on-device engines), no internet search / tool talents, no
  paywall, no PalsHub (no backend), no model grouping (flat local
  list), no benchmark repetitions. **Logo**: the supplied Vibe Local
  logo (black bird on yellow `#FDCC02`) is now the launcher icon — a
  vector redraw of the supplied SVG path
  (`res/drawable/ic_launcher_foreground.xml`, `fillType="evenOdd"`),
  scaled into the 66 dp adaptive-icon safe zone and optically centred
  by the mark's visual mass (its centroid sits ~1% up-right of its
  bounding-box centre), over the logo's own yellow as the adaptive
  background (`ic_launcher_background` is now `#FDCC02`; the mark is
  near-black and would be invisible on the Obsidian background). The
  full logo is `res/drawable/vibe_local_logo.xml` (full-bleed yellow
  rect — the exported 1-1 PNG's yellow field is 4161 px in a 4167 px
  canvas, leaving a white strip at the bottom/right, so the vector
  fixes that defect) and is shown in App Info and on the onboarding
  screen. Verified by rendering the composed icon under square,
  circle and squircle masks: the bird is fully visible in all three.

- **Task 9 — packaged llama-server for Android (arm64-v8a)**: the APK
  now ships a real `llama-server` as a sidecar executable, closing the
  last functional gap — on-device chat no longer falls back to the
  labeled `builtin-microeval` engine when the app runs in native mode.
  Built from llama.cpp **v1.1.1** (commit
  `1579b02545274244eb159d204218d8dfab37baf0`, release 2026-12-04) with
  NDK r27c (27.2.12479018): CMake + `android.toolchain.cmake`,
  `ANDROID_ABI=arm64-v8a`, `ANDROID_PLATFORM=android-26`,
  `ANDROID_STL=c++_static`, `BUILD_SHARED_LIBS=OFF`, Release, server
  target only, stripped afterwards. The result is a single
  self-contained ARM64 ELF (**16,087,016 bytes**, interpreter
  `/system/bin/linker64`, `NEEDED` only `libm.so` / `libdl.so` /
  `libc.so`), committed at
  `android/app/src/main/jniLibs/arm64-v8a/libllama_server.so` (mode
  755). Static linking is deliberate: the default shared build yields
  a 7 KB launcher plus 7 companion `.so` files the Android linker
  cannot resolve from `nativeLibraryDir`. Two build gotchas, both
  recorded in `android/README.md`: `LLAMA_BUILD_TOOLS` must stay ON
  (in this llama.cpp version the server lives under `tools/` and is
  gated on it — OFF silently drops the target), and the build keeps
  debug info even in Release mode, so the binary must be stripped.
  Resolution (`find_llama_server`, now taking the Android lib dir):
  explicit path > `VIBE_LLAMA_SERVER` env > packaged
  `nativeLibraryDir/libllama_server.so` > `PATH` > local build
  locations. Wiring: `VibeLocalApp.onCreate` calls
  `SafeBridge.setNativeLibraryDir(applicationInfo.nativeLibraryDir)`
  before any other bridge call; the JNI layer stores it in a static
  and the engine captures it in `EngineConfig.android_lib_dir` at
  start (a later call fails honestly). `load_model` best-effort
  ensures the executable bit on Unix before spawning (normally a
  no-op — the installer extracts native libraries with mode 0755).
  The manifest sets `android:extractNativeLibs="true"`, which is
  REQUIRED: with minSdk 26 the default is false, so without it the
  server stays inside the APK and cannot be executed. CPU-only build
  (no Vulkan/OpenCL/CUDA); `-ngl` is accepted but ignored without a
  GPU backend. CI verifies after `cargo-ndk` that the packaged server
  survived the JNI build, and after `assembleDebug` that the APK
  contains `lib/arm64-v8a/libllama_server.so`. The `.gitignore` for
  `jniLibs/` was narrowed to the built `libvibe_local_jni.so` only, so
  the packaged server is committable. Honest limit: the binary has
  never run on a real Android device (the authoring machine is x86 and
  cannot execute ARM64) — it is verified as a valid, self-contained
  ARM64 ELF only; first boot on a phone (spawn, `/health`, one chat
  turn) is still unverified.

## 19. Wave 4 verification

233 workspace tests (listed with `--all-features`): core 58, engine 43,
cluster 88, cli 37, jni 7 — including new coverage for mmproj validation
+ the embedding flag (serde defaults, missing/invalid GGUF rejection,
status reporting), `/v1/embeddings` (single-string + array input, LAN
auth 401, Host-guard 421, body-limit 413,
`X-Vibe-Router-Cost-Micros: 0`), capability inference (mmproj flag,
embedding flag, name hints, combined models), the end-to-end
`embed_batch` pipeline (submission with preset-stamped
`required_capability`, no lease to a capability-less node, execution on
the `embed_rag` node, JSON artifact assembly), multimodal
`/v1/chat/completions` (content-part parsing/serialization round-trip,
builtin answering from the extracted text part, image-only messages),
and the end-to-end `vision_batch` pipeline (JSONL validation incl.
remote-URL and malformed-base64 rejection, preset-stamped `vision`
capability, capability-filtered leasing, deterministic verify artifact
assembly), ternary / BitNet b1.58 (ftype 36/37 → TQ1_0/TQ2_0,
filename tags, sub-2-bit quant ordering, ternary size estimates), and
SDT scaffolding (metadata serde round-trip + defaults + validation,
`t1_bpw` derivation, Joint-vs-Elastic memory estimates with the
unknown-KV flag, sidecar / `SDT0` / GGUF-`sdt.*` manifest resolution,
compatibility checks incl. the NPU int8 path, stub loads returning
`UnsupportedKernelVersion` / `BackendUnavailable`, bitnet binary
resolution incl. the Android `libbitnet_server.so` layout, NPU
availability per kind, `backend_kind` serde + the non-Llama load
rejection, ternary/sdt capability inference, and the routing scorer
with the 16GB-PC-vs-8GB-phone example).
Gates: `cargo fmt --all -- --check` ✔, `cargo clippy
--workspace --all-targets --all-features -- -D warnings` ✔, `cargo test
--workspace --all-features` ✔ (in the Linux sandbox where this wave was
developed, the pre-existing UDP loopback discovery tests are blocked at
OS level with EPERM on UDP `send_to` and fail intermittently; they pass
where UDP loopback is permitted, as in CI), `python
benchmarks/kaggle_10pillar_bench.py --self-test` (15/15) ✔. CI runs
three jobs: `rust-gates`, `python-bench-selftest`, `android-build`
(`android-build` also builds the native JNI lib for `arm64-v8a` with
NDK r27 + `cargo-ndk` and uploads the debug APK as the
`vibe-local-android-debug` artifact).
