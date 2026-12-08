//! Agent skill/workspace wire types, IPC contracts and the skill
//! revision counter, ported from the reference app.
//!
//! Ported from `web-app/src/services/agent/skills.ts` and the IPC shim,
//! `web-app/src/lib/agent-skill-revision.ts` and
//! `web-app/src/types/agent.ts` (reference clone at HEAD `2c4f6d2`) as
//! Wave E Job 1, by rust-anything. End state is `scaffold`: the bridge
//! existed only to record the reference's behaviour (the IPC contract
//! each shim sends and the revision counter's shape), and is deleted
//! once the native Kotlin reimplementation against `SkillStore` /
//! `AgentWorkspace` lands. The Kotlin stores stay the owners; this
//! crate is the recorded oracle for the wire shapes, the command names
//! and the revision rules, kept so they stay pinned and reusable.
//!
//! # How it was verified
//!
//! The unit was bridged with `rust-anything` (napi scaffolding — the
//! consumer is Kotlin, not JS, so the bindings are throwaway
//! verification scaffolding and are NOT in this crate) and gated in
//! `~/workspace/.scratch/ra-orig-agent/rust/`:
//!
//! * `record --from-tests --inputs inputs.jsonl` (with the reference's
//!   own IPC mock (`mockIPC`) installed as an echo backend
//!   via `--node-arg`, because there is no such IPC runtime in the record
//!   runner: without it every call throws `ReferenceError: window is
//!   not defined` and the recording pins nothing): 856 cases (208
//!   `createAgentSkill` + 220 `getAgentSkill` + 218
//!   `importAgentSkill` + 204 `updateAgentSkill` + 3
//!   `listAgentSkills` + 3 `refreshAgentSkills`), 0 dropped, 0 threw.
//!   The echo makes the recorded return value the `(command, args)`
//!   pair the shim sent, so the cases pin the IPC contract per input.
//!   The test suite's 1 test passes in the scratch harness, and
//!   `--from-tests` captured its 5 bridged calls.
//! * `diff` 856/856 cases, exact.
//! * `bench`: 23.0x slower overall — verdict "Do not ship this unit
//!   for speed". Expected and irrelevant: the shims do no work beyond
//!   shaping one JSON object, so the napi crossing dominates, and the
//!   bridge is scaffolding that is deleted, never shipped. The native
//!   Kotlin/Rust code has no crossing.
//! * `gate` passed (held-out: 124 fresh + 100 perturbed inputs match,
//!   seed 831066141; the held-out runner needs the same echo mock
//!   `--node-arg`, or it replays against a bare `invoke` that throws).
//! * The revision leaf (`lib-rs`): 1 recorded case
//!   (`agentSkillRevision() == 0`), diff 1/1, gate passed. The bump
//!   itself is unrecordable by the bridge (see below); its semantics
//!   are pinned by [`revision::SkillRevision`]'s tests.
//! * The 856-case recording, the gated ports and the harness are kept
//!   in `~/workspace/.scratch/ra-orig-agent/evidence/`.
//!
//! The IPC builders in [`ipc`] are the gated port's logic, extended to
//! the 8 functions the bridge kept (their contracts are pinned by the
//! test suite and by source reading; see [`ipc`]). The tests in this
//! crate assert those contracts, including the 7 test-suite calls
//! verbatim. The serde models in [`agent`] are handwritten (the bridge
//! refuses types-only units), like `vibe-local-types`.
//!
//! # What the bridge did NOT cover
//!
//! * `setAgentSkillEnabled`, `exportAgentSkill`, `deleteAgentSkill`
//!   return `void`: the bridge keeps them in TypeScript (a port that
//!   does nothing would pass every recorded case). Their contracts live
//!   in [`ipc`] and are tested there.
//! * The five workspace functions use `AgentWorkspaceRequest` /
//!   `AgentWorkspaceRoot` from `@/types/agent`, types the bridge cannot
//!   see through, so they stay in TypeScript too. Their contracts live
//!   in [`ipc`]; their backend rules are in "Workspace oracle" below.
//! * The revision bump is invisible in the recorded cases: it mutates
//!   module state after `invoke` resolves and changes no return value.
//!   It is pinned by [`revision::SkillRevision`]'s tests and by the
//!   Kotlin `AgentSkillRevision` tests.
//!
//! # Skills oracle (from the reference, for the Kotlin reimplementation)
//!
//! Reference backend: the reference app's Rust backend (`core/skills/`)
//! (`commands.rs`, `registry.rs`, `manifest.rs`, `authoring.rs`,
//! `mod.rs`). The Kotlin `SkillStore` keeps its own storage model
//! (`skills.json`: id/name/description/instructions/enabled/uploaded
//! plus the stored frontmatter — version, requires_tools,
//! requires_scripts, dangerous, platforms, modified_at_ms — with
//! supporting files under `skill-files/<id>/`; `compatible` and
//! `unavailableReasons` are derived on read)
//! and maps the commands onto it; the rules below are what it mirrors.
//!
//! * Storage: skills live in `<data>/agent-skills/`, one directory per
//!   skill named after the skill, holding `SKILL.md` — YAML frontmatter
//!   (`name`, `description`, `version` default `0.0.0`,
//!   `requires_tools`/`requires_scripts` default `[]`, `dangerous`
//!   default `false`, `platforms` default absent) + the instructions
//!   body. Disabled skills are the names in
//!   `<root>/.disabled.json` (`{"disabled": [...]}`), written
//!   atomically (temp file + rename). Bundled skills are the names in
//!   `.bundled.json`; they are `reserved` and can neither be edited nor
//!   deleted. Vibe Local has no bundled skills: every skill is editable
//!   and deletable.
//! * `list` scans the root (sorted by directory name, dot-names
//!   skipped, non-directories skipped), parses each `SKILL.md`, and
//!   returns entries sorted by name — valid skills plus one diagnostic
//!   entry per broken skill (`description`/`version` empty,
//!   `enabled: false`, `compatible: false`, `error: <reason>`,
//!   `modifiedAtMs: null`). A skill whose manifest name differs from
//!   its directory, a duplicate name, a symlinked `SKILL.md`, a
//!   `SKILL.md` resolving outside its directory, or a directory
//!   resolving outside the root is a diagnostic, not a skill.
//!   `modifiedAtMs` is the `SKILL.md` mtime in millis. `compatible` is
//!   false when the manifest's `platforms` list does not contain the
//!   current platform (absent list means compatible everywhere).
//!   `unavailableReasons` is one `Required tool \`X\` is unavailable`
//!   per required tool outside the reference's 48-name tool list.
//!   `enabled` in the list view additionally requires `compatible`
//!   and no unavailable reasons (`get_enabled` / `enabled()`).
//! * `get(name)`: the entry whose name matches, plus `body` (the
//!   `SKILL.md` body, `""` when the record has none). Unknown name:
//!   `Skill \`{name}\` was not found`.
//! * `set_enabled(name, enabled)`: unknown name:
//!   `Skill \`{name}\` was not found`. Otherwise the disabled set is
//!   updated and persisted.
//! * `create(request)`: name is trimmed and must be kebab-case (a-z,
//!   0-9, `-`, 2–64 chars, not starting/ending with `-`); instructions
//!   trimmed, non-empty, at most 100,000 chars; description trimmed
//!   (empty fails at the re-parse: "`description` is required and must
//!   be a non-empty string"). The file is rendered as
//!   `---\nname: {name}\ndescription: {yaml}\nversion: 0.0.0\n---\n{instructions}\n`
//!   and re-parsed (so the 512-char / single-line description rule
//!   applies). An existing directory with that name fails with
//!   `A skill named \`{name}\` already exists`. Returns the created
//!   skill via `get(name)`.
//! * `update(request)`: the skill must exist
//!   (`Skill \`{name}\` was not found or is invalid`), must not be
//!   reserved (`Bundled skill \`{name}\` cannot be edited`), and the
//!   name must be a direct child (`Skill target must be a direct child
//!   name`). Description and instructions must be non-empty after
//!   trimming; instructions at most 100,000 chars. Only description +
//!   body change — version, tools, scripts, danger flag and platforms
//!   are preserved. Returns the skill via `get(name)`.
//! * `import(sourcePath)`: the source is canonicalized. A directory
//!   must contain a regular, non-symlink `SKILL.md`; a `.md` file must
//!   be a regular, non-symlink file under 10 MiB and carry valid
//!   frontmatter; a `.zip`/`.skill` file must be a valid ZIP with
//!   exactly one `SKILL.md` (other entries extracted under its folder,
//!   symlinks rejected). Anything else:
//!   `Upload a .md, .zip, or .skill file`. Import budget: at most 512
//!   entries, 256 files, 10 MiB total. Name collisions fail with
//!   `A skill named \`{name}\` already exists`. Returns the skill via
//!   `get(name)`.
//! * `export(name, targetPath)`: the target must end in `.skill`
//!   (case-insensitive) or it fails with
//!   `Exported skills must use the .skill extension`; the skill must
//!   exist (`Skill \`{name}\` was not found or is invalid`) and be a
//!   regular directory; the target's parent directory must exist. The
//!   archive is a ZIP (deflated) of the skill directory's files,
//!   symlinks rejected, written to a temp sibling then renamed over
//!   the target.
//! * `delete(name)`: reserved skills fail with
//!   `Bundled skill \`{name}\` cannot be deleted`; the name must be a
//!   direct child (`Skill deletion target must be a direct child name`)
//!   and its canonical path must be a direct child of the canonical
//!   skills root, else `Skill deletion target is not a direct child of
//!   the skills root`. Unknown name:
//!   `Skill \`{name}\` was not found`.
//! * `refresh` answers exactly as `list`.
//! * Frontmatter (`manifest.rs`): the file must start with `---\n`
//!   and close with `\n---`; `\r\n` is normalized to `\n`; the body is
//!   everything after the closing fence with leading newlines trimmed.
//!   Unknown frontmatter keys fail (`deny_unknown_fields`). `name` and
//!   `description` are required non-empty strings; `version` defaults
//!   to `0.0.0`; `requires_tools`/`requires_scripts` are string lists
//!   (deduped, entries trimmed and non-empty), at most 32 entries of
//!   at most 128 chars each; `description` at most 512 chars and
//!   `version` at most 64 chars, both single-line without control
//!   characters; `dangerous` is a boolean; `platforms` entries are
//!   `darwin`/`linux`/`win32` (deduped).
//!
//! # Workspace oracle (from the reference, for `AgentWorkspace`)
//!
//! Reference backend: the reference app's Rust backend
//! (`core/workspace_files/mod.rs`, `core/workspace.rs`,
//! `core/chat_exec/workdir.rs`).
//!
//! * Default workspace: `<data>/agent-workspace`, created on demand
//!   (idempotent). A chat workdir is
//!   `<data>/agent-workspace/chat/<threadId>` with `.tmp`, `.packages`,
//!   `.bun`, `.vibe-local` created alongside it; the thread id must be a
//!   non-empty single path component of at most 128 chars, else
//!   `threadId must be a safe single path component`.
//! * `root(path?, threadId?)`: a given `path` wins over `threadId`.
//!   `~` / `~/...` expand to the home directory; a blank path falls
//!   back to the default workspace; a relative path resolves against
//!   the process working directory. The path is lexically normalized
//!   (`.` dropped, `..` pops), must exist and be a directory
//!   (`Invalid working directory '{path}': ...` /
//!   `Working directory is not a directory: ...`), then canonicalized
//!   (`Could not resolve working directory: ...`). The root id is
//!   `root-{sha256 hex of the canonical path string}`; the name is
//!   the last path component, or the whole path when there is none.
//! * `list` / `stat` / `resolve_path` / `read_text` take a request
//!   whose root is `rootPath ?? workingDir` (default workspace when
//!   neither is given). When `rootId` is given it must equal the
//!   `root-{sha256}` of the resolved root, else
//!   `Workspace root identifier does not match its canonical path`.
//!   The relative path must be relative with only normal / `.`
//!   components, else
//!   `Workspace path must be relative and stay inside the workspace`;
//!   it is canonicalized (`Could not resolve workspace path: ...`)
//!   and must stay under the root, else
//!   `Workspace path escapes the selected Agent workspace`.
//!   `list` defaults the relative path to `""` (the root itself).
//!   `stat` / `resolve_path` / `read_text` require it
//!   (`Workspace file path is required` / `Workspace path is required`).
//! * `list` returns entries sorted directories-first, then by
//!   lowercased name; each entry has the file name, the `/`-joined
//!   path relative to the root, `kind` (`directory` / `file` /
//!   `unknown` when metadata fails), `size` for files only, and the
//!   mtime in millis. A non-directory list target fails with
//!   `Workspace path is not a directory: ...`.
//! * `stat` requires a file (`Workspace path is not a file: ...`);
//!   the extension is lowercased without the dot, `""` when absent.
//! * `read_text` reads at most `maxBytes` (default 512 KiB, clamped
//!   to 1..1 MiB) and reports `truncated` when the file is longer.
//!   Invalid UTF-8 fails with
//!   `Workspace file is not valid UTF-8 text: ...`, except that a
//!   truncated read whose only damage is an incomplete sequence at
//!   the cut is kept as its valid prefix.

#![forbid(unsafe_code)]

pub mod agent;
pub mod ipc;
pub mod revision;

pub use agent::{
    AgentApprovalRequestEvent, AgentApprovalResolution, AgentApprovalResource, AgentLoopDetector,
    AgentLoopLevel, AgentRunError, AgentRunLoopTrace, AgentRunStatus, AgentRunSummary,
    AgentRunToolSummary, AgentSkill, AgentSkillDetail, AgentSkillPlatform, AgentToolStatus,
    AgentTurnFinishReason, AgentWorkspaceEntry, AgentWorkspaceEntryKind, AgentWorkspaceFile,
    AgentWorkspaceRequest, AgentWorkspaceRoot, AgentWorkspaceText, CreateAgentSkillRequest,
    UpdateAgentSkillRequest,
};
pub use ipc::{
    create_skill_ipc, delete_skill_ipc, export_skill_ipc, get_skill_ipc, import_skill_ipc,
    list_skills_ipc, refresh_skills_ipc, set_skill_enabled_ipc, update_skill_ipc,
    workspace_list_ipc, workspace_read_text_ipc, workspace_resolve_path_ipc, workspace_root_ipc,
    workspace_stat_ipc,
};
pub use revision::SkillRevision;
