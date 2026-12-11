package org.bdinetwork.asr.onboarding.internal;

import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.jspecify.annotations.Nullable;

/// The audit payload of an identifier's verify or reject, recorded under [#ENTITY_TYPE] keyed by the identifier's id.
///
/// It carries the owning request's id and the identifier's display label, so the request's Activity feed can read the
/// verdict by request id and show it after an edit has hard-deleted the identifier row. `field`, `from` and `to` have
/// the shape of [org.bdinetwork.asr.attribute.EvidenceService.StatusChange].
///
/// @param field     the identifier field that changed, always `validationStatus`
/// @param from      the status the identifier left
/// @param to        the status the identifier entered
/// @param requestId the onboarding request holding the identifier
/// @param label     the identifier's scheme and value as the feed shows them, e.g. `KvK 68750110`
/// @param reason    the admin's reason for the verdict; null on a verdict an approve recorded
record IdentifierVerdict(
        String field,
        String from,
        String to,
        UUID requestId,
        String label,
        @Nullable String reason) {

    static final String ENTITY_TYPE = "LegalEntityIdentifier";

    private static final SchemeDisplay SCHEME_DISPLAY = SchemeDisplay.defaults();

    /// The verdict that moved `identifier` of request `requestId` from `from` to `to`.
    static IdentifierVerdict of(
            UUID requestId,
            LegalEntityIdentifier identifier,
            String from,
            String to,
            @Nullable String reason) {
        return new IdentifierVerdict("validationStatus", from, to, requestId,
                SCHEME_DISPLAY.label(identifier.identifierUri), reason);
    }
}
