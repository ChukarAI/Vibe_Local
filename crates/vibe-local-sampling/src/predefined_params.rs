//! The Rust port of `predefinedParams.ts`.
//!
//! Canonical sampling / generation parameters surfaced in the Sampling
//! popover and the assistant editor. Keys map 1:1 onto the
//! OpenAI-compatible request body that local backends accept — the whole
//! bag is injected verbatim into the request body.
//!
//! The data tables (`paramsSettings`, `paramCategories`, `paramGroups`,
//! `GEMMA4_QAT_RECOMMENDED_SAMPLING`) are constants of the original; the
//! functions below are the behaviour. The tables themselves are pinned by
//! the port's tests and by what the functions return, and they travel with
//! the port into the engine crate at move time.
//!
//! `isGemma4Qat` lowercases first, then tests two plain regexes (no
//! lookaround, no backreferences), so the `regex` crate matches the
//! original exactly. The recorded regex traps (Turkish `İ`, Greek `Σ`,
//! emoji, BOM, CJK) pin the lowercasing agreement between JS
//! `toLowerCase` and Rust `to_lowercase`.

use std::sync::LazyLock;

use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};

use crate::js;

/// Google's recommended sampler for Gemma 4 (incl. the QAT checkpoints):
/// temperature 1.0 / top_p 0.95 / top_k 64. Layered over the global
/// sampling bag at request time for matching models, never written to the
/// store.
///
/// `temperature` is written as the integer `1`: JS `1.0` serializes as
/// `1`, and the recorded cases pin `"temperature": 1`.
fn gemma4_qat_recommended_sampling() -> [(&'static str, Value); 3] {
    [
        ("temperature", Value::from(1)),
        ("top_p", Value::from(0.95)),
        ("top_k", Value::from(64)),
    ]
}

// INFALLIBLE: both patterns are string literals that compile; the port's
// tests call `is_gemma4_qat` on the first run, so a bad pattern fails
// loudly there, never silently in production.
static GEMMA4_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"gemma[-_ ]?4").unwrap());
static QAT_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(^|[-_/. ])qat([-_/. ]|$)").unwrap());

/// Port of `isGemma4Qat` (`predefinedParams.ts:149`).
///
/// True for Gemma 4 QAT (quantization-aware-trained) model ids — a Gemma 4
/// family id that also carries a `qat` token (unsloth's QAT conversions).
/// Boundary-aware so `qat` inside an unrelated word never false-matches.
pub fn is_gemma4_qat(model_id: String) -> Result<bool, String> {
    let id = model_id.to_lowercase();
    Ok(GEMMA4_RE.is_match(&id) && QAT_RE.is_match(&id))
}

/// The entries JS spread (`{...params}`) would yield for `value`, in
/// order. Same rules as the sibling crate's `js_entries`, except spread
/// never throws: `null` and `undefined` spread to nothing.
fn js_spread_entries(value: &Value) -> Vec<(String, Value)> {
    match value {
        Value::Null => vec![],
        Value::Object(o) => {
            if o.len() == 1 {
                if let Some(inner) = o.get("$object") {
                    // A plain object that merely looks like a marker.
                    return inner
                        .as_object()
                        .map(|inner| inner.iter().map(|(k, v)| (k.clone(), v.clone())).collect())
                        .unwrap_or_default();
                }
                if js::is_undefined(value)
                    || o.contains_key("$num")
                    || o.contains_key("$bigint")
                    || o.contains_key("$date")
                    || o.contains_key("$map")
                    || o.contains_key("$set")
                {
                    return vec![];
                }
                if o.contains_key("$utf16") {
                    let units = js::string_units(value).unwrap_or_default();
                    return units
                        .iter()
                        .enumerate()
                        .map(|(i, u)| (i.to_string(), js::utf16_string(&[*u])))
                        .collect();
                }
                if o.contains_key("$bytes") || o.contains_key("$buffer") {
                    let items = o
                        .get("$bytes")
                        .or_else(|| o.get("$buffer"))
                        .and_then(Value::as_array)
                        .cloned()
                        .unwrap_or_default();
                    return items
                        .into_iter()
                        .enumerate()
                        .map(|(i, v)| (i.to_string(), v))
                        .collect();
                }
            }
            o.iter().map(|(k, v)| (k.clone(), v.clone())).collect()
        }
        Value::Array(items) => items
            .iter()
            .enumerate()
            .map(|(i, v)| (i.to_string(), v.clone()))
            .collect(),
        Value::String(s) => {
            let units: Vec<u16> = s.encode_utf16().collect();
            units
                .iter()
                .enumerate()
                .map(|(i, u)| (i.to_string(), js::utf16_string(&[*u])))
                .collect()
        }
        Value::Number(_) | Value::Bool(_) => vec![],
    }
}

/// Port of `withRecommendedSampling` (`predefinedParams.ts:162`).
///
/// Layer the model-family recommended sampler over the given params. Pure
/// and non-destructive: returns the input unchanged unless the model is
/// Gemma 4 QAT and the user has not tuned sampling themselves. Only the
/// recommended keys (temperature/top_p/top_k) are overridden; everything
/// else is preserved — overwritten keys keep their position, new keys
/// append in recommended order.
pub fn with_recommended_sampling(
    model_id: Option<String>,
    params: Value,
    user_overridden: bool,
) -> Result<Value, String> {
    if user_overridden {
        return Ok(params);
    }
    let Some(model_id) = model_id else {
        return Ok(params);
    };
    if !is_gemma4_qat(model_id)? {
        return Ok(params);
    }
    let mut out: Map<String, Value> = js_spread_entries(&params).into_iter().collect();
    for (key, value) in gemma4_qat_recommended_sampling() {
        out.insert(key.to_string(), value);
    }
    Ok(Value::Object(out))
}

/// The control the Sampling popover / assistant editor renders for a
/// parameter.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum ParamControllerType {
    #[serde(rename = "slider")]
    Slider,
    #[serde(rename = "input")]
    Input,
    #[serde(rename = "checkbox")]
    Checkbox,
}

/// Which group a parameter belongs to.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum ParamCategory {
    #[serde(rename = "general")]
    General,
    #[serde(rename = "sampling")]
    Sampling,
    #[serde(rename = "penalties")]
    Penalties,
}

/// A parameter's default value: a number, or a boolean (only `stream`).
#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize)]
#[serde(untagged)]
pub enum ParamDefault {
    Number(f64),
    Boolean(bool),
}

/// One entry of `paramsSettings`: a canonical sampling / generation
/// parameter surfaced in the Sampling popover and the assistant editor.
#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize)]
pub struct ParamSetting {
    pub key: &'static str,
    pub value: ParamDefault,
    pub title: &'static str,
    pub description: &'static str,
    #[serde(rename = "controllerType")]
    pub controller_type: ParamControllerType,
    pub category: ParamCategory,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub min: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub max: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub step: Option<f64>,
}

/// `paramsSettings` from `predefinedParams.ts`, in its declared order.
/// Keys map 1:1 onto the OpenAI-compatible request body.
pub const PARAM_SETTINGS: &[ParamSetting] = &[
    ParamSetting {
        key: "stream",
        value: ParamDefault::Boolean(true),
        title: "Stream",
        description: "Enables real-time response streaming.",
        controller_type: ParamControllerType::Checkbox,
        category: ParamCategory::General,
        min: None,
        max: None,
        step: None,
    },
    ParamSetting {
        key: "temperature",
        value: ParamDefault::Number(0.7),
        title: "Temperature",
        description: "Controls response randomness. Higher values produce more creative, varied responses.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Sampling,
        min: Some(0.0),
        max: Some(2.0),
        step: Some(0.1),
    },
    ParamSetting {
        key: "top_p",
        value: ParamDefault::Number(0.95),
        title: "Top P",
        description: "Set probability threshold for more relevant outputs. Higher values allow more diverse word choices.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Sampling,
        min: Some(0.0),
        max: Some(1.0),
        step: Some(0.05),
    },
    ParamSetting {
        key: "top_k",
        value: ParamDefault::Number(40.0),
        title: "Top K",
        description: "Limits sampling to the K most likely next tokens. Lower values make the output more focused.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Sampling,
        min: Some(0.0),
        max: Some(100.0),
        step: Some(1.0),
    },
    ParamSetting {
        key: "min_p",
        value: ParamDefault::Number(0.05),
        title: "Min P",
        description: "Discards tokens whose probability is below this fraction of the most likely token. Higher values prune the long tail more aggressively.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Sampling,
        min: Some(0.0),
        max: Some(1.0),
        step: Some(0.01),
    },
    ParamSetting {
        key: "frequency_penalty",
        value: ParamDefault::Number(0.7),
        title: "Frequency Penalty",
        description: "Reduces word repetition. Higher values encourage more varied language. Useful for creative writing and content generation.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Penalties,
        min: Some(-2.0),
        max: Some(2.0),
        step: Some(0.1),
    },
    ParamSetting {
        key: "presence_penalty",
        value: ParamDefault::Number(0.7),
        title: "Presence Penalty",
        description: "Encourages the model to explore new topics. Higher values help prevent the model from fixating on already-discussed subjects.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Penalties,
        min: Some(-2.0),
        max: Some(2.0),
        step: Some(0.1),
    },
    ParamSetting {
        key: "repeat_penalty",
        value: ParamDefault::Number(1.1),
        title: "Repeat Penalty",
        description: "Penalizes tokens that have already appeared. 1.0 disables the penalty; higher values discourage repetition.",
        controller_type: ParamControllerType::Slider,
        category: ParamCategory::Penalties,
        min: Some(0.0),
        max: Some(2.0),
        step: Some(0.05),
    },
];

/// One entry of `paramCategories`: ordered category metadata for grouping
/// the controls in the UI.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct ParamCategoryMeta {
    pub id: ParamCategory,
    pub title: &'static str,
}

/// `paramCategories` from `predefinedParams.ts`, in its declared order.
pub const PARAM_CATEGORIES: &[ParamCategoryMeta] = &[
    ParamCategoryMeta {
        id: ParamCategory::Sampling,
        title: "Sampling",
    },
    ParamCategoryMeta {
        id: ParamCategory::Penalties,
        title: "Penalties",
    },
    ParamCategoryMeta {
        id: ParamCategory::General,
        title: "General",
    },
];

/// `paramGroups` from `predefinedParams.ts`: param keys, grouped and
/// ordered by category.
pub const PARAM_GROUP_SAMPLING: &[&str] = &["temperature", "top_p", "top_k", "min_p"];
pub const PARAM_GROUP_PENALTIES: &[&str] =
    &["frequency_penalty", "presence_penalty", "repeat_penalty"];
pub const PARAM_GROUP_GENERAL: &[&str] = &["stream"];

/// The keys of one category, in the order the popover shows them.
pub fn param_group(category: ParamCategory) -> &'static [&'static str] {
    match category {
        ParamCategory::Sampling => PARAM_GROUP_SAMPLING,
        ParamCategory::Penalties => PARAM_GROUP_PENALTIES,
        ParamCategory::General => PARAM_GROUP_GENERAL,
    }
}

/// `SAMPLING_PARAM_KEYS` from `predefinedParams.ts`: every
/// sampling-related key, ordered by category (sampling, penalties,
/// general).
pub const SAMPLING_PARAM_KEYS: &[&str] = &[
    "temperature",
    "top_p",
    "top_k",
    "min_p",
    "frequency_penalty",
    "presence_penalty",
    "repeat_penalty",
    "stream",
];

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn gemma4_qat_matches_the_documented_ids() {
        for id in [
            "gemma-4-qat",
            "Gemma-4-QAT",
            "google/gemma-4-27b-qat",
            "unsloth/gemma-4-qat-GGUF",
            "qat-gemma-4",
            "gemma 4 qat",
            "gemma_4_qat",
            "GEMMA-4.QAT",
        ] {
            assert!(is_gemma4_qat(id.to_string()).unwrap(), "{id}");
        }
    }

    #[test]
    fn gemma4_qat_rejects_near_misses() {
        for id in [
            "gemma-4",
            "gemma-3-qat",
            "myqat-gemma-4",
            "gemma-4-quantized",
            "",
            "qwen3-1.7b",
            "ünïcödé",
            "İstanbul",
        ] {
            assert!(!is_gemma4_qat(id.to_string()).unwrap(), "{id}");
        }
    }

    #[test]
    fn gemma4_qat_matches_gemma40_prefix() {
        // The `/gemma[-_ ]?4/` pattern is unanchored, so `gemma-40` counts
        // as Gemma 4. Ported as-is: a known quirk of the original, not a
        // fix. Recorded by the `--inputs` cases as well.
        assert!(is_gemma4_qat("gemma-40-qat".to_string()).unwrap());
    }

    #[test]
    fn recommended_sampling_layers_over_gemma_params() {
        let out = with_recommended_sampling(
            Some("google/gemma-4-qat".to_string()),
            json!({"temperature": 0.7, "top_k": 20}),
            false,
        )
        .unwrap();
        assert_eq!(out, json!({"temperature": 1, "top_k": 64, "top_p": 0.95}));
    }

    #[test]
    fn recommended_sampling_leaves_other_models_alone() {
        let params = json!({"temperature": 0.7, "stream": true});
        let out = with_recommended_sampling(Some("qwen3-1.7b".to_string()), params.clone(), false)
            .unwrap();
        assert_eq!(out, params);
        let out = with_recommended_sampling(None, params.clone(), false).unwrap();
        assert_eq!(out, params);
        let out = with_recommended_sampling(Some("gemma-4-qat".to_string()), params.clone(), true)
            .unwrap();
        assert_eq!(out, params);
    }

    #[test]
    fn recommended_sampling_spreads_non_object_params() {
        // Spread of a string gives index entries, then the overlay.
        let out =
            with_recommended_sampling(Some("gemma-4-qat".to_string()), json!("x"), false).unwrap();
        assert_eq!(
            out,
            json!({"0": "x", "temperature": 1, "top_p": 0.95, "top_k": 64})
        );
        // Spread of null gives just the overlay.
        let out =
            with_recommended_sampling(Some("gemma-4-qat".to_string()), Value::Null, false).unwrap();
        assert_eq!(out, json!({"temperature": 1, "top_p": 0.95, "top_k": 64}));
    }

    #[test]
    fn param_settings_match_the_typescript_table() {
        // Pinned against `predefinedParams.ts`: keys in declared order,
        // with their defaults, ranges and control kinds.
        let keys: Vec<&str> = PARAM_SETTINGS.iter().map(|p| p.key).collect();
        assert_eq!(
            keys,
            [
                "stream",
                "temperature",
                "top_p",
                "top_k",
                "min_p",
                "frequency_penalty",
                "presence_penalty",
                "repeat_penalty",
            ]
        );
        let by_key = |key: &str| {
            PARAM_SETTINGS
                .iter()
                .find(|p| p.key == key)
                .unwrap_or_else(|| panic!("missing ParamSetting for {key}"))
        };
        assert_eq!(by_key("temperature").value, ParamDefault::Number(0.7));
        assert_eq!(by_key("top_p").value, ParamDefault::Number(0.95));
        assert_eq!(by_key("top_k").value, ParamDefault::Number(40.0));
        assert_eq!(by_key("min_p").value, ParamDefault::Number(0.05));
        assert_eq!(by_key("frequency_penalty").value, ParamDefault::Number(0.7));
        assert_eq!(by_key("presence_penalty").value, ParamDefault::Number(0.7));
        assert_eq!(by_key("repeat_penalty").value, ParamDefault::Number(1.1));
        assert_eq!(by_key("stream").value, ParamDefault::Boolean(true));
        assert_eq!(
            by_key("stream").controller_type,
            ParamControllerType::Checkbox
        );
        assert_eq!(
            by_key("temperature").controller_type,
            ParamControllerType::Slider
        );
        assert_eq!(by_key("top_k").min, Some(0.0));
        assert_eq!(by_key("top_k").max, Some(100.0));
        assert_eq!(by_key("top_k").step, Some(1.0));
        assert_eq!(by_key("frequency_penalty").min, Some(-2.0));
        assert_eq!(by_key("repeat_penalty").step, Some(0.05));
        assert_eq!(by_key("stream").min, None);
        assert_eq!(
            by_key("temperature").description,
            "Controls response randomness. Higher values produce more creative, varied responses."
        );
    }

    #[test]
    fn param_groups_and_keys_match_the_typescript_tables() {
        assert_eq!(
            param_group(ParamCategory::Sampling),
            ["temperature", "top_p", "top_k", "min_p"]
        );
        assert_eq!(
            param_group(ParamCategory::Penalties),
            ["frequency_penalty", "presence_penalty", "repeat_penalty"]
        );
        assert_eq!(param_group(ParamCategory::General), ["stream"]);
        assert_eq!(
            SAMPLING_PARAM_KEYS,
            [
                "temperature",
                "top_p",
                "top_k",
                "min_p",
                "frequency_penalty",
                "presence_penalty",
                "repeat_penalty",
                "stream",
            ]
        );
        let categories: Vec<ParamCategory> = PARAM_CATEGORIES.iter().map(|c| c.id).collect();
        assert_eq!(
            categories,
            [
                ParamCategory::Sampling,
                ParamCategory::Penalties,
                ParamCategory::General,
            ]
        );
    }
}
