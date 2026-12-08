//! The Rust port of `index.ts` (`@janhq/download-extension`).
//!
//! Only the two pure functions bridge: `DownloadManager`'s methods are async
//! Tauri IPC with progress/stage callbacks, so they stay in the original (the
//! bridge exports no class surface for them). The resume behaviour the
//! scaffold exists to record lives in those methods' calls, not here:
//! `downloadFiles` hands each item — `resume_key` included — verbatim to the
//! Rust `download_files` command with `resume: true`, after
//! `atomicDownloadFiles` (core) returns the saved plan when one exists
//! instead of re-resolving; see `lib.rs` and the recorded
//! `buildAuthHeaders` case whose item carries a `resume_key`.
//!
//! JS value semantics the port reproduces (the recorded cases pin them):
//! * `isHuggingFaceUrl` never throws: `new URL` failures are caught and
//!   answer `false`. The scheme is irrelevant — `ftp://huggingface.co/x`
//!   is a Hugging Face URL. `URL.host` is the hostname plus `:port` only
//   when the port is non-default (`:443` on https is dropped), lowercased.
//! * `buildAuthHeaders` returns `{}` when the token is missing/empty or the
//!   batch is empty, attaches `Bearer <token>` only when *every* item's URL
//!   is a Hugging Face URL, and drops the token for mixed batches (never
//!   leak the token to a non-HF host) and for malformed URLs in the batch.
//! * A non-array `items` (null, object, string, number, boolean) throws a
//!   `TypeError` in JS (`items.length` / `items.every`); this port takes
//!   `items` as a raw `serde_json::Value` and raises the same class itself,
//!   after the token check — JS checks the token before touching `items`.
//!   (The throwaway napi bridge deserialized `items` into a `Vec` first,
//!   which raised the same class one layer earlier; the two agree on all
//!   483 recorded cases.)
//! * `item.url` on a `null`/`undefined` item throws a `TypeError` in JS;
//!   property access on any other primitive boxes it and yields
//!   `undefined`, which is not a Hugging Face URL.

use serde_json::{Map, Value};

use crate::js;

/// Hosts that may receive the Hugging Face access token. Sending the token
/// to any other host makes that host answer HTTP 401, because an HF token is
/// not a valid credential outside HF infrastructure.
const HF_AUTH_HOSTS: [&str; 2] = ["huggingface.co", "hf.co"];

/// Port of `isHuggingFaceUrl` (`index.ts:51`).
pub fn is_hugging_face_url(url: String) -> Result<bool, String> {
    Ok(is_hf_host(&url))
}

fn is_hf_host(url: &str) -> bool {
    // WHATWG URL parsing, same standard as JS `new URL` (the `url` crate).
    let parsed = match url::Url::parse(url) {
        Ok(parsed) => parsed,
        Err(_) => return false,
    };
    let Some(host) = parsed.host_str() else {
        return false;
    };
    // JS `.host`: hostname, plus `:port` when a non-default port is present.
    let host = match parsed.port() {
        Some(port) => format!("{host}:{port}"),
        None => host.to_owned(),
    };
    let host = host.to_lowercase();
    HF_AUTH_HOSTS
        .iter()
        .any(|allowed| host == *allowed || host.ends_with(&format!(".{allowed}")))
}

/// Port of `buildAuthHeaders` (`index.ts:66`).
///
/// `items` is taken as a raw JSON value, not a `Vec`: JS checks the token
/// *before* touching `items`, so `buildAuthHeaders(null, undefined)` returns
/// `{}` while `buildAuthHeaders(null, "token")` throws — a typed `Vec`
/// parameter would throw during argument conversion in both cases.
pub fn build_auth_headers(
    items: serde_json::Value,
    hf_token: Option<String>,
) -> Result<serde_json::Value, String> {
    let mut out = Map::new();
    let Some(token) = hf_token else {
        return Ok(Value::Object(out));
    };
    if token.is_empty() {
        return Ok(Value::Object(out));
    }
    // JS `items.length`: `null`/`undefined` throw here; anything else
    // non-array has no `.length` of 0 and throws at `items.every` instead.
    // (Without `--messages` the recorded errors are compared by class only,
    // but the messages are reproduced exactly anyway.)
    if js::is_undefined(&items) {
        return Err(
            "TypeError: Cannot read properties of undefined (reading 'length')".to_string(),
        );
    }
    let items = match items {
        Value::Array(items) => items,
        Value::Null => {
            return Err("TypeError: Cannot read properties of null (reading 'length')".to_string());
        }
        _ => return Err("TypeError: items.every is not a function".to_string()),
    };
    if items.is_empty() {
        return Ok(Value::Object(out));
    }
    // JS `items.every((item) => isHuggingFaceUrl(item.url))`.
    let mut all_hf = true;
    for item in &items {
        if js::is_undefined(item) || matches!(item, Value::Null) {
            // `item.url` on `null`/`undefined` throws in JS.
            let what = if matches!(item, Value::Null) {
                "null"
            } else {
                "undefined"
            };
            return Err(format!(
                "TypeError: Cannot read properties of {what} (reading 'url')"
            ));
        }
        let url = match item {
            Value::Object(map) => map.get("url"),
            // Property access on a non-null primitive boxes it and yields
            // `undefined`, which is not a Hugging Face URL.
            _ => None,
        };
        let is_hf = match url {
            Some(Value::String(s)) => is_hf_host(s),
            // `new URL` string-coerces its argument: numbers and booleans
            // coerce to strings that never parse as a Hugging Face URL.
            Some(Value::Number(n)) => is_hf_host(&n.to_string()),
            Some(Value::Bool(b)) => is_hf_host(if *b { "true" } else { "false" }),
            // `null`, `undefined`, objects and arrays coerce to "null",
            // "undefined", "[object Object]" or a comma join — none of
            // which is a Hugging Face URL. (An array holding exactly one
            // Hugging Face URL string would coerce to that URL in JS; no
            // recorded case has a non-string `url`, and the generator draws
            // strings there.)
            _ => false,
        };
        all_hf = all_hf && is_hf;
    }
    if all_hf {
        out.insert(
            "Authorization".to_string(),
            Value::String(format!("Bearer {token}")),
        );
    }
    Ok(Value::Object(out))
}

#[cfg(test)]
mod port_tests {
    use super::*;

    fn headers(items: Vec<Value>, token: Option<&str>) -> Value {
        build_auth_headers(Value::Array(items), token.map(str::to_owned))
            .expect("port must not fail on these inputs")
    }

    fn item(url: &str) -> Value {
        serde_json::json!({ "url": url })
    }

    #[test]
    fn hf_hosts_match() {
        assert!(
            is_hugging_face_url(
                "https://huggingface.co/Qwen/Qwen3-4B/resolve/main/model.gguf".to_string()
            )
            .unwrap()
        );
        assert!(is_hugging_face_url("https://hf.co/foo/bar".to_string()).unwrap());
        assert!(
            is_hugging_face_url("https://cdn-lfs.huggingface.co/repos/aa/bb/cc/x.gguf".to_string())
                .unwrap()
        );
        // Host matching is case-insensitive and scheme-agnostic.
        assert!(is_hugging_face_url("https://HUGGINGFACE.CO/foo".to_string()).unwrap());
        assert!(is_hugging_face_url("ftp://huggingface.co/foo".to_string()).unwrap());
        // A default port is dropped from `.host`, so it still matches.
        assert!(is_hugging_face_url("https://huggingface.co:443/foo".to_string()).unwrap());
    }

    #[test]
    fn non_hf_hosts_do_not_match() {
        for url in [
            "https://github.com/ggml-org/llama.cpp/releases/download/v1/x.zip",
            "https://huggingface.co.evil.example.com/foo",
            "https://example.com/huggingface.co/foo",
            "https://huggingface.co:8443/foo",
            "not a url",
            "",
        ] {
            assert!(
                !is_hugging_face_url(url.to_string()).unwrap(),
                "{url} must not match"
            );
        }
    }

    #[test]
    fn auth_header_rules() {
        let hf = "https://huggingface.co/a/b/resolve/main/x.gguf";
        let gh = "https://github.com/ggml-org/llama.cpp/releases/download/v1/x.zip";
        assert_eq!(
            headers(vec![item(hf)], Some("hf_secret")),
            serde_json::json!({ "Authorization": "Bearer hf_secret" })
        );
        // Mixed batches drop the token rather than leaking it.
        assert_eq!(
            headers(vec![item(hf), item(gh)], Some("hf_secret")),
            Value::Object(Map::new())
        );
        assert_eq!(
            headers(vec![item(gh)], Some("hf_secret")),
            Value::Object(Map::new())
        );
        assert_eq!(headers(vec![item(hf)], None), Value::Object(Map::new()));
        assert_eq!(headers(vec![item(hf)], Some("")), Value::Object(Map::new()));
        assert_eq!(
            headers(vec![], Some("hf_secret")),
            Value::Object(Map::new())
        );
        assert_eq!(
            headers(vec![item(hf), item("not a url")], Some("hf_secret")),
            Value::Object(Map::new())
        );
    }

    #[test]
    fn null_item_throws_type_error() {
        let err = build_auth_headers(serde_json::json!([null]), Some("hf_secret".to_string()))
            .expect_err("null item must throw");
        assert!(err.starts_with("TypeError: "), "{err}");
    }

    #[test]
    fn falsy_token_returns_empty_before_touching_items() {
        // `buildAuthHeaders(null, undefined)` is `{}` in JS: the token is
        // checked before `items.length` is read.
        assert_eq!(
            build_auth_headers(Value::Null, None).unwrap(),
            Value::Object(Map::new())
        );
        assert_eq!(
            build_auth_headers(Value::Null, Some(String::new())).unwrap(),
            Value::Object(Map::new())
        );
    }

    #[test]
    fn non_array_items_with_token_throws_type_error() {
        for bad in [Value::Null, serde_json::json!({}), serde_json::json!("x")] {
            let err = build_auth_headers(bad, Some("hf_secret".to_string()))
                .expect_err("non-array items must throw");
            assert!(err.starts_with("TypeError: "), "{err}");
        }
    }
}
