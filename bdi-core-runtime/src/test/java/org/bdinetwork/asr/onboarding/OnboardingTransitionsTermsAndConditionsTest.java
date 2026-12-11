package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.governance.exceptions.TermsAndConditionsNotPublishedException;
import org.bdinetwork.asr.onboarding.dto.EditOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;

/// COMP-584: an applicant's `signedTermsAndConditions=true` edit used to be silently discarded when the register had no
/// current published Terms and Conditions version for the request's locale — no signature recorded, no error returned,
/// leaving the applicant believing they had accepted while the request carried no record of it. Proves the loud failure
/// (no more silent no-op) and the accept -> record -> submit-succeeds happy path against a real published version.
@QuarkusTest
@Tag("requires-database")
class OnboardingTransitionsTermsAndConditionsTest {

    /// [org.bdinetwork.asr.onboarding.entity.OnboardingRequest#languageTag] falls back to `en` when the fixture leaves
    /// `applicantLocale` unset, which every [OnboardingFixtures.Seed] does — so `en` is the locale
    /// [org.bdinetwork.asr.onboarding.internal.OnboardingTransitionsImpl#handleTermsAndConditions] resolves for every
    /// request this test seeds.
    private static final String LOCALE = "en";

    @Inject
    OnboardingEditor editor;

    @Inject
    OnboardingTransitions transitions;

    @Inject
    OnboardingFixtures fixtures;

    @AfterEach
    void retractPublishedTerms() {
        // Never leaves a published version behind for the next test class sharing the `en` locale.
        fixtures.retractAllCurrentTerms();
    }

    @Test
    void edit_acceptTermsWithNoCurrentVersionPublished_throwsInsteadOfSilentlyNoOping() {
        fixtures.retractAllCurrentTerms();
        var owner = new Actor(UUID.randomUUID());
        var requestId = fixtures.aRequest().ownedBy(owner.sub()).withoutSignedTermsAndConditions()
                .in(Status.Created).id;

        assertThatThrownBy(() -> editor.edit(requestId, owner, acceptingTermsEdit()))
                .isInstanceOf(TermsAndConditionsNotPublishedException.class);

        assertThat(fixtures.requestHoldsSignedTerms(requestId)).isFalse();
    }

    /// Proves the full happy path end to end: accept against a real published version records the signature, and
    /// `submit` then succeeds with no terms blocker — no applicant can reach a state where the terms blocker is still
    /// shown after they accepted.
    @Test
    void edit_acceptTermsWithCurrentVersionPublished_recordsSignatureThenSubmitSucceeds() {
        fixtures.ensureCurrentTerms(LOCALE, "1.0-comp584");
        var owner = new Actor(UUID.randomUUID());
        var requestId = fixtures.aRequest().ownedBy(owner.sub()).withoutSignedTermsAndConditions()
                .in(Status.Created).id;

        editor.edit(requestId, owner, acceptingTermsEdit());

        assertThat(fixtures.requestHoldsSignedTerms(requestId)).isTrue();
        assertThat(fixtures.signedTermsAndConditionsVersion(requestId)).isEqualTo("1.0-comp584");

        transitions.submit(requestId, owner);

        assertThat(fixtures.reload(requestId).status()).isEqualTo(Status.NeedsReview);
    }

    /// Unsigning marks the join row itself soft-deleted, not only the attribute it points at, so the join stays in step
    /// with the soft-delete convention every other ASR entity follows.
    @Test
    void edit_unsignTerms_marksTheJoinRowItselfSoftDeleted() {
        fixtures.ensureCurrentTerms(LOCALE, "1.0-comp1050");
        var owner = new Actor(UUID.randomUUID());
        var requestId = fixtures.aRequest().ownedBy(owner.sub()).withoutSignedTermsAndConditions()
                .in(Status.Created).id;
        editor.edit(requestId, owner, acceptingTermsEdit());

        editor.edit(requestId, owner, unsigningTermsEdit());

        assertThat(fixtures.signedTermsJoinIsDeleted(requestId)).isTrue();
    }

    private EditOnboardingReq acceptingTermsEdit() {
        return new EditOnboardingReq("Legal Name", "Applicant Name", "Kade", "5", null, "1011AB", "Amsterdam", "NL",
                true, null, null, null, null);
    }

    private EditOnboardingReq unsigningTermsEdit() {
        return new EditOnboardingReq("Legal Name", "Applicant Name", "Kade", "5", null, "1011AB", "Amsterdam", "NL",
                false, null, null, null, null);
    }
}
