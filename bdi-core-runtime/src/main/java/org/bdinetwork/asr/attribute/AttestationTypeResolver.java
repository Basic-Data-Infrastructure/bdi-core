package org.bdinetwork.asr.attribute;

import java.util.Set;

import org.bdinetwork.asr.attribute.EvidenceTypeCatalogue.AttestationDeclaration;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.jspecify.annotations.Nullable;

/// Resolves which Attestation Types a new evidence attests to the attribute it is recorded on, from the
/// [EvidenceTypeCatalogue] declarations that apply to an Intake Country. A writer passes the result to
/// [EvidenceService]'s `record`.
///
/// @apiNote The attribute module knows the catalogues but not the request, so the caller supplies the request's Intake
///          Country. Evidence recorded on an attribute no declaration targets is refused rather than linked to types
///          nobody declared for it; TDR-CORE-0069 records why.
public interface AttestationTypeResolver {

    /// Returns every (target, Attestation Type) pair the catalogues applying to `intakeCountry` declare for
    /// `evidenceType`, empty when none declares it.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2 Intake Country in any case, or null on a request no provider stamped
    Set<AttestationDeclaration> declarationsFor(String evidenceType, @Nullable String intakeCountry);

    /// Returns the Attestation Types `evidenceType` attests to `identifier`.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2 Intake Country, or null on a request no provider stamped
    /// @return the [AttestationType] constants declared for the identifier's scheme or for any identifier, never empty
    /// @throws IllegalStateException when no catalogue applying to `intakeCountry` declares `evidenceType` for the
    ///                               identifier's scheme
    Set<String> attestationTypes(String evidenceType, @Nullable String intakeCountry, LegalEntityIdentifier identifier);

    /// Returns the Attestation Types `evidenceType` attests to `attribute`.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2 Intake Country, or null on a request no provider stamped
    /// @return the [AttestationType] constants declared for the attribute's id — or, on a judgement attribute, for any
    ///         decision attribute — never empty
    /// @throws IllegalStateException when no catalogue applying to `intakeCountry` declares `evidenceType` for
    ///                               the attribute
    Set<String> attestationTypes(
            String evidenceType,
            @Nullable String intakeCountry,
            OnboardingDecisionAttribute attribute);
}
