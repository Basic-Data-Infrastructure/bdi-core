package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.common.IdentifierUri;
import org.jspecify.annotations.Nullable;

/// One [EnrichmentFact] kind: an identifier derived from another identifier the request carries. The derived value is
/// additional, under its own scheme, and the identifier it came from stays intact.
///
/// @apiNote The write path inherits the derived identifier's validation status from `source`, because a deterministic
///          derivation reformats a value and proves nothing the source did not already prove.
/// @param identifier the derived value, under its own scheme
/// @param source     the identifier this value was derived from, whose validation status it inherits
/// @param note       the Evidence `reason` the write path records (e.g. a found LEI's GLEIF registration status), or
///                   null when the derivation needs none
/// @param subject    the company an external lookup says `identifier` belongs to, which the guards compare with the
///                   request; null for a deterministic derivation, which reports no company of its own
public record DerivedIdentifier(
        IdentifierUri identifier,
        IdentifierUri source,
        String evidenceType,
        @Nullable String note,
        @Nullable ReportedSubject subject) implements EnrichmentFact {

    /// Creates a deterministic derivation that needs no note.
    public DerivedIdentifier(IdentifierUri identifier, IdentifierUri source, String evidenceType) {
        this(identifier, source, evidenceType, null, null);
    }

    /// Creates a deterministic derivation carrying `note`.
    public DerivedIdentifier(
            IdentifierUri identifier,
            IdentifierUri source,
            String evidenceType,
            @Nullable String note) {
        this(identifier, source, evidenceType, note, null);
    }
}
