package org.bdinetwork.asr.attribute.internal;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.AttestationTarget;
import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.attribute.EvidenceTypeCatalogue;
import org.bdinetwork.asr.attribute.EvidenceTypeCatalogue.AttestationDeclaration;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.jspecify.annotations.Nullable;

import io.quarkus.arc.All;

/// The one place an Intake Country is resolved to the [EvidenceTypeCatalogue] declarations that apply to it: every
/// CDI-discovered catalogue whose [EvidenceTypeCatalogue#supports(String)] matches is unioned — the core default (which
/// supports every country) plus whichever country catalogue also claims it.
///
/// @apiNote Unlike [org.bdinetwork.asr.onboarding.internal.OnboardingEvaluations], which resolves to the single
///          highest-priority evaluator, this resolver unions every applicable catalogue: two catalogues may each
///          contribute declarations for the same evidence type (the core default's `AdminJudgement`, a country's own
///          `RegisterExtract`), and neither should shadow the other.
@ApplicationScoped
class EvidenceTypeCatalogues implements AttestationTypeResolver {

    private final List<EvidenceTypeCatalogue> catalogues;

    EvidenceTypeCatalogues(@All List<EvidenceTypeCatalogue> catalogues) {
        this.catalogues = catalogues;
    }

    /// The union of every applicable catalogue's declarations for the given evidence type.
    ///
    /// @apiNote Resolution matches the Intake Country upper-cased, and an unstamped country normalises to the empty
    ///          string, matching [org.bdinetwork.asr.onboarding.internal.OnboardingEvaluations#evaluatorOf].
    @Override
    public Set<AttestationDeclaration> declarationsFor(String evidenceType, @Nullable String intakeCountry) {
        var country = intakeCountry == null ? "" : intakeCountry.toUpperCase(Locale.ROOT);
        return catalogues.stream().filter(catalogue -> catalogue.supports(country))
                .flatMap(catalogue -> catalogue.declarationsFor(evidenceType).stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Set<String> attestationTypes(
            String evidenceType,
            @Nullable String intakeCountry,
            LegalEntityIdentifier identifier) {
        return attestationTypes(evidenceType, intakeCountry, "identifier scheme " + identifier.identifierUri.scheme(),
                target -> switch (target) {
                case AttestationTarget.IdentifierScheme(var scheme) -> scheme.equals(identifier.identifierUri.scheme());
                case AttestationTarget.AnyIdentifierScheme() -> true;
                case AttestationTarget.DecisionAttribute(var id) -> false;
                case AttestationTarget.AnyDecisionAttribute() -> false;
                });
    }

    @Override
    public Set<String> attestationTypes(
            String evidenceType,
            @Nullable String intakeCountry,
            OnboardingDecisionAttribute attribute) {
        return attestationTypes(evidenceType, intakeCountry, "decision attribute " + attribute.type,
                target -> switch (target) {
                case AttestationTarget.DecisionAttribute(var id) -> id.equals(attribute.type);
                case AttestationTarget.AnyDecisionAttribute() -> true;
                case AttestationTarget.IdentifierScheme(var scheme) -> false;
                case AttestationTarget.AnyIdentifierScheme() -> false;
                });
    }

    /// Returns the types declared for targets `matches` accepts.
    ///
    /// @throws IllegalStateException when no applicable catalogue declares `evidenceType`, or none declares it for a
    ///                               target `matches` accepts — evidence that attests nothing would be linked to nothing
    private Set<String> attestationTypes(
            String evidenceType,
            @Nullable String intakeCountry,
            String target,
            Predicate<AttestationTarget> matches) {
        var declarations = declarationsFor(evidenceType, intakeCountry);
        if (declarations.isEmpty()) {
            throw new IllegalStateException("No evidence-type catalogue for Intake Country '" + intakeCountry
                    + "' declares what evidence type '" + evidenceType + "' attests");
        }
        var matching = declarations.stream().filter(declaration -> matches.test(declaration.target()))
                .map(AttestationDeclaration::attestationType).collect(Collectors.toUnmodifiableSet());
        if (matching.isEmpty()) {
            throw new IllegalStateException("No evidence-type catalogue for Intake Country '" + intakeCountry
                    + "' declares what evidence type '" + evidenceType + "' attests on " + target);
        }
        return matching;
    }
}
