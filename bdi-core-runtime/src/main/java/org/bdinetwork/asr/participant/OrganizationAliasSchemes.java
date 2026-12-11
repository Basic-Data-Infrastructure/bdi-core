package org.bdinetwork.asr.participant;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.bdinetwork.asr.common.SchemeUri;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithName;

/// The policy for the business register identifier scheme an intake country requires for a participant.
///
/// @apiNote Which scheme a country uses is deployment configuration (`asr.participant.organization.alias-scheme.<ISO
///          country>`), so onboarding a country needs no code. An unconfigured country has no required primary
///          identifier, which the `identifier.alias-scheme` check reports before an approval can reach admission. While
///          the technical organization alias is a stable UUID, this scheme ensures the high-quality metadata required
///          for recognizability (TDR-CORE-0054).
@ConfigMapping(prefix = "asr.participant.organization")
public interface OrganizationAliasSchemes {

    /// The configured scheme per intake country, keyed by ISO 3166-1 alpha-2 code.
    @WithName("alias-scheme")
    Map<String, SchemeUri> aliasScheme();

    /// Returns the identifier scheme `intakeCountry` requires for its participants, empty when the country is
    /// unconfigured or unknown.
    ///
    /// @param intakeCountry the Intake Country in any case; a request carrying none has no country to ask about, so what
    ///                      that means is the caller's decision rather than a third answer here.
    /// @implSpec Country codes are matched case-insensitively, so a lowercased configuration key still resolves.
    default Optional<SchemeUri> schemeFor(String intakeCountry) {
        var wanted = intakeCountry.strip().toUpperCase(Locale.ROOT);
        return aliasScheme().entrySet().stream()
                .filter(configured -> configured.getKey().strip().toUpperCase(Locale.ROOT).equals(wanted))
                .map(Map.Entry::getValue).findFirst();
    }
}
