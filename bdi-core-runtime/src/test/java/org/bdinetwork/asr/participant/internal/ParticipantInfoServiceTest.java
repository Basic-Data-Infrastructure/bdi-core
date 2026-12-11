package org.bdinetwork.asr.participant.internal;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemRepository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Tests [ParticipantInfoService]'s resolution of verified legal-identifier URIs: `clientId` is tried first,
/// falling back to `accountId` when no system is registered for it, only [Status#Verified] identifiers are returned, and
/// an unresolvable caller yields an empty list rather than an error.
@QuarkusTest
@Tag("requires-database")
class ParticipantInfoServiceTest {

    // A KvK number unique to this test. These rows outlive the test (no rollback, no wipe), so sharing the common
    // 68750110 fixture number would break LegalEntityIdentifierRepositoryTest, which asserts that URI resolves to
    // exactly one row.
    private static final String OWN_KVK = "71122334";

    @Inject
    ParticipantInfoService participantService;

    @Inject
    ParticipantRepository participantRepository;

    @Inject
    LegalEntityIdentifiers identifierRepository;

    @Inject
    SystemRepository systemRepository;

    private LegalEntityIdentifier identifier(String uri, Status status) {
        var identifier = new LegalEntityIdentifier();
        identifier.identifierUri = IdentifierUri.of(uri);
        identifier.validationStatus = status;
        return identifier;
    }

    private UUID seedParticipant(@Nullable UUID keycloakOrganizationId, LegalEntityIdentifier... identifiers) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participant.keycloakOrganizationId = keycloakOrganizationId;
            for (var identifier : identifiers) {
                participant.addIdentifier(identifier);
                identifierRepository.write(identifier);
            }
            participantRepository.persist(participant);
            return participant.id;
        });
    }

    private UUID seedSystem(UUID participantId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var system = new System();
            system.participant = participantRepository.findByIdOptional(participantId).orElseThrow();
            system.name = "Test System";
            system.keycloakClientId = UUID.randomUUID();
            systemRepository.persist(system);
            return system.id;
        });
    }

    @Test
    @DisplayName("client id resolves, returns only its verified identifier uris")
    void resolveVerifiedIdentifierUris_byClientId_returnsOnlyVerifiedUris() {
        var verifiedUri = "urn:iso6523:0106:" + OWN_KVK;
        var participantId = seedParticipant(null, identifier(verifiedUri, Status.Verified),
                identifier("urn:bdi:legal-id:vat:NL861785721B01", Status.Pending));
        var systemId = seedSystem(participantId);

        var uris = participantService.resolveVerifiedIdentifierUris(UUID.randomUUID().toString(),
                "system-" + systemId);

        assertThat(uris).containsExactly(verifiedUri);
    }

    @Test
    @DisplayName("unknown client id falls back to account id, returns only its verified identifier uris")
    void resolveVerifiedIdentifierUris_unknownClientId_fallsBackToAccountId() {
        var verifiedUri = "urn:iso6523:0106:" + OWN_KVK;
        var organizationId = UUID.randomUUID();
        seedParticipant(organizationId, identifier(verifiedUri, Status.Verified),
                identifier("urn:bdi:legal-id:vat:NL861785721B01", Status.Rejected));

        var uris = participantService.resolveVerifiedIdentifierUris(organizationId.toString(),
                "system-" + UUID.randomUUID());

        assertThat(uris).containsExactly(verifiedUri);
    }

    @Test
    @DisplayName("with both ids resolvable, client id takes precedence over account id")
    void resolveVerifiedIdentifierUris_withBothIdsResolvable_clientIdTakesPrecedence() {
        var accountOwnerUri = "urn:iso6523:0106:" + OWN_KVK;
        var organizationId = UUID.randomUUID();
        seedParticipant(organizationId, identifier(accountOwnerUri, Status.Verified));

        var clientOwnerUri = "urn:bdi:legal-id:euid:NLNHR.12345678";
        var systemOwnerParticipantId = seedParticipant(null, identifier(clientOwnerUri, Status.Verified));
        var systemId = seedSystem(systemOwnerParticipantId);

        var uris = participantService.resolveVerifiedIdentifierUris(organizationId.toString(),
                "system-" + systemId);

        assertThat(uris).containsExactly(clientOwnerUri);
    }

    @Test
    @DisplayName("neither client id nor account id resolve, returns empty list")
    void resolveVerifiedIdentifierUris_neitherResolves_returnsEmptyList() {
        var uris = participantService.resolveVerifiedIdentifierUris(UUID.randomUUID().toString(),
                "system-" + UUID.randomUUID());

        assertThat(uris).isEmpty();
    }

    @Test
    @DisplayName("malformed account id, throws IllegalArgumentException")
    void resolveVerifiedIdentifierUris_malformedAccountId_throwsIllegalArgumentException() {
        assertThatIllegalArgumentException().isThrownBy(() -> participantService
                .resolveVerifiedIdentifierUris("not-a-uuid", "system-" + UUID.randomUUID()));
    }

    @Test
    @DisplayName("malformed client id, throws IllegalArgumentException")
    void resolveVerifiedIdentifierUris_malformedClientId_throwsIllegalArgumentException() {
        assertThatIllegalArgumentException().isThrownBy(() -> participantService
                .resolveVerifiedIdentifierUris(UUID.randomUUID().toString(), "system-not-a-uuid"));
    }

    @Test
    @DisplayName("blank account id, throws IllegalArgumentException")
    void resolveVerifiedIdentifierUris_blankAccountId_throwsIllegalArgumentException() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> participantService.resolveVerifiedIdentifierUris(" ", "system-" + UUID.randomUUID()));
    }

    @Test
    @DisplayName("blank client id, throws IllegalArgumentException")
    void resolveVerifiedIdentifierUris_blankClientId_throwsIllegalArgumentException() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> participantService.resolveVerifiedIdentifierUris(UUID.randomUUID().toString(), " "));
    }
}
