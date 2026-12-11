package org.bdinetwork.asr.onboarding.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import org.bdinetwork.asr.attribute.dto.EvidenceDetailsResp;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.common.Rollup;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.IdentifierRanking;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

/// The association back office's view of a stored onboarding request: every field [OnboardingReqResp] carries, plus the
/// flag trio and the reminder pair — staff's own record about an applicant, never shown to that applicant. A reason like
/// "verify the KvK registration first" is written for other admins, and `lastReminderBy` is an internal staff
/// identifier. Returned from the admin queue and from byId when the reader holds the association-admin role.
///
/// @param lastDecidedAt      when an admin last decided the request; null until the first admin decision
/// @param flaggedAt          when an admin flagged this request for attention, null while it is not flagged
/// @param flaggedBy          the Keycloak user id of the admin who flagged this request, null while it is not flagged
/// @param flaggedReason      the flagging admin's mandatory reason, null while it is not flagged
/// @param lastReminderAt     when an admin last sent the applicant a reminder, null while none has ever been sent
/// @param lastReminderBy     the Keycloak user id of the admin who last sent a reminder, null while none has ever been
///                           sent
/// @param website            the applicant's organisation website, null when never supplied
/// @param cancellationReason why a `Cancelled` request was cancelled when it was not the applicant's own withdrawal;
///                           absent for a withdrawal and for every other status
/// @param judgements         every `AdminJudgement` evidence recorded on this request's checks, expired ones included:
///                           the rows a judged check's evidence references name, so the reviewing admin reads who judged
///                           it, when and why; empty while no check was ever judged, and always empty on the queue list,
///                           which never shows a judgement
public record AdminOnboardingReqResp(
        UUID id,
        OnboardingRequest.Status status,
        Instant createdAt,
        @Nullable Instant submittedAt,
        @Nullable Instant updatedAt,
        @Nullable Instant lastDecidedAt,
        @Nullable String legalName,
        List<IdentifierResp> identifiers,
        @Nullable String applicantName,
        @Nullable String applicantEmail,
        @Nullable String street,
        @Nullable String houseNumber,
        @Nullable String addition,
        @Nullable String postalCode,
        @Nullable String city,
        @Nullable String countryCode,
        @Nullable String intakeCountry,
        @Nullable UUID participantId,
        @Nullable UUID applicantUserId,
        @Nullable String lastDecisionNote,
        @Nullable String warning,
        @Nullable TermsAndConditionsSignedResp termsAndConditionsSigned,
        @Nullable EvidenceDetailsResp evidenceDetails,
        @Nullable Rollup rollup,
        @Nullable Instant flaggedAt,
        @Nullable UUID flaggedBy,
        @Nullable String flaggedReason,
        @Nullable Instant lastReminderAt,
        @Nullable UUID lastReminderBy,
        @Nullable String representativeRole,
        @Nullable String representativePhone,
        @Nullable String website,
        @JsonInclude(JsonInclude.Include.NON_NULL) OnboardingRequest.@Nullable CancellationReason cancellationReason,
        List<EvidenceResp> judgements) {

    /// Returns the admin-list view, carrying the control-evidence summary.
    ///
    /// @param rollup the derived stoplight for an open request, null once the request is terminal
    public static AdminOnboardingReqResp forAdminList(
            OnboardingRequest a,
            @Nullable EvidenceDetailsResp evidenceDetails,
            @Nullable Rollup rollup,
            OrganizationAliasSchemes schemes) {
        return build(a, evidenceDetails, e -> EvidenceResp.from(e, Map.of()), rollup, schemes, List.of());
    }

    /// Returns the byId view for an association admin, carrying the control-evidence summary through `evidenceMapper`
    /// so the admin sees whether the applicant proved control of an identifier, at what assurance, and when. The owning
    /// requestor reading the same request gets [OnboardingReqResp] instead.
    ///
    /// @apiNote The byId screen reads the standalone `/evaluation` endpoint for the checklist, so this view carries
    ///          no rollup.
    public static AdminOnboardingReqResp forById(
            OnboardingRequest a,
            @Nullable EvidenceDetailsResp evidenceDetails,
            Function<Evidence, EvidenceResp> evidenceMapper,
            OrganizationAliasSchemes schemes) {
        return build(a, evidenceDetails, evidenceMapper, null, schemes, judgementsOf(a, evidenceMapper));
    }

    /// Assembles the view every named factory funnels through, mapping the identifiers with `evidenceMapper` and
    /// ranking them by the request's [OnboardingRequest#rankingCountry].
    private static AdminOnboardingReqResp build(
            OnboardingRequest a,
            @Nullable EvidenceDetailsResp evidenceDetails,
            Function<Evidence, EvidenceResp> evidenceMapper,
            @Nullable Rollup rollup,
            OrganizationAliasSchemes schemes,
            List<EvidenceResp> judgements) {
        var identifiers = IdentifierResp.ranked(a.legalEntityIdentifiersViaJoin(), evidenceMapper,
                IdentifierRanking.forCountry(schemes, a.rankingCountry()));
        var signedAttribute = a.termsAndConditionsSigned();
        var signed = signedAttribute == null ? null : fromSigned(signedAttribute, evidenceMapper);
        return new AdminOnboardingReqResp(a.id, a.status(), a.createdAt, a.submittedAt, a.updatedAt, a.lastDecidedAt,
                a.legalName,
                identifiers, a.applicantName, a.applicantEmail, a.street, a.houseNumber, a.addition, a.postalCode,
                a.city, a.countryCode, a.intakeCountry,
                a.participant == null ? null : a.participant.id, a.applicantUserId, a.lastDecisionNote, null, signed,
                evidenceDetails, rollup, a.flaggedAt, a.flaggedBy, a.flaggedReason, a.lastReminderAt,
                a.lastReminderBy, a.representativeRole, a.representativePhone, a.website,
                a.cancellationReason, judgements);
    }

    /// Walks the request's judgement attributes for their live `AdminJudgement` evidence. Only the byId view calls
    /// this: the attributes and their evidences load lazily, so the queue list skips the walk rather than pay for it
    /// per row.
    private static List<EvidenceResp> judgementsOf(
            OnboardingRequest a,
            Function<Evidence, EvidenceResp> evidenceMapper) {
        return a.judgementAttributes().stream().flatMap(j -> j.getEvidences().stream())
                .filter(e -> !e.deleted).map(evidenceMapper).toList();
    }

    private static TermsAndConditionsSignedResp fromSigned(
            OnboardingDecisionAttribute s,
            Function<Evidence, EvidenceResp> evidenceMapper) {
        var evidences = s.getEvidences().stream().map(evidenceMapper).toList();
        return new TermsAndConditionsSignedResp(s.id, s.validationStatus, evidences);
    }
}
