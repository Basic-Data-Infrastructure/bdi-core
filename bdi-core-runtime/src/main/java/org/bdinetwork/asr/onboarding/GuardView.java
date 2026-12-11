package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.attribute.IdentifierView;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.jspecify.annotations.Nullable;

/// What a [GuardEvaluator] may read about the onboarding request whose proposed facts it vets: a read-only view, built
/// by [#of(OnboardingRequest)] from the live request immediately before each step's vet (TDR-CORE-0099).
///
/// @apiNote Building it per step is what lets a guard see every write already made in the run, including the previous
///          step's write in the same pass. A guard cannot mutate the request through it, and a guard test builds one
///          directly with no entity and no database.
/// @param requestId     the request's id
/// @param legalName     the company's legal name as the applicant entered it, or null
/// @param intakeCountry the Intake Country, or null while unstamped
/// @param identifiers   the request's identifiers, in request order
public record GuardView(
        UUID requestId,
        @Nullable String legalName,
        @Nullable String intakeCountry,
        List<IdentifierView> identifiers) {

    /// Copies `identifiers` into an unmodifiable list.
    public GuardView {
        identifiers = List.copyOf(identifiers);
    }

    /// Builds the view of `request` as it stands now: the single builder every vet goes through.
    ///
    /// @apiNote Call it inside the caller's transaction. It reads the request's identifiers and their evidence and
    ///          attestations, so the lazy loads happen here and not in a guard.
    public static GuardView of(OnboardingRequest request) {
        return new GuardView(request.id, request.legalName, request.intakeCountry,
                request.legalEntityIdentifiersViaJoin().stream().map(IdentifierView::of).toList());
    }
}
