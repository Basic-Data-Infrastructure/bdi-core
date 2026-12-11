package org.bdinetwork.asr.audit;

/// What happened to an audited entity: `Added`, `Modified`, `Deleted`, `Suspended`, `Unsuspended`, or `Viewed` (a read
/// of the entity's content).
///
/// @apiNote This is the vocabulary callers use when recording a change through [AuditRecorder], so naming an action
///          needs no import of the module's internal persistence entity.
/// @implSpec The constants are stored by name on the append-only trail, so renaming one orphans the existing rows.
public enum Action {
    Added, Modified, Deleted, Suspended, Unsuspended, Viewed
}
