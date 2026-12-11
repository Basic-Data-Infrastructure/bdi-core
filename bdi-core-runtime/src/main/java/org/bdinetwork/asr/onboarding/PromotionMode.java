package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;

/// Whether an approve verifies the promoted attributes itself or requires them verified beforehand.
public enum PromotionMode {

    /// Approve moves every `Pending` attribute in the set to `Verified`; a `Rejected` one refuses the approve.
    VERIFY_ON_PROMOTION,

    /// Approve moves nothing; any attribute in the set not already `Verified` refuses the approve.
    REQUIRE_VERIFIED;

    /// Returns whether an attribute in the promoted set at `status` refuses the approve under this mode.
    public boolean refuses(Status status) {
        return switch (this) {
        case VERIFY_ON_PROMOTION -> status == Status.Rejected;
        case REQUIRE_VERIFIED -> status != Status.Verified;
        };
    }
}
