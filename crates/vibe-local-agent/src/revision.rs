//! The agent skill revision counter.
//!
//! Port of `web-app/src/lib/agent-skill-revision.ts` (27 lines): a bare
//! module-level counter, deliberately not a store — it has to be readable
//! from the chat transport without pulling the reference app's IPC into the web build,
//! and skills mutate rarely enough that no subscription is needed; the
//! next send re-reads it.
//!
//! Every mutating skill call (create, import, update, set-enabled,
//! delete) bumps the counter by exactly one after the backend answers;
//! read-only calls (list, get, refresh, export) leave it alone. A
//! consumer that memoizes skill bodies compares the revision it cached
//! at against the current one and drops its cache when it moves —
//! without the bump, an edited `SKILL.md` never reached the model
//! inside an already-open thread.
//!
//! # Why this is a struct, not a module-level static
//!
//! The bridge could not record the bump: `bumpAgentSkillRevision`
//! returns nothing, so it stayed in TypeScript (a port that does nothing
//! would pass every recorded case), and the single recorded case pins
//! only `agentSkillRevision() == 0` in a fresh module. The bump
//! semantics — +1 per mutation, monotonic, never reset — are therefore
//! pinned here, by tests that exercise bump/read sequences directly on
//! a fresh counter. A struct keeps those tests independent (a shared
//! process-wide static would leak counts between tests); the Kotlin
//! `AgentSkillRevision` object is the process-wide singleton on Android,
//! and it delegates the same rules.

use std::sync::atomic::{AtomicU64, Ordering};

/// A skill revision counter. Starts at 0; [`SkillRevision::bump`]
/// adds exactly one; [`SkillRevision::current`] reads it.
#[derive(Debug, Default)]
pub struct SkillRevision(AtomicU64);

impl SkillRevision {
    /// A fresh counter at revision 0, as a freshly loaded module.
    pub fn new() -> Self {
        Self(AtomicU64::new(0))
    }

    /// Called by every mutating skill call, after the backend answers.
    /// Adds exactly one; never resets.
    pub fn bump(&self) {
        self.0.fetch_add(1, Ordering::SeqCst);
    }

    /// Current revision; compare against a previously captured value.
    pub fn current(&self) -> u64 {
        self.0.load(Ordering::SeqCst)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn revision_starts_at_zero() {
        assert_eq!(SkillRevision::new().current(), 0);
    }

    #[test]
    fn each_mutation_bumps_by_exactly_one() {
        let revision = SkillRevision::new();
        revision.bump();
        assert_eq!(revision.current(), 1);
        revision.bump();
        revision.bump();
        assert_eq!(revision.current(), 3);
    }

    #[test]
    fn reads_do_not_move_the_revision() {
        let revision = SkillRevision::new();
        revision.bump();
        assert_eq!(revision.current(), 1);
        assert_eq!(revision.current(), 1);
        assert_eq!(revision.current(), 1);
    }

    #[test]
    fn separate_counters_are_independent() {
        let first = SkillRevision::new();
        let second = SkillRevision::new();
        first.bump();
        assert_eq!(first.current(), 1);
        assert_eq!(second.current(), 0);
    }
}
