//! Decision-model activation: resolve a catalog model — or a local model
//! the catalog does not name — to the `LoadRequest` the supervisor spawns.
//!
//! Every decision the reference app's `lib/decision/` owned is taken from
//! the ported `vibe-local-decision` sync core: the model path, the
//! projector file, the startup timeout, the engine readiness floor, host
//! support and the load-error classification. The async shell (download,
//! filesystem scans, service calls) stays in the caller: the caller hands
//! this module a catalog model JSON it already holds and the data folder
//! the files live under.
//!
//! Activation rules, from the reference app's `lib/decision/models.ts`
//! (`activateDecisionModel` / `activateLocalDecisionModel`):
//! * a catalog model points the core at its `-m` file — the checkpoint
//!   folder itself for a checkpoint model, the folder plus the file for a
//!   GGUF model — and its projector (cleared when the model has none, so
//!   a previous model's never leaks in), with `ctx_size` the model's
//!   context for an upstream model and 0 otherwise, and the ported
//!   startup timeout (600 for upstream, 60 otherwise);
//! * a local model points the core at the path it names, with `ctx_size`
//!   0 and `startup_timeout_secs` 600.
//!
//! Two limits of this engine, not of the ported core: a checkpoint model
//! resolves to a folder, and the stock engine this supervisor spawns
//! cannot load a folder — `load_model` fails honestly there, because the
//! checkpoint-to-GGUF conversion lives in the reference app's forked
//! engine, not in stock llama.cpp. Only GGUF decision models run here,
//! served by stock llama.cpp's `/v1/systemone`. And the ported startup
//! timeout is exposed for the caller: the supervisor still enforces its
//! own 150s health deadline on a load (see `load_model` in
//! `supervisor.rs`).

use std::path::{Path, PathBuf};

use crate::supervisor::LoadRequest;

pub use vibe_local_decision::DECISION_MODELS_DIR;

/// A local decision model starts with the upstream allowance: 600s. The
/// reference app's `activateLocalDecisionModel` hardcodes it; the ported
/// `decision_startup_timeout_secs` answers the same 600 for an upstream
/// catalog model.
pub const LOCAL_STARTUP_TIMEOUT_SECS: u64 = 600;

/// Resolve a possibly data-folder-relative path the way the core does:
/// absolute stays absolute, relative is resolved against `data_dir`.
fn resolve(path: &str, data_dir: &Path) -> PathBuf {
    let p = Path::new(path);
    if p.is_absolute() {
        p.to_path_buf()
    } else {
        data_dir.join(p)
    }
}

/// Whether the catalog entry names the upstream engine: only an upstream
/// model gets its catalog context and the 600s startup timeout.
fn is_upstream(model: &serde_json::Value) -> bool {
    model.get("engine").and_then(|v| v.as_str()) == Some("llamacpp-upstream")
}

/// Build the load for a catalog decision model: the `-m` path and the
/// projector come from the ported core; the context is the model's own
/// only for an upstream model (0 otherwise — the core picks).
pub fn load_request(model: &serde_json::Value, data_dir: &Path) -> anyhow::Result<LoadRequest> {
    let path = vibe_local_decision::decision_model_path(model.clone())
        .map_err(|e| anyhow::anyhow!("decision model path: {e}"))?;
    let projector = vibe_local_decision::decision_projector_file(model.clone())
        .map_err(|e| anyhow::anyhow!("decision projector file: {e}"))?;
    let mmproj_path = match projector {
        None => None,
        Some(file) => {
            let id = model
                .get("id")
                .and_then(|v| v.as_str())
                .ok_or_else(|| anyhow::anyhow!("decision model has no string id"))?;
            let dir = vibe_local_decision::decision_model_dir(id.to_string())
                .map_err(|e| anyhow::anyhow!("decision model dir: {e}"))?;
            let name = file
                .get("path")
                .and_then(|v| v.as_str())
                .ok_or_else(|| anyhow::anyhow!("decision projector file has no path"))?;
            Some(resolve(&format!("{dir}/{name}"), data_dir))
        }
    };
    Ok(LoadRequest {
        path: resolve(&path, data_dir).to_string_lossy().into_owned(),
        backend: "cpu".to_string(),
        ngl: 0,
        ctx: if is_upstream(model) {
            model.get("context").and_then(|v| v.as_u64()).unwrap_or(0) as u32
        } else {
            0
        },
        draft_model_path: None,
        draft_ngl: None,
        draft_max: None,
        mmproj_path: mmproj_path.map(|p| p.to_string_lossy().into_owned()),
        embedding: false,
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
        pooling: None,
    })
}

/// Build the load for a local decision model the catalog does not name:
/// the path it names, context 0, no pooling. An empty projector path
/// means the model has none.
pub fn local_load_request(model_path: &str, mmproj_path: &str, data_dir: &Path) -> LoadRequest {
    LoadRequest {
        path: resolve(model_path, data_dir).to_string_lossy().into_owned(),
        backend: "cpu".to_string(),
        ngl: 0,
        ctx: 0,
        draft_model_path: None,
        draft_ngl: None,
        draft_max: None,
        mmproj_path: if mmproj_path.is_empty() {
            None
        } else {
            Some(
                resolve(mmproj_path, data_dir)
                    .to_string_lossy()
                    .into_owned(),
            )
        },
        embedding: false,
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
        pooling: None,
    }
}

/// The ported startup timeout for a catalog model: 600s for an upstream
/// model, 60s otherwise.
pub fn startup_timeout_secs(model: &serde_json::Value) -> anyhow::Result<u64> {
    vibe_local_decision::decision_startup_timeout_secs(model.clone())
        .map(|s| s as u64)
        .map_err(|e| anyhow::anyhow!("decision startup timeout: {e}"))
}

/// The ported readiness verdict for a catalog model against the installed
/// engine build tag (`version_backend`, e.g. `b11454/macos-arm64`):
/// `{"kind": "ready"}` or `{"kind": "needs_update", "required": ...}`.
/// Only an upstream model has a floor; any other engine reads ready.
/// `None` (unknown installed build) reads as ready — the ported floor
/// only bites when both sides are known.
pub fn readiness(
    model: &serde_json::Value,
    version_backend: Option<&str>,
) -> anyhow::Result<serde_json::Value> {
    vibe_local_decision::decision_engine_readiness(
        model.clone(),
        version_backend.map(str::to_string),
    )
    .map_err(|e| anyhow::anyhow!("decision readiness: {e}"))
}

/// Refuse a catalog model whose `min_engine` is newer than the installed
/// build. The error names the required build and the installed one, so
/// the caller can prompt for an engine update instead of a load that the
/// engine would reject.
pub fn check_readiness(
    model: &serde_json::Value,
    version_backend: Option<&str>,
) -> anyhow::Result<()> {
    let verdict = readiness(model, version_backend)?;
    if verdict["kind"].as_str() == Some("needs_update") {
        let required = verdict["required"].as_str().unwrap_or("?");
        anyhow::bail!(
            "decision model requires engine build {required}, installed build is {}",
            version_backend.unwrap_or("unknown")
        );
    }
    Ok(())
}

/// Whether the ported host-support table says this host can run decision
/// models on `engine` (`llamacpp` or `llamacpp-upstream`): the current
/// arch against the current OS. Note the table is the desktop reference
/// app's — Android reports OS `"other"` there and falls through to
/// unsupported (except for an unreported arch), because the original had
/// no Android host. Loads are NOT gated on this; it is exposed so the
/// caller can decide what to offer.
pub fn host_supported(engine: &str) -> bool {
    vibe_local_decision::is_decision_host_supported(
        Some(std::env::consts::ARCH.to_string()),
        Some(engine.to_string()),
        crate::current_host_os().to_string(),
    )
    .unwrap_or(false)
}

/// Classify a decision load failure, from the ported core: `"none"` for
/// a failure a second start cannot fix (not configured, checkpoint
/// incomplete, file missing, model not chat), `"install"` for an
/// unsupported engine whose probe was checked, `"retry"` for everything
/// else — including an unsupported engine whose probe never completed.
pub fn error_action(error: &serde_json::Value) -> anyhow::Result<String> {
    vibe_local_decision::decision_error_action(error.clone())
        .map_err(|e| anyhow::anyhow!("decision error action: {e}"))
}

/// Whether `model` is the model the engine currently has loaded: the
/// loaded path, made data-folder-relative, against the ported
/// `is_active_decision_model` comparison. A loaded path outside the data
/// folder is never the catalog model.
pub fn is_active(
    loaded_model_path: Option<&str>,
    model: &serde_json::Value,
    data_dir: &Path,
) -> bool {
    let Some(loaded) = loaded_model_path else {
        return false;
    };
    let Ok(relative) = Path::new(loaded).strip_prefix(data_dir) else {
        return false;
    };
    let config = Some(serde_json::json!({
        "model_path": relative.to_string_lossy(),
    }));
    vibe_local_decision::is_active_decision_model(config, model.clone()).unwrap_or(false)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn gguf_model() -> serde_json::Value {
        json!({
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
        })
    }

    fn checkpoint_model() -> serde_json::Value {
        json!({
            "id": "laya-multilingual",
            "engine": "llamacpp",
            "format": "checkpoint",
            "context": 1024,
            "min_engine": "b10269-1.7.0",
            "files": [
                {"path": "model.safetensors", "bytes": 900,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
                {"path": "rl_agent_config.json", "bytes": 100,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            ],
        })
    }

    #[test]
    fn catalog_gguf_model_resolves_to_load_request() {
        let data = Path::new("/data");
        let req = load_request(&gguf_model(), data).unwrap();
        assert_eq!(
            req.path,
            "/data/decision/models/clef-flash/Clef-Flash-Q4_K_M.gguf"
        );
        assert_eq!(
            req.mmproj_path.as_deref(),
            Some("/data/decision/models/clef-flash/mmproj-Clef-Flash-Q8_0.gguf")
        );
        assert_eq!(req.ctx, 8192, "an upstream model keeps its context");
        assert!(!req.embedding);
        assert_eq!(startup_timeout_secs(&gguf_model()).unwrap(), 600);
    }

    #[test]
    fn checkpoint_model_resolves_to_its_folder_with_zero_ctx() {
        let data = Path::new("/data");
        let req = load_request(&checkpoint_model(), data).unwrap();
        assert_eq!(req.path, "/data/decision/models/laya-multilingual");
        assert_eq!(req.mmproj_path, None);
        assert_eq!(req.ctx, 0, "a non-upstream model gets ctx 0");
        assert_eq!(startup_timeout_secs(&checkpoint_model()).unwrap(), 60);
    }

    #[test]
    fn readiness_floor_blocks_an_old_engine() {
        let model = gguf_model();
        // Oracle case from the port: min b11418 against have b11370.
        let verdict = readiness(&model, Some("b11370/win-cuda-12.4-x64")).unwrap();
        assert_eq!(verdict["kind"], "needs_update");
        assert_eq!(verdict["required"], "b11418");
        let err = check_readiness(&model, Some("b11370/win-cuda-12.4-x64")).unwrap_err();
        assert!(err.to_string().contains("b11418"), "{err}");
        assert!(
            err.to_string().contains("b11370/win-cuda-12.4-x64"),
            "{err}"
        );
        assert!(check_readiness(&model, Some("b11418")).is_ok());
        assert!(check_readiness(&model, None).is_ok());
        // A non-upstream model has no floor: ready whatever the build.
        assert!(check_readiness(&checkpoint_model(), Some("b1")).is_ok());
    }

    #[test]
    fn error_action_matches_the_oracle_cases() {
        // Checked unsupported engine: the probe ran, the engine is too old.
        let checked = json!({"code": "DECISION_ENGINE_UNSUPPORTED",
            "message": "No installed engine build can run the decision model.",
            "details": "b10269-1.6.0/macos-arm64: --decision is not in its -h output"});
        assert_eq!(error_action(&checked).unwrap(), "install");
        // Unchecked: the probe itself never completed.
        let unchecked = json!({"code": "DECISION_ENGINE_UNSUPPORTED",
            "message": "Install the bundled engine 1.7.0 or newer.",
            "details": "b10298-2.0.0/macos-arm64: probe failed: Timed out while probing llama.cpp backend capabilities."});
        assert_eq!(error_action(&unchecked).unwrap(), "retry");
        for code in [
            "MODEL_LOAD_TIMED_OUT",
            "MODEL_LOAD_FAILED",
            "DECISION_UNAVAILABLE",
        ] {
            assert_eq!(
                error_action(&json!({"code": code, "message": "x"})).unwrap(),
                "retry",
                "{code}"
            );
        }
        for code in [
            "DECISION_NOT_CONFIGURED",
            "MODEL_FILE_NOT_FOUND",
            "DECISION_CHECKPOINT_INCOMPLETE",
            "DECISION_MODEL_NOT_CHAT",
        ] {
            assert_eq!(
                error_action(&json!({"code": code, "message": "x"})).unwrap(),
                "none",
                "{code}"
            );
        }
    }

    #[test]
    fn local_model_uses_its_path_with_zero_ctx() {
        let data = Path::new("/data");
        let req = local_load_request("decision/models/custom/model.gguf", "", data);
        assert_eq!(req.path, "/data/decision/models/custom/model.gguf");
        assert_eq!(req.mmproj_path, None);
        assert_eq!(req.ctx, 0);
        assert!(!req.embedding);
        assert_eq!(LOCAL_STARTUP_TIMEOUT_SECS, 600);
    }

    #[test]
    fn host_support_agrees_with_the_ported_table_for_this_host() {
        for engine in ["llamacpp", "llamacpp-upstream"] {
            let want = vibe_local_decision::is_decision_host_supported(
                Some(std::env::consts::ARCH.to_string()),
                Some(engine.to_string()),
                crate::current_host_os().to_string(),
            )
            .unwrap();
            assert_eq!(host_supported(engine), want, "{engine}");
        }
        // This host is Linux x86_64 in the sandbox and CI: supported.
        #[cfg(all(target_os = "linux", target_arch = "x86_64"))]
        {
            assert!(host_supported("llamacpp"));
            assert!(host_supported("llamacpp-upstream"));
        }
    }

    #[test]
    fn is_active_matches_the_loaded_path() {
        let data = Path::new("/data");
        let model = gguf_model();
        assert!(is_active(
            Some("/data/decision/models/clef-flash/Clef-Flash-Q4_K_M.gguf"),
            &model,
            data
        ));
        assert!(!is_active(
            Some("/data/decision/models/clef-flash/other.gguf"),
            &model,
            data
        ));
        assert!(!is_active(None, &model, data));
        assert!(!is_active(
            Some("/elsewhere/Clef-Flash-Q4_K_M.gguf"),
            &model,
            data
        ));
    }

    #[test]
    fn models_dir_is_the_ported_value() {
        assert_eq!(DECISION_MODELS_DIR, "decision/models");
    }
}
