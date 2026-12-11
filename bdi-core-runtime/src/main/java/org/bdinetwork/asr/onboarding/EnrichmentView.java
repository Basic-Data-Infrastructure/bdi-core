package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bdinetwork.asr.attribute.AttestationType;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// What an [EnrichmentStep] may read about the onboarding request it enriches: a read-only view, built by
/// [#of(OnboardingRequest)] as the request stands before the step, every earlier write of the Enrichment Run included,
/// and shared by the steps that follow until one of them writes (TDR-CORE-0099).
///
/// @apiNote The view answers input-level idempotence over the persisted enrichment output: a step consults
///          [#hasOutputFrom] or [#hasDerivedIdentifierUnder] before calling out, and does its external work for an input
///          only when its own output for that input is absent. It carries no validation status: a step derives from what
///          the request holds, not from how far it was verified. A step test builds one directly with no entity and no
///          database.
/// @param requestId   the request's id
/// @param identifiers the request's identifiers, in request order
public record EnrichmentView(UUID requestId, List<EnrichmentView.Identifier> identifiers) {

    /// Copies `identifiers` into an unmodifiable list.
    public EnrichmentView {
        identifiers = List.copyOf(identifiers);
    }

    /// Builds the view of `request` as it stands now: the single builder every pass goes through.
    ///
    /// @apiNote Call it inside the caller's transaction. It reads the request's identifiers and their evidence and
    ///          attestations, so the lazy loads happen here and not in a step.
    public static EnrichmentView of(OnboardingRequest request) {
        return new EnrichmentView(request.id,
                request.legalEntityIdentifiersViaJoin().stream().map(Identifier::of).toList());
    }

    /// Returns every identifier's URI, in request order.
    public List<IdentifierUri> identifierUris() {
        return identifiers.stream().map(Identifier::identifierUri).toList();
    }

    /// Returns the URIs of the identifiers under `scheme`, in request order.
    public List<IdentifierUri> identifiersUnder(SchemeUri scheme) {
        return identifierUris().stream().filter(uri -> uri.scheme().equals(scheme)).toList();
    }

    /// Returns whether the request already carries live `Automatic` Evidence of `outputType` on `input`. True means the
    /// external call for that input was already made and recorded.
    ///
    /// @param outputType the Evidence type the step appends onto the identifier it consulted, e.g. `RegisterExtract` or
    ///                   `VatValidation`
    /// @param input      the identifier the step would consult its external source under
    public boolean hasOutputFrom(String outputType, IdentifierUri input) {
        return identifiers.stream().filter(identifier -> identifier.identifierUri().equals(input))
                .anyMatch(identifier -> identifier.automaticOutputTypes().contains(outputType));
    }

    /// Returns whether the request already carries an identifier under `outputScheme` that live Evidence attests
    /// [AttestationType#DERIVED]. True means a mint step already produced the derivation, so its external lookup can be
    /// skipped.
    ///
    /// @apiNote An intake identifier under the same scheme is not attested derived, whether or not a check confirmed it,
    ///          so it does not count: the step still runs, and the guard vets its output against that value.
    /// @param outputScheme the scheme the mint step writes its output under, e.g. `urn:iso6523:0199`
    public boolean hasDerivedIdentifierUnder(SchemeUri outputScheme) {
        return identifiers.stream().filter(identifier -> identifier.identifierUri().scheme().equals(outputScheme))
                .anyMatch(identifier -> identifier.attestationTypes().contains(AttestationType.DERIVED));
    }

    /// One identifier as a step sees it: its URI and the provenance its live evidence records.
    ///
    /// @param identifierUri        the scheme and value
    /// @param automaticOutputTypes the type of every non-deleted `Automatic` Evidence on it
    /// @param attestationTypes     every claim its non-deleted Evidence attests, an [AttestationType] constant each
    public record Identifier(
            IdentifierUri identifierUri,
            Set<String> automaticOutputTypes,
            Set<String> attestationTypes) {

        /// Copies the sets into unmodifiable ones.
        public Identifier {
            automaticOutputTypes = Set.copyOf(automaticOutputTypes);
            attestationTypes = Set.copyOf(attestationTypes);
        }

        /// Returns the view of `identifier`.
        static Identifier of(LegalEntityIdentifier identifier) {
            var automaticOutputTypes = identifier.getEvidences().stream()
                    .filter(evidence -> !evidence.deleted && evidence.source == Evidence.Source.Automatic)
                    .map(evidence -> evidence.type).filter(Objects::nonNull).collect(Collectors.toSet());
            return new Identifier(identifier.identifierUri, automaticOutputTypes, identifier.liveAttestationTypes());
        }
    }
}
