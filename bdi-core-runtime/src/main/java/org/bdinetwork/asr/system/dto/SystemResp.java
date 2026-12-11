package org.bdinetwork.asr.system.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemClientId;
import org.bdinetwork.asr.system.SystemRelationshipType;
import org.bdinetwork.asr.system.SystemState;
import org.bdinetwork.asr.system.SystemStatus;
import org.jspecify.annotations.Nullable;

/// A wire representation of a System and the Participant it may act for, without credentials.
///
/// A system's authority to act runs from its creation until its recorded archive; suspension does not end it.
///
/// @param id                     the system's durable ID
/// @param participantId          the ID of the participant operating the system
/// @param participantName        the operating participant's legal name, or null while it has none recorded
/// @param name                   the system name
/// @param clientId               the Keycloak client ID (string), used in OIDC flows
/// @param keycloakClientId       the Keycloak internal UUID, or null when not yet provisioned
/// @param archived               true if the system is archived (Keycloak client is missing)
/// @param suspended              true if the system is suspended (Keycloak client is disabled)
/// @param suspendedByAssociation true if the current suspension was imposed directly by the association, so only an
///                               association admin may lift it
/// @param status                 the single status `archived` and `suspended` amount to
/// @param note                   an optional free-form note/reference
/// @param relationshipType       how the system stands to the participant it acts for
/// @param validFrom              when the system's authority to act began
/// @param validUntil             when that authority ended, or null while it has no recorded end
public record SystemResp(
        UUID id,
        UUID participantId,
        @Nullable String participantName,
        @Nullable String name,
        @Nullable String clientId,
        @Nullable UUID keycloakClientId,
        boolean archived,
        boolean suspended,
        boolean suspendedByAssociation,
        SystemStatus status,
        @Nullable String note,
        SystemRelationshipType relationshipType,
        Instant validFrom,
        @Nullable Instant validUntil) {

    /// Builds the wire view of `system` in the given `state`.
    public static SystemResp of(System system, SystemState state) {
        return new SystemResp(system.id, system.participant.id, state.participantName(), system.name,
                SystemClientId.of(system.id).toString(), system.keycloakClientId, state.archived(), state.suspended(),
                state.suspendedByAssociation(), state.status(), system.note, SystemRelationshipType.OWN,
                system.createdAt, state.archivedAt());
    }

    /// Builds the wire view of each of `systems`, in order, from `states` keyed by system id.
    ///
    /// @throws NullPointerException if `states` lacks one of the systems
    public static List<SystemResp> ofAll(List<System> systems, Map<UUID, SystemState> states) {
        return systems.stream().map(system -> of(system, Objects.requireNonNull(states.get(system.id)))).toList();
    }
}
