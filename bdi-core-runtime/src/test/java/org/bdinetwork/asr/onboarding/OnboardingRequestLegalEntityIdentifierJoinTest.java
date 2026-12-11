package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.dto.EditOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves [org.bdinetwork.asr.onboarding.entity.OnboardingRequest]'s side of the legal-entity-identifier join:
/// [org.bdinetwork.asr.onboarding.entity.OnboardingRequestLegalEntityIdentifier] is the only path from a request to an
/// identifier it holds, correctly for every anchor combination, and [OnboardingRequest#removeIdentifier] gives up an
/// identifier completely — the join row and the identifier row both go, not just the join. The participant-side
/// equivalent lives in `participant.ParticipantLegalEntityIdentifierJoinTest`.
@QuarkusTest
@Tag("requires-database")
class OnboardingRequestLegalEntityIdentifierJoinTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    LegalEntityIdentifiers identifiers;

    @Inject
    OnboardingEditor editor;

    /// The four anchor combinations a [org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier] row can carry:
    /// neither owner, the request only, the participant only, and both at once. Only the request-anchored and
    /// both-anchored identifiers carry a row in `onboarding_request_legal_entity_identifier`; the other two must not.
    @Test
    void fourAnchorCombinations_reachableThroughTheRequestJoinExactlyWhenAnchoredToARequest() {
        var participantId = fixtures.persistBareParticipant();
        var requestId = fixtures.aRequest().withoutIdentifier().in(Status.Created).id;

        var neitherId = fixtures.persistLegalEntityIdentifierDirectly(null, null);
        var requestOnlyId = fixtures.persistLegalEntityIdentifierDirectly(null, requestId);
        var participantOnlyId = fixtures.persistLegalEntityIdentifierDirectly(participantId, null);
        var bothId = fixtures.persistLegalEntityIdentifierDirectly(participantId, requestId);

        assertThat(fixtures.requestJoinCountFor(neitherId)).isZero();
        assertThat(fixtures.requestJoinCountFor(requestOnlyId)).isEqualTo(1);
        assertThat(fixtures.requestJoinCountFor(participantOnlyId)).isZero();
        assertThat(fixtures.requestJoinCountFor(bothId)).isEqualTo(1);
    }

    /// [OnboardingRequest#addIdentifier] mints a join reachable through
    /// [OnboardingRequest#legalEntityIdentifiersViaJoin] straight away — no separate backfill step is ever needed for an
    /// identifier a writer added itself.
    @Test
    void addIdentifier_identifierImmediatelyReachableThroughTheJoin() {
        var request = fixtures.aRequest().in(Status.Created);
        var identifierId = fixtures.withRequest(request.id,
                r -> r.legalEntityIdentifiersViaJoin().iterator().next().id);

        assertThat(fixtures.requestJoinCountFor(identifierId)).isEqualTo(1);
    }

    /// [OnboardingRequest#removeIdentifier] gives up an identifier completely: dropping the join through the request's
    /// own orphan-removal cascades to delete the identifier row too, since nothing else owns it once the join is gone.
    /// Seeded without the default register extract: an identifier carrying evidence is detached from it by the caller
    /// first (see `OnboardingTransitionsImpl#replaceIdentifiers`), which is not what this pins.
    @Test
    void removeIdentifier_dropsBothTheJoinAndTheIdentifierRow() {
        var owner = new Actor(UUID.randomUUID());
        var request = fixtures.aRequest().ownedBy(owner.sub()).withoutRegisterExtract().in(Status.Created);
        var identifierId = fixtures.withRequest(request.id,
                r -> r.legalEntityIdentifiersViaJoin().iterator().next().id);

        fixtures.withRequestDo(request.id, reloaded -> {
            var identifier = reloaded.legalEntityIdentifiersViaJoin().stream()
                    .filter(i -> identifierId.equals(i.id)).findFirst().orElseThrow();
            reloaded.removeIdentifier(identifier);
        });

        assertThat(fixtures.requestJoinCountFor(identifierId)).isZero();
        assertThat(QuarkusTransaction.requiringNew().call(() -> identifiers.existsById(identifierId)))
                .as("the identifier row itself must be gone too, not just the join").isFalse();
    }

    /// A pre-existing request's identifier is edited through the ordinary transition in a still-editable state: the old
    /// identifier's join drops (cascading to delete the identifier row), and the new one's join is minted alongside it.
    @Test
    void editingIdentifier_dropsTheOldJoinAndIdentifier_mintsTheNewOne() {
        var owner = new Actor(UUID.randomUUID());
        var request = fixtures.aRequest().ownedBy(owner.sub()).in(Status.Created);
        var oldIdentifierId = fixtures.withRequest(request.id,
                r -> r.legalEntityIdentifiersViaJoin().iterator().next().id);

        var newUri = new IdentifierUri(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber());
        editor.edit(request.id, owner,
                new EditOnboardingReq("Fixture Probe B.V.", "Fiona Fixture", null, null, null, null, null, "NL", null,
                        List.of(newUri), null, null, null));

        assertThat(fixtures.requestJoinCountFor(oldIdentifierId)).isZero();
        assertThat(QuarkusTransaction.requiringNew()
                .call(() -> identifiers.existsById(oldIdentifierId))).isFalse();

        var newIdentifierId = fixtures.withRequest(request.id,
                r -> r.legalEntityIdentifiersViaJoin().iterator().next().id);
        assertThat(fixtures.requestJoinCountFor(newIdentifierId)).isEqualTo(1);
    }
}
