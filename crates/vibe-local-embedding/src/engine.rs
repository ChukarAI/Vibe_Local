//! The Rust port of `engine-sync.ts`.
//!
//! Gated by rust-anything as Wave G (see `lib.rs` for the numbers).
//! Port notes (behaviour kept as-is):
//! - `upstreamBuildOf`'s `/^b(\d+)(?:\/|$)/` uses an ASCII-only `\d`: the
//!   port matches ASCII digits explicitly, not the Unicode-aware `\d` of
//!   the `regex` crate. `Number(...)` of the digits is an `f64` parse, which
//!   rounds and overflows to infinity exactly as JS does.
//! - `isEmbeddingHostSupported` takes the OS as an explicit parameter (see
//!   the extraction header): the original reads the build-defined globals
//!   `IS_MACOS` / `IS_WINDOWS` / `IS_LINUX`. The truth table is unchanged;
//!   `'other'` is any host where none of the three flags is set — including
//!   Android, where the original falls through to `return false` (except
//!   for an unreported arch, which counts as supported).
//! - Rust `str::trim` also trims U+0085 (NEL), which JS `trim` does not.
//!   No recorded input contains it; the difference is noted, not chased.
//! - The `EMBEDDING_ENGINE_UI` updater is empty (`{}`) for
//!   `llamacpp-upstream`; the port keeps it as a unit field.

use crate::js;

/// The provider that runs embedding models: its settings page and its backend updater.
pub const EMBEDDING_ENGINE: &str = "llamacpp-upstream";

/// The backend updater and name in the UI for the embedding engine. The
/// updater config is empty for stock llama.cpp.
#[derive(Debug, PartialEq)]
pub struct EmbeddingEngineUi {
    pub updater_is_empty: bool,
    pub name: &'static str,
}

pub const EMBEDDING_ENGINE_UI: EmbeddingEngineUi = EmbeddingEngineUi {
    updater_is_empty: true,
    name: "llama.cpp",
};

/// `b11436` or `b11436/macos-arm64` → 11436; a fork or legacy tag → `undefined`.
/// Port of `upstreamBuildOf` (`engine-sync.ts:40`).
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

fn ready() -> serde_json::Value {
    serde_json::json!({ "kind": "ready" })
}

fn needs_update(required: &str) -> serde_json::Value {
    serde_json::json!({ "kind": "needs_update", "required": required })
}

/// Port of `upstreamEngineReadiness` (`engine-sync.ts:58`).
pub fn upstream_engine_readiness(
    min_engine: Option<String>,
    version_backend: Option<String>,
) -> Result<serde_json::Value, String> {
    let Some(min) = min_engine.as_deref().filter(|s| !s.is_empty()) else {
        return Ok(ready());
    };
    let need = upstream_build_of(Some(min.to_string()))?;
    let have = upstream_build_of(version_backend)?;
    match (need, have) {
        (Some(need), Some(have)) if have < need => Ok(needs_update(min)),
        _ => Ok(ready()),
    }
}

/// Read a property the way JS does: `undefined` for a missing key, for a
/// non-object base, and for the `{"$undefined": true}` wire marker.
fn prop<'a>(value: &'a serde_json::Value, key: &str) -> Option<&'a serde_json::Value> {
    let found = value.as_object()?.get(key)?;
    if js::is_undefined(found) {
        None
    } else {
        Some(found)
    }
}

/// The `min_engine` value as `upstreamEngineReadiness` sees it: `None` when
/// the `!minEngine` check takes the `ready` branch (missing, `null`,
/// `false`, `""`, `0`, `NaN`), the text to check when it is a string, and
/// an error when a truthy non-string reaches `.trim()`. A `$num`-marked
/// `NaN` or `$utf16`-marked string can only arrive from a JS value the
/// catalog type (`min_engine: string`) never holds; those take the trim
/// error rather than a second marker round-trip.
fn min_engine_text(value: Option<&serde_json::Value>) -> Result<Option<String>, String> {
    const TRIM_ERROR: &str = "TypeError: (intermediate value).trim is not a function";
    match value {
        None | Some(serde_json::Value::Null) | Some(serde_json::Value::Bool(false)) => Ok(None),
        Some(serde_json::Value::String(s)) => Ok(if s.is_empty() { None } else { Some(s.clone()) }),
        Some(serde_json::Value::Number(n))
            if n.as_f64().is_some_and(|n| n == 0.0 || n.is_nan()) =>
        {
            Ok(None)
        }
        Some(_) => Err(TRIM_ERROR.to_string()),
    }
}

/// Port of `embeddingEngineReadiness` (`engine-sync.ts:73`).
pub fn embedding_engine_readiness(
    model: serde_json::Value,
    version_backend: Option<String>,
) -> Result<serde_json::Value, String> {
    let min_engine = match &model {
        serde_json::Value::Null => {
            return Err(
                "TypeError: Cannot read properties of null (reading 'min_engine')".to_string(),
            );
        }
        _ => prop(&model, "min_engine"),
    };
    match min_engine_text(min_engine)? {
        None => Ok(ready()),
        Some(min) => upstream_engine_readiness(Some(min), version_backend),
    }
}

/// Port of `isArmArch` (`engine-sync.ts:81`).
pub fn is_arm_arch(arch: Option<String>) -> Result<bool, String> {
    let a = arch.as_deref().unwrap_or("").to_lowercase();
    Ok(a.contains("arm") || a.contains("aarch"))
}

/// Port of `isDecisionHostSupported` (`engine-sync.ts:93`).
pub fn is_decision_host_supported(
    arch: Option<String>,
    engine: String,
    os: String,
) -> Result<bool, String> {
    // `if (!arch)`: an unreported arch — `undefined` or `""` — counts as supported.
    if arch.as_deref().is_none_or(|s| s.is_empty()) {
        return Ok(true);
    }
    let arm = is_arm_arch(arch)?;
    // The original reads the build-defined `IS_MACOS` / `IS_WINDOWS` /
    // `IS_LINUX` globals; the port takes the OS as `"macos" | "windows" |
    // "linux" | "other"`, where `"other"` is any host where none of the
    // three flags is set — including Android.
    Ok(match os.as_str() {
        "macos" => arm,
        "windows" => engine == "llamacpp-upstream" || !arm,
        "linux" => !arm,
        _ => false,
    })
}

/// Port of `isEmbeddingHostSupported` (`engine-sync.ts:112`).
pub fn is_embedding_host_supported(arch: Option<String>, os: String) -> Result<bool, String> {
    is_decision_host_supported(arch, EMBEDDING_ENGINE.to_string(), os)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn check_readiness(min: &str, have: &str, required: Option<&str>) {
        let got = upstream_engine_readiness(Some(min.to_string()), Some(have.to_string())).unwrap();
        match required {
            Some(req) => {
                assert_eq!(got["kind"], "needs_update");
                assert_eq!(got["required"], req);
            }
            None => assert_eq!(got["kind"], "ready"),
        }
    }

    fn check_build(tag: &str, want: Option<f64>) {
        assert_eq!(
            upstream_build_of(Some(tag.to_string())).unwrap(),
            want,
            "{tag}"
        );
    }

    fn check_host(arch: &str, engine: &str, os: &str, expected: bool) {
        let got = is_decision_host_supported(Some(arch.into()), engine.into(), os.into()).unwrap();
        assert_eq!(got, expected, "{arch} {engine} on {os}");
    }

    #[test]
    fn readiness_cases() {
        check_readiness("b11454", "b11443/macos-arm64", Some("b11454"));
        check_readiness("b11443", "b11370/win-cuda-12.4-x64", Some("b11443"));
        check_readiness("b11454", "b11454/macos-arm64", None);
        check_readiness("b11443", "b11463/linux-vulkan-x64", None);
        check_readiness("b11443", "b10269-1.7.0/macos-arm64", None);
        check_readiness("b11454", "b11454", None);
        check_readiness("b11454", "b11453", Some("b11454"));
        let ready = json!({"kind": "ready"});
        assert_eq!(
            upstream_engine_readiness(None, Some("b11443".into())).unwrap(),
            ready.clone()
        );
        assert_eq!(
            upstream_engine_readiness(Some("".into()), None).unwrap(),
            ready
        );
        let model = json!({"min_engine": "b11454"});
        let got = embedding_engine_readiness(model, Some("b11443/macos-arm64".into())).unwrap();
        assert_eq!(got, json!({"kind": "needs_update", "required": "b11454"}));
        let err = embedding_engine_readiness(serde_json::Value::Null, None).unwrap_err();
        let want = "TypeError: Cannot read properties of null (reading 'min_engine')";
        assert!(err.starts_with(want));
    }

    #[test]
    fn build_of_parses_only_stock_build_tags() {
        check_build("b11454/macos-arm64", Some(11454.0));
        check_build("b11443", Some(11443.0));
        check_build("  b11454/macos-arm64  ", Some(11454.0));
        check_build("b10269-1.7.0/macos-arm64", None);
        check_build("11454", None);
        check_build("B11454/macos-arm64", None);
        check_build("b", None);
        assert_eq!(upstream_build_of(None).unwrap(), None);
        assert_eq!(upstream_build_of(Some(String::new())).unwrap(), None);
    }

    #[test]
    fn runs_on_stock_llama_cpp_with_its_default_updater() {
        assert_eq!(EMBEDDING_ENGINE, "llamacpp-upstream");
        assert_eq!(EMBEDDING_ENGINE_UI.name, "llama.cpp");
    }

    #[test]
    fn host_support_truth_table() {
        check_host("aarch64", "llamacpp-upstream", "macos", true);
        check_host("x86_64", "llamacpp-upstream", "macos", false);
        check_host("aarch64", "llamacpp", "macos", true);
        check_host("x86_64", "llamacpp", "macos", false);
        check_host("x86_64", "llamacpp-upstream", "windows", true);
        check_host("aarch64", "llamacpp-upstream", "windows", true);
        check_host("aarch64", "llamacpp", "windows", false);
        check_host("x86_64", "llamacpp", "windows", true);
        check_host("x86_64", "llamacpp-upstream", "linux", true);
        check_host("aarch64", "llamacpp-upstream", "linux", false);
        check_host("aarch64", "llamacpp-upstream", "other", false);
        check_host("x86_64", "llamacpp-upstream", "other", false);
        // An arch not reported yet counts as supported, on any host.
        assert!(is_embedding_host_supported(None, "macos".into()).unwrap());
        assert!(is_embedding_host_supported(None, "other".into()).unwrap());
        // Android reports no host support: the original reads three desktop
        // globals, none of which is set there.
        assert!(!is_embedding_host_supported(Some("aarch64".into()), "other".into()).unwrap());
    }

    #[test]
    fn is_arm_arch_matches_arm64_and_aarch64() {
        assert!(is_arm_arch(Some("aarch64".into())).unwrap());
        assert!(is_arm_arch(Some("ARM64".into())).unwrap());
        assert!(!is_arm_arch(Some("x86_64".into())).unwrap());
        assert!(!is_arm_arch(None).unwrap());
    }
}
