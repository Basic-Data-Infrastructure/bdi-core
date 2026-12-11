package org.bdinetwork.asr.participant;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.SchemeUri;
import org.jspecify.annotations.Nullable;

/// Presentation order for a legal entity's identifiers: the business register identifier its country requires first,
/// every other identifier after it, alphabetically by URI.
///
/// @apiNote A relational set has no order, so without a ranking the wire list — and every view reading its first entry —
///          changes between reads. The scheme comes from [OrganizationAliasSchemes#schemeFor], the lookup that tolerates
///          a lowercased or padded configuration key. Resolving it once per list, rather than per identifier, keeps that
///          policy in one place.
public final class IdentifierRanking {

    private final @Nullable SchemeUri primaryScheme;

    private IdentifierRanking(@Nullable SchemeUri primaryScheme) {
        this.primaryScheme = primaryScheme;
    }

    /// Returns the ranking `country` imposes. A country nobody configured a scheme for ranks nothing first, leaving the
    /// list merely alphabetical.
    ///
    /// @param country the country whose business register ranks first, null when none is known
    public static IdentifierRanking forCountry(OrganizationAliasSchemes schemes, @Nullable String country) {
        return new IdentifierRanking(country == null ? null : schemes.schemeFor(country).orElse(null));
    }

    /// Returns whether `identifier` carries the scheme the country's business register issues.
    public boolean isPrimary(LegalEntityIdentifier identifier) {
        return primaryScheme != null && primaryScheme.equals(identifier.identifierUri.scheme());
    }

    /// Returns `identifiers` in presentation order, primary first.
    public List<LegalEntityIdentifier> rank(Collection<LegalEntityIdentifier> identifiers) {
        return identifiers.stream()
                .sorted(Comparator.comparing(this::isPrimary, Comparator.<Boolean>reverseOrder())
                        .thenComparing(identifier -> identifier.identifierUri.uri()))
                .toList();
    }
}
