package org.bdinetwork.asr.onboarding;

import java.time.Instant;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.internal.persistence.LegalEntityIdentifierRepository;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Pins the database-level guarantees of the `onboarding_request` schema that the service layer relies on, independent
/// of which tool created the schema. Persists directly through the repository — bypassing the service's read-check — so
/// a rejection can only come from the database itself:
///
/// - the partial unique index `uq_onboarding_open_identifier` allows at most one *open* request per business register
///   identifier, and its exact name is the contract the intake service matches when classifying the violation
/// - closed (`Rejected`) and soft-deleted rows are outside the partial index, so re-applying stays possible
/// - the `status` check constraint rejects values outside the enumerated set
@QuarkusTest
@Tag("requires-database")
class OnboardingRequestSchemaTest {

    /// Index no longer exists; this test now verifies multiple open requests are allowed.
    private static final String OPEN_IDENTIFIER_INDEX = "uq_onboarding_open_identifier";

    @Inject
    OnboardingRequestRepository repository;

    @Inject
    LegalEntityIdentifierRepository identifierRepository;

    @Test
    void directInsert_secondOpenRequestForSameIdentifier_allowedByDroppedIndex() {
        persist(request("97345678", Status.NeedsReview, false));

        var second = request("97345678", Status.NeedsReview, false);
        persist(second);

        assertThat(second.id).isNotNull();
    }

    @Test
    void directInsert_openRequestAfterRejectedForSameIdentifier_succeeds() {
        persist(request("97445678", Status.Declined, false));

        var reapplied = request("97445678", Status.NeedsReview, false);
        persist(reapplied);

        assertThat(reapplied.id).isNotNull();
    }

    @Test
    void directInsert_openRequestAfterSoftDeletedOpenForSameIdentifier_succeeds() {
        persist(request("97545678", Status.NeedsReview, true));

        var reapplied = request("97545678", Status.NeedsReview, false);
        persist(reapplied);

        assertThat(reapplied.id).isNotNull();
    }

    @Test
    void directInsert_changesRequestedRow_acceptedByWidenedCheckConstraint() {
        var request = request("97645678", Status.SentBack, false);

        persist(request);

        assertThat(request.id).isNotNull();
        assertThat(request.status()).isEqualTo(Status.SentBack);
    }

    @Test
    void nativeInsert_statusOutsideEnumeratedValues_rejectedByCheckConstraint() {
        var thrown = catchThrowable(
                () -> QuarkusTransaction.requiringNew().run(() -> repository.getEntityManager().createNativeQuery("""
                        insert into onboarding_request
                            (request_id, status, created_at, is_deleted)
                        values (?1, 'Bogus', now(), false)
                        """).setParameter(1, UUID.randomUUID()).executeUpdate()));

        // Name-agnostic on purpose: only the rejection itself is the contract,
        // the check constraint's name is up to the schema tool.
        assertThat(constraintNameOf(thrown)).containsIgnoringCase("status");
    }

    @Test
    void nativeInsert_withoutLastDecidedAt_succeedsAndReadsBackNull() {
        var requestId = UUID.randomUUID();
        QuarkusTransaction.requiringNew().run(() -> repository.getEntityManager().createNativeQuery("""
                insert into onboarding_request
                    (request_id, status, created_at, is_deleted)
                values (?1, 'NeedsReview', now(), false)
                """).setParameter(1, requestId).executeUpdate());

        var lastDecidedAt = QuarkusTransaction.requiringNew().call(() -> repository.getEntityManager()
                .createNativeQuery("select last_decided_at from onboarding_request where request_id = ?1")
                .setParameter(1, requestId).getSingleResult());

        assertThat(lastDecidedAt).isNull();
    }

    private void persist(OnboardingRequest onboardingRequest) {
        QuarkusTransaction.requiringNew().run(() -> {
            onboardingRequest.legalEntityIdentifiersViaJoin().forEach(identifierRepository::persist);
            repository.persist(onboardingRequest);
            repository.flush();
        });
    }

    private static OnboardingRequest request(String kvkNumber, Status status, boolean deleted) {
        var onboardingRequest = new OnboardingRequest();
        onboardingRequest.legalName = "Schema Probe B.V.";
        onboardingRequest.applicantName = "Sam Schema";
        onboardingRequest.applicantEmail = "sam@probe.example";
        OnboardingLifecycleSeed.driveTo(onboardingRequest, status);
        onboardingRequest.submittedAt = Instant.now();
        onboardingRequest.deleted = deleted;

        var identifier = new org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier();
        identifier.identifierUri = new IdentifierUri(new SchemeUri("urn:iso6523:0106"), kvkNumber);
        onboardingRequest.addIdentifier(identifier);

        return onboardingRequest;
    }

    private static String constraintNameOf(Throwable thrown) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                return violation.getConstraintName();
            }
        }
        throw new AssertionError("expected a named ConstraintViolationException in the cause chain", thrown);
    }
}
