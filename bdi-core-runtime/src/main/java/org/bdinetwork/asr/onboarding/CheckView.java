package org.bdinetwork.asr.onboarding;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bdinetwork.asr.attribute.AttestationView;
import org.bdinetwork.asr.attribute.IdentifierView;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.jspecify.annotations.Nullable;

/// What an [OnboardingCheck] may read about the onboarding request it judges: a read-only view, built once per
/// evaluation by [#of(OnboardingRequest)] and shared by every check, requirement and evaluator of that evaluation
/// (TDR-CORE-0099).
///
/// @apiNote A check cannot mutate the request through this view, and a check test builds one directly with no entity and
///          no database.
/// @param requestId     the request's id
/// @param participantId the id of the participant the request was admitted into, or null while it was not
/// @param legalName     the company's legal name as the applicant entered it, or null
/// @param street        the registered office's street, or null
/// @param houseNumber   the registered office's house number, or null
/// @param postalCode    the registered office's postal code, or null
/// @param city          the registered office's city, or null
/// @param intakeCountry the Intake Country, or null while unstamped
/// @param identifiers   the request's identifiers, in request order
/// @param signedTerms   the live attestations on the request's signed Terms and Conditions attribute, empty when it
///                      carries none
/// @param judgements    the live attestations on each judgement attribute, keyed by the check id it judges
public record CheckView(
        UUID requestId,
        @Nullable UUID participantId,
        @Nullable String legalName,
        @Nullable String street,
        @Nullable String houseNumber,
        @Nullable String postalCode,
        @Nullable String city,
        @Nullable String intakeCountry,
        List<IdentifierView> identifiers,
        List<AttestationView> signedTerms,
        Map<String, List<AttestationView>> judgements) {

    /// Copies the collections into unmodifiable ones.
    public CheckView {
        identifiers = List.copyOf(identifiers);
        signedTerms = List.copyOf(signedTerms);
        judgements = Map.copyOf(judgements);
    }

    /// Builds the view of `request`: the single builder every evaluation goes through.
    ///
    /// @apiNote Call it inside the caller's transaction. It reads the request's identifiers, their evidence and
    ///          attestations, and its decision attributes, so the lazy loads happen here and not in a check.
    public static CheckView of(OnboardingRequest request) {
        var participant = request.participant;
        var signed = request.termsAndConditionsSigned();
        return new CheckView(request.id, participant == null ? null : participant.id, request.legalName,
                request.street, request.houseNumber, request.postalCode, request.city, request.intakeCountry,
                request.legalEntityIdentifiersViaJoin().stream().map(IdentifierView::of).toList(),
                signed == null ? List.of() : AttestationView.liveOf(signed), judgementsOf(request));
    }

    /// Returns the live attestations of the judgement for `checkId`, empty when the request carries none.
    public List<AttestationView> judgementFor(String checkId) {
        return judgements.getOrDefault(checkId, List.of());
    }

    /// Keys each live judgement attribute's attestations by the check id it judges, the first attribute winning as
    /// [OnboardingRequest#judgementFor(String)] picks it.
    private static Map<String, List<AttestationView>> judgementsOf(OnboardingRequest request) {
        var judgements = new LinkedHashMap<String, List<AttestationView>>();
        for (OnboardingDecisionAttribute judgement : request.judgementAttributes()) {
            judgements.putIfAbsent(judgement.type, AttestationView.liveOf(judgement));
        }
        return judgements;
    }
}
