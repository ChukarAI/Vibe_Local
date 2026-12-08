//! The Rust port of `platform-sync.ts`.
//!
//! Gated by rust-anything as Wave H (see the crate `lib.rs` for the numbers).
//! Port notes (behaviour kept as-is):
//! - `isDecisionHostSupported` takes the OS as an explicit parameter (see
//!   the extraction header): the original reads the build-defined globals
//!   `IS_MACOS` / `IS_WINDOWS` / `IS_LINUX`. The truth table is unchanged;
//!   `'other'` is any host where none of the three flags is set — including
//!   Android, where the original falls through to `return false` (except
//!   for an unreported arch, which counts as supported).
//! - `engine` defaults to `'llamacpp'` in the original, so a missing engine
//!   (`None` here) reads as the bundled engine.
//! - `isArmArch` lowercases with Rust's Unicode `to_lowercase`, as JS
//!   `toLowerCase` does; the recorded regex-trap cases (Turkish i, Kelvin
//!   sign) pin the shared cases.

/// Matches `arm64`, `aarch64`. Port of `isArmArch` (`platform-sync.ts:33`).
pub fn is_arm_arch(arch: Option<String>) -> Result<bool, String> {
    let a = arch.as_deref().unwrap_or("").to_lowercase();
    Ok(a.contains("arm") || a.contains("aarch"))
}

/// Port of `isDecisionHostSupported` (`platform-sync.ts:49`).
pub fn is_decision_host_supported(
    arch: Option<String>,
    engine: Option<String>,
    os: String,
) -> Result<bool, String> {
    // `if (!arch)`: an unreported arch — `undefined` or `""` — counts as supported.
    if arch.as_deref().is_none_or(|s| s.is_empty()) {
        return Ok(true);
    }
    let arm = is_arm_arch(arch)?;
    let engine = engine.as_deref().unwrap_or("llamacpp");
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

/// Port of `isAnyDecisionHostSupported` (`platform-sync.ts:63`).
pub fn is_any_decision_host_supported(arch: Option<String>, os: String) -> Result<bool, String> {
    Ok(
        is_decision_host_supported(arch.clone(), Some("llamacpp".into()), os.clone())?
            || is_decision_host_supported(arch, Some("llamacpp-upstream".into()), os)?,
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    fn supported(arch: &str, engine: &str, os: &str) -> bool {
        is_decision_host_supported(Some(arch.into()), Some(engine.into()), os.into()).unwrap()
    }

    #[test]
    fn arm_arch_matches() {
        for (arch, expected) in [
            ("aarch64", true),
            ("arm64", true),
            ("ARM64", true),
            ("AArch64", true),
            ("armv7", true),
            ("aarch", true),
            ("ARM", true),
            ("x86_64", false),
            ("x64", false),
            ("riscv64", false),
            ("", false),
        ] {
            assert_eq!(is_arm_arch(Some(arch.into())).unwrap(), expected, "{arch}");
        }
        assert!(!is_arm_arch(None).unwrap());
    }

    #[test]
    fn host_support_truth_table() {
        // (arch, engine, os, expected) — the full matrix from the test suite.
        for (arch, engine, os, expected) in [
            ("aarch64", "llamacpp", "macos", true),
            ("x86_64", "llamacpp", "macos", false),
            ("x86_64", "llamacpp", "windows", true),
            ("aarch64", "llamacpp", "windows", false),
            ("x86_64", "llamacpp", "linux", true),
            ("aarch64", "llamacpp", "linux", false),
            ("aarch64", "llamacpp-upstream", "windows", true),
            ("x86_64", "llamacpp-upstream", "macos", false),
            ("aarch64", "llamacpp-upstream", "linux", false),
            ("x86_64", "llamacpp-upstream", "linux", true),
            ("aarch64", "llamacpp", "other", false),
            ("x86_64", "llamacpp-upstream", "other", false),
            ("aarch64-linux-android", "llamacpp", "other", false),
            ("aarch64-linux-android", "llamacpp-upstream", "other", false),
        ] {
            assert_eq!(
                supported(arch, engine, os),
                expected,
                "{arch} {engine} {os}"
            );
        }
        // An arch not reported yet counts as supported, on every OS.
        for os in ["macos", "windows", "linux", "other"] {
            assert!(
                is_decision_host_supported(None, Some("llamacpp".into()), os.into()).unwrap(),
                "{os}"
            );
            assert!(
                is_decision_host_supported(Some("".into()), Some("llamacpp".into()), os.into())
                    .unwrap(),
                "{os}"
            );
        }
        // The default engine is the bundled engine.
        assert!(
            is_decision_host_supported(Some("aarch64".into()), None, "windows".into()).unwrap()
                == supported("aarch64", "llamacpp", "windows")
        );
    }

    #[test]
    fn any_engine_support() {
        for (arch, os, expected) in [
            ("aarch64", "macos", true),
            ("x86_64", "macos", false),
            ("aarch64", "windows", true),
            ("x86_64", "windows", true),
            ("aarch64", "linux", false),
            ("x86_64", "linux", true),
            ("aarch64", "other", false),
            ("x86_64", "other", false),
        ] {
            assert_eq!(
                is_any_decision_host_supported(Some(arch.into()), os.into()).unwrap(),
                expected,
                "{arch} {os}"
            );
        }
    }
}
