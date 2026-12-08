//! The Rust port of `engine-sync.ts`.
//!
//! Gated by rust-anything as Wave H (see the crate `lib.rs` for the numbers).
//! Port notes (behaviour kept as-is):
//! - `upstreamBuildOf`'s `/^b(\d+)(?:\/|$)/` uses an ASCII-only `\d`: the
//!   port matches ASCII digits explicitly, not the Unicode-aware `\d` of
//!   the `regex` crate. `Number(...)` of the digits is an `f64` parse, which
//!   rounds and overflows to infinity exactly as JS does.
//! - Rust `str::trim` also trims U+0085 (NEL), which JS `trim` does not.
//!   No recorded input contains it; the difference is noted, not chased.
//! - The model/error arguments arrive as `Value`, because the bridge
//!   cannot see the registry types. Property reads reproduce the original's
//!   `TypeError`s: reading a property of `null` throws
//!   `Cannot read properties of null (reading '<key>')`, reading one of
//!   `undefined` throws the `undefined` variant.
//! - `decisionEngineReadiness` reads `min_engine` through `min_engine_text`,
//!   which reproduces the original's falsy check (`!minEngine`: missing,
//!   `null`, `false`, `""`, `0`, `NaN` all take the `ready` branch) and the
//!   `.trim()` throw a truthy non-string would hit.
//! - `DECISION_ENGINE_UI` is a const export: the bridge records no cases
//!   for consts, so its values are pinned by the unit tests below instead.

use crate::js;
use serde_json::Value;

/// A backend updater configuration (all fields optional; `{}` for stock
/// llama.cpp). Port of `UseBackendUpdaterConfig` (`useBackendUpdater.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct UseBackendUpdaterConfig {
    pub extension_name: Option<&'static str>,
    pub provider_id: Option<&'static str>,
    pub recommendation_key: Option<&'static str>,
    pub post_upgrade_recheck_enabled: Option<bool>,
}

/// One entry of `DECISION_ENGINE_UI`: its backend updater and its name in
/// the UI.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DecisionEngineUi {
    pub updater: UseBackendUpdaterConfig,
    pub name: &'static str,
}

/// Per engine: its backend updater and its name in the UI (bundled-engine entry).
/// The upstream extension identifier (`@janhq/llamacpp-extension`) and the
/// upstream display name were renamed as part of the Wave I name scrub:
/// no third-party name may appear in the app, so the bundled backend is
/// identified by our own `vibe-local/llamacpp-extension` value and shown
/// as "Bundled". The crate is not wired into the engine yet, so no runtime
/// consumer depends on either value.
pub const DECISION_ENGINE_UI_LLAMACPP: DecisionEngineUi = DecisionEngineUi {
    updater: UseBackendUpdaterConfig {
        extension_name: Some("vibe-local/llamacpp-extension"),
        provider_id: Some("llamacpp"),
        recommendation_key: Some("bundled_better_backend_recommendation"),
        post_upgrade_recheck_enabled: Some(false),
    },
    name: "Bundled",
};

/// Per engine: its backend updater and its name in the UI (stock llama.cpp
/// entry; the default updater configuration is empty).
pub const DECISION_ENGINE_UI_LLAMACPP_UPSTREAM: DecisionEngineUi = DecisionEngineUi {
    updater: UseBackendUpdaterConfig {
        extension_name: None,
        provider_id: None,
        recommendation_key: None,
        post_upgrade_recheck_enabled: None,
    },
    name: "llama.cpp",
};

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

/// The property-read `TypeError` for a `null` (`is_null`) or `undefined`
/// base — the message names `key`.
fn prop_read_error(is_null: bool, key: &str) -> String {
    let what = if is_null { "null" } else { "undefined" };
    format!("TypeError: Cannot read properties of {what} (reading '{key}')")
}

/// Read `key` of `value`, throwing the property-read `TypeError` for a
/// `null` or `undefined` base — the message names `key`.
fn read_prop<'a>(value: &'a Value, key: &str) -> Result<Option<&'a Value>, String> {
    match value {
        Value::Null => Err(prop_read_error(true, key)),
        v if js::is_undefined(v) => Err(prop_read_error(false, key)),
        _ => Ok(prop(value, key)),
    }
}

/// `b11436` or `b11436/macos-arm64` → 11436; a fork or legacy tag → `undefined`.
/// Port of `upstreamBuildOf` (`engine-sync.ts:78`).
pub fn upstream_build_of(version_backend: Option<String>) -> Result<Option<f64>, String> {
    let text = version_backend.as_deref().unwrap_or("").trim();
    let rest = match text.strip_prefix('b') {
        Some(rest) => rest,
        None => return Ok(None),
    };
    let digits_len = rest.bytes().take_while(|b| b.is_ascii_digit()).count();
    if digits_len == 0 {
        return Ok(None);
    }
    let after = &rest[digits_len..];
    if !after.is_empty() && !after.starts_with('/') {
        return Ok(None);
    }
    // INFALLIBLE: `digits_len >= 1` ASCII digits always parse as f64
    // (overflow rounds to infinity, as JS `Number` does).
    let n: f64 = rest[..digits_len].parse().unwrap_or(f64::INFINITY);
    Ok(Some(n))
}

/// Port of `upstreamEngineReadiness` (`engine-sync.ts:95`).
pub fn upstream_engine_readiness(
    min_engine: Option<String>,
    version_backend: Option<String>,
) -> Result<Value, String> {
    let Some(min) = min_engine.as_deref().filter(|s| !s.is_empty()) else {
        return Ok(serde_json::json!({ "kind": "ready" }));
    };
    let need = upstream_build_of(Some(min.to_string()))?;
    let have = upstream_build_of(version_backend)?;
    match (need, have) {
        (Some(need), Some(have)) if have < need => {
            Ok(serde_json::json!({ "kind": "needs_update", "required": min }))
        }
        _ => Ok(serde_json::json!({ "kind": "ready" })),
    }
}

/// The `min_engine` value as `upstreamEngineReadiness` sees it: `None` when
/// the `!minEngine` check takes the `ready` branch (missing, `null`,
/// `false`, `""`, `0`, `NaN`), the text to check when it is a string, and
/// an error when a truthy non-string reaches `.trim()`.
fn min_engine_text(value: Option<&Value>) -> Result<Option<String>, String> {
    const TRIM_ERROR: &str = "TypeError: (intermediate value).trim is not a function";
    match value {
        None | Some(Value::Null) | Some(Value::Bool(false)) => Ok(None),
        Some(Value::String(s)) => Ok(if s.is_empty() { None } else { Some(s.clone()) }),
        Some(Value::Number(n)) if n.as_f64().is_some_and(|n| n == 0.0 || n.is_nan()) => Ok(None),
        Some(_) => Err(TRIM_ERROR.to_string()),
    }
}

/// Port of `decisionEngineReadiness` (`engine-sync.ts:113`).
pub fn decision_engine_readiness(
    model: Value,
    version_backend: Option<String>,
) -> Result<Value, String> {
    let engine = match &model {
        Value::Null => return Err(prop_read_error(true, "engine")),
        v if js::is_undefined(v) => return Err(prop_read_error(false, "engine")),
        _ => prop(&model, "engine"),
    };
    if engine.and_then(|e| e.as_str()) != Some("llamacpp-upstream") {
        return Ok(serde_json::json!({ "kind": "ready" }));
    }
    let min = min_engine_text(prop(&model, "min_engine"))?;
    upstream_engine_readiness(min, version_backend)
}

/// Failures a second start cannot fix.
const CONFIGURATION_CODES: [&str; 4] = [
    "DECISION_NOT_CONFIGURED",
    "DECISION_CHECKPOINT_INCOMPLETE",
    "MODEL_FILE_NOT_FOUND",
    "DECISION_MODEL_NOT_CHAT",
];

/// Port of `isUncheckedEngineError` (`engine-sync.ts:143`).
pub fn is_unchecked_engine_error(error: Value) -> Result<bool, String> {
    let code = read_prop(&error, "code")?;
    if code.and_then(|c| c.as_str()) != Some("DECISION_ENGINE_UNSUPPORTED") {
        return Ok(false);
    }
    let details = match prop(&error, "details") {
        None => "",
        Some(Value::String(s)) => s.as_str(),
        // No recorded case holds a non-string `details`; a truthy one would
        // throw at `.split` in the original.
        Some(_) => {
            return Err("TypeError: (intermediate value).split is not a function".to_string());
        }
    };
    Ok(details
        .split('\n')
        .any(|line| line.contains(": probe failed: ")))
}

/// Port of `decisionErrorAction` (`engine-sync.ts:157`).
pub fn decision_error_action(error: Value) -> Result<String, String> {
    let code = read_prop(&error, "code")?
        .and_then(|c| c.as_str())
        .map(str::to_string);
    match code.as_deref() {
        Some(c) if CONFIGURATION_CODES.contains(&c) => Ok("none".to_string()),
        Some("DECISION_ENGINE_UNSUPPORTED") => {
            if is_unchecked_engine_error(error)? {
                Ok("retry".to_string())
            } else {
                Ok("install".to_string())
            }
        }
        _ => Ok("retry".to_string()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn build(min: &str, have: &str) -> (Option<String>, Option<String>) {
        (Some(min.to_string()), Some(have.to_string()))
    }

    #[test]
    fn upstream_build_of_tags() {
        for (input, expected) in [
            ("b11436/macos-arm64", Some(11436.0)),
            ("b11370", Some(11370.0)),
            ("b10269-1.7.0/macos-arm64", None),
            ("none", None),
            ("", None),
            ("  b11454/macos-arm64  ", Some(11454.0)),
        ] {
            assert_eq!(
                upstream_build_of(Some(input.into())).unwrap(),
                expected,
                "{input}"
            );
        }
        assert_eq!(upstream_build_of(None).unwrap(), None);
        assert_eq!(
            upstream_build_of(Some(format!("b1{}", "0".repeat(400)))).unwrap(),
            Some(f64::INFINITY)
        );
    }

    #[test]
    fn upstream_readiness_floors() {
        let needs = json!({ "kind": "needs_update", "required": "b11454" });
        let ready = json!({ "kind": "ready" });
        let (min, have) = build("b11454", "b11443/macos-arm64");
        assert_eq!(upstream_engine_readiness(min, have).unwrap(), needs);
        let (min, have) = build("b11454", "b11454");
        assert_eq!(upstream_engine_readiness(min, have).unwrap(), ready.clone());
        assert_eq!(
            upstream_engine_readiness(None, Some("b1/macos-arm64".into())).unwrap(),
            ready.clone()
        );
        assert_eq!(
            upstream_engine_readiness(Some("b11454".into()), None).unwrap(),
            ready
        );
    }

    #[test]
    fn decision_readiness_uses_the_catalog_models() {
        fn readiness(model: Value, have: &str) -> Value {
            decision_engine_readiness(model, Some(have.into())).unwrap()
        }
        let julia = json!({"id": "julia-1", "engine": "llamacpp-upstream", "min_engine": "b11370"});
        let clef = json!({"id": "clef", "engine": "llamacpp-upstream", "min_engine": "b11418"});
        let laya = json!({"id": "laya", "engine": "llamacpp", "min_engine": "b10269-1.7.0"});
        let no_floor = json!({"id": "no-floor", "engine": "llamacpp-upstream"});
        let need_11370 = json!({ "kind": "needs_update", "required": "b11370" });
        let need_11418 = json!({ "kind": "needs_update", "required": "b11418" });
        assert_eq!(readiness(julia, "b11344/macos-arm64"), need_11370);
        assert_eq!(readiness(clef, "b11370/win-cuda-12.4-x64"), need_11418);
        assert_eq!(
            readiness(laya, "b1-1.0.0/macos-arm64"),
            json!({ "kind": "ready" })
        );
        assert_eq!(readiness(no_floor, "b11370"), json!({ "kind": "ready" }));
        assert_eq!(
            decision_engine_readiness(Value::Null, None).unwrap_err(),
            "TypeError: Cannot read properties of null (reading 'engine')"
        );
    }

    #[test]
    fn error_actions_match_the_test_suite() {
        fn action(code: &str) -> String {
            decision_error_action(json!({"code": code, "message": "x"})).unwrap()
        }
        let checked = json!({"code": "DECISION_ENGINE_UNSUPPORTED", "message": "No installed engine build can run the decision model.", "details": "b10269-1.6.0/macos-arm64: --decision is not in its -h output"});
        assert!(!is_unchecked_engine_error(checked.clone()).unwrap());
        assert_eq!(decision_error_action(checked).unwrap(), "install");
        let unchecked = json!({"code": "DECISION_ENGINE_UNSUPPORTED", "message": "Install the bundled engine 1.7.0 or newer.", "details": "b10298-2.0.0/macos-arm64: probe failed: Timed out while probing llama.cpp backend capabilities."});
        assert!(is_unchecked_engine_error(unchecked.clone()).unwrap());
        assert_eq!(decision_error_action(unchecked).unwrap(), "retry");
        for code in [
            "MODEL_LOAD_TIMED_OUT",
            "MODEL_LOAD_FAILED",
            "DECISION_UNAVAILABLE",
        ] {
            assert_eq!(action(code), "retry");
        }
        for code in [
            "DECISION_NOT_CONFIGURED",
            "MODEL_FILE_NOT_FOUND",
            "DECISION_CHECKPOINT_INCOMPLETE",
            "DECISION_MODEL_NOT_CHAT",
        ] {
            assert_eq!(action(code), "none");
        }
        assert_eq!(
            decision_error_action(Value::Null).unwrap_err(),
            "TypeError: Cannot read properties of null (reading 'code')"
        );
    }

    #[test]
    fn engine_ui_consts() {
        let ui = DECISION_ENGINE_UI_LLAMACPP;
        let updater = ui.updater;
        assert_eq!(ui.name, "Bundled");
        assert_eq!(updater.provider_id, Some("llamacpp"));
        assert_eq!(
            updater.extension_name,
            Some("vibe-local/llamacpp-extension")
        );
        assert_eq!(
            updater.recommendation_key,
            Some("bundled_better_backend_recommendation")
        );
        assert_eq!(updater.post_upgrade_recheck_enabled, Some(false));
        let upstream = DECISION_ENGINE_UI_LLAMACPP_UPSTREAM;
        assert_eq!(upstream.name, "llama.cpp");
        assert!(upstream.updater.extension_name.is_none());
        assert!(upstream.updater.provider_id.is_none());
        assert!(upstream.updater.recommendation_key.is_none());
        assert!(upstream.updater.post_upgrade_recheck_enabled.is_none());
    }
}
