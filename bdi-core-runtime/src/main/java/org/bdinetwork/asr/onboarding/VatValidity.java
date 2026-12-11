package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.common.IdentifierUri;
import org.jspecify.annotations.Nullable;

/// One [EnrichmentFact] kind: what EU VIES said about the request's VAT number when a run asked it.
///
/// @apiNote Persisted append-only onto the VAT identifier's own Evidence, attested `active`, which the pure
///          `identifier.vat-valid` check reads offline as that attestation.
/// @param source             the VAT identifier the verdict was obtained for
/// @param valid              whether VIES confirmed the number; an invalid verdict is a discrepancy, not an error
/// @param name               the name the member state returned, best-effort; may be null or `---`
/// @param consultationNumber the VIES consultation number proving the check was made, or null when no requester VAT was
///                           configured to send
public record VatValidity(
        IdentifierUri source,
        boolean valid,
        @Nullable String name,
        @Nullable String consultationNumber) implements EnrichmentFact {
}
