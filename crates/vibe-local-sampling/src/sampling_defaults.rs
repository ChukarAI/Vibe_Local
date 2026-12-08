//! The Rust port of `sampling-defaults.ts`.
//!
//! The sampling knobs the Run settings panel exposes, in order
//! (`paramGroups.sampling` then `paramGroups.penalties`, from
//! `predefinedParams.ts`):
//! temperature, top_p, top_k, min_p, frequency_penalty, presence_penalty,
//! repeat_penalty.
//!
//! The defaults come from `defaultAssistant.parameters`
//! (`useAssistant.ts:57-70`): temperature 0.7, top_k 20, top_p 0.8,
//! repeat_penalty 1.12 — in that order, which is the order they are
//! appended to a reset bag.
//!
//! JS value semantics the port reproduces (the recorded cases pin them):
//! * `Object.entries` / spread over a value: objects give their entries in
//!   insertion order; strings and arrays give index entries (strings by
//!   UTF-16 code unit, so a non-BMP character yields two lone-surrogate
//!   entries — see `js::utf16_string`); numbers and booleans give none;
//!   `null` throws for `Object.entries` but spreads to nothing.
//! * The bridge's marker objects (`$undefined`, `$num`, `$utf16`, ...)
//!   stand for the JS values JSON cannot hold; they are decoded by meaning,
//!   never treated as plain objects — except `$object`, which is the escape
//!   for a plain object that merely looks like a marker.
//! * Key order of results is JS insertion order (`serde_json` here uses
//!   `preserve_order`, and `Map::insert` keeps an existing key's position).

use serde_json::{Map, Value};

use crate::js;

/// The sampling knobs the Run settings panel exposes, in panel order.
///
/// This is `RUN_SETTINGS_SAMPLING_KEYS` from `sampling-defaults.ts`
/// (`paramGroups.sampling` then `paramGroups.penalties`).
pub const RUN_SETTINGS_SAMPLING_KEYS: [&str; 7] = [
    "temperature",
    "top_p",
    "top_k",
    "min_p",
    "frequency_penalty",
    "presence_penalty",
    "repeat_penalty",
];

/// `defaultAssistant.parameters`, in its declared order.
///
/// Public so the engine (and the defaults table in tests) can read the
/// canonical defaults without calling `with_default_sampling`.
pub fn default_parameters() -> Vec<(&'static str, Value)> {
    vec![
        ("temperature", Value::from(0.7)),
        ("top_k", Value::from(20)),
        ("top_p", Value::from(0.8)),
        ("repeat_penalty", Value::from(1.12)),
    ]
}

fn defaults_map() -> Map<String, Value> {
    default_parameters()
        .into_iter()
        .map(|(k, v)| (k.to_string(), v))
        .collect()
}

/// Whether `key` is one of the panel's sampling knobs.
fn is_sampling_key(key: &str) -> bool {
    RUN_SETTINGS_SAMPLING_KEYS.contains(&key)
}

/// The entries JS `Object.entries` / spread would yield for `value`, in
/// order.
///
/// * Objects (including `$object`-escaped ones): their entries.
/// * Strings (plain or `$utf16`-marked): one entry per UTF-16 code unit,
///   the value being that unit as a string (a lone surrogate where the
///   unit is half of a pair — `js::utf16_string` encodes it).
/// * Arrays, `$bytes` / `$buffer`: one entry per index.
/// * Numbers, booleans, `undefined`, `$num`, `$bigint`, `$date`, `$map`,
///   `$set`: none (`Object.entries` of a number/boolean/Map/Set is empty).
/// * `null`: the caller decides — `Object.entries` throws, spread yields
///   nothing — so `null` is reported here as `None` and the caller reacts.
fn js_entries(value: &Value) -> Option<Vec<(String, Value)>> {
    match value {
        Value::Null => None,
        Value::Object(o) => {
            if o.len() == 1 {
                if let Some(inner) = o.get("$object") {
                    // A plain object that merely looks like a marker.
                    return inner
                        .as_object()
                        .map(|inner| inner.iter().map(|(k, v)| (k.clone(), v.clone())).collect());
                }
                if js::is_undefined(value) {
                    return Some(vec![]);
                }
                if o.contains_key("$num")
                    || o.contains_key("$bigint")
                    || o.contains_key("$date")
                    || o.contains_key("$map")
                    || o.contains_key("$set")
                {
                    return Some(vec![]);
                }
                if o.contains_key("$utf16") {
                    let units = js::string_units(value).unwrap_or_default();
                    return Some(
                        units
                            .iter()
                            .enumerate()
                            .map(|(i, u)| (i.to_string(), js::utf16_string(&[*u])))
                            .collect(),
                    );
                }
                if o.contains_key("$bytes") || o.contains_key("$buffer") {
                    let items = o
                        .get("$bytes")
                        .or_else(|| o.get("$buffer"))
                        .and_then(Value::as_array)
                        .cloned()
                        .unwrap_or_default();
                    return Some(
                        items
                            .into_iter()
                            .enumerate()
                            .map(|(i, v)| (i.to_string(), v))
                            .collect(),
                    );
                }
            }
            Some(o.iter().map(|(k, v)| (k.clone(), v.clone())).collect())
        }
        Value::Array(items) => Some(
            items
                .iter()
                .enumerate()
                .map(|(i, v)| (i.to_string(), v.clone()))
                .collect(),
        ),
        Value::String(s) => {
            let units: Vec<u16> = s.encode_utf16().collect();
            Some(
                units
                    .iter()
                    .enumerate()
                    .map(|(i, u)| (i.to_string(), js::utf16_string(&[*u])))
                    .collect(),
            )
        }
        Value::Number(_) | Value::Bool(_) => Some(vec![]),
    }
}

/// JS strict equality (`!==` / `===`) between two values that may be
/// absent (JS `undefined`) or marker-encoded.
///
/// Only the shapes that can meet the defaults (plain numbers) can ever be
/// equal here; objects and arrays are distinct references in JS and never
/// `===`, even with identical contents.
fn js_strict_equal(a: Option<&Value>, b: Option<&Value>) -> bool {
    match (a, b) {
        (None, None) => true,
        (Some(_), None) | (None, Some(_)) => false,
        (Some(x), Some(y)) => js_value_strict_equal(x, y),
    }
}

fn js_value_strict_equal(x: &Value, y: &Value) -> bool {
    if js::is_undefined(x) || js::is_undefined(y) {
        return js::is_undefined(x) && js::is_undefined(y);
    }
    // Numbers, plain or `$num`-marked. `f64 ==` gives JS semantics:
    // NaN != NaN, -0 == 0.
    if let (Some(nx), Some(ny)) = (js::as_number(x), js::as_number(y)) {
        return nx == ny;
    }
    if js::as_number(x).is_some() || js::as_number(y).is_some() {
        return false;
    }
    // Strings, plain or `$utf16`-marked: compare UTF-16 code units.
    if let (Some(ux), Some(uy)) = (js::string_units(x), js::string_units(y)) {
        return ux == uy;
    }
    if js::string_units(x).is_some() || js::string_units(y).is_some() {
        return false;
    }
    if let (Value::Bool(bx), Value::Bool(by)) = (x, y) {
        return bx == by;
    }
    if x.is_null() && y.is_null() {
        return true;
    }
    // Objects, arrays and the rest: distinct references are never `===`.
    false
}

/// Port of `withDefaultSampling` (`sampling-defaults.ts:28`).
///
/// `parameters` with every panel knob back on its default. Knobs the
/// default leaves unset (Min P, the two OpenAI-style penalties) are removed
/// rather than pinned; keys the panel does not show are kept.
///
/// The signature is `Value`, not `Option<Value>`: the bridge's `Option`
/// mapping collapses JS `undefined` and `null` to the same `None` on the
/// binary wire, but the original distinguishes them — `undefined` takes
/// the `= {}` default, `null` throws a `TypeError`. Taking the plain
/// `Value` keeps them apart (`$undefined` marker vs `null`) on both the
/// wire and the JSON path.
pub fn with_default_sampling(parameters: Value) -> Result<Value, String> {
    if js::is_undefined(&parameters) {
        return Ok(Value::Object(defaults_map()));
    }
    if parameters.is_null() {
        return Err("TypeError: Cannot convert undefined or null to object".to_string());
    }
    let entries = match js_entries(&parameters) {
        Some(entries) => entries,
        // Unreachable: `null` is caught above. Kept so a future caller
        // that passes `null` through another path still gets the
        // original's throw rather than silent defaults.
        None => {
            return Err("TypeError: Cannot convert undefined or null to object".to_string());
        }
    };
    let mut out = Map::new();
    for (key, value) in entries {
        if !is_sampling_key(&key) {
            out.insert(key, value);
        }
    }
    for (key, value) in default_parameters() {
        out.insert(key.to_string(), value);
    }
    Ok(Value::Object(out))
}

/// Port of `hasCustomSampling` (`sampling-defaults.ts:48`).
///
/// Whether there is anything to reset: a knob off its default, or the
/// "user tuned this" flag on its own.
pub fn has_custom_sampling(assistant: Value) -> Result<bool, String> {
    if js::is_undefined(&assistant) {
        return Err(
            "TypeError: Cannot read properties of undefined (reading 'sampling_overridden')"
                .to_string(),
        );
    }
    if assistant.is_null() {
        return Err(
            "TypeError: Cannot read properties of null (reading 'sampling_overridden')".to_string(),
        );
    }
    let obj = assistant.as_object();
    let sampling_overridden = obj
        .and_then(|o| o.get("sampling_overridden"))
        .is_some_and(|v| v == &Value::Bool(true));
    if sampling_overridden {
        return Ok(true);
    }
    // `assistant.parameters ?? {}`: null and undefined fall back to `{}`;
    // any other non-object value keeps its own (key-less) shape, so every
    // key read on it is `undefined`.
    let parameters = obj.and_then(|o| o.get("parameters"));
    let parameters = match parameters {
        None | Some(Value::Null) => None,
        Some(v) if js::is_undefined(v) => None,
        Some(v) => Some(v),
    };
    let defaults = defaults_map();
    Ok(RUN_SETTINGS_SAMPLING_KEYS.iter().any(|key| {
        let p = parameters
            .and_then(Value::as_object)
            .and_then(|o| o.get(*key));
        let d = defaults.get(*key);
        !js_strict_equal(p, d)
    }))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn defaults_are_the_default_assistant_parameters() {
        let out = with_default_sampling(json!({})).unwrap();
        assert_eq!(
            out,
            json!({"temperature": 0.7, "top_k": 20, "top_p": 0.8, "repeat_penalty": 1.12})
        );
    }

    #[test]
    fn reset_keeps_unshown_keys_and_drops_unset_knobs() {
        let out = with_default_sampling(
            json!({"temperature": 1.5, "stream": true, "min_p": 0.1, "frequency_penalty": 1.5}),
        )
        .unwrap();
        assert_eq!(
            out,
            json!({"stream": true, "temperature": 0.7, "top_k": 20, "top_p": 0.8, "repeat_penalty": 1.12})
        );
    }

    #[test]
    fn undefined_parameters_take_the_default() {
        let out = with_default_sampling(js::undefined()).unwrap();
        assert_eq!(
            out,
            json!({"temperature": 0.7, "top_k": 20, "top_p": 0.8, "repeat_penalty": 1.12})
        );
    }

    #[test]
    fn null_parameters_throws_type_error() {
        let err = with_default_sampling(Value::Null).unwrap_err();
        assert!(err.starts_with("TypeError: "), "{err}");
    }

    #[test]
    fn string_parameters_give_index_entries() {
        let out = with_default_sampling(json!("x")).unwrap();
        assert_eq!(out["0"], json!("x"));
        assert_eq!(out["temperature"], json!(0.7));
    }

    #[test]
    fn has_custom_sampling_matches_the_default_bag() {
        let assistant = json!({"parameters": {"temperature": 0.7, "top_k": 20, "top_p": 0.8, "repeat_penalty": 1.12}});
        assert!(!has_custom_sampling(assistant).unwrap());
    }

    #[test]
    fn has_custom_sampling_flags_any_min_p() {
        // The default leaves Min P unset, so any value counts as custom.
        let assistant = json!({"parameters": {"temperature": 0.7, "top_k": 20, "top_p": 0.8, "repeat_penalty": 1.12, "min_p": 0.05}});
        assert!(has_custom_sampling(assistant).unwrap());
    }

    #[test]
    fn has_custom_sampling_flag_is_enough_on_its_own() {
        let assistant = json!({"parameters": {"temperature": 0.7, "top_k": 20, "top_p": 0.8, "repeat_penalty": 1.12}, "sampling_overridden": true});
        assert!(has_custom_sampling(assistant).unwrap());
    }

    #[test]
    fn has_custom_sampling_null_throws_type_error() {
        let err = has_custom_sampling(Value::Null).unwrap_err();
        assert!(err.starts_with("TypeError: "), "{err}");
    }

    #[test]
    fn strict_equal_treats_minus_zero_as_zero() {
        assert!(js_strict_equal(
            Some(&json!({"$num": "-0"})),
            Some(&json!(0))
        ));
        assert!(!js_strict_equal(
            Some(&json!({"$num": "NaN"})),
            Some(&json!({"$num": "NaN"}))
        ));
    }
}
