//! Embedding-model activation: resolve a catalog model — or a local model
//! the catalog does not name — to the `LoadRequest` the supervisor spawns.
//!
//! Every decision the reference app's `lib/embedding/` owned is taken from
//! the ported `vibe-local-embedding` sync core: the model path, the
//! projector path, the engine readiness floor and host support. The async
//! shell (download, filesystem checks, service calls) stays in the caller:
//! the caller hands this module a catalog model JSON it already holds and
//! the data folder the files live under.
//!
//! Activation rules, from the reference app's `lib/embedding/models.ts`
//! (`activateEmbeddingModel` / `activateLocalEmbeddingModel`):
//! * a catalog model points the core at its `-m` file and its projector
//!   (cleared — no mmproj here — for a text model, so a previous model's
//!   never leaks in), with the model's context, pooling and image budget,
//!   and `startup_timeout_secs` 300;
//! * a local model points the core at the paths its `model.yml` names,
//!   with `ctx_size` 0, empty pooling and image budget 0 — its own
//!   settings, of which there is no catalog entry.
//!
//! Two of those settings have no full home in this engine: `pooling` is
//! forwarded as llama-server `--pooling` (see `LoadRequest::pooling`);
//! `image_max_tokens` has no llama-server flag — it is a core-side
//! setting in the reference app — so it is not carried. The startup
//! timeout is exposed as [`STARTUP_TIMEOUT_SECS`] for the caller: the
//! supervisor still enforces its own 150s health deadline on a load (see
//! `load_model` in `supervisor.rs`), so a model that genuinely needs
//! longer to become healthy fails here regardless.

use std::path::{Path, PathBuf};

use crate::supervisor::LoadRequest;

pub use vibe_local_embedding::{
    EMBEDDING_MODELS_DIR, EMBEDDING_STARTUP_TIMEOUT_SECS as STARTUP_TIMEOUT_SECS,
};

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

/// The model's context window from its catalog entry (`model.context`),
/// or 0 when the entry names none — 0 lets the supervisor auto-size from
/// the GGUF estimates.
fn model_context(model: &serde_json::Value) -> u32 {
    model.get("context").and_then(|v| v.as_u64()).unwrap_or(0) as u32
}

/// The model's pooling from its catalog entry (`model.pooling`): the
/// reference app's type is `'' | 'mean' | 'cls' | 'last'`, where empty
/// means the model's own pooling. Anything else is a catalog error, not
/// a value to forward.
fn model_pooling(model: &serde_json::Value) -> anyhow::Result<Option<String>> {
    match model.get("pooling").and_then(|v| v.as_str()) {
        None | Some("") => Ok(None),
        Some(p @ ("mean" | "cls" | "last")) => Ok(Some(p.to_string())),
        Some(other) => anyhow::bail!("embedding model has unsupported pooling {other:?}"),
    }
}

/// Build the load for a catalog embedding model: the `-m` file and the
/// projector (or none) come from the ported core, the context and pooling
/// from the catalog entry, `embedding` is set so the server is spawned
/// with `--embedding`.
pub fn load_request(model: &serde_json::Value, data_dir: &Path) -> anyhow::Result<LoadRequest> {
    let path = vibe_local_embedding::embedding_model_path(model.clone())
        .map_err(|e| anyhow::anyhow!("embedding model path: {e}"))?;
    let projector = vibe_local_embedding::embedding_projector_path(model.clone())
        .map_err(|e| anyhow::anyhow!("embedding projector path: {e}"))?;
    Ok(LoadRequest {
        path: resolve(&path, data_dir).to_string_lossy().into_owned(),
        backend: "cpu".to_string(),
        ngl: 0,
        ctx: model_context(model),
        draft_model_path: None,
        draft_ngl: None,
        draft_max: None,
        mmproj_path: if projector.is_empty() {
            None
        } else {
            Some(resolve(&projector, data_dir).to_string_lossy().into_owned())
        },
        embedding: true,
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
        pooling: model_pooling(model)?,
    })
}

/// Build the load for a local embedding model the catalog does not name:
/// the paths its `model.yml` names, context 0 and empty pooling — its own
/// settings, of which there is no catalog entry. An empty projector path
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
        embedding: true,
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

/// The ported readiness verdict for a catalog model against the installed
/// engine build tag (`version_backend`, e.g. `b11454/macos-arm64`):
/// `{"kind": "ready"}` or `{"kind": "needs_update", "required": ...}`.
/// `None` (unknown installed build) reads as ready — the ported floor
/// only bites when both sides are known.
pub fn readiness(
    model: &serde_json::Value,
    version_backend: Option<&str>,
) -> anyhow::Result<serde_json::Value> {
    vibe_local_embedding::embedding_engine_readiness(
        model.clone(),
        version_backend.map(str::to_string),
    )
    .map_err(|e| anyhow::anyhow!("embedding readiness: {e}"))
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
            "embedding model requires engine build {required}, installed build is {}",
            version_backend.unwrap_or("unknown")
        );
    }
    Ok(())
}

/// Whether the ported host-support table says this host can run embedding
/// models: the current arch against the current OS. Note the table is the
/// desktop reference app's — Android reports OS `"other"` there and falls
/// through to unsupported (except for an unreported arch), because the
/// original had no Android host. Loads are NOT gated on this; it is
/// exposed so the caller can decide what to offer.
pub fn host_supported() -> bool {
    vibe_local_embedding::is_embedding_host_supported(
        Some(std::env::consts::ARCH.to_string()),
        crate::current_host_os().to_string(),
    )
    .unwrap_or(false)
}

/// Whether `model` is the model the engine currently has loaded: the
/// loaded path, made data-folder-relative, against the ported
/// `is_active_embedding_model` comparison. A loaded path outside the
/// data folder is never the catalog model.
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
    vibe_local_embedding::is_active_embedding_model(config, model.clone()).unwrap_or(false)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn text_model() -> serde_json::Value {
        json!({
            "id": "bge-m3",
            "context": 8192,
            "pooling": "last",
            "min_engine": "b11454",
            "engine": "llamacpp-upstream",
            "format": "gguf",
            "files": [
                {"path": "bge-m3-q8_0.gguf", "role": "model", "bytes": 600,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            ],
        })
    }

    fn multimodal_model() -> serde_json::Value {
        json!({
            "id": "embeddinggemma-2",
            "context": 4096,
            "pooling": "mean",
            "image_max_tokens": 280,
            "min_engine": "b11454",
            "engine": "llamacpp-upstream",
            "format": "gguf",
            "files": [
                {"path": "embeddinggemma-2-Q8_0.gguf", "role": "model", "bytes": 300,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
                {"path": "mmproj-Q8_0.gguf", "role": "mmproj", "bytes": 500,
                 "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            ],
        })
    }

    #[test]
    fn catalog_text_model_resolves_to_embedding_load() {
        let data = Path::new("/data");
        let req = load_request(&text_model(), data).unwrap();
        assert_eq!(req.path, "/data/embedding/models/bge-m3/bge-m3-q8_0.gguf");
        assert_eq!(req.mmproj_path, None);
        assert_eq!(req.ctx, 8192);
        assert_eq!(req.pooling.as_deref(), Some("last"));
        assert!(req.embedding);
    }

    #[test]
    fn catalog_multimodal_model_carries_its_projector() {
        let data = Path::new("/data");
        let req = load_request(&multimodal_model(), data).unwrap();
        assert_eq!(
            req.path,
            "/data/embedding/models/embeddinggemma-2/embeddinggemma-2-Q8_0.gguf"
        );
        assert_eq!(
            req.mmproj_path.as_deref(),
            Some("/data/embedding/models/embeddinggemma-2/mmproj-Q8_0.gguf")
        );
        assert_eq!(req.ctx, 4096);
        assert_eq!(req.pooling.as_deref(), Some("mean"));
        assert!(req.embedding);
    }

    #[test]
    fn unknown_pooling_is_rejected_not_forwarded() {
        let mut model = text_model();
        model["pooling"] = json!("rank");
        let err = load_request(&model, Path::new("/data")).unwrap_err();
        assert!(err.to_string().contains("unsupported pooling"), "{err}");
        let mut model = text_model();
        model["pooling"] = json!("");
        let req = load_request(&model, Path::new("/data")).unwrap();
        assert_eq!(req.pooling, None, "empty pooling is the model's own");
    }

    #[test]
    fn local_model_uses_own_paths_and_zero_ctx() {
        let data = Path::new("/data");
        let req = local_load_request(
            "llamacpp/models/x/model.gguf",
            "llamacpp/models/x/mmproj.gguf",
            data,
        );
        assert_eq!(req.path, "/data/llamacpp/models/x/model.gguf");
        assert_eq!(
            req.mmproj_path.as_deref(),
            Some("/data/llamacpp/models/x/mmproj.gguf")
        );
        assert_eq!(req.ctx, 0);
        assert_eq!(req.pooling, None);
        assert!(req.embedding);
        // An absolute path passes through; an empty projector means none.
        let req = local_load_request("/abs/model.gguf", "", data);
        assert_eq!(req.path, "/abs/model.gguf");
        assert_eq!(req.mmproj_path, None);
    }

    #[test]
    fn readiness_floor_blocks_an_old_engine() {
        let model = text_model();
        // Oracle case from the port: min b11454 against have b11443.
        let verdict = readiness(&model, Some("b11443/macos-arm64")).unwrap();
        assert_eq!(verdict["kind"], "needs_update");
        assert_eq!(verdict["required"], "b11454");
        let err = check_readiness(&model, Some("b11443/macos-arm64")).unwrap_err();
        assert!(err.to_string().contains("b11454"), "{err}");
        assert!(err.to_string().contains("b11443/macos-arm64"), "{err}");
        // A matching build, an unknown build and no floor all read ready.
        assert!(check_readiness(&model, Some("b11454")).is_ok());
        assert!(check_readiness(&model, None).is_ok());
        let mut no_floor = text_model();
        no_floor.as_object_mut().unwrap().remove("min_engine");
        assert!(check_readiness(&no_floor, Some("b11443")).is_ok());
    }

    #[test]
    fn host_support_agrees_with_the_ported_table_for_this_host() {
        let want = vibe_local_embedding::is_embedding_host_supported(
            Some(std::env::consts::ARCH.to_string()),
            crate::current_host_os().to_string(),
        )
        .unwrap();
        assert_eq!(host_supported(), want);
        // This host is Linux x86_64 in the sandbox and CI: supported.
        #[cfg(all(target_os = "linux", target_arch = "x86_64"))]
        assert!(host_supported());
    }

    #[test]
    fn is_active_matches_the_loaded_path() {
        let data = Path::new("/data");
        let model = text_model();
        assert!(is_active(
            Some("/data/embedding/models/bge-m3/bge-m3-q8_0.gguf"),
            &model,
            data
        ));
        assert!(!is_active(
            Some("/data/embedding/models/bge-m3/other.gguf"),
            &model,
            data
        ));
        assert!(!is_active(None, &model, data));
        // A loaded path outside the data folder is never the catalog model.
        assert!(!is_active(
            Some("/elsewhere/bge-m3-q8_0.gguf"),
            &model,
            data
        ));
    }

    #[test]
    fn startup_timeout_and_models_dir_are_the_ported_values() {
        assert_eq!(STARTUP_TIMEOUT_SECS, 300);
        assert_eq!(EMBEDDING_MODELS_DIR, "embedding/models");
    }
}
