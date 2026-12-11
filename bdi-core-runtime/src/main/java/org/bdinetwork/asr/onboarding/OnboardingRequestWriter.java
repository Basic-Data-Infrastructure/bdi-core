package org.bdinetwork.asr.onboarding;

import jakarta.inject.Singleton;

import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.DerivedIdentifierPolicy;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.IdentifierView;
import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.jspecify.annotations.Nullable;

/// The write path that adds derived identifiers to an [OnboardingRequest]. It sees only facts the write-guard has
/// already let through, so it attaches or overwrites without judging collisions. A single application-scoped instance
/// serves every request, which each method takes as a parameter.
///
/// @apiNote An enricher owns this writer as a member and writes its derived facts back through it. Appending Evidence to
///          an attribute already present is the plain [org.bdinetwork.asr.onboarding.EvidenceWriter]'s job. How the
///          guard and the writers divide the
///          work: `bdi-core/docs/arc42/05-building-blocks/onboarding-enrichment-seam.md`.
@Singleton
public class OnboardingRequestWriter {

    private final EvidenceService evidenceService;
    private final LegalEntityIdentifiers identifiers;
    private final AttestationTypeResolver attestationTypes;

    public OnboardingRequestWriter(
            EvidenceService evidenceService,
            LegalEntityIdentifiers identifiers,
            AttestationTypeResolver attestationTypes) {
        this.evidenceService = evidenceService;
        this.identifiers = identifiers;
        this.attestationTypes = attestationTypes;
    }

    /// Writes `identifier` onto `request` as an additional identifier, attaching it when the request holds none under
    /// that scheme yet and otherwise overwriting the one already there in place. The written identifier inherits its
    /// validation status from `source`.
    ///
    /// @apiNote The guard has already dropped idempotent re-writes and blocked collisions with verified or intake
    ///          values, so what arrives here is a new scheme or an overwritable earlier derivation.
    /// @param identifier   the derived additional identifier to write
    /// @param source       the identifier it was derived from, whose validation status it inherits
    /// @param evidenceType the Evidence type the write is recorded under
    /// @param note         an admin-readable annotation stored as the Evidence `reason`, or null when none
    public void writeIdentifier(
            OnboardingRequest request,
            IdentifierUri identifier,
            IdentifierUri source,
            String evidenceType,
            @Nullable String note) {
        var scheme = identifier.scheme();
        var existingSameScheme = request.legalEntityIdentifiersViaJoin().stream()
                .filter(existing -> existing.identifierUri.scheme().equals(scheme)).findFirst();
        if (existingSameScheme.isEmpty()) {
            attachNew(request, identifier, source, evidenceType, note);
            return;
        }
        overwriteDerivation(request, existingSameScheme.get(), identifier, source, evidenceType, note);
    }

    /// Writes `identifier` onto `request` as an additional identifier, attaching it when the request holds none under
    /// that scheme yet and otherwise overwriting the one already there in place. Links the identifier to `evidence`.
    public void writeIdentifier(
            OnboardingRequest request,
            IdentifierUri identifier,
            IdentifierUri source,
            Evidence evidence) {
        var scheme = identifier.scheme();
        var existingSameScheme = request.legalEntityIdentifiersViaJoin().stream()
                .filter(existing -> existing.identifierUri.scheme().equals(scheme)).findFirst();
        if (existingSameScheme.isEmpty()) {
            attachNew(request, identifier, source, evidence);
            return;
        }
        overwriteDerivation(request, existingSameScheme.get(), identifier, source, evidence);
    }

    /// Resolves the identifier `on` that `request` already carries, so an enricher can append Evidence onto it through
    /// the plain [org.bdinetwork.asr.onboarding.EvidenceWriter].
    ///
    /// @apiNote A fact referencing an identifier no earlier fact created is a programming error, so this throws rather
    ///          than dropping the evidence.
    /// @return the evidence-carrying identifier the request holds under `on`
    /// @throws IllegalStateException when the request carries no such identifier
    public AttributeWithEvidence require(OnboardingRequest request, IdentifierUri on) {
        return request.legalEntityIdentifiersViaJoin().stream()
                .filter(identifier -> identifier.identifierUri.equals(on)).findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Cannot append evidence: request does not carry identifier " + on));
    }

    private void attachNew(
            OnboardingRequest request,
            IdentifierUri identifierUri,
            IdentifierUri source,
            String evidenceType,
            @Nullable String note) {
        var identifier = new LegalEntityIdentifier();
        identifier.identifierUri = identifierUri;
        identifier.validationStatus = inheritedStatus(request, source);
        // No Actor here: an enricher's derivation is system-authored, not attributable to a person, so the minted
        // join's createdBy stays unset (same reasoning as OnboardingRequest#addDecisionAttribute).
        request.addIdentifier(identifier);
        identifiers.write(identifier);
        recordDerivation(request, identifier, evidenceType, note);
    }

    /// Replaces the earlier unverified derivation in place, keeping the same identifier row and recording a fresh
    /// Automatic Evidence for the audit trail.
    private void overwriteDerivation(
            OnboardingRequest request,
            LegalEntityIdentifier existing,
            IdentifierUri identifierUri,
            IdentifierUri source,
            String evidenceType,
            @Nullable String note) {
        existing.identifierUri = identifierUri;
        existing.validationStatus = inheritedStatus(request, source);
        identifiers.write(existing);
        // Changed in place, so the aggregate never sees it.
        request.touch();
        recordDerivation(request, existing, evidenceType, note);
    }

    private void attachNew(
            OnboardingRequest request,
            IdentifierUri identifierUri,
            IdentifierUri source,
            Evidence evidence) {
        var identifier = new LegalEntityIdentifier();
        identifier.identifierUri = identifierUri;
        identifier.validationStatus = inheritedStatus(request, source);
        request.addIdentifier(identifier);
        identifiers.write(identifier);
        linkEvidence(request, identifier, evidence);
    }

    private void overwriteDerivation(
            OnboardingRequest request,
            LegalEntityIdentifier existing,
            IdentifierUri identifierUri,
            IdentifierUri source,
            Evidence evidence) {
        existing.identifierUri = identifierUri;
        existing.validationStatus = inheritedStatus(request, source);
        identifiers.write(existing);
        // Changed in place, so the aggregate never sees it.
        request.touch();
        linkEvidence(request, existing, evidence);
    }

    private void linkEvidence(
            OnboardingRequest request,
            LegalEntityIdentifier identifier,
            Evidence evidence) {
        evidenceService.link(identifier, evidence,
                attestationTypes.attestationTypes(evidence.type, request.intakeCountry, identifier));
    }

    /// Records the Automatic, Approved Evidence of a derivation on `identifier`, attesting what the request's Intake
    /// Country declares for `evidenceType`.
    private void recordDerivation(
            OnboardingRequest request,
            LegalEntityIdentifier identifier,
            String evidenceType,
            @Nullable String note) {
        evidenceService.record(identifier,
                new NewEvidence(evidenceType, Evidence.Source.Automatic, Evidence.Status.Approved, null, note),
                attestationTypes.attestationTypes(evidenceType, request.intakeCountry, identifier));
    }

    /// Resolves the `source` identifier on `request` and asks [DerivedIdentifierPolicy] what validation status the
    /// derived identifier inherits from it.
    ///
    /// @implNote Reads the live entity at write time, never a view built earlier for the guard, so a source verified
    ///           between the guard's vet and this write passes its trust on.
    private static AttributeWithEvidence.Status inheritedStatus(OnboardingRequest request, IdentifierUri source) {
        var sourceIdentifier = request.legalEntityIdentifiersViaJoin().stream()
                .filter(existing -> existing.identifierUri.equals(source)).findFirst().map(IdentifierView::of)
                .orElse(null);
        return DerivedIdentifierPolicy.inherited(sourceIdentifier);
    }
}
