# Vibe Local — Android app

Native Android client for **Vibe Local**, a local AI inference manager.
Kotlin 2.0 + Jetpack Compose (Material 3, Obsidian Dark), AndroidX-only
dependencies, `org.json` + `HttpURLConnection` for HTTP. The inference engine
is the Rust workspace at the repository root, linked through JNI
(`libvibe_local_jni.so`).

## Requirements

| Tool | Version |
|---|---|
| Android Studio | Ladybug (2024.2) or newer |
| Android SDK | compileSdk/targetSdk **35**, minSdk **26** |
| JDK | 17 |
| Gradle | 8.9 (wrapper) |
| Android NDK | **r27** (for the Rust native lib) |
| Rust | stable, with `cargo-ndk` (`cargo install cargo-ndk`) |
| Rust targets | `aarch64-linux-android`, `armv7-linux-androideabi` |

### Gradle wrapper jar

This repository intentionally ships **no binary** `gradle/wrapper/gradle-wrapper.jar`.
The `gradlew` / `gradlew.bat` scripts and `gradle-wrapper.properties` (Gradle 8.9)
are present. Regenerate the jar once, either by:

- opening `android/` in Android Studio (it syncs and restores the wrapper), or
- running `gradle wrapper --gradle-version 8.9` in `android/` with a local Gradle installation.

After that, `./gradlew assembleDebug` works normally.

**CI does exactly this on every push, plus the native library:** the
`android-build` job in `.github/workflows/ci.yml` sets up JDK 17
(temurin) and Gradle 8.9, bootstraps the wrapper the same way, builds
`libvibe_local_jni.so` for `arm64-v8a` with NDK r27 + `cargo-ndk`
(release) into `android/app/src/main/jniLibs`, runs
`./gradlew assembleDebug`, and uploads the APK as the
`vibe-local-android-debug` artifact on the Actions run — so a
sideloadable, debug-signed APK with the native engine inside is
produced on every push. Only `arm64-v8a` is built in CI (every modern
phone is 64-bit ARM); `armeabi-v7a` can be added with a second
`cargo ndk -t armeabi-v7a` invocation.

**Honest limit — real on-device chat needs one more piece:** the
engine runs models through an external `llama-server` binary, which is
not packaged in the APK yet. With the native lib the app runs in native
mode (hardware scan, recommendations, GGUF inspection, VibeMark,
Vibe-Link server, Vibe Grid worker), but a chat load without
`llama-server` answers from the honestly-labeled `builtin-microeval`
fallback — not real generation. Until a `llama-server` binary is built
for Android and packaged (same sidecar pattern as `bitnet-server`
above), real on-device chat works through the HTTP fallback to a
desktop Vibe-Link host.

## Building the native library

From the **repository root** (the Cargo workspace), with NDK r27 installed and
`ANDROID_NDK_HOME` (or `NDK_HOME`) pointing at it:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi
cargo install cargo-ndk

cargo ndk -t arm64-v8a -t armeabi-v7a -o android/app/src/main/jniLibs build --release -p vibe-local-jni
```

This drops `libvibe_local_jni.so` into
`android/app/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/`, which the Gradle build
packages automatically.

### bitnet.cpp sidecar binary (packaging contract)

`bitnet.cpp` is **not** linked into the JNI library — it runs as a
separate sidecar executable, the same process-isolation pattern as
`llama-server` on desktop (linking it in would collide with llama.cpp's
`ggml_*` symbols). On Android ARM64 the executable is packaged as a
shared library so the APK loader accepts it:

- Build `bitnet-server` for `aarch64-linux-android` (NDK r27) and copy
  it to `android/app/src/main/jniLibs/arm64-v8a/libbitnet_server.so`.
- At runtime the app executes it from its `nativeLibraryDir`
  (`context.applicationInfo.nativeLibraryDir + "/libbitnet_server.so"`).
  The file needs the executable bit; if the app cannot execute it, the
  engine reports the bitnet backend as unavailable — it never falls
  back to running a ternary model on llama-server.
- The Rust side resolves it via `BitnetBackend::resolve_server_path`
  (engine crate, `backend-bitnet` feature): `VIBE_BITNET_SERVER` env
  first, then `nativeLibraryDir/libbitnet_server.so` (path supplied by
  the JNI layer), then `bitnet-server` on `PATH`. Spawning, health
  checks and the chat proxy are not wired yet (Phase-1 scaffolding).

### Graceful fallback (no native lib)

If `System.loadLibrary("vibe_local_jni")` fails (missing ABI, linker error,
library not built yet), the app **does not crash**:

- `NativeLib` records the failure; every JNI call goes through `SafeBridge`,
  which refuses to call into a missing library and returns `BridgeResult.Err`.
- A persistent banner explains the situation.
- The repository switches to **HTTP fallback mode**: all reads/writes go to a
  user-entered Vibe-Link host (Chat & Link tab → "Vibe-Link host"), e.g. a
  desktop running `vibe-local-cli serve --lan`. An optional
  `X-Vibe-Local-Token` can be configured for LAN-authenticated hosts.
- LAN worker mode and leaderboard submission require the native engine and
  are disabled with an explanatory message in fallback mode.

## Building the APK

```bash
cd android
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # minified + shrunk (see proguard-rules.pro)
```

No Android SDK is required to *read* this source tree. The code is not
compiled on the authoring machine (no Android SDK there) — compilation
is covered by the CI `android-build` job described above.

## Architecture

```
com.vibelocal.app
├── VibeLocalApp / AppContainer     manual DI: repository + guards + downloads
├── MainActivity                    edge-to-edge Compose host
├── core
│   ├── NativeLib                   one-time System.loadLibrary + availability flag
│   ├── VibeLocalBridge             object with the 13 external JNI functions
│   ├── SafeBridge / BridgeResult   try/catch wrapper (UnsatisfiedLinkError, JSON)
│   ├── Models                      typed payload mirrors + defensive org.json parsers
│   ├── LmkdMemoryGuard             guard #1
│   ├── ThermalGovernor             guard #2
│   ├── VibeLinkForegroundService   guard #3
│   ├── AutoUnloadIdleTimer         guard #4
│   └── LanWorkerController         token/IP/lifecycle coordination for the service
├── data
│   ├── VibeRepository              transport switch: JNI ⇄ HTTP fallback
│   ├── VibeHttpClient              HttpURLConnection + org.json, token header
│   ├── DataDirManager              internal filesDir/vibe_data ⇄ SAF USB OTG root
│   ├── DownloadController          DownloadManager → staging → models dir import
│   ├── AppPrefs                    SharedPreferences settings
│   ├── ChatHistoryStore            persistent chat sessions (one JSON file each)
│   ├── PalStore                    named assistants (pals.json)
│   ├── BenchmarkHistoryStore       saved VibeMark runs (vibemark_history.json)
│   ├── HfApi                       read-only Hugging Face Hub API client
│   └── GenerationSettings          per-session sampling controls (JSON)
├── ui
│   ├── MainScreen                  5-tab Scaffold + navigation drawer + safety banners
│   ├── theme                       Obsidian Dark (#090A0F / #131620 / #7C5CFF / #22D3EE)
│   ├── scan                        Scan & Match tab (StateFlow ViewModel)
│   ├── leaderboard                 10-pillar leaderboard + Canvas Pareto chart
│   ├── vibemark                    benchmark tab + saved-runs history
│   ├── chat                        chat sessions + pals + generation settings + image attach
│   ├── models                      HF model browser + downloads + local/remote add
│   ├── pals                        assistant list + editor
│   ├── settings                    model defaults, HF token, idle, remote host, local API
│   ├── info                        App Info (version, links, licence)
│   └── grid                        Vibe Grid fleet worker / planner / coordinator tab
└── util                            JSON helpers, LAN IP discovery, formatting, image downscale
```

Each tab has a `ViewModel` exposing a single `StateFlow<UiState>`; the
repository is the only place that talks to the engine. All hardware numbers
shown in the UI come from `scanHardware()` / `/api/hardware` — nothing is
hardcoded.

### JNI contract

`object VibeLocalBridge` (instance methods on the Kotlin `object` singleton)
exposes exactly: `scanHardware`, `recommend`, `inspectGguf`, `runVibeMark`,
`leaderboard`, `submitLeaderboard`, `startServer`, `stopServer`,
`serverStatus`, `chat`, `loadModel`, `chatMessages`, `unloadModel`,
`setThermalReading`, `setIdleTimeout`, and the Vibe Grid
surface: `clusterAgentStart` (with a capabilities argument),
`clusterAgentStop`, `clusterStatusJson`, `clusterPlanMoeJson`,
`clusterCoordinatorStart`, `clusterCoordinatorStop`, `clusterDiscoverJson`.
Every function returns a JSON string `{"ok":true,"data":...}` or
`{"ok":false,"error":"..."}`. The Rust crate binds them via
`Java_com_vibelocal_app_core_VibeLocalBridge_<name>` symbols. ProGuard
keeps these names (see `app/proguard-rules.pro`).

In native mode the repository loads models through JNI `loadModel`
(LoadRequest JSON — `path`, `backend`, `ngl`, `ctx`, optional
`draft_model_path`, `mmproj_path`, `embedding`) and chats through JNI
`chatMessages` with the structured OpenAI `{role, content}` array — no
loopback HTTP round-trip and no transcript flattening. The HTTP fallback
(same calls against a remote Vibe-Link host) applies only when the
native library failed to load.

### HTTP API

Native server listens on `127.0.0.1:20129` (also used for LAN worker mode):

- `GET /api/hardware`, `/api/recommendations`, `/api/leaderboard?profile=<id>`, `/api/status`
- `POST /api/load {path,backend,ngl,ctx}`, `POST /api/unload`,
  `POST /api/vibemark {path,budget_secs}`
- `POST /v1/chat/completions` (OpenAI shape + extra `"strip_think":true`), `GET /v1/models`

LAN mode requires `X-Vibe-Local-Token: <token>` on `/api/*` and `/v1/*`;
mutating POSTs send `Content-Type: application/json`. The client adds the
header automatically whenever a token is configured.

## The four safety guards

1. **`LmkdMemoryGuard`** — polls `ActivityManager.MemoryInfo`
   (`availMem`, `threshold`, `lowMemory`) every 2 s into a `StateFlow`.
   Model loads are blocked unless `availMem ≥ modelSizeBytes + 512 MB`.
   Registers `ComponentCallbacks2`; at `TRIM_MEMORY_RUNNING_CRITICAL`
   (or `onLowMemory`) it unloads the model immediately. The UI shows a
   low-memory banner and a precise "blocked" message on load attempts.

2. **`ThermalGovernor`** — `PowerManager.addThermalStatusListener` (API 29+)
   maps `THERMAL_STATUS_*` to actions; additionally reads SoC thermal zones
   from `/sys/class/thermal` (when readable), forwards the reading into the
   native governor via `setThermalReading()`, and reads the native view back
   through `serverStatus()`. Native thresholds: **42 °C throttle, 45 °C pause**.
   At `SEVERE+` (or ≥ 45 °C) inference is paused: the model is unloaded, chat
   sends are blocked, and a warning banner is shown.

3. **`VibeLinkForegroundService`** — notification channel `vibe_link`,
   ongoing notification with a Stop action, `START_STICKY`, partial WakeLock
   (+ optional high-perf WifiLock), `foregroundServiceType="dataSync"`.
   Calls `startServer(port, lan=true, token, dataDir)` on start and
   `stopServer()` on destroy. Only runs while LAN worker mode is enabled;
   if the server fails to start, the service stops itself.

4. **`AutoUnloadIdleTimer`** — coroutine countdown, default **300 s**,
   configurable **60–1800 s** via the slider in Chat & Link. Reset on every
   chat/load interaction; on expiry it syncs `setIdleTimeout()` into the
   engine and calls `unloadModel()`.

## LAN pairing with Vibe Router

1. Open **Chat & Link**, toggle **Serve this device on the LAN**.
2. The app generates a **32-hex token** (`SecureRandom`, 16 bytes), starts
   the native server on port **20129** with `lan=true`, and launches the
   foreground service.
3. The card shows the token and the device LAN IPv4 address
   (`NetworkInterface` enumeration, preferring `wlan*`/`eth*`).
4. In **Vibe Router**, add a worker at `http://<device-ip>:20129` with that
   token. Every `/api/*` and `/v1/*` request must carry
   `X-Vibe-Local-Token: <token>`; mutating POSTs must be JSON.
5. **Stop worker** (button or notification action) calls `stopServer()` and
   stops the service; the token is discarded.

## Navigation

Nine destinations: the bottom bar keeps the original five tabs (Scan &
Match, Leaderboard, VibeMark, Chat & Link, Vibe Grid) and a navigation
drawer adds Models, Assistants, Settings and App Info. The drawer also
holds the chat history: sessions grouped Pinned / Today / Yesterday /
This week / Last week / Older, with long-press pin / rename / duplicate /
export / delete, multi-select delete/export, and JSON export-all /
import. Chat sessions persist as one JSON file each under
`<dataDir>/chats/`; assistants live in `<dataDir>/pals.json` (two built-in
assistants are seeded on first launch); VibeMark runs are saved in
`<dataDir>/vibemark_history.json` (newest 50).

Chat supports image attach (up to 5, downscaled to 1024 px JPEG data
URLs, sent as OpenAI content parts to a vision-capable model), message
edit / regenerate / delete via long-press, per-session generation
settings (temperature, top-k/p, min-p, max tokens, seed, penalties,
thinking toggle — stored per session and as the default preset), and
per-session assistants with a system prompt and optional default model.
The Models screen adds an in-app Hugging Face browser (search + sort,
per-model GGUF file list with quant tags, "Download with vision" fetches
the mmproj too), a local-file import, and the remote model server
(single host — the same field as Settings, because the engine keeps
exactly one remote host). Settings holds model defaults (GPU layers,
context, draft model), the HF token, idle auto-unload, the remote host,
the local API server card (the LAN worker: OpenAI-compatible
`/v1/models`, `/v1/chat/completions`, `/v1/embeddings`), display options
and storage paths.

Honest limits, all stated in the UI where they apply: sampling controls
are stored but the engine currently generates with a fixed temperature
0.0, so they do not change output yet (needs an engine change — a
sampling payload on the chat path); gated HF models can be listed with a
token but not downloaded (DownloadManager cannot carry an auth header);
per-message timing/token stats are not shown (the engine returns no
usage data); there is no voice input, TTS, web search or onboarding.

## Data directory & downloads

- Default data dir: `context.filesDir/vibe_data`; models in `<dataDir>/models`.
- Optional **USB OTG root** via SAF (`ACTION_OPEN_DOCUMENT_TREE`, persisted
  URI permission). Java-side I/O uses `DocumentFile`; the native engine gets
  the derived `/storage/<volume>` path.
- Downloads use `DownloadManager` into app-external staging
  (`getExternalFilesDir("vibe_downloads")`), then are moved into the models
  dir (stream-copy fallback for SAF). **Only `https://huggingface.co/` URLs
  are accepted.** Progress is polled and shown per candidate.

## Known limitations

- The Gradle wrapper jar must be regenerated (see above); no binary is committed.
- The native lib must be built with `cargo-ndk` before JNI mode works;
  otherwise the app runs in HTTP fallback mode.
- SAF/OTG: direct filesystem access to removable volumes is subject to
  scoped-storage/FUSE policy. If the native engine cannot open a derived
  `/storage/<volume>` path on a given OEM build, use internal storage.
- Leaderboard submission is native-only (no HTTP submit endpoint is defined
  in the API contract).
- Android 15 limits `dataSync` foreground services to ~6 h per day; the
  WakeLock uses a matching safety timeout.
- Gated Hugging Face repos need auth headers that DownloadManager cannot
  carry anonymously; such downloads will fail with an HTTP error.
## Vibe Grid (Wi-Fi MoE & Cluster)

The fifth tab turns the phone into a node of the **Vibe Grid** distributed
compute fleet — a Rust port of compost v0.7.0 (`crates/vibe-local-cluster`),
wire-compatible with the original Go protocol (`/api/v1/*`).

### Pairing as a worker

1. On the PC: `vibe-local cluster coordinator --addr 0.0.0.0:7900 --key <secret> --state grid-state.gz`
2. On the phone (Vibe Grid tab): press **Discover LAN coordinator** — the
   app broadcasts `VIBE_GRID_DISCOVER_V1` on UDP :20132 via JNI
   `clusterDiscoverJson` and fills the coordinator URL from the replies
   (or type `http://<pc-lan-ip>:7900` manually), enter the fleet key,
   choose worker concurrency (1–16), press **Start worker**.
3. The agent joins outward over Wi-Fi — **no inbound ports are opened on the
   phone**. It polls for tasks, executes them locally, renews leases with a
   5s heartbeat, and uploads gzip-compressed results.

**Capability chips:** the worker card offers selectable capability labels
(`llm`, `vision`, `embed_rag`, `stt`, `tts`). Selected labels are passed
to `clusterAgentStart` and advertised to the fleet, so capability-filtered
jobs (e.g. `embed_batch` → `embed_rag`) can lease to this phone. Leaving
all chips unselected keeps Rust-side auto-detection (llm / vision /
embed_rag from the local Vibe-Link server's `/api/status` and models).

Safety guards are enforced natively: battery <30% (on battery) pauses work,
CPU >80°C or Android battery >45°C pauses work, and the coordinator's
adaptive leases scale with the phone's learned EWMA speed factor so throttled
devices are never falsely reaped mid-task.

### MoE planner

Pick a sparse MoE model (OLMoE-1B-7B, Granite-3.1-3B-A800M, Qwen1.5-MoE-A2.7B,
DeepSeek-V2-Lite-16B) and a context length, then **Plan MoE**. The planner
partitions routed experts across the live fleet proportional to
`usable_ram_mb × speed_factor`: the coordinator keeps the backbone + hottest
experts, phones take contiguous expert ranges, and tiny nodes become
speculative draft generators. If a phone drops, its shard re-routes to
another node or pages into coordinator host RAM — the stream survives.

### Coordinator mode

Advanced section: the phone can host the fleet brain itself
(`clusterCoordinatorStart`), with optional artifact protection and a
persistent state snapshot under the app data dir.

### JNI surface

`clusterAgentStart` (now with a trailing `capabilities` argument:
comma-separated labels or a JSON array, empty = auto-detect) /
`clusterAgentStop / clusterStatusJson / clusterPlanMoeJson /
clusterCoordinatorStart / clusterCoordinatorStop / clusterDiscoverJson`
— all return the standard `{"ok":..,"data":..}` envelope via `SafeBridge`.
`clusterDiscoverJson(timeoutMs)` wraps
`vibe_local_cluster::grid_discovery::discover`; its C-ABI mirror is
`vibe_local_cluster_discover(timeout_ms)`.
