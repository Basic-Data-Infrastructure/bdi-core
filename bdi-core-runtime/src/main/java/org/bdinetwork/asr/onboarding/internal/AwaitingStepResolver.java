package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.onboarding.CheckOutcome;
import org.bdinetwork.asr.onboarding.CheckResult;
import org.bdinetwork.asr.onboarding.ConsumedAttestation;
import org.bdinetwork.asr.onboarding.EnrichmentStep;
import org.bdinetwork.asr.onboarding.OnboardingCheck;
import org.bdinetwork.asr.onboarding.ReviewEnricher;
import org.bdinetwork.asr.onboarding.SubmissionEnricher;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.jspecify.annotations.Nullable;

/// Names the composed enrichment step a `PENDING` or `MISSING` check waits for, from the pairs the check consumes and
/// the evidence types the Intake Country's composed steps produce.
///
/// @apiNote A check's consumed pairs are alternatives: any one producing step can settle it. The result is the first
///          composed step, submission steps before review steps, that produces a pair the request does not yet carry.
///          When every producing step's pair is already attested, the check waits on something other than a step.
@ApplicationScoped
public class AwaitingStepResolver {

    private final OnboardingEnrichments enrichments;
    private final AttestationTypeResolver attestationTypes;

    AwaitingStepResolver(OnboardingEnrichments enrichments, AttestationTypeResolver attestationTypes) {
        this.enrichments = enrichments;
        this.attestationTypes = attestationTypes;
    }

    /// Returns the name of the step `check` waits for on `request`, or [CheckResult#NOT_CONFIGURED] when no composed
    /// step produces what it consumes.
    ///
    /// @return null when `outcome` is neither `PENDING` nor `MISSING`, when the check consumes no step output, or when
    ///         every producing step already recorded its evidence
    @Nullable
    public String awaitingStep(OnboardingRequest request, OnboardingCheck check, CheckOutcome outcome) {
        var consumed = check.consumedAttestations();
        if (!(outcome == CheckOutcome.PENDING || outcome == CheckOutcome.MISSING) || consumed.isEmpty()) {
            return null;
        }
        var producesAny = false;
        for (var step : composedSteps(request)) {
            var awaited = producedPairs(step, request.intakeCountry).stream().filter(consumed::contains).toList();
            if (awaited.isEmpty()) {
                continue;
            }
            producesAny = true;
            if (awaited.stream().anyMatch(pair -> !isAttested(request, pair))) {
                return step.getName();
            }
        }
        return producesAny ? null : CheckResult.NOT_CONFIGURED;
    }

    private List<EnrichmentStep<?>> composedSteps(OnboardingRequest request) {
        return Stream.of(SubmissionEnricher.class, ReviewEnricher.class)
                .flatMap(family -> enrichments.resolve(request.intakeCountry, family).stream())
                .flatMap(enricher -> enricher.steps().stream()).toList();
    }

    private Set<ConsumedAttestation> producedPairs(EnrichmentStep<?> step, @Nullable String intakeCountry) {
        return step.producedEvidenceTypes().stream()
                .flatMap(type -> attestationTypes.declarationsFor(type, intakeCountry).stream())
                .flatMap(declaration -> ConsumedAttestation.from(declaration).stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean isAttested(OnboardingRequest request, ConsumedAttestation pair) {
        return request.legalEntityIdentifiersViaJoin().stream()
                .filter(identifier -> pair.scheme().equals(identifier.identifierUri.scheme()))
                .anyMatch(identifier -> identifier.isAttestedAs(pair.attestationType()));
    }
}
