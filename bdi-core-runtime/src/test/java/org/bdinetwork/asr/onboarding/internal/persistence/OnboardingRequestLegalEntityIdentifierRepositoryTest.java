package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves [OnboardingRequestLegalEntityIdentifierRepository#requestsHolding] — the join-backed reverse finder that
/// replaces [org.bdinetwork.asr.onboarding.internal.OpenRequestDuplicates]'s old `identifier.onboardingRequest` read —
/// against the real database, returning the same raw request set the FK navigation did: no filtering on the request's
/// own open/deleted state, since that filtering is [org.bdinetwork.asr.onboarding.internal.OpenRequestDuplicates]'s own
/// job, applied after this read.
@QuarkusTest
@Tag("requires-database")
class OnboardingRequestLegalEntityIdentifierRepositoryTest {

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    OnboardingRequestLegalEntityIdentifierRepository joins;

    @Test
    void requestsHolding_identifierAnchoredToARequest_returnsThatRequest() {
        var requestId = fixtures.aRequest().withoutIdentifier().in(Status.Created).id;
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(null, requestId);

        assertThat(requestIdsHolding(identifierId)).containsExactly(requestId);
    }

    @Test
    void requestsHolding_identifierHeldByNoRequest_returnsEmpty() {
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(null, null);

        assertThat(requestIdsHolding(identifierId)).isEmpty();
    }

    /// The old FK navigation never filtered on the request's own status or soft-delete flag either — that filtering is
    /// [org.bdinetwork.asr.onboarding.internal.OpenRequestDuplicates]'s own job, applied to this read's result. A
    /// non-open, soft-deleted request must still come back from the raw finder.
    @Test
    void requestsHolding_requestNonOpenAndSoftDeleted_stillReturnsIt() {
        var requestId = fixtures.aRequest().withoutIdentifier().in(Status.Declined).id;
        fixtures.withRequestDo(requestId, request -> request.deleted = true);
        var identifierId = fixtures.persistLegalEntityIdentifierDirectly(null, requestId);

        assertThat(requestIdsHolding(identifierId)).containsExactly(requestId);
    }

    private java.util.List<UUID> requestIdsHolding(UUID identifierId) {
        var uri = fixtures.reloadIdentifier(identifierId).identifierUri;
        return QuarkusTransaction.requiringNew()
                .call(() -> joins.requestsHolding(uri).stream().map(r -> r.id).toList());
    }
}
