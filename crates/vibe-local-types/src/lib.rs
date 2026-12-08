//! Serde data model for chat threads, messages and inference requests.
//!
//! Ported from the reference app's `core/src/types/{message, thread, inference}`
//! (reference clone at HEAD `2c4f6d2`) as Wave C Job 1. End state is
//! `replace`: these types are the Rust engine's data model, and Kotlin
//! consumes them via JNI/JSON. No TypeScript caller survives in this app.
//!
//! # Why this crate is handwritten, not `rust-anything bridge` output
//!
//! The unit exports types, enums and interfaces only — no functions — so
//! `rust-anything bridge` refuses it:
//! `error: unit 'core/src/types/message/' exports no functions; bridge a unit
//! with an exported function API` (same for `thread/` and `inference/`, and
//! for a single file). `record` / `diff` / `bench` / `gate` therefore have no
//! recorded cases to run against this unit. Verification instead is:
//!
//! * Rust tests in each module pinning every enum variant's wire string to
//!   the value the TypeScript source declares (the same assertions the
//!   reference's own test suites make), and
//! * serde round-trip tests over real-world JSON payloads for every type.
//!
//! The three import-free enum files were also executed under Node
//! (`--experimental-transform-types`) from the scratch copy and their values
//! match the source literals exactly; the remaining enums are literal-valued
//! string enums in the source, so source-reading is the oracle for them.
//!
//! # Deliberate mappings from TypeScript
//!
//! * `number` timestamps (`created_at`, `completed_at`, `created`,
//!   `updated`) are `i64`: the values are Unix seconds, and `f64` would
//!   re-serialize `1765000000` as `1765000000.0`, changing the JSON wire
//!   form.
//! * `attachments?: Array<Attachment> | null` is
//!   `Option<Option<Vec<Attachment>>>` so absent, `null` and `[]` stay
//!   distinct, as they are in TypeScript.
//! * `Record<string, unknown>` is `serde_json::Map<String, Value>`;
//!   bare `unknown` is `serde_json::Value`.
//! * Every enum variant carries an explicit `#[serde(rename)]` with its
//!   exact TypeScript string value, so the wire form is visible in source
//!   and cannot drift with a `rename_all` rule.
//!
//! # Forward references (not this unit)
//!
//! `message` and `thread` reference types owned by the `model` and
//! `assistant` units, which land separately. Until then they are
//! `serde_json::Value` aliases below: the JSON passes through unvalidated,
//! and the alias becomes a real struct when its home unit lands.

pub mod inference;
pub mod message;
pub mod thread;

pub use inference::{
    ChatCompletionMessage, ChatCompletionMessageContent, ChatCompletionMessageContentDoc,
    ChatCompletionMessageContentImage, ChatCompletionMessageContentPart,
    ChatCompletionMessageContentText, ChatCompletionMessageContentType, ChatCompletionRole,
    InferenceEvent, InferenceInterface,
};
pub use message::{
    Attachment, AttachmentTool, ContentType, ContentValue, ErrorCode, ImageContentValue,
    IncompleteDetails, IncompleteReason, MessageEvent, MessageFunction, MessageInterface,
    MessageRequest, MessageRequestType, MessageStatus, MessageTool, ThreadContent, ThreadMessage,
};
pub use thread::{Thread, ThreadAssistantInfo, ThreadInterface, ThreadState};

/// `ModelInfo` from `core/src/types/model` (`modelEntity.ts`).
///
/// Forward reference: the `model` unit is ported separately. Until then the
/// value passes through as JSON. `MessageRequest.model` and
/// `ThreadAssistantInfo.model` use this alias.
pub type ModelInfo = serde_json::Value;

/// `AssistantTool` from `core/src/types/assistant` (`assistantEntity.ts`).
///
/// Forward reference: the `assistant` unit is ported separately. Until then
/// the value passes through as JSON. `ThreadAssistantInfo.tools` uses this
/// alias.
pub type AssistantTool = serde_json::Value;

/// `CodeInterpreterTool` from `core/src/types/assistant`
/// (`assistantEntity.ts`): `{ type: 'code_interpreter' }`.
///
/// Forward reference: the `assistant` unit is ported separately. Until then
/// the value passes through as JSON. `AttachmentTool::CodeInterpreter` uses
/// this alias.
pub type CodeInterpreterTool = serde_json::Value;
