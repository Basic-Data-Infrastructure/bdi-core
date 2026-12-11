package org.bdinetwork.asr.audit;

import org.jspecify.annotations.Nullable;

/// Records domain changes to the append-only audit trail. The caller chooses the [Action] and the payload object that
/// captures the change, such as a field-level diff or a point-in-time representation. Recording joins the caller's
/// transaction, so a rolled-back change leaves no audit record.
///
/// @apiNote Injected by the services that mutate auditable entities, for instance evidence status and document
///          corrections. Where this seam sits: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface AuditRecorder {

    /// Records one change to the audit trail. The `payload` is serialized to JSON.
    ///
    /// @param entityType the audited entity's type, e.g. `Verification` or `Document`
    /// @param entityKey  the audited entity's key, its id as text
    /// @param actor      the acting principal's Keycloak `sub`, or null for an anonymous action
    /// @param reason     the actor's own statement of why, or null when the action takes none
    /// @param payload    the change to snapshot, or null to record none
    void record(
            String entityType,
            String entityKey,
            Action action,
            @Nullable String actor,
            @Nullable String reason,
            @Nullable Object payload);

    /// Captures `actor` with the role the current identity acts under, to attribute an entry that [#recordAs] writes
    /// later from a thread without the acting request's identity. Call it on the acting request's thread.
    ///
    /// @param actor the acting principal's Keycloak `sub`, or null for an anonymous action
    /// @implSpec The default captures no role, for a recorder that reads no identity; the production recorder
    ///           overrides it.
    default AuditActor captureActor(@Nullable String actor) {
        return new AuditActor(actor, null);
    }

    /// Records one change, like [#record], attributed to an actor and role captured earlier by [#captureActor].
    ///
    /// @param actor   the actor and role captured on the acting request
    /// @param reason  the actor's own statement of why, or null when the action takes none
    /// @param payload the change to snapshot, or null to record none
    /// @implSpec The default delegates to [#record] with the actor's `sub` and drops the captured role; the production
    ///           recorder overrides it to store that role.
    default void recordAs(
            String entityType,
            String entityKey,
            Action action,
            AuditActor actor,
            @Nullable String reason,
            @Nullable Object payload) {
        record(entityType, entityKey, action, actor.sub(), reason, payload);
    }
}
