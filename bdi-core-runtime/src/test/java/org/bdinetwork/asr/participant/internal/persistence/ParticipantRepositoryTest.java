package org.bdinetwork.asr.participant.internal.persistence;

import jakarta.inject.Inject;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.participant.entity.Participant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves [ParticipantRepository#isIdentifierHeld] and [ParticipantRepository#isIdentifierHeldByOtherThan] — the one
/// "identifier taken" rule registration, the `identifier.available` check and approval share — against the real
/// database: any holder counts, whatever its status, soft-deleted or not.
@QuarkusTest
@Tag("requires-database")
class ParticipantRepositoryTest {

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    ParticipantRepository participants;

    @Test
    void isIdentifierHeld_heldByActiveParticipant_returnsTrue() {
        var participantId = fixtures.persistBareParticipant(Participant.Status.Active);
        var identifierId = seedHeldIdentifier(participantId);

        assertThat(exists(uriOf(identifierId))).isTrue();
    }

    @Test
    void isIdentifierHeld_heldBySuspendedParticipant_returnsTrue() {
        var participantId = fixtures.persistBareParticipant(Participant.Status.Suspended);
        var identifierId = seedHeldIdentifier(participantId);

        assertThat(exists(uriOf(identifierId))).isTrue();
    }

    @Test
    void isIdentifierHeld_identifierHeldByNoParticipant_returnsFalse() {
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(null, null);

        assertThat(exists(uriOf(identifierId))).isFalse();
    }

    @Test
    void isIdentifierHeldByOtherThan_heldByActiveOtherParticipant_returnsTrue() {
        var holderId = fixtures.persistBareParticipant(Participant.Status.Active);
        var identifierId = seedHeldIdentifier(holderId);

        assertThat(existsHeldByOtherThan(uriOf(identifierId), null)).isTrue();
    }

    @Test
    void isIdentifierHeldByOtherThan_heldByTheExcludedParticipantItself_returnsFalse() {
        var holderId = fixtures.persistBareParticipant(Participant.Status.Active);
        var identifierId = seedHeldIdentifier(holderId);

        assertThat(existsHeldByOtherThan(uriOf(identifierId), holderId)).isFalse();
    }

    @Test
    void isIdentifierHeldByOtherThan_heldByDifferentActiveParticipant_excludingAThirdOne_returnsTrue() {
        var holderId = fixtures.persistBareParticipant(Participant.Status.Active);
        var identifierId = seedHeldIdentifier(holderId);
        var excludedId = fixtures.persistBareParticipant(Participant.Status.Active);

        assertThat(existsHeldByOtherThan(uriOf(identifierId), excludedId)).isTrue();
    }

    @Test
    void isIdentifierHeldByOtherThan_heldBySuspendedOtherParticipant_returnsTrue() {
        var holderId = fixtures.persistBareParticipant(Participant.Status.Suspended);
        var identifierId = seedHeldIdentifier(holderId);

        assertThat(existsHeldByOtherThan(uriOf(identifierId), null)).isTrue();
    }

    @Test
    void isIdentifierHeldByOtherThan_heldBySoftDeletedParticipant_stillReturnsTrue() {
        var holderId = fixtures.persistBareParticipant(Participant.Status.Active);
        var identifierId = seedHeldIdentifier(holderId);
        fixtures.softDeleteParticipant(holderId);

        assertThat(existsHeldByOtherThan(uriOf(identifierId), null)).isTrue();
    }

    @Test
    void isIdentifierHeld_identifierSoftDeleted_stillReturnsTrue() {
        var participantId = fixtures.persistBareParticipant();
        var identifierId = seedHeldIdentifier(participantId);

        fixtures.softDeleteIdentifier(identifierId);

        assertThat(exists(uriOf(identifierId))).isTrue();
    }

    private java.util.UUID seedHeldIdentifier(java.util.UUID participantId) {
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(participantId, null);
        return identifierId;
    }

    private IdentifierUri uriOf(java.util.UUID identifierId) {
        return fixtures.reloadIdentifier(identifierId).identifierUri;
    }

    private boolean exists(IdentifierUri uri) {
        return QuarkusTransaction.requiringNew().call(() -> participants.isIdentifierHeld(uri));
    }

    private boolean existsHeldByOtherThan(
            IdentifierUri uri,
            java.util.@org.jspecify.annotations.Nullable UUID excludedParticipantId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> participants.isIdentifierHeldByOtherThan(uri, excludedParticipantId));
    }
}
