package com.vibelocal.app.data

import java.util.concurrent.atomic.AtomicLong

/**
 * Agent skill revision counter (port of the reference
 * `web-app/src/lib/agent-skill-revision.ts`).
 *
 * A bare process-wide counter, deliberately not a store: the chat
 * transport memoizes skill bodies and compares the revision it cached
 * at against the current one, dropping its cache when it moves — so an
 * edited skill reaches the model on the next send instead of at the
 * next app restart.
 *
 * Rules, ported as-is:
 * * Starts at 0; every mutating skill call bumps it by exactly one
 *   after the store answers; read-only calls leave it alone.
 * * Never resets within a process lifetime.
 *
 * The Rust oracle is `SkillRevision` in `crates/vibe-local-agent`
 * (its tests pin the same rules on a fresh counter; this object is
 * the process-wide singleton on Android).
 */
object AgentSkillRevision {

    private val revision = AtomicLong(0)

    /** Called by every mutating skill-store call, after it succeeds. */
    fun bump() {
        revision.incrementAndGet()
    }

    /** Current revision; compare against a previously captured value. */
    fun current(): Long = revision.get()
}
