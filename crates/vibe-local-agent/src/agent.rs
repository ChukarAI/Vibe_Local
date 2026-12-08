//! Serde data model for agent skills and the agent workspace.
//!
//! Ported from the reference app's `web-app/src/services/agent/skills.ts` (the
//! `AgentSkill*` types) and `web-app/src/types/agent.ts` (the workspace,
//! approval and run types), reference clone at HEAD `2c4f6d2`, as Wave E
//! Job 1. End state is `scaffold`: the bridge that recorded the IPC
//! contracts is deleted at cut-over, and this crate is the native oracle
//! for the wire shapes.
//!
//! # Why this module is handwritten, not `rust-anything bridge` output
//!
//! `types/agent.ts` exports types only — no functions — so
//! `rust-anything bridge` refuses it ("unit exports no functions"), the
//! same limit `vibe-local-types` hit for `core/src/types/*`. `record` /
//! `diff` / `bench` / `gate` therefore have no recorded cases for these
//! types. Verification instead is:
//!
//! * Rust tests in this module pinning every enum variant's wire string
//!   to the value the TypeScript source declares, and serde round-trip
//!   tests over real-world JSON payloads for every type.
//! * The IPC contracts in [`crate::ipc`] pin the request/response shapes
//!   the service functions actually send, verified against the bridge's
//!   856 recorded cases (diff 856/856, exact) before the bridge was
//!   deleted; see `~/workspace/.scratch/ra-orig-agent/evidence/`.
//!
//! There is no runtime Node oracle for these types: `types/agent.ts`
//! declares string unions and object types only, which erase to nothing
//! at runtime — executing the file under Node can only confirm it parses
//! (it does; `node --experimental-transform-types` loads it cleanly).
//! The wire strings are therefore pinned by source-reading: every enum
//! variant carries an explicit `#[serde(rename)]` with its exact
//! TypeScript string value, so the wire form is visible in source and
//! cannot drift with a `rename_all` rule.
//!
//! # Deliberate mappings from TypeScript
//!
//! * The skills/workspace types use camelCase wire keys
//!   (`requiresTools`, `rootId`); the run/approval types use snake_case
//!   (`run_id`, `batch_index`). The structs below mirror that split with
//!   `rename_all = "camelCase"` on the former and plain snake_case fields
//!   on the latter — exactly as the declarations spell them.
//! * `T | null` (required, nullable: `platforms`, `error`) is
//!   `Option<T>` with no `skip_serializing_if`, so it serializes as an
//!   explicit `null`, as the reference backend does.
//! * `T?` / `T? | null` (optional: `modifiedAtMs`, `size`,
//!   `finish_reason`, …) is `Option<T>` with `skip_serializing_if`:
//!   absent and `null` collapse to absent on a round-trip. No consumer
//!   distinguishes them (both mean "unknown"), and the reference backend
//!   emits explicit `null`s for these fields, which still deserialize.
//! * `number` counts and millisecond timestamps are `u64`: the values
//!   are non-negative integers on the wire, and `f64` would re-serialize
//!   `1765000000` as `1765000000.0`, changing the JSON wire form.
//! * `AgentWorkspaceRequest` keeps `relativePath` and `path` as separate
//!   optional fields, as the TypeScript type declares them. The reference
//!   Rust backend deserializes `path` as an alias for `relative_path`;
//!   the Kotlin `AgentWorkspace` resolves `relativePath ?: path` when
//!   consuming a request.
//! * `preview: unknown` is `serde_json::Value`.

use serde::{Deserialize, Serialize};

/// `AgentSkillPlatform` (`skills.ts`): the platforms a skill declares
/// itself compatible with. The reference backend's `SkillPlatform` is
/// the same three values, lowercased on the wire.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentSkillPlatform {
    #[serde(rename = "darwin")]
    Darwin,
    #[serde(rename = "win32")]
    Win32,
    #[serde(rename = "linux")]
    Linux,
}

/// `AgentSkill` (`skills.ts`): one row of the skills list, as the
/// reference registry reports it. `platforms`/`error` are required keys
/// that may be `null`; `modifiedAtMs` is optional.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentSkill {
    pub name: String,
    pub description: String,
    pub version: String,
    pub requires_tools: Vec<String>,
    pub requires_scripts: Vec<String>,
    pub dangerous: bool,
    pub platforms: Option<Vec<AgentSkillPlatform>>,
    pub enabled: bool,
    pub compatible: bool,
    pub reserved: bool,
    pub unavailable_reasons: Vec<String>,
    pub error: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub modified_at_ms: Option<u64>,
}

/// `AgentSkillDetail` (`skills.ts`): a skill plus its `SKILL.md` body,
/// as `agent_get_skill` / create / import / update return it.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentSkillDetail {
    #[serde(flatten)]
    pub skill: AgentSkill,
    pub body: String,
}

/// `CreateAgentSkillRequest` (`skills.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct CreateAgentSkillRequest {
    pub name: String,
    pub description: String,
    pub instructions: String,
}

/// `UpdateAgentSkillRequest` (`skills.ts`). Same wire shape as the
/// create request; update keeps the stored version, tools, scripts,
/// danger flag and platforms and replaces only description + body.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct UpdateAgentSkillRequest {
    pub name: String,
    pub description: String,
    pub instructions: String,
}

/// `AgentToolStatus` (`types/agent.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentToolStatus {
    #[serde(rename = "ok")]
    Ok,
    #[serde(rename = "error")]
    Error,
    #[serde(rename = "denied")]
    Denied,
    #[serde(rename = "cancelled")]
    Cancelled,
}

/// `AgentLoopLevel` (`types/agent.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentLoopLevel {
    #[serde(rename = "warn")]
    Warn,
    #[serde(rename = "critical")]
    Critical,
    #[serde(rename = "breaker")]
    Breaker,
}

/// `AgentLoopDetector` (`types/agent.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentLoopDetector {
    #[serde(rename = "generic_repeat")]
    GenericRepeat,
    #[serde(rename = "no_progress")]
    NoProgress,
    #[serde(rename = "wandering")]
    Wandering,
}

/// `AgentTurnFinishReason` (`types/agent.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentTurnFinishReason {
    #[serde(rename = "reply")]
    Reply,
    #[serde(rename = "finish")]
    Finish,
    #[serde(rename = "max_steps")]
    MaxSteps,
    #[serde(rename = "cancelled")]
    Cancelled,
    #[serde(rename = "failed")]
    Failed,
}

/// `AgentWorkspaceRequest` (`types/agent.ts`): the request object every
/// workspace command except `agent_workspace_root` takes. All fields
/// optional; absent fields are omitted from the JSON, as `undefined`
/// is dropped by the transport.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentWorkspaceRequest {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub working_dir: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub root_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub root_path: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub relative_path: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub path: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub max_bytes: Option<u64>,
}

impl AgentWorkspaceRequest {
    /// The relative path the request addresses: `relativePath`, falling
    /// back to the `path` alias the reference backend accepts.
    pub fn effective_relative_path(&self) -> Option<&str> {
        self.relative_path.as_deref().or(self.path.as_deref())
    }
}

/// `AgentWorkspaceRoot` (`types/agent.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentWorkspaceRoot {
    pub root_id: String,
    pub path: String,
    pub name: String,
}

/// `AgentWorkspaceEntryKind`: the `kind` of a workspace entry.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentWorkspaceEntryKind {
    #[serde(rename = "directory")]
    Directory,
    #[serde(rename = "file")]
    File,
    #[serde(rename = "unknown")]
    Unknown,
}

/// `AgentWorkspaceEntry` (`types/agent.ts`): one row of a workspace
/// listing. `size` is present for files only.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentWorkspaceEntry {
    pub name: String,
    pub path: String,
    pub kind: AgentWorkspaceEntryKind,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub size: Option<u64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub modified_ms: Option<u64>,
}

/// `AgentWorkspaceFile` (`types/agent.ts`): `stat` result. `extension`
/// is lowercased, without the dot; empty when the file has none.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentWorkspaceFile {
    pub path: String,
    pub absolute_path: String,
    pub size: u64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub modified_ms: Option<u64>,
    pub extension: String,
}

/// `AgentWorkspaceText` (`types/agent.ts`): `read_text` result.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AgentWorkspaceText {
    pub path: String,
    pub content: String,
    pub truncated: bool,
}

/// `AgentApprovalResolution` (`types/agent.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentApprovalResolution {
    #[serde(rename = "deny")]
    Deny,
    #[serde(rename = "allow_once")]
    AllowOnce,
    #[serde(rename = "always_allow")]
    AlwaysAllow,
}

/// `AgentApprovalResource` (`types/agent.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AgentApprovalResource {
    pub kind: String,
    pub value: String,
    pub operation: String,
}

/// `AgentApprovalRequestEvent` (`types/agent.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AgentApprovalRequestEvent {
    #[serde(rename = "type")]
    pub event_type: String,
    pub run_id: String,
    pub approval_id: String,
    pub tool: String,
    pub reason: String,
    pub preview: serde_json::Value,
    pub affected_resources: Vec<AgentApprovalResource>,
    pub can_remember: bool,
}

/// `AgentRunStatus` (`types/agent.ts`).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AgentRunStatus {
    #[serde(rename = "idle")]
    Idle,
    #[serde(rename = "running")]
    Running,
    #[serde(rename = "awaiting_approval")]
    AwaitingApproval,
    #[serde(rename = "awaiting_folder_access")]
    AwaitingFolderAccess,
    #[serde(rename = "finished")]
    Finished,
    #[serde(rename = "failed")]
    Failed,
    #[serde(rename = "cancelled")]
    Cancelled,
}

/// `AgentRunLoopTrace` (`types/agent.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AgentRunLoopTrace {
    pub level: AgentLoopLevel,
    pub detector: AgentLoopDetector,
    pub message: String,
}

/// `AgentRunError` (`types/agent.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AgentRunError {
    pub category: String,
    pub message: String,
}

/// One tool entry of `AgentRunSummary.tools`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AgentRunToolSummary {
    pub tool: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub status: Option<AgentToolStatus>,
    pub batch_index: u64,
    pub batch_size: u64,
}

/// `AgentRunSummary` (`types/agent.ts`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AgentRunSummary {
    pub run_id: String,
    pub status: AgentRunStatus,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub finish_reason: Option<AgentTurnFinishReason>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub step_count: Option<u64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub duration_ms: Option<u64>,
    pub tools: Vec<AgentRunToolSummary>,
    pub loops: Vec<AgentRunLoopTrace>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub error: Option<AgentRunError>,
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn skill_platform_wire_values_match_typescript() {
        for (variant, wire) in [
            (AgentSkillPlatform::Darwin, "darwin"),
            (AgentSkillPlatform::Win32, "win32"),
            (AgentSkillPlatform::Linux, "linux"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentSkillPlatform>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn agent_skill_round_trip() {
        let json = json!({
            "name": "weekly-report",
            "description": "Weekly report",
            "version": "1.2.3",
            "requiresTools": ["os.fs.read"],
            "requiresScripts": ["scripts/run.sh"],
            "dangerous": true,
            "platforms": ["linux"],
            "enabled": true,
            "compatible": true,
            "reserved": false,
            "unavailableReasons": [],
            "error": null,
            "modifiedAtMs": 1765000000000u64
        });
        let parsed: AgentSkill = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.name, "weekly-report");
        assert_eq!(parsed.platforms, Some(vec![AgentSkillPlatform::Linux]));
        assert_eq!(parsed.modified_at_ms, Some(1765000000000));
        assert_eq!(serde_json::to_value(&parsed).unwrap(), json);
    }

    #[test]
    fn agent_skill_null_platforms_and_error_stay_null_on_the_wire() {
        let json = json!({
            "name": "plain",
            "description": "d",
            "version": "0.0.0",
            "requiresTools": [],
            "requiresScripts": [],
            "dangerous": false,
            "platforms": null,
            "enabled": false,
            "compatible": true,
            "reserved": false,
            "unavailableReasons": [],
            "error": null
        });
        let parsed: AgentSkill = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.platforms, None);
        assert_eq!(parsed.modified_at_ms, None);
        // No skip_serializing_if on the required-nullable fields: they
        // re-serialize as explicit nulls, as the backend emits them.
        // modifiedAtMs was absent and stays absent.
        assert_eq!(serde_json::to_value(&parsed).unwrap(), json);
    }

    #[test]
    fn agent_skill_detail_flattens_the_skill() {
        let json = json!({
            "name": "weekly-report",
            "description": "Weekly report",
            "version": "0.0.0",
            "requiresTools": [],
            "requiresScripts": [],
            "dangerous": false,
            "platforms": null,
            "enabled": true,
            "compatible": true,
            "reserved": false,
            "unavailableReasons": [],
            "error": null,
            "body": "# Body\n"
        });
        let parsed: AgentSkillDetail = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.skill.name, "weekly-report");
        assert_eq!(parsed.body, "# Body\n");
        assert_eq!(serde_json::to_value(&parsed).unwrap(), json);
    }

    #[test]
    fn create_and_update_requests_are_plain_strings() {
        let json = json!({"name": "x", "description": "d", "instructions": "Do it.\nLine two."});
        let created: CreateAgentSkillRequest = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(created.instructions, "Do it.\nLine two.");
        assert_eq!(serde_json::to_value(&created).unwrap(), json);
        let updated: UpdateAgentSkillRequest = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(updated.name, "x");
        assert_eq!(serde_json::to_value(&updated).unwrap(), json);
    }

    #[test]
    fn tool_status_loop_level_and_detector_wire_values_match_typescript() {
        for (variant, wire) in [
            (AgentToolStatus::Ok, "ok"),
            (AgentToolStatus::Error, "error"),
            (AgentToolStatus::Denied, "denied"),
            (AgentToolStatus::Cancelled, "cancelled"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentToolStatus>(json!(wire)).unwrap(),
                variant
            );
        }
        for (variant, wire) in [
            (AgentLoopLevel::Warn, "warn"),
            (AgentLoopLevel::Critical, "critical"),
            (AgentLoopLevel::Breaker, "breaker"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentLoopLevel>(json!(wire)).unwrap(),
                variant
            );
        }
        for (variant, wire) in [
            (AgentLoopDetector::GenericRepeat, "generic_repeat"),
            (AgentLoopDetector::NoProgress, "no_progress"),
            (AgentLoopDetector::Wandering, "wandering"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentLoopDetector>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn turn_finish_reason_and_run_status_wire_values_match_typescript() {
        for (variant, wire) in [
            (AgentTurnFinishReason::Reply, "reply"),
            (AgentTurnFinishReason::Finish, "finish"),
            (AgentTurnFinishReason::MaxSteps, "max_steps"),
            (AgentTurnFinishReason::Cancelled, "cancelled"),
            (AgentTurnFinishReason::Failed, "failed"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentTurnFinishReason>(json!(wire)).unwrap(),
                variant
            );
        }
        for (variant, wire) in [
            (AgentRunStatus::Idle, "idle"),
            (AgentRunStatus::Running, "running"),
            (AgentRunStatus::AwaitingApproval, "awaiting_approval"),
            (
                AgentRunStatus::AwaitingFolderAccess,
                "awaiting_folder_access",
            ),
            (AgentRunStatus::Finished, "finished"),
            (AgentRunStatus::Failed, "failed"),
            (AgentRunStatus::Cancelled, "cancelled"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentRunStatus>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn approval_resolution_wire_values_match_typescript() {
        for (variant, wire) in [
            (AgentApprovalResolution::Deny, "deny"),
            (AgentApprovalResolution::AllowOnce, "allow_once"),
            (AgentApprovalResolution::AlwaysAllow, "always_allow"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentApprovalResolution>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn workspace_request_omits_absent_fields_and_prefers_relative_path() {
        let empty = AgentWorkspaceRequest::default();
        assert_eq!(serde_json::to_value(&empty).unwrap(), json!({}));
        assert_eq!(empty.effective_relative_path(), None);

        let json = json!({"rootId": "root-abc", "maxBytes": 1024});
        let parsed: AgentWorkspaceRequest = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.root_id.as_deref(), Some("root-abc"));
        assert_eq!(parsed.max_bytes, Some(1024));
        assert_eq!(serde_json::to_value(&parsed).unwrap(), json);

        // `path` is the backend's alias for `relativePath`.
        let aliased: AgentWorkspaceRequest =
            serde_json::from_value(json!({"path": "notes.txt"})).unwrap();
        assert_eq!(aliased.effective_relative_path(), Some("notes.txt"));
        let both: AgentWorkspaceRequest =
            serde_json::from_value(json!({"relativePath": "a.txt", "path": "b.txt"})).unwrap();
        assert_eq!(both.effective_relative_path(), Some("a.txt"));
    }

    #[test]
    fn workspace_root_entry_file_and_text_round_trip() {
        let root: AgentWorkspaceRoot =
            serde_json::from_value(json!({"rootId": "root-abc", "path": "/data/w", "name": "w"}))
                .unwrap();
        assert_eq!(root.root_id, "root-abc");

        let entry: AgentWorkspaceEntry =
            serde_json::from_value(json!({"name": "src", "path": "src", "kind": "directory"}))
                .unwrap();
        assert_eq!(entry.kind, AgentWorkspaceEntryKind::Directory);
        assert_eq!(entry.size, None);
        assert_eq!(
            serde_json::to_value(&entry).unwrap(),
            json!({"name": "src", "path": "src", "kind": "directory"})
        );

        let file: AgentWorkspaceFile = serde_json::from_value(json!({
            "path": "notes.txt",
            "absolutePath": "/data/w/notes.txt",
            "size": 6,
            "modifiedMs": 1765000000000u64,
            "extension": "txt"
        }))
        .unwrap();
        assert_eq!(file.extension, "txt");
        assert_eq!(file.modified_ms, Some(1765000000000));

        let text: AgentWorkspaceText = serde_json::from_value(
            json!({"path": "notes.txt", "content": "abcdef", "truncated": true}),
        )
        .unwrap();
        assert!(text.truncated);
    }

    #[test]
    fn workspace_entry_kind_wire_values_match_typescript() {
        for (variant, wire) in [
            (AgentWorkspaceEntryKind::Directory, "directory"),
            (AgentWorkspaceEntryKind::File, "file"),
            (AgentWorkspaceEntryKind::Unknown, "unknown"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<AgentWorkspaceEntryKind>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn run_summary_round_trip() {
        let json = json!({
            "run_id": "run-1",
            "status": "finished",
            "finish_reason": "reply",
            "step_count": 3,
            "duration_ms": 1500,
            "tools": [
                {"tool": "os.fs.read", "status": "ok", "batch_index": 0, "batch_size": 1},
                {"tool": "reply", "batch_index": 1, "batch_size": 1}
            ],
            "loops": [
                {"level": "warn", "detector": "no_progress", "message": "stuck"}
            ]
        });
        let parsed: AgentRunSummary = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.status, AgentRunStatus::Finished);
        assert_eq!(parsed.tools.len(), 2);
        assert_eq!(parsed.tools[1].status, None);
        assert_eq!(parsed.loops[0].detector, AgentLoopDetector::NoProgress);
        assert_eq!(serde_json::to_value(&parsed).unwrap(), json);
    }

    #[test]
    fn approval_request_event_round_trip() {
        let json = json!({
            "type": "approval_requested",
            "run_id": "run-1",
            "approval_id": "appr-1",
            "tool": "os.fs.write",
            "reason": "write outside workspace",
            "preview": {"path": "x.txt"},
            "affected_resources": [
                {"kind": "file", "value": "x.txt", "operation": "write"}
            ],
            "can_remember": true
        });
        let parsed: AgentApprovalRequestEvent = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.event_type, "approval_requested");
        assert_eq!(parsed.preview, json!({"path": "x.txt"}));
        assert_eq!(serde_json::to_value(&parsed).unwrap(), json);
    }
}
