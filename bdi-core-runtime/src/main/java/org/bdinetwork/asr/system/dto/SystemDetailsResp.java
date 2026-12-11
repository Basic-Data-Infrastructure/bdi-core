package org.bdinetwork.asr.system.dto;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/// A detailed wire representation of a System, including sensitive credentials.
///
/// @param id                     the system's durable ID
/// @param participantId          the ID of the participant operating the system
/// @param name                   the system name
/// @param clientId               the Keycloak client ID (string), used in OIDC flows
/// @param clientSecret           the Keycloak client secret, for use in client credentials flow
/// @param keycloakClientId       the Keycloak internal UUID
/// @param archived               true if the system is archived (Keycloak client is missing)
/// @param suspended              true if the system is suspended (Keycloak client is disabled)
/// @param suspendedByAssociation true if the current suspension was imposed directly by the association, so only an
///                               association admin may lift it
/// @param createdAt              the system's creation date
/// @param note                   an optional free-form note/reference
public record SystemDetailsResp(
        UUID id,
        UUID participantId,
        @Nullable String name,
        @Nullable String clientId,
        @Nullable String clientSecret,
        @Nullable UUID keycloakClientId,
        boolean archived,
        boolean suspended,
        boolean suspendedByAssociation,
        Instant createdAt,
        @Nullable String note) {
}
