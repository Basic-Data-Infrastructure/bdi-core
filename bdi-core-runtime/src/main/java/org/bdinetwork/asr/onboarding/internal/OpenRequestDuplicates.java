package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.bdinetwork.asr.onboarding.IntakeWarning;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.exceptions.DuplicateOnboardingRequestException;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestLegalEntityIdentifierRepository;
import org.jspecify.annotations.Nullable;

/// The one authoritative open-request duplicate predicate: whether a business register identifier is already held by
/// another open, non-deleted onboarding request. Intake surfaces a hit as a warning while an edit refuses it hard — that
/// verdict difference is intentional and lives with the callers; the predicate and its message live here.
@ApplicationScoped
class OpenRequestDuplicates {

    private static final SchemeDisplay SCHEMES = SchemeDisplay.defaults();

    private final OnboardingRequestLegalEntityIdentifierRepository identifierJoins;

    OpenRequestDuplicates(OnboardingRequestLegalEntityIdentifierRepository identifierJoins) {
        this.identifierJoins = identifierJoins;
    }

    /// Whether any open request holds `identifierUri`.
    boolean existsFor(IdentifierUri identifierUri) {
        return existsForOtherThan(identifierUri, null);
    }

    /// Whether an open request other than `ownRequestId` holds `identifierUri`, so a request editing back to its own
    /// identifier does not collide with itself.
    boolean existsForOtherThan(IdentifierUri identifierUri, @Nullable UUID ownRequestId) {
        return !openRequestsHolding(identifierUri, ownRequestId).isEmpty();
    }

    /// The open, non-deleted requests other than `excludedRequestId` that hold `identifierUri` — the very rows
    /// [#existsForOtherThan] answers over, handed back so the admission sweep can act on them.
    List<OnboardingRequest> openRequestsHolding(IdentifierUri identifierUri, @Nullable UUID excludedRequestId) {
        return identifierJoins.requestsHolding(identifierUri).stream()
                .filter(request -> !request.id.equals(excludedRequestId) && OnboardingLifecycle.isOpen(request.status())
                        && !request.deleted)
                .distinct().toList();
    }

    /// The duplicate verdict the edit path throws.
    static DuplicateOnboardingRequestException duplicate(IdentifierUri identifierUri) {
        return new DuplicateOnboardingRequestException(messageFor(identifierUri));
    }

    /// The same verdict as the intake path surfaces it: a warning under the duplicate's translation key.
    static IntakeWarning warning(IdentifierUri identifierUri) {
        return new IntakeWarning(DuplicateOnboardingRequestException.KEY, messageFor(identifierUri));
    }

    private static String messageFor(IdentifierUri identifierUri) {
        return DuplicateOnboardingRequestException.messageFor(SCHEMES.label(identifierUri));
    }
}
