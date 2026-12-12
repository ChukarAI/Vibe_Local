//! # vibe-local-jni
//!
//! Android JNI bridge (`Java_com_vibelocal_app_core_VibeLocalBridge_*`) and
//! plain C-ABI wrappers exposing the full Vibe Local stack to Kotlin:
//! hardware scan, phone RAM-bucket recommendations, GGUF inspection, Vibe Bench,
//! leaderboard queries and Vibe-Link server control. Every function returns
//! a JSON string `{"ok":true,"data":...}` or `{"ok":false,"error":"..."}`.
//!
//! Licensed under Apache-2.0.

use std::ffi::{CStr, CString};
use std::os::raw::c_char;
use std::path::PathBuf;
use std::sync::{Arc, Mutex, OnceLock};

use serde_json::{Value, json};

use vibe_local_cli::{commands, discovery, server};
use vibe_local_core::{Db, SharedDb};
use vibe_local_engine::Engine;

// ---------------------------------------------------------------------------
// Shared bridge state
// ---------------------------------------------------------------------------

struct BridgeState {
    db: SharedDb,
    engine: Arc<Engine>,
    server: Option<Arc<server::ServerHandle>>,
    discovery: Option<discovery::DiscoveryHandle>,
    data_dir: PathBuf,
    lan: bool,
}

fn state_cell() -> &'static Mutex<Option<BridgeState>> {
    static CELL: OnceLock<Mutex<Option<BridgeState>>> = OnceLock::new();
    CELL.get_or_init(|| Mutex::new(None))
}

/// Android `nativeLibraryDir`, set once from Kotlin at app startup via
/// `setNativeLibraryDir` (before the first engine use). The engine reads
/// it when it starts, so the packaged `libllama_server.so` is found.
/// Lock order is always state-cell first, then this cell (see
/// `api_set_native_lib_dir` / `with_state`).
static ANDROID_LIB_DIR: Mutex<Option<PathBuf>> = Mutex::new(None);

fn android_lib_dir() -> Option<PathBuf> {
    ANDROID_LIB_DIR.lock().unwrap().clone()
}

fn default_data_dir() -> PathBuf {
    if let Ok(dir) = std::env::var("VIBE_DATA_DIR") {
        return PathBuf::from(dir);
    }
    let local = PathBuf::from("vibe_data");
    if std::fs::create_dir_all(&local).is_ok() {
        return local;
    }
    std::env::temp_dir().join("vibe-local")
}

fn with_state<T>(
    data_dir: Option<String>,
    f: impl FnOnce(&mut BridgeState) -> anyhow::Result<T>,
) -> anyhow::Result<T> {
    let mut guard = state_cell().lock().unwrap();
    if guard.is_none() {
        let dir = data_dir.map(PathBuf::from).unwrap_or_else(default_data_dir);
        std::fs::create_dir_all(&dir)?;
        let db = Db::open(&dir.join("vibe_local.db"))?.shared();
        let engine = Engine::start({
            let mut cfg = commands::engine_config(300);
            cfg.android_lib_dir = android_lib_dir();
            cfg
        });
        *guard = Some(BridgeState {
            db,
            engine,
            server: None,
            discovery: None,
            data_dir: dir,
            lan: false,
        });
    }
    f(guard.as_mut().unwrap())
}

fn wrap_call(f: impl FnOnce() -> anyhow::Result<Value>) -> Value {
    wrap(f())
}

fn wrap(result: anyhow::Result<Value>) -> Value {
    match result {
        Ok(v) => json!({"ok": true, "data": v}),
        Err(e) => json!({"ok": false, "error": format!("{e:#}")}),
    }
}

// ---------------------------------------------------------------------------
// API implementations (shared by JNI and C-ABI)
// ---------------------------------------------------------------------------

fn api_scan(data_dir: Option<String>) -> Value {
    wrap(with_state(data_dir, |s| commands::scan(&s.db)))
}

fn api_recommend(data_dir: Option<String>) -> Value {
    wrap(with_state(data_dir, |s| {
        let report = vibe_local_core::HardwareProbe::scan();
        s.db.lock().unwrap().insert_scan(&report)?;
        Ok(serde_json::to_value(vibe_local_core::recommend(&report))?)
    }))
}

fn api_inspect(path: &str, data_dir: Option<String>) -> Value {
    wrap(with_state(data_dir, |s| {
        let info = commands::inspect(&s.db, std::path::Path::new(path))?;
        Ok(serde_json::to_value(info)?)
    }))
}

fn api_vibebench(
    path: &str,
    budget_secs: u64,
    device: Option<commands::DeviceIdentity>,
    data_dir: Option<String>,
) -> Value {
    wrap(with_state(data_dir, |s| {
        let models_dir = s.data_dir.join("models");
        let outcome = commands::bench(
            &s.db,
            &s.engine,
            path,
            &models_dir,
            budget_secs,
            device.as_ref(),
        )?;
        Ok(json!({"vibemark": outcome.result, "entry": outcome.entry}))
    }))
}

fn api_leaderboard(profile: &str, data_dir: Option<String>) -> Value {
    wrap(with_state(data_dir, |s| {
        commands::import_seed_catalog(&s.db)?;
        commands::leaderboard_json(&s.db, profile)
    }))
}

fn api_submit(entry_json: &str, data_dir: Option<String>) -> Value {
    wrap(with_state(data_dir, |s| {
        let mut entry: vibe_local_core::CatalogEntry = serde_json::from_str(entry_json)?;
        // Keep honest partial-run labels, like the HTTP submit endpoint;
        // anything else is a submission.
        if entry.provenance != "measured" && entry.provenance != "throughput_only" {
            entry.provenance = "submitted".into();
        }
        entry.validate()?;
        s.db.lock().unwrap().upsert_catalog_entry(&entry)?;
        Ok(json!({"model_id": entry.model_id}))
    }))
}

fn api_start_server(port: u16, lan: bool, token: &str, data_dir: &str) -> Value {
    wrap(with_state(Some(data_dir.to_string()), |s| {
        if let Some(old) = s.server.take() {
            old.shutdown();
        }
        if let Some(old) = s.discovery.take() {
            old.shutdown();
        }
        commands::import_seed_catalog(&s.db)?;
        let token = if lan {
            let explicit = if token.is_empty() {
                None
            } else {
                Some(token.to_string())
            };
            Some(commands::resolve_lan_token(&s.db, explicit)?)
        } else if token.is_empty() {
            None
        } else {
            Some(token.to_string())
        };
        let config = server::ServerConfig {
            port,
            lan,
            token: token.clone(),
            db: s.db.clone(),
            engine: s.engine.clone(),
            web_root: std::env::var("VIBE_WEB_ROOT").ok().map(PathBuf::from),
            catalog_path: None,
        };
        let handle = server::start_server(config)?;
        let disc = discovery::start_discovery(discovery::DiscoveryConfig {
            http_port: handle.port,
            lan,
            udp_port: discovery::UDP_PROBE_PORT,
            mdns_port: discovery::MDNS_PORT,
        })
        .ok();
        let actual_port = handle.port;
        s.server = Some(handle);
        s.discovery = disc;
        s.lan = lan;
        Ok(json!({"port": actual_port, "lan": lan, "token": token}))
    }))
}

fn api_stop_server() -> Value {
    wrap(with_state(None, |s| {
        if let Some(handle) = s.server.take() {
            handle.shutdown();
        }
        if let Some(disc) = s.discovery.take() {
            disc.shutdown();
        }
        s.engine.unload();
        s.lan = false;
        Ok(json!({"stopped": true}))
    }))
}

fn api_status() -> Value {
    wrap(with_state(None, |s| {
        let status = s.engine.status()?;
        Ok(json!({
            "loaded_model": status.loaded_model,
            "backend": status.backend,
            "engine": status.engine,
            "idle_timeout_secs": status.idle_timeout_secs,
            "thermal": {"celsius": status.thermal_celsius, "state": status.thermal_state},
            "server_pid": status.server_pid,
            "device": status.device,
            "device_note": status.device_note,
            "server_running": s.server.is_some(),
            "port": s.server.as_ref().map(|h| h.port),
            "lan": s.lan,
            "data_dir": s.data_dir.to_string_lossy(),
        }))
    }))
}

fn api_chat(prompt: &str, strip_think: bool) -> Value {
    wrap(with_state(None, |s| {
        let reply = s.engine.chat(prompt, strip_think, 1024)?;
        Ok(serde_json::to_value(reply)?)
    }))
}

fn api_load_model(config_json: &str) -> Value {
    wrap(with_state(None, |s| {
        let req: vibe_local_engine::LoadRequest = serde_json::from_str(config_json)
            .map_err(|e| anyhow::anyhow!("invalid load config JSON: {e}"))?;
        s.engine.load(req)?;
        let status = s.engine.status()?;
        Ok(json!({
            "loaded_model": status.loaded_model,
            "backend": status.backend,
            "engine": status.engine,
            "device": status.device,
            "device_note": status.device_note,
        }))
    }))
}

/// Parse the sampling JSON the Kotlin side sends (the `GenerationSettings`
/// object): the eight sampling fields plus optional `max_tokens`.
/// Empty string = defaults (max_tokens 1024, today's behaviour).
fn parse_chat_sampling(
    sampling_json: &str,
) -> anyhow::Result<(vibe_local_engine::SamplingParams, u32)> {
    let trimmed = sampling_json.trim();
    if trimmed.is_empty() {
        return Ok((vibe_local_engine::SamplingParams::default(), 1024));
    }
    let value: serde_json::Value =
        serde_json::from_str(trimmed).map_err(|e| anyhow::anyhow!("invalid sampling JSON: {e}"))?;
    let sampling = vibe_local_engine::SamplingParams::from_json_value(&value)?;
    let max_tokens = match value.get("max_tokens") {
        None => 1024,
        Some(v) => {
            let n = v
                .as_u64()
                .ok_or_else(|| anyhow::anyhow!("max_tokens must be an integer"))?;
            anyhow::ensure!(
                (1..=8192).contains(&n),
                "max_tokens {n} is out of range (1..=8192)"
            );
            n as u32
        }
    };
    Ok((sampling, max_tokens))
}

fn api_chat_messages(messages_json: &str, strip_think: bool, sampling_json: &str) -> Value {
    wrap(with_state(None, |s| {
        let messages: Vec<vibe_local_engine::ChatMessage> = serde_json::from_str(messages_json)
            .map_err(|e| {
                anyhow::anyhow!(
                    "invalid messages JSON (expected [{{\"role\":...,\"content\":...}}]): {e}"
                )
            })?;
        let (sampling, max_tokens) = parse_chat_sampling(sampling_json)?;
        let reply =
            s.engine
                .chat_messages_with_sampling(messages, strip_think, max_tokens, sampling)?;
        Ok(serde_json::to_value(reply)?)
    }))
}

fn api_unload() -> Value {
    wrap(with_state(None, |s| {
        s.engine.unload();
        Ok(json!({"unloaded": true}))
    }))
}

fn api_set_thermal(celsius: f64) -> Value {
    wrap(with_state(None, |s| {
        anyhow::ensure!(
            (-40.0..=125.0).contains(&celsius),
            "implausible temperature {celsius}"
        );
        s.engine.thermal().set_override(celsius);
        Ok(json!({"celsius": celsius}))
    }))
}

fn api_set_idle(seconds: u64) -> Value {
    wrap(with_state(None, |s| {
        s.engine.set_idle_secs(seconds);
        Ok(json!({"idle_timeout_secs": seconds}))
    }))
}

fn api_set_data_dir(data_dir: &str) -> Value {
    wrap_call(|| {
        let mut guard = state_cell().lock().unwrap();
        if let Some(s) = guard.as_mut() {
            if s.server.is_some() {
                anyhow::bail!("stop the server before changing the data directory");
            }
            let dir = PathBuf::from(data_dir);
            std::fs::create_dir_all(&dir)?;
            s.db = Db::open(&dir.join("vibe_local.db"))?.shared();
            s.data_dir = dir;
        }
        Ok(json!({"data_dir": data_dir}))
    })
}

/// Record the Android app's `nativeLibraryDir` for llama-server
/// resolution. Must be called before the first engine use: the engine
/// captures the directory in its config when it starts, and a later call
/// cannot change a running engine. Kotlin calls this from
/// `AppContainer` init (Application.onCreate), which runs before any
/// ViewModel touches the bridge.
fn api_set_native_lib_dir(lib_dir: &str) -> Value {
    wrap_call(|| {
        let guard = state_cell().lock().unwrap();
        if guard.is_some() {
            anyhow::bail!(
                "native library dir must be set before the first engine use; restart the app"
            );
        }
        let dir = PathBuf::from(lib_dir);
        anyhow::ensure!(
            dir.is_dir(),
            "native library dir not found: {}",
            dir.display()
        );
        *ANDROID_LIB_DIR.lock().unwrap() = Some(dir.clone());
        Ok(json!({"native_library_dir": dir}))
    })
}

// ---------------------------------------------------------------------------
// JNI exports
// ---------------------------------------------------------------------------

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jdouble, jint, jlong, jstring};

fn jstr(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

fn respond(env: &mut JNIEnv, value: Value) -> jstring {
    let text = serde_json::to_string(&value)
        .unwrap_or_else(|_| r#"{"ok":false,"error":"serialization"}"#.into());
    match env.new_string(text) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Catch panics so nothing unwinds across the FFI boundary.
fn guarded(env: &mut JNIEnv, f: impl FnOnce() -> Value + std::panic::UnwindSafe) -> jstring {
    let value = std::panic::catch_unwind(f)
        .unwrap_or_else(|_| json!({"ok": false, "error": "native panic"}));
    respond(env, value)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_scanHardware(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, || api_scan(None))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_recommend(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, || api_recommend(None))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_inspectGguf(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let path = jstr(&mut env, &path);
    guarded(&mut env, move || api_inspect(&path, None))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_runVibeMark(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    budget_secs: jint,
    profile: JString,
    device: JString,
) -> jstring {
    let path = jstr(&mut env, &path);
    let budget = budget_secs.max(5) as u64;
    // The phone passes its measured device identity (android.os.Build);
    // the run is recorded under the real device, never a reference profile.
    let identity = commands::DeviceIdentity {
        profile: jstr(&mut env, &profile),
        device: jstr(&mut env, &device),
    };
    guarded(&mut env, move || {
        api_vibebench(&path, budget, Some(identity), None)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_leaderboard(
    mut env: JNIEnv,
    _class: JClass,
    profile: JString,
) -> jstring {
    let profile = jstr(&mut env, &profile);
    guarded(&mut env, move || api_leaderboard(&profile, None))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_submitLeaderboard(
    mut env: JNIEnv,
    _class: JClass,
    entry_json: JString,
) -> jstring {
    let entry = jstr(&mut env, &entry_json);
    guarded(&mut env, move || api_submit(&entry, None))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_startServer(
    mut env: JNIEnv,
    _class: JClass,
    port: jint,
    lan: jboolean,
    token: JString,
    data_dir: JString,
) -> jstring {
    let token = jstr(&mut env, &token);
    let data_dir = jstr(&mut env, &data_dir);
    let port = if port <= 0 {
        server::DEFAULT_PORT
    } else {
        port as u16
    };
    let lan = lan != 0;
    guarded(&mut env, move || {
        api_start_server(port, lan, &token, &data_dir)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_stopServer(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, api_stop_server)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_serverStatus(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, api_status)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_chat(
    mut env: JNIEnv,
    _class: JClass,
    prompt: JString,
    strip_think: jboolean,
) -> jstring {
    let prompt = jstr(&mut env, &prompt);
    let strip = strip_think != 0;
    guarded(&mut env, move || api_chat(&prompt, strip))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_loadModel(
    mut env: JNIEnv,
    _class: JClass,
    config_json: JString,
) -> jstring {
    let cfg = jstr(&mut env, &config_json);
    guarded(&mut env, move || api_load_model(&cfg))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_chatMessages(
    mut env: JNIEnv,
    _class: JClass,
    messages_json: JString,
    strip_think: jboolean,
    sampling_json: JString,
) -> jstring {
    let messages = jstr(&mut env, &messages_json);
    let sampling = jstr(&mut env, &sampling_json);
    let strip = strip_think != 0;
    guarded(&mut env, move || {
        api_chat_messages(&messages, strip, &sampling)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_unloadModel(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, api_unload)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_setThermalReading(
    mut env: JNIEnv,
    _class: JClass,
    celsius: jdouble,
) -> jstring {
    guarded(&mut env, move || api_set_thermal(celsius))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_setIdleTimeout(
    mut env: JNIEnv,
    _class: JClass,
    seconds: jint,
) -> jstring {
    let seconds = seconds.max(10) as u64;
    guarded(&mut env, move || api_set_idle(seconds))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_setDataDir(
    mut env: JNIEnv,
    _class: JClass,
    data_dir: JString,
) -> jstring {
    let dir = jstr(&mut env, &data_dir);
    guarded(&mut env, move || api_set_data_dir(&dir))
}

/// Pass the app's `nativeLibraryDir` so the engine can find the packaged
/// `libllama_server.so`. Call once from `AppContainer` init, before any
/// other bridge call; a later call fails honestly (see
/// `api_set_native_lib_dir`).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_setNativeLibraryDir(
    mut env: JNIEnv,
    _class: JClass,
    lib_dir: JString,
) -> jstring {
    let dir = jstr(&mut env, &lib_dir);
    guarded(&mut env, move || api_set_native_lib_dir(&dir))
}

// ---------------------------------------------------------------------------
// Vibe Grid cluster bridge
// ---------------------------------------------------------------------------

static GRID_AGENT: Mutex<Option<Arc<vibe_local_cluster::AgentHandle>>> = Mutex::new(None);
static GRID_COORDINATOR: Mutex<Option<Arc<vibe_local_cluster::CoordinatorHandle>>> =
    Mutex::new(None);

/// Parse the `clusterAgentStart` capabilities argument: empty (=
/// auto-detect), a comma-separated list (`"llm,embed_rag"`), or a JSON
/// array (`["llm","vision"]`). Labels are trimmed, lowercased,
/// deduplicated (order preserved) and validated against
/// `proto::CAPABILITIES`; an unknown label is an error, never a silent
/// drop.
fn parse_capabilities(input: &str) -> anyhow::Result<Vec<String>> {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return Ok(Vec::new());
    }
    let raw: Vec<String> = if trimmed.starts_with('[') {
        serde_json::from_str::<Vec<String>>(trimmed)
            .map_err(|e| anyhow::anyhow!("invalid capabilities JSON array: {e}"))?
    } else {
        trimmed.split(',').map(|s| s.to_string()).collect()
    };
    let mut out: Vec<String> = Vec::new();
    for label in raw {
        let label = label.trim().to_lowercase();
        if label.is_empty() {
            continue;
        }
        anyhow::ensure!(
            vibe_local_cluster::proto::CAPABILITIES.contains(&label.as_str()),
            "unknown capability '{label}' (known: {})",
            vibe_local_cluster::proto::CAPABILITIES.join(", ")
        );
        if !out.contains(&label) {
            out.push(label);
        }
    }
    Ok(out)
}

fn api_cluster_agent_start(
    coordinator_url: &str,
    key: &str,
    workers: i32,
    name: &str,
    data_dir: &str,
    capabilities: &str,
) -> Value {
    wrap_call(|| {
        let capabilities = parse_capabilities(capabilities)?;
        let mut guard = GRID_AGENT.lock().unwrap();
        if let Some(old) = guard.take() {
            old.stop();
        }
        let dir = if data_dir.is_empty() {
            default_data_dir()
        } else {
            PathBuf::from(data_dir)
        };
        std::fs::create_dir_all(&dir)?;
        let handle = vibe_local_cluster::start_agent(vibe_local_cluster::AgentConfig {
            coordinator: coordinator_url.to_string(),
            name: name.to_string(),
            key: key.to_string(),
            node_id_file: dir.join(".vibe-node-id").to_string_lossy().into_owned(),
            workers: workers.clamp(1, 16) as usize,
            capabilities: capabilities.clone(),
            ..Default::default()
        })?;
        let node_id = handle.node_id();
        *guard = Some(handle);
        Ok(json!({
            "node_id": node_id,
            "coordinator": coordinator_url,
            "capabilities": capabilities,
        }))
    })
}

/// Broadcast `VIBE_GRID_DISCOVER_V1` on UDP :20132 and collect coordinator
/// replies for up to `timeout_ms` (clamped to 100..=30_000). Returns the
/// raw discovery reply objects (`{service, coordinator_port, host,
/// version}`); an empty array simply means no coordinator answered.
fn api_cluster_discover(timeout_ms: i64) -> Value {
    wrap_call(|| {
        let timeout = std::time::Duration::from_millis(timeout_ms.clamp(100, 30_000) as u64);
        let found = vibe_local_cluster::grid_discovery::discover(timeout);
        Ok(json!(found))
    })
}

fn api_cluster_agent_stop() -> Value {
    wrap_call(|| {
        if let Some(handle) = GRID_AGENT.lock().unwrap().take() {
            handle.stop();
        }
        Ok(json!({"stopped": true}))
    })
}

fn api_cluster_status(coordinator_url: &str, key: &str) -> Value {
    wrap_call(|| {
        let base = if coordinator_url.is_empty() {
            vibe_local_cli::grid_proxy::DEFAULT_COORDINATOR.to_string()
        } else {
            coordinator_url.trim_end_matches('/').to_string()
        };
        let key = if key.is_empty() { None } else { Some(key) };
        vibe_local_cli::grid_proxy::status_combined(&base, key)
    })
}

fn api_cluster_plan_moe(model_id: &str, context: u64, coordinator_url: &str, key: &str) -> Value {
    wrap_call(|| {
        let base = if coordinator_url.is_empty() {
            vibe_local_cli::grid_proxy::DEFAULT_COORDINATOR.to_string()
        } else {
            coordinator_url.trim_end_matches('/').to_string()
        };
        let key = if key.is_empty() { None } else { Some(key) };
        vibe_local_cli::grid_proxy::plan_moe_live(model_id, context.max(512), &base, key)
    })
}

fn api_cluster_coordinator_start(
    addr: &str,
    key: &str,
    protect_artifacts: bool,
    state_path: &str,
) -> Value {
    wrap_call(|| {
        let mut guard = GRID_COORDINATOR.lock().unwrap();
        if let Some(old) = guard.take() {
            old.shutdown();
        }
        let handle =
            vibe_local_cluster::start_coordinator(vibe_local_cluster::CoordinatorOptions {
                addr: if addr.is_empty() {
                    "0.0.0.0:7900".to_string()
                } else {
                    addr.to_string()
                },
                key: key.to_string(),
                protect_artifacts,
                allow_same_ip_replicate: false,
                state_path: if state_path.is_empty() {
                    None
                } else {
                    Some(PathBuf::from(state_path))
                },
            })?;
        let port = handle.port;
        *guard = Some(handle);
        Ok(json!({"port": port}))
    })
}

fn api_cluster_coordinator_stop() -> Value {
    wrap_call(|| {
        if let Some(handle) = GRID_COORDINATOR.lock().unwrap().take() {
            handle.shutdown();
        }
        Ok(json!({"stopped": true}))
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterAgentStart(
    mut env: JNIEnv,
    _class: JClass,
    coordinator_url: JString,
    key: JString,
    workers: jint,
    name: JString,
    data_dir: JString,
    capabilities: JString,
) -> jstring {
    let url = jstr(&mut env, &coordinator_url);
    let key = jstr(&mut env, &key);
    let name = jstr(&mut env, &name);
    let dir = jstr(&mut env, &data_dir);
    let caps = jstr(&mut env, &capabilities);
    guarded(&mut env, move || {
        api_cluster_agent_start(&url, &key, workers, &name, &dir, &caps)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterDiscoverJson(
    mut env: JNIEnv,
    _class: JClass,
    timeout_ms: jlong,
) -> jstring {
    guarded(&mut env, move || api_cluster_discover(timeout_ms))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterAgentStop(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, api_cluster_agent_stop)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterStatusJson(
    mut env: JNIEnv,
    _class: JClass,
    coordinator_url: JString,
    key: JString,
) -> jstring {
    let url = jstr(&mut env, &coordinator_url);
    let key = jstr(&mut env, &key);
    guarded(&mut env, move || api_cluster_status(&url, &key))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterPlanMoeJson(
    mut env: JNIEnv,
    _class: JClass,
    model_id: JString,
    context: jint,
    coordinator_url: JString,
    key: JString,
) -> jstring {
    let model = jstr(&mut env, &model_id);
    let url = jstr(&mut env, &coordinator_url);
    let key = jstr(&mut env, &key);
    let ctx = context.max(512) as u64;
    guarded(&mut env, move || {
        api_cluster_plan_moe(&model, ctx, &url, &key)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterCoordinatorStart(
    mut env: JNIEnv,
    _class: JClass,
    addr: JString,
    key: JString,
    protect_artifacts: jboolean,
    state_path: JString,
) -> jstring {
    let addr = jstr(&mut env, &addr);
    let key = jstr(&mut env, &key);
    let path = jstr(&mut env, &state_path);
    let protect = protect_artifacts != 0;
    guarded(&mut env, move || {
        api_cluster_coordinator_start(&addr, &key, protect, &path)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_vibelocal_app_core_VibeLocalBridge_clusterCoordinatorStop(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded(&mut env, api_cluster_coordinator_stop)
}

// ---------------------------------------------------------------------------
// C-ABI exports (PC embedding / tests)
// ---------------------------------------------------------------------------

fn to_c_string(value: Value) -> *mut c_char {
    let text = serde_json::to_string(&value).unwrap_or_default();
    CString::new(text)
        .map(|c| c.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

/// # Safety
/// `ptr` must be a string returned by one of the `vibe_local_*` functions,
/// and must only be freed once.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_free_string(ptr: *mut c_char) {
    if !ptr.is_null() {
        drop(unsafe { CString::from_raw(ptr) });
    }
}

/// # Safety
/// `path` must be a valid NUL-terminated C string or null.
unsafe fn cstr_opt(ptr: *const c_char) -> Option<String> {
    if ptr.is_null() {
        return None;
    }
    Some(
        unsafe { CStr::from_ptr(ptr) }
            .to_string_lossy()
            .into_owned(),
    )
}

#[unsafe(no_mangle)]
pub extern "C" fn vibe_local_scan_hardware() -> *mut c_char {
    to_c_string(api_scan(None))
}

#[unsafe(no_mangle)]
pub extern "C" fn vibe_local_recommend() -> *mut c_char {
    to_c_string(api_recommend(None))
}

/// # Safety
/// `path` must be a valid NUL-terminated C string.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_inspect_gguf(path: *const c_char) -> *mut c_char {
    let path = unsafe { cstr_opt(path) }.unwrap_or_default();
    to_c_string(api_inspect(&path, None))
}

/// # Safety
/// `path` must be a valid NUL-terminated C string.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_vibemark(path: *const c_char, budget_secs: u32) -> *mut c_char {
    let path = unsafe { cstr_opt(path) }.unwrap_or_default();
    to_c_string(api_vibebench(
        &path,
        u64::from(budget_secs.max(5)),
        None,
        None,
    ))
}

/// # Safety
/// `profile` must be a valid NUL-terminated C string or null.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_leaderboard(profile: *const c_char) -> *mut c_char {
    let profile = unsafe { cstr_opt(profile) }.unwrap_or_default();
    to_c_string(api_leaderboard(&profile, None))
}

/// # Safety
/// All pointer arguments must be valid NUL-terminated C strings or null.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_start_server(
    port: u16,
    lan: u8,
    token: *const c_char,
    data_dir: *const c_char,
) -> *mut c_char {
    let token = unsafe { cstr_opt(token) }.unwrap_or_default();
    let data_dir = unsafe { cstr_opt(data_dir) }
        .unwrap_or_else(|| default_data_dir().to_string_lossy().into_owned());
    let port = if port == 0 {
        server::DEFAULT_PORT
    } else {
        port
    };
    to_c_string(api_start_server(port, lan != 0, &token, &data_dir))
}

#[unsafe(no_mangle)]
pub extern "C" fn vibe_local_stop_server() -> *mut c_char {
    to_c_string(api_stop_server())
}

/// # Safety
/// `prompt` must be a valid NUL-terminated C string.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_chat(prompt: *const c_char, strip_think: u8) -> *mut c_char {
    let prompt = unsafe { cstr_opt(prompt) }.unwrap_or_default();
    to_c_string(api_chat(&prompt, strip_think != 0))
}

/// # Safety
/// `config_json` must be a valid NUL-terminated C string containing a
/// LoadRequest JSON object (path required; ctx 0/omitted = auto-size).
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_load_model(config_json: *const c_char) -> *mut c_char {
    let cfg = unsafe { cstr_opt(config_json) }.unwrap_or_default();
    to_c_string(api_load_model(&cfg))
}

/// # Safety
/// `messages_json` must be a valid NUL-terminated C string containing a JSON
/// array of OpenAI-style {"role","content"} messages. Uses the canonical
/// default sampling (temperature 0.7, top_p 0.8, top_k 20, repeat_penalty
/// 1.12) and max_tokens 1024.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_chat_messages(
    messages_json: *const c_char,
    strip_think: u8,
) -> *mut c_char {
    let messages = unsafe { cstr_opt(messages_json) }.unwrap_or_default();
    to_c_string(api_chat_messages(&messages, strip_think != 0, ""))
}

/// # Safety
/// `messages_json` must be a valid NUL-terminated C string containing a JSON
/// array of OpenAI-style {"role","content"} messages; `sampling_json` a
/// NUL-terminated C string with the sampling object (same fields as the
/// Kotlin `GenerationSettings`, plus optional `max_tokens`).
#[unsafe(no_mangle)]
pub unsafe extern "C" fn vibe_local_chat_messages_with_sampling(
    messages_json: *const c_char,
    strip_think: u8,
    sampling_json: *const c_char,
) -> *mut c_char {
    let messages = unsafe { cstr_opt(messages_json) }.unwrap_or_default();
    let sampling = unsafe { cstr_opt(sampling_json) }.unwrap_or_default();
    to_c_string(api_chat_messages(&messages, strip_think != 0, &sampling))
}

/// C-ABI mirror of the JNI `clusterDiscoverJson`: broadcast
/// `VIBE_GRID_DISCOVER_V1` and return the standard envelope whose `data`
/// is the array of discovery replies (possibly empty).
#[unsafe(no_mangle)]
pub extern "C" fn vibe_local_cluster_discover(timeout_ms: u32) -> *mut c_char {
    let value = std::panic::catch_unwind(|| api_cluster_discover(i64::from(timeout_ms)))
        .unwrap_or_else(|_| json!({"ok": false, "error": "native panic"}));
    to_c_string(value)
}

#[cfg(test)]
mod tests {
    use super::*;

    // The bridge keeps one process-global state; these tests must not run
    // concurrently or the server lifecycle test races the status assertions.
    static TEST_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

    /// Point the bridge at a throwaway data dir shared by all tests (the
    /// global state is created once). Tests hold TEST_LOCK, so mutating the
    /// process environment here cannot race other tests.
    fn temp_data_dir() {
        static DIR: std::sync::OnceLock<tempfile::TempDir> = std::sync::OnceLock::new();
        let dir = DIR.get_or_init(|| tempfile::tempdir().unwrap());
        unsafe { std::env::set_var("VIBE_DATA_DIR", dir.path()) };
    }

    fn parse(ptr: *mut c_char) -> Value {
        assert!(!ptr.is_null());
        let s = unsafe { CStr::from_ptr(ptr) }
            .to_string_lossy()
            .into_owned();
        unsafe { vibe_local_free_string(ptr) };
        serde_json::from_str(&s).unwrap()
    }

    #[test]
    fn c_abi_scan_and_status() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        let scan = parse(vibe_local_scan_hardware());
        assert_eq!(scan["ok"], true);
        assert!(scan["data"]["ram_total_mb"].as_u64().unwrap() > 0);
        let status = parse(to_c_string(api_status()));
        assert_eq!(status["ok"], true);
        assert_eq!(status["data"]["server_running"], false);
    }

    #[test]
    fn c_abi_error_paths() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        let bad = unsafe { vibe_local_inspect_gguf(c"/nonexistent/model.gguf".as_ptr()) };
        let v = parse(bad);
        assert_eq!(v["ok"], false);
        assert!(!v["error"].as_str().unwrap().is_empty());
        let bad_temp = parse(to_c_string(api_set_thermal(500.0)));
        assert_eq!(bad_temp["ok"], false);
    }

    #[test]
    fn server_start_stop_via_api() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        let dir = tempfile::tempdir().unwrap();
        let started = api_start_server(0, false, "", &dir.path().to_string_lossy());
        assert_eq!(started["ok"], true, "{started}");
        let port = started["data"]["port"].as_u64().unwrap();
        assert!(port > 0);
        let resp = ureq::get(&format!("http://127.0.0.1:{port}/api/status"))
            .timeout(std::time::Duration::from_secs(5))
            .call()
            .unwrap();
        let status: Value = resp.into_json().unwrap();
        assert_eq!(status["ok"], true);
        let stopped = api_stop_server();
        assert_eq!(stopped["ok"], true);
    }

    #[test]
    fn load_model_and_chat_messages_via_api() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        // Error envelopes: bad JSON, missing file, chat without a model.
        let bad = parse(to_c_string(api_load_model("{not json")));
        assert_eq!(bad["ok"], false);
        let missing = parse(to_c_string(api_load_model(
            r#"{"path":"/nonexistent/m.gguf","backend":"cpu","ngl":0}"#,
        )));
        assert_eq!(missing["ok"], false);
        let no_model = parse(to_c_string(api_chat_messages(
            r#"[{"role":"user","content":"hi"}]"#,
            true,
            "",
        )));
        assert_eq!(no_model["ok"], false);
        let bad_role = parse(to_c_string(api_chat_messages(
            r#"[{"role":"tool","content":"x"}]"#,
            true,
            "",
        )));
        assert_eq!(bad_role["ok"], false);
        let empty = parse(to_c_string(api_chat_messages("[]", true, "")));
        assert_eq!(empty["ok"], false);

        // Builtin path: synthetic GGUF loads, multi-turn array stays intact.
        if vibe_local_engine::supervisor::find_llama_server(None, android_lib_dir().as_deref())
            .is_some()
        {
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("tiny-Q4_K_M.gguf");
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
        std::fs::write(&path, bytes).unwrap();
        let cfg = json!({"path": path.to_string_lossy(), "backend": "cpu", "ngl": 0});
        let loaded = parse(to_c_string(api_load_model(&cfg.to_string())));
        assert_eq!(loaded["ok"], true, "{loaded}");
        assert_eq!(loaded["data"]["engine"], "builtin-microeval");
        let msgs = json!([
            {"role": "system", "content": "You are a calculator."},
            {"role": "user", "content": "What is 21 * 2?"}
        ]);
        let reply = parse(to_c_string(api_chat_messages(&msgs.to_string(), true, "")));
        assert_eq!(reply["ok"], true, "{reply}");
        assert!(!reply["data"]["text"].as_str().unwrap().is_empty());
        assert_eq!(reply["data"]["engine"], "builtin-microeval");
        // Single user turn keeps the builtin arithmetic path.
        let single = json!([{"role": "user", "content": "What is 21 * 2?"}]);
        let reply = parse(to_c_string(api_chat_messages(
            &single.to_string(),
            true,
            "",
        )));
        assert_eq!(reply["ok"], true, "{reply}");
        assert!(reply["data"]["text"].as_str().unwrap().contains("42"));
        let unloaded = api_unload();
        assert_eq!(unloaded["ok"], true);
    }

    #[test]
    fn api_chat_messages_sampling() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        let single = r#"[{"role":"user","content":"What is 21 * 2?"}]"#;
        // Invalid sampling is a clean error envelope naming the field.
        let bad_temp = parse(to_c_string(api_chat_messages(
            single,
            true,
            r#"{"temperature": 5.0}"#,
        )));
        assert_eq!(bad_temp["ok"], false);
        assert!(
            bad_temp["error"].as_str().unwrap().contains("temperature"),
            "{bad_temp}"
        );
        let bad_json = parse(to_c_string(api_chat_messages(single, true, "{nope")));
        assert_eq!(bad_json["ok"], false);
        let bad_max = parse(to_c_string(api_chat_messages(
            single,
            true,
            r#"{"max_tokens": 0}"#,
        )));
        assert_eq!(bad_max["ok"], false);
        assert!(
            bad_max["error"].as_str().unwrap().contains("max_tokens"),
            "{bad_max}"
        );

        if vibe_local_engine::supervisor::find_llama_server(None, android_lib_dir().as_deref())
            .is_some()
        {
            return;
        }
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("tiny-Q4_K_M.gguf");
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
        std::fs::write(&path, bytes).unwrap();
        let cfg = json!({"path": path.to_string_lossy(), "backend": "cpu", "ngl": 0});
        let loaded = parse(to_c_string(api_load_model(&cfg.to_string())));
        assert_eq!(loaded["ok"], true, "{loaded}");
        // Valid sampling is accepted; the builtin stays deterministic.
        let reply = parse(to_c_string(api_chat_messages(
            single,
            true,
            r#"{"temperature": 0.7, "top_p": 0.9, "seed": 42}"#,
        )));
        assert_eq!(reply["ok"], true, "{reply}");
        assert!(reply["data"]["text"].as_str().unwrap().contains("42"));
        assert_eq!(reply["data"]["engine"], "builtin-microeval");
        // max_tokens from the sampling object caps the builtin reply (the
        // worker floor is 16, so use a long echo reply and cap at 16).
        let long = json!([{"role": "user", "content": "The quick brown fox jumps over the lazy dog. Pack my box with five dozen liquor jugs. How vexingly quick daft zebras jump! What is the weather today?"}]);
        let capped = parse(to_c_string(api_chat_messages(
            &long.to_string(),
            true,
            r#"{"max_tokens": 16}"#,
        )));
        assert_eq!(capped["ok"], true, "{capped}");
        let text = capped["data"]["text"].as_str().unwrap();
        assert!(
            vibe_local_engine::microeval::tokenize(text).len() <= 16,
            "reply has {} tokens: {text}",
            vibe_local_engine::microeval::tokenize(text).len()
        );
        let unloaded = api_unload();
        assert_eq!(unloaded["ok"], true);
    }

    #[test]
    fn cluster_coordinator_and_plan_via_api() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        let dir = tempfile::tempdir().unwrap();
        let started = api_cluster_coordinator_start(
            "127.0.0.1:0",
            "",
            false,
            &dir.path().join("grid-state.gz").to_string_lossy(),
        );
        assert_eq!(started["ok"], true, "{started}");
        let port = started["data"]["port"].as_u64().unwrap();
        let base = format!("http://127.0.0.1:{port}");
        // Status through the grid proxy helper.
        let status = api_cluster_status(&base, "");
        assert_eq!(status["ok"], true, "{status}");
        assert_eq!(status["data"]["health"]["status"], "ok");
        // Solo MoE plan (no fleet nodes yet).
        let plan = api_cluster_plan_moe("OLMoE", 4096, &base, "");
        assert_eq!(plan["ok"], true, "{plan}");
        assert_eq!(plan["data"]["routed_experts"], 64);
        assert!(!plan["data"]["shards"].as_array().unwrap().is_empty());
        // Agent join against the embedded coordinator.
        let agent = api_cluster_agent_start(
            &base,
            "",
            1,
            "jni-test-agent",
            &dir.path().to_string_lossy(),
            "",
        );
        assert_eq!(agent["ok"], true, "{agent}");
        assert!(agent["data"]["node_id"].as_str().unwrap().starts_with('n'));
        let stopped = api_cluster_agent_stop();
        assert_eq!(stopped["ok"], true);
        let stopped = api_cluster_coordinator_stop();
        assert_eq!(stopped["ok"], true);
    }

    #[test]
    fn capabilities_parsing() {
        // Empty = auto-detect.
        assert!(parse_capabilities("").unwrap().is_empty());
        assert!(parse_capabilities("   ").unwrap().is_empty());
        // Comma-separated, trimmed, lowercased, deduplicated.
        assert_eq!(
            parse_capabilities("llm, embed_rag ,LLM").unwrap(),
            vec!["llm", "embed_rag"]
        );
        // JSON array form.
        assert_eq!(
            parse_capabilities(r#"["vision","stt"]"#).unwrap(),
            vec!["vision", "stt"]
        );
        // Unknown labels and malformed JSON are errors, never silent.
        assert!(parse_capabilities("llm,teleport").is_err());
        assert!(parse_capabilities("[not json").is_err());
    }

    #[test]
    fn cluster_agent_capabilities_and_discover_via_api() {
        let _guard = TEST_LOCK.lock().unwrap();
        temp_data_dir();
        let dir = tempfile::tempdir().unwrap();
        let started = api_cluster_coordinator_start(
            "127.0.0.1:0",
            "",
            false,
            &dir.path().join("grid-state.gz").to_string_lossy(),
        );
        assert_eq!(started["ok"], true, "{started}");
        let port = started["data"]["port"].as_u64().unwrap();
        let base = format!("http://127.0.0.1:{port}");
        // Unknown capability is rejected before any agent starts.
        let bad = api_cluster_agent_start(
            &base,
            "",
            1,
            "jni-bad-caps",
            &dir.path().to_string_lossy(),
            "llm,teleport",
        );
        assert_eq!(bad["ok"], false, "{bad}");
        // JSON-array capabilities are accepted and echoed back.
        let agent = api_cluster_agent_start(
            &base,
            "",
            1,
            "jni-caps-agent",
            &dir.path().to_string_lossy(),
            r#"["llm","embed_rag"]"#,
        );
        assert_eq!(agent["ok"], true, "{agent}");
        assert_eq!(agent["data"]["capabilities"], json!(["llm", "embed_rag"]));
        let stopped = api_cluster_agent_stop();
        assert_eq!(stopped["ok"], true);
        // Discovery returns the standard envelope with an array payload;
        // in sandboxes without UDP broadcast delivery the array is
        // legitimately empty, so only the shape is asserted here (the
        // responder round-trip itself is covered by cluster tests).
        let found = parse(vibe_local_cluster_discover(200));
        assert_eq!(found["ok"], true, "{found}");
        assert!(found["data"].is_array());
        let stopped = api_cluster_coordinator_stop();
        assert_eq!(stopped["ok"], true);
    }
}
