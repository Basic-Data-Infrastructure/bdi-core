package org.bdinetwork.asr.participant;

import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves the participant side of the legal-entity-identifier join:
/// [org.bdinetwork.asr.participant.entity.ParticipantLegalEntityIdentifier] is the only path from a participant to an
/// identifier it holds, correctly for every anchor combination, and [Participant#removeIdentifier] gives up an
/// identifier completely — the join row and the identifier row both go, not just the join. The request-side equivalent
/// lives in `onboarding.OnboardingRequestLegalEntityIdentifierJoinTest`.
@QuarkusTest
@Tag("requires-database")
class ParticipantLegalEntityIdentifierJoinTest {

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    LegalEntityIdentifiers identifiers;

    /// The four anchor combinations a [org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier] row can carry:
    /// neither owner, the request only, the participant only, and both at once. Only the participant-anchored and
    /// both-anchored identifiers carry a row in `participant_legal_entity_identifier`.
    @Test
    void fourAnchorCombinations_reachableThroughTheParticipantJoinExactlyWhenAnchoredToAParticipant() {
        var participantId = fixtures.persistBareParticipant();
        var requestId = fixtures.aRequest().withoutIdentifier().in(Status.Created).id;

        var neitherId = fixtures.persistLegalEntityIdentifierDirectly(null, null);
        var requestOnlyId = fixtures.persistLegalEntityIdentifierDirectly(null, requestId);
        var participantOnlyId = fixtures.persistLegalEntityIdentifierDirectly(participantId, null);
        var bothId = fixtures.persistLegalEntityIdentifierDirectly(participantId, requestId);

        assertThat(fixtures.participantJoinCountFor(neitherId)).isZero();
        assertThat(fixtures.participantJoinCountFor(requestOnlyId)).isZero();
        assertThat(fixtures.participantJoinCountFor(participantOnlyId)).isEqualTo(1);
        assertThat(fixtures.participantJoinCountFor(bothId)).isEqualTo(1);
    }

    /// [Participant#addIdentifier] mints a join reachable through [Participant#identifiersViaJoin] straight away.
    @Test
    void addIdentifier_identifierImmediatelyReachableThroughTheJoin() {
        var participantId = fixtures.persistBareParticipant();
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(participantId, null);

        assertThat(fixtures.participantJoinCountFor(identifierId)).isEqualTo(1);
        List<UUID> identifierIds = fixtures.withParticipant(participantId,
                p -> p.identifiersViaJoin().stream().map(i -> i.id).toList());
        assertThat(identifierIds).contains(identifierId);
    }

    /// [Participant#removeIdentifier] gives up an identifier completely: dropping the join through the participant's
    /// own orphan-removal cascades to delete the identifier row too, since nothing else owns it once the join is gone.
    @Test
    void removeIdentifier_dropsBothTheJoinAndTheIdentifierRow() {
        var participantId = fixtures.persistBareParticipant();
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(participantId, null);

        fixtures.runWithParticipant(participantId, participant -> {
            var identifier = participant.identifiersViaJoin().stream().filter(i -> identifierId.equals(i.id))
                    .findFirst().orElseThrow();
            participant.removeIdentifier(identifier);
        });

        assertThat(fixtures.participantJoinCountFor(identifierId)).isZero();
        assertThat(QuarkusTransaction.requiringNew().call(() -> identifiers.existsById(identifierId)))
                .as("the identifier row itself must be gone too, not just the join").isFalse();
    }
}
