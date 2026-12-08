//! The Rust port of `examples.ts`.
//!
//! Gated by rust-anything as Wave G (see `lib.rs` for the numbers).
//! Port notes (behaviour kept as-is):
//! - The JSON in the commands is built by hand, not via `serde_json::Value`
//!   objects, so the key order stays `model`, `input`, `encoding_format`
//!   exactly as `JSON.stringify` prints it. String escaping follows
//!   `JSON.stringify` (U+2028 / U+2029 pass through raw, ES2019+).
//! - The module constants are ported by hand (`bridge` only bridges
//!   functions) and pinned by the tests below against the TypeScript values.

/// The text after each prefix in the examples. Not translated: it is API
/// input, and an English-only model must not be shown another language.
pub const EMBEDDING_EXAMPLE_TEXT_QUERY: &str = "Why is the sky blue?";
pub const EMBEDDING_EXAMPLE_TEXT_DOCUMENT: &str = "Sunlight scatters in the atmosphere.";

/// Where the key goes when the server needs one; the API page says to replace it.
pub const API_KEY_PLACEHOLDER: &str = "YOUR_API_KEY";

/// The file the image command reads; the API page says to point it at a real one.
pub const IMAGE_FILE_PLACEHOLDER: &str = "photo.jpg";

/// `JSON.stringify` of a string, exactly as a JS engine prints it: `"` and `\` escaped,
/// control characters as `\b` / `\f` / `\n` / `\r` / `\t` or `\u00XX`.
/// U+2028 / U+2029 pass through raw (well-formed `JSON.stringify`, ES2019+),
/// as does every other non-ASCII character.
fn json_stringify_str(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 2);
    out.push('"');
    for c in value.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\u{0008}' => out.push_str("\\b"),
            '\u{000C}' => out.push_str("\\f"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

/// Single-quoted for a POSIX shell: every `'` becomes `'\''`.
fn shell_quote_str(value: &str) -> String {
    format!("'{}'", value.replace('\'', "'\\''"))
}

/// Port of `shellQuote` (`examples.ts:27`).
pub fn shell_quote(value: String) -> Result<serde_json::Value, String> {
    Ok(serde_json::Value::String(shell_quote_str(&value)))
}

/// The `curl` that sends the body arriving on stdin (`body` omitted) or `body` itself.
fn curl(endpoint: &str, auth_required: bool, body: Option<&str>) -> String {
    let mut lines = vec![
        format!("curl -X POST {} \\", shell_quote_str(endpoint)),
        "  -H 'Content-Type: application/json' \\".to_string(),
    ];
    if auth_required {
        lines.push(format!(
            "  -H 'Authorization: Bearer {API_KEY_PLACEHOLDER}' \\"
        ));
    }
    match body {
        None => lines.push("  --data-binary @-".to_string()),
        Some(body) => lines.push(format!("  -d {}", shell_quote_str(body))),
    }
    lines.join("\n")
}

/// Port of `embeddingTextCommand` (`examples.ts:48`).
pub fn embedding_text_command(
    endpoint: String,
    model_id: String,
    query_prefix: String,
    auth_required: bool,
) -> Result<String, String> {
    let body = format!(
        "{{\"model\":{},\"input\":{},\"encoding_format\":\"float\"}}",
        json_stringify_str(&model_id),
        json_stringify_str(&format!("{query_prefix}{EMBEDDING_EXAMPLE_TEXT_QUERY}")),
    );
    Ok(curl(&endpoint, auth_required, Some(&body)))
}

/// Port of `embeddingImageCommand` (`examples.ts:67`).
pub fn embedding_image_command(
    endpoint: String,
    model_id: String,
    auth_required: bool,
) -> Result<String, String> {
    let head = "{\"model\":%s,\"encoding_format\":\"float\",\"input\":[{\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:%s;base64,";
    Ok([
        format!("IMAGE={IMAGE_FILE_PLACEHOLDER}"),
        format!(
            "{{ printf {} {} \"$(file -b --mime-type \"$IMAGE\")\"",
            shell_quote_str(head),
            shell_quote_str(&json_stringify_str(&model_id)),
        ),
        "  base64 < \"$IMAGE\" | tr -d '\\n'".to_string(),
        "  printf '\"}}]}]}'".to_string(),
        format!("}} | {}", curl(&endpoint, auth_required, None)),
    ]
    .join("\n"))
}

#[cfg(test)]
mod tests {
    use super::*;

    const ENDPOINT: &str = "http://127.0.0.1:1337/v1/embeddings";

    #[test]
    fn shell_quote_escapes_single_quotes() {
        assert_eq!(shell_quote_str("it's"), "'it'\\''s'");
        assert_eq!(shell_quote_str(""), "''");
        assert_eq!(shell_quote_str("plain"), "'plain'");
        assert_eq!(shell_quote_str("a'b'c"), "'a'\\''b'\\''c'");
    }

    #[test]
    fn text_command_sends_the_models_own_query_prefix_as_floats() {
        assert_eq!(
            embedding_text_command(
                ENDPOINT.to_string(),
                "embeddinggemma-2".to_string(),
                "task: search result | query: ".to_string(),
                false,
            )
            .unwrap(),
            [
                format!("curl -X POST '{ENDPOINT}' \\"),
                "  -H 'Content-Type: application/json' \\".to_string(),
                "  -d '{\"model\":\"embeddinggemma-2\",\"input\":\"task: search result | query: Why is the sky blue?\",\"encoding_format\":\"float\"}'".to_string(),
            ]
            .join("\n")
        );
    }

    #[test]
    fn text_command_adds_the_key_header_and_no_prefix_for_a_model_without() {
        let command = embedding_text_command(
            ENDPOINT.to_string(),
            "bge-m3".to_string(),
            String::new(),
            true,
        )
        .unwrap();
        assert!(command.contains("-H 'Authorization: Bearer YOUR_API_KEY' \\"));
        assert!(command.contains("\"input\":\"Why is the sky blue?\""));
    }

    #[test]
    fn image_command_streams_through_stdin() {
        let command =
            embedding_image_command(ENDPOINT.to_string(), "embeddinggemma-2".to_string(), true)
                .unwrap();
        assert_eq!(command.split('\n').next().unwrap(), "IMAGE=photo.jpg");
        assert!(command.contains("base64 < \"$IMAGE\""));
        assert!(command.contains("--data-binary @-"));
        assert!(command.contains("-H 'Authorization: Bearer YOUR_API_KEY' \\"));
        assert!(!command.contains('#'));
        assert!(!command.contains("base64,..."));
    }

    #[test]
    fn json_stringify_escapes_like_v8() {
        assert_eq!(json_stringify_str("a\"b\\c"), "\"a\\\"b\\\\c\"");
        assert_eq!(json_stringify_str("line1\nline2"), "\"line1\\nline2\"");
        assert_eq!(json_stringify_str("\u{2028}"), "\"\u{2028}\"");
        assert_eq!(json_stringify_str("\u{2029}"), "\"\u{2029}\"");
        assert_eq!(json_stringify_str("ünïcödé ✓"), "\"ünïcödé ✓\"");
    }
}
