package org.bdinetwork.asr.participant.internal;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.SystemClientId;
import org.bdinetwork.asr.system.SystemRepository;

/// Resolves the verified legal-identifier URIs that
/// [org.bdinetwork.asr.participant.rest.ParticipantInfoResource] surfaces to Keycloak's `external-claims-mapper`
/// callback (COMP-470): `clientId` is resolved first, falling back to `accountId` when no system is registered for that
/// `clientId`, and only [AttributeWithEvidence.Status#Verified] identifiers are returned.
@ApplicationScoped
public class ParticipantInfoService {

    private final ParticipantRepository participants;
    private final SystemRepository systems;

    ParticipantInfoService(ParticipantRepository participants, SystemRepository systems) {
        this.participants = participants;
        this.systems = systems;
    }

    /// Resolves the caller's verified legal-identifier URIs: by `clientId` first, falling back to `accountId` when no
    /// system is registered for that `clientId`. Both `accountId` and `clientId` are required.
    ///
    /// @return the verified URIs, or an empty list when neither resolves to a known participant
    /// @throws IllegalArgumentException if `accountId` or `clientId` is blank
    public List<String> resolveVerifiedIdentifierUris(String accountId, String clientId) {
        requireNotBlank(accountId, "accountId");
        requireNotBlank(clientId, "clientId");
        var systemByClientId = systems.findByIdOptional(SystemClientId.parse(clientId).systemId())
                .map(system -> verifiedUris(system.participant.identifiersViaJoin()));
        return systemByClientId.orElseGet(() -> participants.findByKeycloakOrganizationId(UUID.fromString(accountId))
                .map(participant -> verifiedUris(participant.identifiersViaJoin()))
                .orElse(List.of()));
    }

    private void requireNotBlank(String value, String name) {
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }

    private List<String> verifiedUris(List<LegalEntityIdentifier> identifiers) {
        return identifiers.stream()
                .filter(identifier -> identifier.validationStatus == AttributeWithEvidence.Status.Verified)
                .map(identifier -> identifier.identifierUri.toString())
                .toList();
    }
}
