package org.bdinetwork.asr.onboarding;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.internal.persistence.LegalEntityIdentifierRepository;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.document.DocumentTypes;
import org.bdinetwork.asr.document.internal.persistence.Document;
import org.bdinetwork.asr.document.internal.persistence.DocumentRepository;
import org.bdinetwork.asr.governance.entity.TermsAndConditions;
import org.bdinetwork.asr.governance.internal.persistence.TermsAndConditionsRepository;
import org.bdinetwork.asr.onboarding.dto.EditOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@Tag("requires-database")
class TermsAndConditionsStatusTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    @Inject
    OnboardingEditor editor;

    @Inject
    OnboardingRequestRepository repository;

    @Inject
    LegalEntityIdentifierRepository identifierRepository;

    @Inject
    TermsAndConditionsRepository tcRepository;

    @Inject
    DocumentRepository documentRepository;

    @Test
    void enrich_signTermsAndConditions_shouldStartAsPending() {
        var owner = new Actor(UUID.randomUUID());
        var requestId = seed("73145678", owner.sub());

        // Ensure there is a current T&C for a specific test locale to avoid conflicting with dev seed data.
        QuarkusTransaction.requiringNew().run(() -> {
            tcRepository.update("isCurrent = false where locale = 'test' and isCurrent = true");
            var doc = new Document();
            doc.documentTypeCode = DocumentTypes.TERMS_AND_CONDITIONS;
            doc.contentType = "application/pdf";
            doc.fileName = "tc.pdf";
            doc.sizeBytes = 1024;
            documentRepository.persist(doc);

            var tc = new TermsAndConditions();
            tc.version = "1.0";
            tc.locale = "test";
            tc.isCurrent = true;
            tc.documentId = doc.id;
            tcRepository.persist(tc);
        });

        var editReq = new EditOnboardingReq("Legal Name", "Applicant Name", "Address", "1", null, "1234AB", "City",
                "NL", true, null, null, null, null);

        editor.edit(requestId, owner, editReq);

        var request = reload(requestId);
        var signed = request.termsAndConditionsSigned();
        assertThat(signed).isNotNull();

        // This is what we want to change from Verified to Pending
        assertThat(signed.validationStatus).isEqualTo(AttributeWithEvidence.Status.Pending);

        QuarkusTransaction.requiringNew().run(() -> {
            var reloadedRequest = repository.findById(requestId);
            var evidences = Objects.requireNonNull(reloadedRequest.termsAndConditionsSigned()).getEvidences();
            assertThat(evidences).hasSize(1);

            // This is what we want to change from Approved to Pending
            assertThat(evidences.get(0).validationStatus).isEqualTo(Evidence.Status.Pending);
        });
    }

    private OnboardingRequest reload(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var request = repository.findById(requestId);
            if (request.decisionAttributes != null) {
                request.decisionAttributes.size();
            }
            return request;
        });
    }

    private UUID seed(String kvkNumber, UUID applicantUserId) {
        var request = new OnboardingRequest();
        request.legalName = "Initial Name";
        request.applicantName = "Initial Applicant";
        request.applicantEmail = "initial@example.com";
        request.applicantUserId = applicantUserId;
        request.applicantLocale = "test";
        request.submittedAt = Instant.now();
        request.markCreated();
        request.transitionTo(OnboardingRequest.Status.InProgress);

        var identifier = new org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier();
        identifier.identifierUri = new IdentifierUri(SCHEME_0106, kvkNumber);
        request.addIdentifier(identifier);

        QuarkusTransaction.requiringNew().run(() -> {
            request.legalEntityIdentifiersViaJoin().forEach(identifierRepository::persist);
            repository.persist(request);
        });
        return request.id;
    }
}
