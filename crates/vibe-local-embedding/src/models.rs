//! The Rust port of `models-sync.ts`.
//!
//! Gated by rust-anything as Wave G (see `lib.rs` for the numbers).
//! Port notes (behaviour kept as-is):
//! - The model arguments arrive as `Value`, because the bridge
//!   cannot see the registry types. Property reads reproduce the original's
//!   `TypeError`s: reading a property of `null` throws
//!   `Cannot read properties of null (reading '<key>')`, reading one of
//!   `undefined` throws the `undefined` variant, and `model.files` missing
//!   (or not an array) makes `.find` throw — `undefined`'s variant when the
//!   list itself is missing, `model.files.find is not a function` when a
//!   present non-array value has no `find`. `record` compares error classes
//!   only, but the messages are matched too.
//! - `embeddingModelFile`'s `?? model.files[0]!` fallback is kept: a model
//!   with no `role: 'model'` file serves its first file, and a model with no
//!   files at all makes `embeddingModelPath` throw reading `'path'` of
//!   `undefined`. The extraction annotates the return `| undefined` because
//!   the original's `!` lies there (39 recorded cases return it).
//! - `sanitizeTaskId` replaces per UTF-16 code unit, as the JS regex does:
//!   one astral character (an emoji) becomes `"__"`, not `"_"`.
//! - `isActiveLocalEmbeddingModel` compares with JS `===`: a missing
//!   `model_path` on both sides is `undefined === undefined`, i.e. `true`
//!   — including for a non-object model or a `null` config.

use crate::js;
use serde_json::Value;

/// The model's folder; relative, the core resolves it against the data folder.
pub const EMBEDDING_MODELS_DIR: &str = "embedding/models";

/// How long a start may take: the weights are mapped and, with a projector, its encoders warmed.
pub const EMBEDDING_STARTUP_TIMEOUT_SECS: u32 = 300;

const E_NULL_FILES: &str = "TypeError: Cannot read properties of null (reading 'files')";
const E_UNDEF_FIND: &str = "TypeError: Cannot read properties of undefined (reading 'find')";
const E_NULL_FIND: &str = "TypeError: Cannot read properties of null (reading 'find')";
const E_FIND_NOT_FN: &str = "TypeError: model.files.find is not a function";

/// Read a property the way JS does: `undefined` for a missing key, for a
/// non-object base, and for the `{"$undefined": true}` wire marker.
fn prop<'a>(value: &'a Value, key: &str) -> Option<&'a Value> {
    let found = value.as_object()?.get(key)?;
    if js::is_undefined(found) {
        None
    } else {
        Some(found)
    }
}

/// JS `${value}` template coercion of a possibly-missing value: `undefined`
/// for a missing one, `null` for `null`, JS number printing for numbers
/// (plain or `$num`-marked), the string itself for strings (plain or
/// `$utf16`-marked), `[object Object]` for objects and arrays.
fn js_template(value: Option<&Value>) -> String {
    let Some(v) = value else {
        return "undefined".to_string();
    };
    if js::is_undefined(v) {
        return "undefined".to_string();
    }
    if let Some(n) = js::as_number(v) {
        return js::number_to_string(n);
    }
    if let Some(units) = js::string_units(v) {
        return String::from_utf16_lossy(&units);
    }
    match v {
        Value::Null => "null".to_string(),
        Value::Bool(b) => b.to_string(),
        _ => "[object Object]".to_string(),
    }
}

/// JS `===` on two possibly-missing values. `NaN` is never equal to itself;
/// `-0` equals `0`, as in JS. Numbers and strings compare by value (plain
/// or `$num` / `$utf16`-marked); two distinct objects are never `===`.
fn js_strict_equal(a: Option<&Value>, b: Option<&Value>) -> bool {
    match (a, b) {
        (None, None) => true,
        (Some(x), Some(y)) => {
            if let (Some(p), Some(q)) = (js::as_number(x), js::as_number(y)) {
                return p == q;
            }
            if let (Some(p), Some(q)) = (js::string_units(x), js::string_units(y)) {
                return p == q;
            }
            matches!((x, y), (Value::Null, Value::Null))
                || matches!((x, y), (Value::Bool(p), Value::Bool(q)) if p == q)
        }
        _ => false,
    }
}

/// `model.files`, throwing exactly as `model.files.find(...)` does when the
/// list is not there.
fn model_files(model: &Value) -> Result<&Vec<Value>, String> {
    let files = match model {
        Value::Null => return Err(E_NULL_FILES.to_string()),
        _ => prop(model, "files"),
    };
    match files {
        None => Err(E_UNDEF_FIND.to_string()),
        Some(Value::Null) => Err(E_NULL_FIND.to_string()),
        Some(Value::Array(items)) => Ok(items),
        Some(_) => Err(E_FIND_NOT_FN.to_string()),
    }
}

/// The first file whose `role` is `role`, if any.
fn find_by_role<'a>(files: &'a [Value], role: &str) -> Option<&'a Value> {
    files
        .iter()
        .find(|f| prop(f, "role").is_some_and(|r| r.as_str() == Some(role)))
}

fn model_file_of(model: &Value) -> Result<Value, String> {
    let files = model_files(model)?;
    match find_by_role(files, "model") {
        Some(found) if !found.is_null() => Ok(found.clone()),
        _ => Ok(files.first().cloned().unwrap_or_else(js::undefined)),
    }
}

/// Read `key` of `value`, throwing the property-read `TypeError` for a
/// `null` or `undefined` base — the message names `key`.
fn read_prop<'a>(value: &'a Value, key: &str) -> Result<Option<&'a Value>, String> {
    match value {
        Value::Null => Err(format!(
            "TypeError: Cannot read properties of null (reading '{key}')"
        )),
        v if js::is_undefined(v) => Err(format!(
            "TypeError: Cannot read properties of undefined (reading '{key}')"
        )),
        _ => Ok(prop(value, key)),
    }
}

fn model_dir(model: &Value) -> Result<String, String> {
    let id = js_template(read_prop(model, "id")?);
    Ok(format!("{EMBEDDING_MODELS_DIR}/{id}"))
}

fn model_path_of(model: &Value) -> Result<String, String> {
    // `${embeddingModelDir(model.id)}/${...}`: the id read throws first on null.
    let dir = model_dir(model)?;
    let file = model_file_of(model)?;
    Ok(format!("{dir}/{}", js_template(read_prop(&file, "path")?)))
}

/// `config?.model_path`: `undefined` for a `null` config, a non-object
/// config, or a missing key.
fn config_model_path(config: &Option<Value>) -> Option<&Value> {
    config.as_ref().and_then(|c| prop(c, "model_path"))
}

/// Port of `embeddingModelDir` (`models-sync.ts:33`).
pub fn embedding_model_dir(id: String) -> Result<String, String> {
    Ok(format!("{EMBEDDING_MODELS_DIR}/{id}"))
}

/// Port of `embeddingModelFile` (`models-sync.ts:52`).
pub fn embedding_model_file(model: Value) -> Result<Option<Value>, String> {
    let file = model_file_of(&model)?;
    if js::is_undefined(&file) {
        Ok(None)
    } else {
        Ok(Some(file))
    }
}

/// Port of `embeddingProjectorFile` (`models-sync.ts:58`).
pub fn embedding_projector_file(model: Value) -> Result<Option<Value>, String> {
    Ok(find_by_role(model_files(&model)?, "mmproj").cloned())
}

/// Port of `embeddingModelPath` (`models-sync.ts:64`).
pub fn embedding_model_path(model: Value) -> Result<String, String> {
    model_path_of(&model)
}

/// Port of `embeddingProjectorPath` (`models-sync.ts:68`).
pub fn embedding_projector_path(model: Value) -> Result<String, String> {
    match find_by_role(model_files(&model)?, "mmproj").cloned() {
        None => Ok(String::new()),
        Some(file) => {
            let dir = model_dir(&model)?;
            Ok(format!("{dir}/{}", js_template(read_prop(&file, "path")?)))
        }
    }
}

/// Replace every UTF-16 code unit outside `[A-Za-z0-9_-]` with `_`, as the
/// JS regex `/[^A-Za-z0-9_-]/g` does. The output is ASCII by construction.
fn sanitize(value: &str) -> String {
    let keep = |u: u16| matches!(u, 0x30..=0x39 | 0x41..=0x5A | 0x61..=0x7A | 0x5F | 0x2D);
    value
        .encode_utf16()
        .map(|u| if keep(u) { u as u8 as char } else { '_' })
        .collect()
}

/// Port of `sanitizeTaskId` (`models-sync.ts:78`).
pub fn sanitize_task_id(value: String) -> Result<String, String> {
    Ok(sanitize(&value))
}

/// Port of `embeddingDownloadTaskId` (`models-sync.ts:83`).
pub fn embedding_download_task_id(id: String) -> Result<String, String> {
    Ok(sanitize(&format!("embedding-{id}")))
}

/// Port of `isEmbeddingDownloadTaskId` (`models-sync.ts:86`).
pub fn is_embedding_download_task_id(task_id: String) -> Result<bool, String> {
    Ok(task_id.starts_with("embedding-"))
}

/// Port of `isActiveEmbeddingModel` (`models-sync.ts:94`).
pub fn is_active_embedding_model(config: Option<Value>, model: Value) -> Result<bool, String> {
    let path = model_path_of(&model)?;
    Ok(js_strict_equal(
        config_model_path(&config),
        Some(&Value::String(path)),
    ))
}

/// Port of `isActiveLocalEmbeddingModel` (`models-sync.ts:111`).
pub fn is_active_local_embedding_model(
    config: Option<Value>,
    model: Value,
) -> Result<bool, String> {
    let rhs = read_prop(&model, "model_path")?;
    Ok(js_strict_equal(config_model_path(&config), rhs))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    const HASH: &str = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    const E_UNDEF_PATH: &str = "TypeError: Cannot read properties of undefined (reading 'path')";

    fn file(path: &str, role: &str) -> Value {
        json!({"path": path, "role": role, "bytes": 600, "sha256": HASH})
    }

    fn text_model() -> Value {
        json!({"id": "bge-m3", "files": [file("bge-m3-q8_0.gguf", "model")]})
    }

    fn multi_model() -> Value {
        json!({"id": "embeddinggemma-2", "files": [
            file("embeddinggemma-2-Q8_0.gguf", "model"),
            file("mmproj-Q8_0.gguf", "mmproj"),
        ]})
    }

    #[test]
    fn paths_ids_and_task_ids() {
        let dir = embedding_model_dir("bge-m3".into()).unwrap();
        assert_eq!(dir, "embedding/models/bge-m3");
        let path = embedding_model_path(text_model()).unwrap();
        assert_eq!(path, "embedding/models/bge-m3/bge-m3-q8_0.gguf");
        assert_eq!(embedding_projector_path(text_model()).unwrap(), "");
        let path = embedding_projector_path(multi_model()).unwrap();
        assert_eq!(path, "embedding/models/embeddinggemma-2/mmproj-Q8_0.gguf");
        let id = embedding_download_task_id("nomic-embed-text-v1.5".into()).unwrap();
        assert_eq!(id, "embedding-nomic-embed-text-v1_5");
        assert!(is_embedding_download_task_id("embedding-bge-m3".into()).unwrap());
        assert!(!is_embedding_download_task_id("decision-laya".into()).unwrap());
        // `sanitizeTaskId` replaces per UTF-16 code unit: one emoji is "__".
        assert_eq!(
            sanitize_task_id("a\u{1F600}b\u{1F600}c".into()).unwrap(),
            "a__b__c"
        );
        assert_eq!(sanitize_task_id("a b/c:d".into()).unwrap(), "a_b_c_d");
    }

    #[test]
    fn model_file_falls_back_to_the_first_file() {
        let only = json!({"id": "only-mmproj", "files": [file("mmproj-Q8_0.gguf", "mmproj")]});
        let found = embedding_model_file(only.clone()).unwrap();
        assert_eq!(found, Some(file("mmproj-Q8_0.gguf", "mmproj")));
        let path = embedding_model_path(only).unwrap();
        assert_eq!(path, "embedding/models/only-mmproj/mmproj-Q8_0.gguf");
        let found = embedding_model_file(json!({"id": "empty", "files": []})).unwrap();
        assert_eq!(found, None);
        let err = embedding_model_path(json!({"id": "empty", "files": []})).unwrap_err();
        assert!(err.starts_with(E_UNDEF_PATH));
    }

    #[test]
    fn active_model_checks() {
        let config = Some(json!({"model_path": "embedding/models/bge-m3/bge-m3-q8_0.gguf"}));
        assert!(is_active_embedding_model(config, text_model()).unwrap());
        let other = Some(json!({"model_path": "embedding/models/bge-m3"}));
        assert!(!is_active_embedding_model(other, text_model()).unwrap());
        assert!(!is_active_embedding_model(None, text_model()).unwrap());
        // `undefined === undefined`: a null config and a non-object model
        // count as the same (absent) path.
        assert!(is_active_local_embedding_model(None, json!(0)).unwrap());
        assert!(is_active_local_embedding_model(None, json!("x")).unwrap());
        let mini = json!({"id": "mini", "model_path": "/Users/me/models/x.gguf"});
        let config = Some(json!({"model_path": "/Users/me/models/x.gguf"}));
        assert!(is_active_local_embedding_model(config, mini.clone()).unwrap());
        let config = Some(json!({"model_path": "other.gguf"}));
        assert!(!is_active_local_embedding_model(config, mini).unwrap());
        let err = embedding_model_file(Value::Null).unwrap_err();
        assert!(err.starts_with(E_NULL_FILES));
    }
}
