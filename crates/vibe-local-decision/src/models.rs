//! The Rust port of `models-sync.ts`.
//!
//! Gated by rust-anything as Wave H (see the crate `lib.rs` for the numbers).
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
//! - `decisionModelFile` / `decisionProjectorFile` return `undefined` for a
//!   checkpoint model and for a GGUF with no file of that role — there is no
//!   `files[0]` fallback here (unlike the embedding unit's `!` lie).
//! - `sanitizeTaskId` replaces per UTF-16 code unit, as the JS regex does:
//!   one astral character (an emoji) becomes `"__"`, not `"_"`.
//! - `isFirstShardOrWhole`'s `/-(\d+)-of-\d+\.gguf$/i` uses ASCII-only
//!   `\d` (JS without `u`) with case-insensitive `of`/`gguf`: the port
//!   parses it by hand, no regex crate.
//! - `isActiveDecisionModel` / `isActiveLocalDecisionModel` compare with JS
//!   `===`: a missing `model_path` on both sides is `undefined ===
//!   undefined`, i.e. `true` — including for a non-object model or a `null`
//!   config.
//! - `DECISION_MODELS_DIR` is a const export: the bridge records no cases
//!   for consts, so its value is pinned by the unit tests below instead.

use crate::js;
use serde_json::Value;

/// The model's folder; relative, the core resolves it against the data folder.
pub const DECISION_MODELS_DIR: &str = "decision/models";

const NULL_FIND_MSG: &str = "TypeError: Cannot read properties of null (reading 'find')";

/// Read a property the way JS does: `undefined` for a missing key, for a
/// non-object base, and for the `{"$undefined": true}` wire marker.
fn prop<'a>(value: &'a Value, key: &str) -> Option<&'a Value> {
    let found = value.as_object().and_then(|o| o.get(key));
    found.filter(|v| !js::is_undefined(v))
}

/// Read `key` of `value`, throwing the property-read `TypeError` for a
/// `null` or `undefined` base — the message names `key`.
fn read_prop<'a>(value: &'a Value, key: &str) -> Result<Option<&'a Value>, String> {
    let base = match value {
        Value::Null => "null",
        v if js::is_undefined(v) => "undefined",
        _ => return Ok(prop(value, key)),
    };
    Err(format!(
        "TypeError: Cannot read properties of {base} (reading '{key}')"
    ))
}

/// JS `${value}` template coercion of a possibly-missing value: `undefined`
/// for a missing one, `null` for `null`, JS number printing for numbers
/// (plain or `$num`-marked), the string itself for strings (plain or
/// `$utf16`-marked), `[object Object]` for objects and arrays.
fn js_template(value: Option<&Value>) -> String {
    let Some(v) = value else {
        return "undefined".into();
    };
    if let Some(n) = js::as_number(v) {
        return js::number_to_string(n);
    } else if let Some(units) = js::string_units(v) {
        return String::from_utf16_lossy(&units);
    };
    if let Value::Array(items) = v {
        // JS `Array.prototype.toString`: join(",") with each element
        // coerced by ToString; `null`/`undefined` elements become `""`.
        return items
            .iter()
            .map(|item| match item {
                item if js::is_undefined(item) || item.is_null() => String::new(),
                item => js_template(Some(item)),
            })
            .collect::<Vec<_>>()
            .join(",");
    }
    match v {
        v if js::is_undefined(v) => "undefined".to_string(),
        Value::Null => "null".to_string(),
        Value::Bool(b) => b.to_string(),
        _ => "[object Object]".to_string(),
    }
}

/// JS `===` on two present values. `NaN` is never equal to itself; `-0`
/// equals `0`, as in JS. Numbers and strings compare by value (plain or
/// `$num` / `$utf16`-marked); two distinct objects are never `===`.
fn js_scalar_eq(x: &Value, y: &Value) -> bool {
    // `NaN` never equals itself; `-0` equals `0`; two distinct objects are
    // never `===` (the tail only matches Null/Bool pairs by value).
    if let (Some(p), Some(q)) = (js::as_number(x), js::as_number(y)) {
        return p == q;
    }
    if let (Some(p), Some(q)) = (js::string_units(x), js::string_units(y)) {
        return p == q;
    }
    let (xb, yb) = (x.as_bool(), y.as_bool());
    matches!((x, y), (Value::Null, Value::Null)) || xb == yb && x.is_boolean()
}

/// JS `===` on two possibly-missing values.
fn js_strict_equal(a: Option<&Value>, b: Option<&Value>) -> bool {
    match (a, b) {
        (None, None) => true,
        (Some(x), Some(y)) => js_scalar_eq(x, y),
        _ => false,
    }
}

/// `model.files`, throwing exactly as `model.files.find(...)` does when the
/// list is not there. The model is never `null` here: the `format` read in
/// `model_file_by_role` precedes it and throws first.
fn model_files(model: &Value) -> Result<&Vec<Value>, String> {
    match prop(model, "files") {
        None => Err("TypeError: Cannot read properties of undefined (reading 'find')".into()),
        Some(Value::Null) => Err(NULL_FIND_MSG.into()),
        Some(Value::Array(items)) => Ok(items),
        Some(_) => Err("TypeError: model.files.find is not a function".into()),
    }
}

/// The first file whose `role` is `role`, if any.
fn find_by_role<'a>(files: &'a [Value], role: &str) -> Option<&'a Value> {
    let is_role = |&f: &&Value| prop(f, "role").is_some_and(|r| r.as_str() == Some(role));
    files.iter().find(is_role)
}

/// The model's `-m` file (`role == "model"`), or its projector
/// (`role == "mmproj"`), if it is a GGUF model with one.
fn model_file_by_role(model: &Value, role: &str) -> Result<Option<Value>, String> {
    let format = read_prop(model, "format")?;
    let kind = format.and_then(|f| f.as_str());
    let Some("gguf") = kind else { return Ok(None) };
    Ok(find_by_role(model_files(model)?, role).cloned())
}

fn model_dir(model: &Value) -> Result<String, String> {
    let id = js_template(read_prop(model, "id")?);
    Ok(format!("{DECISION_MODELS_DIR}/{id}"))
}

fn model_path_of(model: &Value) -> Result<String, String> {
    // `decisionModelFile(model)` runs first: the 'format'/'find' throw
    // precedes the id read.
    let file = model_file_by_role(model, "model")?;
    let dir = model_dir(model)?;
    let Some(f) = file else { return Ok(dir) };
    let name = js_template(read_prop(&f, "path")?);
    Ok(format!("{dir}/{name}"))
}

/// `config?.model_path`: `undefined` for a `null` config, a non-object
/// config, or a missing key.
fn config_model_path(config: &Option<Value>) -> Option<&Value> {
    config.as_ref().and_then(|c| prop(c, "model_path"))
}

/// Port of `decisionModelDir` (`models-sync.ts:71`).
pub fn decision_model_dir(id: String) -> Result<String, String> {
    Ok(format!("{DECISION_MODELS_DIR}/{id}"))
}

/// Port of `decisionModelFile` (`models-sync.ts:75`).
pub fn decision_model_file(model: Value) -> Result<Option<Value>, String> {
    model_file_by_role(&model, "model")
}

/// Port of `decisionProjectorFile` (`models-sync.ts:83`).
pub fn decision_projector_file(model: Value) -> Result<Option<Value>, String> {
    model_file_by_role(&model, "mmproj")
}

/// Port of `decisionModelPath` (`models-sync.ts:91`).
pub fn decision_model_path(model: Value) -> Result<String, String> {
    model_path_of(&model)
}

/// Port of `decisionStartupTimeoutSecs` (`models-sync.ts:102`).
pub fn decision_startup_timeout_secs(model: Value) -> Result<f64, String> {
    let engine = read_prop(&model, "engine")?;
    match engine.and_then(|e| e.as_str()) {
        Some("llamacpp-upstream") => Ok(600.0),
        _ => Ok(60.0),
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

/// Port of `sanitizeTaskId` (`models-sync.ts:114`).
pub fn sanitize_task_id(value: String) -> Result<String, String> {
    Ok(sanitize(&value))
}

/// Port of `decisionDownloadTaskId` (`models-sync.ts:119`).
pub fn decision_download_task_id(id: String) -> Result<String, String> {
    Ok(sanitize(&format!("decision-{id}")))
}

/// Port of `isDecisionDownloadTaskId` (`models-sync.ts:122`).
pub fn is_decision_download_task_id(task_id: String) -> Result<bool, String> {
    Ok(task_id.starts_with("decision-"))
}

/// Port of `isActiveDecisionModel` (`models-sync.ts:126`).
pub fn is_active_decision_model(config: Option<Value>, model: Value) -> Result<bool, String> {
    let path = model_path_of(&model)?;
    let active = js_strict_equal(config_model_path(&config), Some(&Value::String(path)));
    Ok(active)
}

/// Port of `localDecisionKey` (`models-sync.ts:151`).
pub fn local_decision_key(source: Value, id: String) -> Result<String, String> {
    Ok(format!("{}:{id}", js_template(Some(&source))))
}

/// Port of `baseName` (`models-sync.ts:157`).
pub fn base_name(path: String) -> Result<String, String> {
    let last = path.rsplit(['/', '\\']).find(|s| !s.is_empty());
    Ok(last.unwrap_or(path.as_str()).to_string())
}

/// `/-(\d+)-of-\d+\.gguf$/i`: ASCII-only `\d` (JS without `u`), `of` and
/// `gguf` case-insensitive; the captured shard number must be exactly 1.
/// Parsed by hand, no regex crate.
fn is_first_shard(file: &str) -> bool {
    // ASCII-lowering is length-preserving; the pattern only names ASCII.
    let lower = file.to_ascii_lowercase();
    let stem = lower.strip_suffix(".gguf").unwrap_or("");
    let rev = stem.chars().rev();
    let count_len = rev.take_while(|c| c.is_ascii_digit()).count();
    let tail = &stem[..stem.len() - count_len];
    let before_count = tail.strip_suffix("-of-").unwrap_or("");
    let rev_num = before_count.chars().rev();
    let num_len = rev_num.take_while(|c| c.is_ascii_digit()).count();
    let head = &before_count[..before_count.len() - num_len];
    let digits = &before_count[before_count.len() - num_len..];
    // No shard pattern, or the shard number is exactly 1 (`Number("00001") === 1`).
    let first = digits.trim_start_matches('0') == "1";
    count_len == 0 || num_len == 0 || !head.ends_with('-') || first
}

/// Port of `isFirstShardOrWhole` (`models-sync.ts:161`).
pub fn is_first_shard_or_whole(file: String) -> Result<bool, String> {
    Ok(is_first_shard(&file))
}

/// Port of `isActiveLocalDecisionModel` (`models-sync.ts:166`).
pub fn is_active_local_decision_model(config: Option<Value>, model: Value) -> Result<bool, String> {
    let rhs = read_prop(&model, "model_path")?;
    Ok(js_strict_equal(config_model_path(&config), rhs))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    const HASH: &str = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    fn ok<T>(v: Result<T, String>) -> T {
        v.unwrap()
    }

    fn file(path: &str, role: &str) -> Value {
        json!({"path": path, "role": role, "bytes": 600, "sha256": HASH})
    }

    // Files unread for a checkpoint model: dir/timeout/file all branch on `format`.
    fn checkpoint_model() -> Value {
        json!({"id": "laya-multilingual", "engine": "llamacpp", "format": "checkpoint", "files": []})
    }

    fn gguf_model() -> Value {
        json!({"id": "clef-flash", "engine": "llamacpp-upstream", "format": "gguf", "files": [
            file("Clef-Flash-Q4_K_M.gguf", "model"),
            file("mmproj-Clef-Flash-Q8_0.gguf", "mmproj"),
        ]})
    }

    #[test]
    fn paths_ids_and_task_ids() {
        assert_eq!(DECISION_MODELS_DIR, "decision/models");
        let ckpt = checkpoint_model();
        let gguf = gguf_model();
        let d = ok(decision_model_dir("laya".into()));
        assert_eq!(d, "decision/models/laya");
        let p = ok(decision_model_path(ckpt.clone()));
        assert_eq!(p, "decision/models/laya-multilingual");
        let q = ok(decision_model_path(gguf.clone()));
        assert_eq!(q, "decision/models/clef-flash/Clef-Flash-Q4_K_M.gguf");
        let t = ok(decision_startup_timeout_secs(ckpt.clone()));
        assert_eq!(t, 60.0);
        let u = ok(decision_startup_timeout_secs(gguf.clone()));
        assert_eq!(u, 600.0);
        let k = ok(decision_download_task_id("laya.v2".into()));
        assert_eq!(k, "decision-laya_v2");
        assert!(ok(is_decision_download_task_id("decision-laya".into())));
        assert!(!ok(is_decision_download_task_id("llamacpp-b100".into())));
        // `sanitizeTaskId` replaces per UTF-16 code unit: one emoji is "__".
        let s = ok(sanitize_task_id("a\u{1F600}b\u{1F600}c".into()));
        assert_eq!(s, "a__b__c");
        let f = ok(decision_model_file(gguf.clone()));
        assert_eq!(f, Some(file("Clef-Flash-Q4_K_M.gguf", "model")));
        let n = ok(decision_model_file(ckpt.clone()));
        assert_eq!(n, None);
        let j = ok(decision_projector_file(gguf));
        assert_eq!(j, Some(file("mmproj-Clef-Flash-Q8_0.gguf", "mmproj")));
        let m = ok(decision_projector_file(ckpt));
        assert_eq!(m, None);
        let e = "TypeError: Cannot read properties of null (reading 'format')";
        assert_eq!(decision_model_path(Value::Null).unwrap_err(), e);
    }

    #[test]
    fn active_model_checks() {
        fn active(config: Option<Value>, model: Value) -> bool {
            is_active_decision_model(config, model).unwrap()
        }
        let ckpt = checkpoint_model();
        let gguf = gguf_model();
        let laya = json!({"model_path": "decision/models/laya-multilingual"});
        let gpath = json!({"model_path": "decision/models/clef-flash/Clef-Flash-Q4_K_M.gguf"});
        let fpath = json!({"model_path": "decision/models/clef-flash"});
        assert!(active(Some(laya), ckpt.clone()));
        assert!(!active(Some(json!({"model_path": ""})), ckpt.clone()));
        assert!(!active(None, ckpt));
        // A GGUF model is active by its file, not its folder.
        assert!(active(Some(gpath), gguf.clone()));
        assert!(!active(Some(fpath), gguf));
        let id = "turintech/d1-3B-Artemis-Q4_K_M";
        let k = ok(local_decision_key(json!("llamacpp"), id.into()));
        assert_eq!(k, "llamacpp:turintech/d1-3B-Artemis-Q4_K_M");
        let k2 = ok(local_decision_key(json!("folder"), "jevos-v4".into()));
        assert_eq!(k2, "folder:jevos-v4");
        let local =
            json!({"model_path": "llamacpp/models/turintech/d1-3B-Artemis-Q4_K_M/model.gguf"});
        let v = is_active_local_decision_model(Some(local.clone()), local.clone());
        assert!(ok(v));
        let o = json!({"model_path": "decision/models/x"});
        assert!(!ok(is_active_local_decision_model(Some(o), local)));
    }

    #[test]
    fn folder_scan_helpers() {
        for (path, expected) in [
            ("/data/decision/models/jevos-v4", "jevos-v4"),
            ("C:\\data\\models\\x", "x"),
            ("file.gguf", "file.gguf"),
            ("", ""),
            ("/", "/"),
        ] {
            assert_eq!(base_name(path.into()).unwrap(), expected, "{path}");
        }
        for (file, expected) in [
            ("valen-2-Q4_K_M-00001-of-00002.gguf", true),
            ("valen-2-Q4_K_M-00002-of-00002.gguf", false),
            ("model.gguf", true),
            ("model-1-of-2.gguf", true),
            ("model-01-of-02.GGUF", true),
            ("a-0-of-10.gguf", false),
            ("1-of-2.gguf", true),
        ] {
            let got = is_first_shard_or_whole(file.into()).unwrap();
            assert_eq!(got, expected, "{file}");
        }
    }
}
