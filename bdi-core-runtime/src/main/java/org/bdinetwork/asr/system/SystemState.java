package org.bdinetwork.asr.system;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/// A snapshot of a [System] as read for display: its Keycloak client state, its recorded archive, and the name of the
/// participant it acts for.
///
/// A system whose client was removed outside ASR is archived without an archive record, so its `archivedAt` is null.
///
/// @param archived               true when the system's Keycloak client is gone
/// @param suspended              true when the system's Keycloak client is disabled; never true together with `archived`
/// @param suspendedByAssociation true when the current suspension is a direct association-admin suspension, which only
///                               an association admin may lift; never true unless `suspended`
/// @param archivedAt             when ASR recorded the archive, or null while the system is not archived
/// @param participantName        the operating participant's legal name, or null while it has none recorded
public record SystemState(
        boolean archived,
        boolean suspended,
        boolean suspendedByAssociation,
        @Nullable Instant archivedAt,
        @Nullable String participantName) {

    /// Returns the single status the two client flags amount to.
    public SystemStatus status() {
        if (archived) {
            return SystemStatus.ARCHIVED;
        }
        return suspended ? SystemStatus.SUSPENDED : SystemStatus.ACTIVE;
    }
}
