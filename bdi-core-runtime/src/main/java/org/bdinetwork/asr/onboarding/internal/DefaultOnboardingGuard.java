package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.List;

import jakarta.annotation.Priority;
import jakarta.inject.Singleton;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.GuardView;

/// The core-owned [org.bdinetwork.asr.onboarding.GuardEvaluator], vetting every proposed
/// [org.bdinetwork.asr.common.EnrichmentFact] before it is written by folding an ordered list of atomic [GuardStep]s. It
/// [supports][#supports] every country and carries the lowest priority, so a country that ships a guard of its own wins
/// for that country and this one is reached everywhere else.
///
/// @apiNote The steps run in order: [VerifiedIdentifierWriteGuardStep] drops values already present and blocks
///          collisions with protected identifiers, [SameCountryGuardStep] blocks identifiers a source places in another
///          country, [NameMatchGuardStep] blocks looked-up identifiers whose reported names do not match the legal name,
///          then [OneDerivedValuePerSchemeGuardStep] narrows what is left to one derived value per scheme. The collision
///          check runs first so a value contradicting a protected identifier is reported as that, the more actionable
///          discrepancy, and so the country and name steps never judge a value the request already has. A guard that
///          out-ranks this one for a country has to compose the write-guard step itself, or that country loses it. How
///          the run drives steps and guards: `bdi-core/docs/arc42/05-building-blocks/onboarding-enrichment-seam.md`.
@Singleton
@Priority(Integer.MIN_VALUE)
public class DefaultOnboardingGuard implements ReportingGuardEvaluator {

    private final List<GuardStep> steps;

    DefaultOnboardingGuard(
            SameCountryGuardStep sameCountry,
            NameMatchGuardStep nameMatch,
            OneDerivedValuePerSchemeGuardStep oneValuePerSchema,
            VerifiedIdentifierWriteGuardStep writeGuard) {
        this.steps = List.of(writeGuard, sameCountry, nameMatch, oneValuePerSchema);
    }

    @Override
    public boolean supports(String intakeCountry) {
        return true;
    }

    @Override
    public <F extends EnrichmentFact> GuardVerdict<F> vetReporting(GuardView request, List<F> proposed) {
        var survivors = proposed;
        var blocked = new ArrayList<BlockedIdentifierWrite>();
        for (var step : steps) {
            var verdict = step.vet(request, survivors);
            survivors = verdict.survivors();
            blocked.addAll(verdict.blocked());
        }
        return new GuardVerdict<>(survivors, blocked);
    }
}
