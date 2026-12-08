//! JS values that JSON cannot express, and the JSON transport of the bindings.
//!
//! Vendored from the throwaway napi bridge's generated `src/js.rs`: this
//! crate uses only `is_undefined` (the `{"$undefined": true}` marker for a
//! JS `undefined` inside a structured value).

#![forbid(unsafe_code)]

/// Whether a structured value received from JS was `undefined`.
pub fn is_undefined(value: &serde_json::Value) -> bool {
    value.as_object().is_some_and(|o| {
        o.len() == 1 && o.get("$undefined") == Some(&serde_json::Value::Bool(true))
    })
}
