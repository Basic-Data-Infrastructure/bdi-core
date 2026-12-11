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
import org.bdinetwork.asr.onboarding.IntakeWarning;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.IdentifierRanking;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

/// The applicant-facing view of a stored onboarding request: everything a requestor can act on, and nothing an
/// association admin alone would recognize — see [AdminOnboardingReqResp] for that view. Returned on create as the
/// intake confirmation and on read of the requestor's own request(s). `participantId` is null until the request is
/// approved; `applicantUserId`, the applicant account's Keycloak `sub`, is stamped at intake and carried on the
/// anonymous intake confirmation only while that account is unclaimed. `intakeCountry` is the country whose provider
/// handled the intake, stamped server-side and distinct from the applicant-supplied address `countryCode`.
///
/// @param lastDecisionNote           the latest `sendBack`/`reject` reason, one overwritten field rather than a history;
///                                   null until the first admin decision carries a note
/// @param warning                    the duplicate-open-request warning raised at intake, null when none fired
/// @param warningKey                 the translation key naming the rule behind `warning`; absent exactly when `warning`
///                                   is
/// @param evidenceDetails            the request's control-evidence summary; null when no step-up has happened yet
/// @param rollup                     the derived stoplight of the request's live
///                                   [org.bdinetwork.asr.onboarding.Evaluation]; null once the request is terminal and
///                                   on the views that compute no Evaluation
/// @param createdAt                  when the request was first created, always non-null (MetaEntity's `created_at`);
///                                   the age basis for a `Created` request, which has never been submitted
/// @param lastDecidedAt              when an admin last decided the request (approve, decline, send back, supersede,
///                                   archive); null until the first admin decision, and unmoved by a resubmit
/// @param website                    the applicant's organisation website (COMP-988), null when never supplied
/// @param awaitingHolderConfirmation whether the request was filed against an already-claimed account's email and still
///                                   waits for that account's owner to confirm or decline it; carried on the owner's own
///                                   views and absent from the anonymous intake confirmation
/// @param cancellationReason         why a `Cancelled` request was cancelled when it was not the applicant's own
///                                   withdrawal; absent for a withdrawal and for every other status
public record OnboardingReqResp(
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
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String warningKey,
        @Nullable TermsAndConditionsSignedResp termsAndConditionsSigned,
        @Nullable EvidenceDetailsResp evidenceDetails,
        @Nullable Rollup rollup,
        @Nullable String representativeRole,
        @Nullable String representativePhone,
        @Nullable String website,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Boolean awaitingHolderConfirmation,
        @JsonInclude(JsonInclude.Include.NON_NULL) OnboardingRequest.@Nullable CancellationReason cancellationReason) {

    /// Returns the requestor "my requests" view, with an absent control-evidence summary.
    ///
    /// @param rollup the derived stoplight for an open request, null once the request is terminal
    public static OnboardingReqResp forMine(
            OnboardingRequest a,
            @Nullable Rollup rollup,
            OrganizationAliasSchemes schemes) {
        return build(a, a.applicantUserId, null, e -> EvidenceResp.from(e, Map.of()), null, rollup, schemes,
                a.awaitingHolderConfirmation);
    }

    /// Returns the intake-confirmation view for create and import, with an absent control-evidence summary and no
    /// rollup.
    ///
    /// @param applicantUserId the `sub` to disclose, which the caller withholds (null) for a claimed account on the
    ///                        anonymous path
    /// @param warning         the duplicate-open-request warning when the soft guard fired, null otherwise
    public static OnboardingReqResp forConfirmation(
            OnboardingRequest a,
            @Nullable UUID applicantUserId,
            @Nullable IntakeWarning warning,
            OrganizationAliasSchemes schemes) {
        return build(a, applicantUserId, null, e -> EvidenceResp.from(e, Map.of()), warning, null, schemes, null);
    }

    /// Returns the byId view for the owning requestor, carrying the control-evidence summary through `evidenceMapper`
    /// so an applicant sees whether they proved control of an identifier, at what assurance, and when. An association
    /// admin reading the same request gets [AdminOnboardingReqResp] instead — the REST layer picks the factory by
    /// [org.bdinetwork.asr.onboarding.OnboardingReads.Reader#admin].
    ///
    /// @apiNote The byId screen reads the standalone `/evaluation` endpoint for the checklist, so this view carries
    ///          no rollup.
    public static OnboardingReqResp forById(
            OnboardingRequest a,
            @Nullable EvidenceDetailsResp evidenceDetails,
            Function<Evidence, EvidenceResp> evidenceMapper,
            OrganizationAliasSchemes schemes) {
        return build(a, a.applicantUserId, evidenceDetails, evidenceMapper, null, null, schemes,
                a.awaitingHolderConfirmation);
    }

    /// Assembles the view every named factory funnels through, mapping the identifiers with `evidenceMapper` and
    /// ranking them by the request's [OnboardingRequest#rankingCountry].
    private static OnboardingReqResp build(
            OnboardingRequest a,
            @Nullable UUID applicantUserId,
            @Nullable EvidenceDetailsResp evidenceDetails,
            Function<Evidence, EvidenceResp> evidenceMapper,
            @Nullable IntakeWarning warning,
            @Nullable Rollup rollup,
            OrganizationAliasSchemes schemes,
            @Nullable Boolean awaitingHolderConfirmation) {
        var identifiers = IdentifierResp.ranked(a.legalEntityIdentifiersViaJoin(), evidenceMapper,
                IdentifierRanking.forCountry(schemes, a.rankingCountry()));
        var signedAttribute = a.termsAndConditionsSigned();
        var signed = signedAttribute == null ? null : fromSigned(signedAttribute, evidenceMapper);
        return new OnboardingReqResp(a.id, a.status(), a.createdAt, a.submittedAt, a.updatedAt, a.lastDecidedAt,
                a.legalName,
                identifiers, a.applicantName, a.applicantEmail, a.street, a.houseNumber, a.addition, a.postalCode,
                a.city, a.countryCode, a.intakeCountry,
                a.participant == null ? null : a.participant.id, applicantUserId, a.lastDecisionNote,
                warning == null ? null : warning.message(), warning == null ? null : warning.key(), signed,
                evidenceDetails, rollup, a.representativeRole, a.representativePhone,
                a.website, awaitingHolderConfirmation, a.cancellationReason);
    }

    private static TermsAndConditionsSignedResp fromSigned(
            OnboardingDecisionAttribute s,
            Function<Evidence, EvidenceResp> evidenceMapper) {
        var evidences = s.getEvidences().stream().map(evidenceMapper).toList();
        return new TermsAndConditionsSignedResp(s.id, s.validationStatus, evidences);
    }
}
