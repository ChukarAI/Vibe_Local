//! The 14 agent IPC contracts: the exact `(command, args)` pair each
//! service function in `web-app/src/services/agent/` sends to the
//! reference app's `invoke`, as pure functions over the wire types in [`crate::agent`].
//!
//! These are the port of the shims, lifted from the gated bridge
//! (`rust/agent-rs/src/port.rs`, diff 856/856 exact, gate passed) and
//! extended to the 8 functions the bridge kept in TypeScript:
//!
//! * the three `void` skill functions (`setAgentSkillEnabled`,
//!   `exportAgentSkill`, `deleteAgentSkill`) — their contracts are pinned
//!   by the unit's own test suite for set/delete, and by source
//!   reading for export, which has no test call;
//! * the five workspace functions — their contracts are pinned by source
//!   reading (the reference IPC shim + the reference Rust backend's `AgentWorkspace*`
//!   request/response shapes).
//!
//! Each function returns the `{"command": ..., "args": ...}` object the
//! reference's mock backend echoes back in the recording — i.e. the pair
//! the shim sent. On Android there is no such IPC layer: the Kotlin
//! `SkillStore` / `AgentWorkspace` are the backend, and these builders
//! are the contract they implement (command names are kept as the
//! identifiers so a future engine-side log can be matched against the
//! reference's command names).
//!
//! Key order is part of the contract: `command` first, then `args`
//! (serde_json `preserve_order` is enabled for this crate), and the args
//! object keeps the reference's field order. `undefined` arguments are
//! dropped: `workspace_root_ipc` omits `path`/`threadId` when they are
//! `None`, and a workspace request serializes only its present fields.
//!
//! The revision bump is NOT in these builders: the mutating skill calls
//! bump [`crate::revision::SkillRevision`] after the backend answers,
//! and the read-only calls do not. See [`crate::revision`].

use serde_json::{Value, json};

use crate::agent::{AgentWorkspaceRequest, CreateAgentSkillRequest, UpdateAgentSkillRequest};

/// The IPC pair for `listAgentSkills`: `agent_list_skills`, no args.
/// Read-only: no revision bump.
pub fn list_skills_ipc() -> Value {
    json!({"command": "agent_list_skills", "args": {}})
}

/// The IPC pair for `getAgentSkill(name)`: `agent_get_skill`, `{ name }`.
/// Read-only: no revision bump.
pub fn get_skill_ipc(name: &str) -> Value {
    json!({"command": "agent_get_skill", "args": {"name": name}})
}

/// The IPC pair for `setAgentSkillEnabled(name, enabled)`:
/// `agent_set_skill_enabled`, `{ name, enabled }`.
/// Mutating: bumps the skill revision after the backend answers.
pub fn set_skill_enabled_ipc(name: &str, enabled: bool) -> Value {
    json!({"command": "agent_set_skill_enabled", "args": {"name": name, "enabled": enabled}})
}

/// The IPC pair for `createAgentSkill(request)`: `agent_create_skill`,
/// `{ request }`. The request is passed verbatim — no validation happens
/// in the shim; the backend rejects bad names / empty instructions.
/// Mutating: bumps the skill revision after the backend answers.
pub fn create_skill_ipc(request: &CreateAgentSkillRequest) -> Value {
    json!({"command": "agent_create_skill", "args": {"request": request}})
}

/// The IPC pair for `importAgentSkill(sourcePath)`: `agent_import_skill`,
/// `{ sourcePath }`. Mutating: bumps the skill revision after the
/// backend answers.
pub fn import_skill_ipc(source_path: &str) -> Value {
    json!({"command": "agent_import_skill", "args": {"sourcePath": source_path}})
}

/// The IPC pair for `updateAgentSkill(request)`: `agent_update_skill`,
/// `{ request }`. Mutating: bumps the skill revision after the backend
/// answers.
pub fn update_skill_ipc(request: &UpdateAgentSkillRequest) -> Value {
    json!({"command": "agent_update_skill", "args": {"request": request}})
}

/// The IPC pair for `exportAgentSkill(name, targetPath)`:
/// `agent_export_skill`, `{ name, targetPath }`.
/// Read-only: no revision bump.
pub fn export_skill_ipc(name: &str, target_path: &str) -> Value {
    json!({"command": "agent_export_skill", "args": {"name": name, "targetPath": target_path}})
}

/// The IPC pair for `deleteAgentSkill(name)`: `agent_delete_skill`,
/// `{ name }`. Mutating: bumps the skill revision after the backend
/// answers.
pub fn delete_skill_ipc(name: &str) -> Value {
    json!({"command": "agent_delete_skill", "args": {"name": name}})
}

/// The IPC pair for `refreshAgentSkills`: `agent_refresh_skills`, no
/// args. Read-only: no revision bump. The backend answers exactly as
/// `agent_list_skills` does.
pub fn refresh_skills_ipc() -> Value {
    json!({"command": "agent_refresh_skills", "args": {}})
}

/// The IPC pair for `resolveAgentWorkspaceRoot(path?, threadId?)`:
/// `agent_workspace_root`, `{ request: { path?, threadId? } }`. The
/// inner object holds only the arguments that were given (`undefined`
/// is dropped by the transport). `path` wins over `threadId` when both
/// are given — the backend matches `(path, _)` first.
/// Read-only: no revision bump.
pub fn workspace_root_ipc(path: Option<&str>, thread_id: Option<&str>) -> Value {
    let mut request = serde_json::Map::new();
    if let Some(path) = path {
        request.insert("path".to_string(), json!(path));
    }
    if let Some(thread_id) = thread_id {
        request.insert("threadId".to_string(), json!(thread_id));
    }
    json!({"command": "agent_workspace_root", "args": {"request": request}})
}

/// The IPC pair for `listAgentWorkspace(request)`:
/// `agent_workspace_list`, `{ request }`.
/// Read-only: no revision bump.
pub fn workspace_list_ipc(request: &AgentWorkspaceRequest) -> Value {
    json!({"command": "agent_workspace_list", "args": {"request": request}})
}

/// The IPC pair for `statAgentWorkspaceFile(request)`:
/// `agent_workspace_stat`, `{ request }`.
/// Read-only: no revision bump.
pub fn workspace_stat_ipc(request: &AgentWorkspaceRequest) -> Value {
    json!({"command": "agent_workspace_stat", "args": {"request": request}})
}

/// The IPC pair for `resolveAgentWorkspacePath(request)`:
/// `agent_workspace_resolve_path`, `{ request }`.
/// Read-only: no revision bump.
pub fn workspace_resolve_path_ipc(request: &AgentWorkspaceRequest) -> Value {
    json!({"command": "agent_workspace_resolve_path", "args": {"request": request}})
}

/// The IPC pair for `readAgentWorkspaceText(request)`:
/// `agent_workspace_read_text`, `{ request }`.
/// Read-only: no revision bump.
pub fn workspace_read_text_ipc(request: &AgentWorkspaceRequest) -> Value {
    json!({"command": "agent_workspace_read_text", "args": {"request": request}})
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn request(name: &str, description: &str, instructions: &str) -> CreateAgentSkillRequest {
        CreateAgentSkillRequest {
            name: name.to_string(),
            description: description.to_string(),
            instructions: instructions.to_string(),
        }
    }

    /// The reference unit's own test suite
    /// (`skills.test.ts`, "uses typed Agent skills commands and payloads")
    /// asserts exactly these seven IPC calls through `mockIPC`. They are
    /// the recorded behaviour for the three `void` functions the bridge
    /// kept in TypeScript as well as for four of the bridged ones.
    #[test]
    fn the_test_suite_calls_match_verbatim() {
        assert_eq!(
            list_skills_ipc(),
            json!({"command": "agent_list_skills", "args": {}})
        );
        assert_eq!(
            get_skill_ipc("pdf"),
            json!({"command": "agent_get_skill", "args": {"name": "pdf"}})
        );
        assert_eq!(
            set_skill_enabled_ipc("pdf", false),
            json!({"command": "agent_set_skill_enabled", "args": {"name": "pdf", "enabled": false}})
        );
        assert_eq!(
            create_skill_ipc(&request(
                "weekly-report",
                "Weekly report",
                "Summarize recent work."
            )),
            json!({"command": "agent_create_skill", "args": {"request": {
                "name": "weekly-report",
                "description": "Weekly report",
                "instructions": "Summarize recent work."
            }}})
        );
        assert_eq!(
            import_skill_ipc("/tmp/imported-skill"),
            json!({"command": "agent_import_skill", "args": {"sourcePath": "/tmp/imported-skill"}})
        );
        assert_eq!(
            delete_skill_ipc("custom-skill"),
            json!({"command": "agent_delete_skill", "args": {"name": "custom-skill"}})
        );
        assert_eq!(
            refresh_skills_ipc(),
            json!({"command": "agent_refresh_skills", "args": {}})
        );
    }

    #[test]
    fn export_and_update_contracts_from_source() {
        // `exportAgentSkill` has no test call; the reference IPC shim / `skills.ts`
        // spell the pair: command `agent_export_skill`, args
        // `{ name, targetPath }`.
        assert_eq!(
            export_skill_ipc("weekly-report", "/tmp/weekly-report.skill"),
            json!({"command": "agent_export_skill", "args": {
                "name": "weekly-report",
                "targetPath": "/tmp/weekly-report.skill"
            }})
        );
        assert_eq!(
            update_skill_ipc(&UpdateAgentSkillRequest {
                name: "weekly-report".to_string(),
                description: "Weekly report v2".to_string(),
                instructions: "Summarize recent work, v2.".to_string(),
            }),
            json!({"command": "agent_update_skill", "args": {"request": {
                "name": "weekly-report",
                "description": "Weekly report v2",
                "instructions": "Summarize recent work, v2."
            }}})
        );
    }

    #[test]
    fn workspace_root_drops_undefined_arguments() {
        assert_eq!(
            workspace_root_ipc(None, None),
            json!({"command": "agent_workspace_root", "args": {"request": {}}})
        );
        assert_eq!(
            workspace_root_ipc(Some("/data/w"), None),
            json!({"command": "agent_workspace_root", "args": {"request": {"path": "/data/w"}}})
        );
        assert_eq!(
            workspace_root_ipc(None, Some("thread-1")),
            json!({"command": "agent_workspace_root", "args": {"request": {"threadId": "thread-1"}}})
        );
        assert_eq!(
            workspace_root_ipc(Some("/data/w"), Some("thread-1")),
            json!({"command": "agent_workspace_root", "args": {"request": {
                "path": "/data/w",
                "threadId": "thread-1"
            }}})
        );
    }

    #[test]
    fn workspace_commands_wrap_the_request_verbatim() {
        let req = AgentWorkspaceRequest {
            relative_path: Some("src/main.rs".to_string()),
            ..Default::default()
        };
        let expected_args = json!({"request": {"relativePath": "src/main.rs"}});
        assert_eq!(
            workspace_list_ipc(&req),
            json!({"command": "agent_workspace_list", "args": expected_args})
        );
        assert_eq!(
            workspace_stat_ipc(&req),
            json!({"command": "agent_workspace_stat", "args": expected_args})
        );
        assert_eq!(
            workspace_resolve_path_ipc(&req),
            json!({"command": "agent_workspace_resolve_path", "args": expected_args})
        );
        assert_eq!(
            workspace_read_text_ipc(&req),
            json!({"command": "agent_workspace_read_text", "args": expected_args})
        );
    }

    #[test]
    fn workspace_request_with_max_bytes_and_root_id() {
        let req = AgentWorkspaceRequest {
            root_id: Some("root-abc".to_string()),
            relative_path: Some("notes.txt".to_string()),
            max_bytes: Some(4096),
            ..Default::default()
        };
        assert_eq!(
            workspace_read_text_ipc(&req),
            json!({"command": "agent_workspace_read_text", "args": {"request": {
                "rootId": "root-abc",
                "relativePath": "notes.txt",
                "maxBytes": 4096
            }}})
        );
    }

    #[test]
    fn ipc_pair_key_order_is_command_then_args() {
        // Key order is part of the contract (`preserve_order`): the
        // object the mock echoes back lists `command` first.
        let pair = get_skill_ipc("pdf");
        let keys: Vec<&str> = pair
            .as_object()
            .unwrap()
            .keys()
            .map(String::as_str)
            .collect();
        assert_eq!(keys, ["command", "args"]);
        assert_eq!(
            pair.to_string(),
            r#"{"command":"agent_get_skill","args":{"name":"pdf"}}"#
        );
    }
}
