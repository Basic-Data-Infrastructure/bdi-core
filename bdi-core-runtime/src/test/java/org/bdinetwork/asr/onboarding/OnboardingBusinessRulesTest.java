package org.bdinetwork.asr.onboarding;

import java.util.List;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.exceptions.ActiveParticipantExistsException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@Tag("requires-database")
class OnboardingBusinessRulesTest {

    @Inject
    OnboardingCallback service;

    @Inject
    OnboardingFixtures fixtures;

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    private static IdentifierUri identifier(String kvkNumber) {
        return new IdentifierUri(SCHEME_0106, kvkNumber);
    }

    private static final String APPLICANT = "alice@acme.example";

    private static CreateOnboardingReq request(String kvkNumber) {
        return CreateOnboardingReq.builder("Acme Logistics B.V.", List.of(identifier(kvkNumber)), "Alice Applicant")
                .intakeCountry("NL").build();
    }

    @Test
    void save_activeParticipantExistsForIdentifier_isBlocked() {
        var kvk = "11111111";
        seedActiveParticipant(kvk);

        assertThatThrownBy(() -> service.save(request(kvk), APPLICANT))
                .isInstanceOf(ActiveParticipantExistsException.class)
                .hasMessage("A participant with KvK " + kvk + " already exists");
    }

    @Test
    void save_suspendedParticipantExistsForIdentifier_isBlockedLikeAnActiveOne() {
        var kvk = "11111112";
        fixtures.persistSuspendedParticipantHoldingKvkNumber(kvk);

        assertThatThrownBy(() -> service.save(request(kvk), APPLICANT))
                .isInstanceOf(ActiveParticipantExistsException.class)
                .hasMessage("A participant with KvK " + kvk + " already exists");
    }

    @Test
    void save_duplicateOpenRequest_isAllowedWithWarning() {
        var kvk = "22222222";

        var originalCount = fixtures.requestCountFor(identifier(kvk));

        seedRequest(kvk, Status.NeedsReview);

        var saved = service.save(request(kvk), APPLICANT);

        assertThat(saved.status()).isEqualTo(Status.Created);
        assertThat(saved.warning()).contains("already in progress").contains(kvk);

        // Verify we now have two requests for the same KVK
        assertThat(fixtures.requestCountFor(identifier(kvk))).isEqualTo(originalCount + 2);
    }

    @Test
    void save_cancelledSiblingRequest_isAllowedWithoutWarning() {
        // COMP-411: a Cancelled sibling is terminal, not open (OnboardingLifecycle#isOpen), so the intake duplicate
        // guard must not warn about it the way it does for an open NeedsReview sibling.
        var kvk = "44444444";

        var originalCount = fixtures.requestCountFor(identifier(kvk));

        seedRequest(kvk, Status.Cancelled);

        var saved = service.save(request(kvk), APPLICANT);

        assertThat(saved.status()).isEqualTo(Status.Created);
        assertThat(saved.warning()).isNull();
        assertThat(fixtures.requestCountFor(identifier(kvk))).isEqualTo(originalCount + 2);
    }

    @Test
    void onboardingSucceeded_preservesWarning() {
        var kvk = "33333333";
        seedRequest(kvk, Status.NeedsReview);
        var saved = service.save(request(kvk), APPLICANT);
        assertThat(saved.warning()).contains(kvk);

        var confirmation = service.onboardingSucceeded(saved);
        assertThat(confirmation.body().request().warning()).isEqualTo(saved.warning());
    }

    private void seedActiveParticipant(String kvkNumber) {
        fixtures.persistActiveParticipantHoldingKvkNumber(kvkNumber);
    }

    private void seedRequest(String kvkNumber, Status status) {
        fixtures.aRequest().legalName("Existing Co B.V.").applicant("Bob Existing", "bob@existing.example")
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Pending).in(status);
    }
}
