package org.bdinetwork.asr.onboarding.dto;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;

/// A response body for the applicant's Terms and Conditions signature and its supporting evidence.
public record TermsAndConditionsSignedResp(
        UUID id,
        AttributeWithEvidence.Status validationStatus,
        List<EvidenceResp> evidences) {
}
