package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.GuardEvaluator;
import org.bdinetwork.asr.onboarding.GuardView;
import org.jspecify.annotations.Nullable;

import io.quarkus.arc.All;
import io.quarkus.runtime.Startup;

/// Resolves the [GuardEvaluator] that vets a request's proposed enrichment facts, then runs it. Resolution keys on
/// [supports(country)][GuardEvaluator#supports] and takes the first match, the same idiom [OnboardingEvaluations] and
/// [OnboardingEnrichments] use.
///
/// @apiNote [DefaultOnboardingGuard] supports every country at the lowest priority, so every request reaches a guard and
///          meets the verified-identifier write guard. Only a [ReportingGuardEvaluator] is accepted: a guard conflict
///          ends the run only on a reported blocked write (ADR-00032 §6), so a guard that cannot report one would
///          silently turn a conflict into a narrowing. Created at startup, so a deployment carrying such a guard fails
///          to boot. A country guard shipped outside core needs blocked-write reporting opened on the
///          [GuardEvaluator] SPI first.
@Startup
@ApplicationScoped
class OnboardingGuards {

    /// All CDI-discovered guards, highest priority first, with the core-owned guard that claims every country last.
    private final List<ReportingGuardEvaluator> guards;

    /// Keeps the discovered guards, refusing any that cannot report the writes it blocks.
    ///
    /// @throws IllegalStateException when a discovered guard is not a [ReportingGuardEvaluator]
    OnboardingGuards(@All List<GuardEvaluator> guards) {
        this.guards = guards.stream().map(OnboardingGuards::reporting).toList();
    }

    private static ReportingGuardEvaluator reporting(GuardEvaluator guard) {
        if (guard instanceof ReportingGuardEvaluator reporting) {
            return reporting;
        }
        throw new IllegalStateException("Guard " + guard.getClass().getName()
                + " does not report the identifier writes it blocks, so a conflict it finds could not end the"
                + " Enrichment Run; implement ReportingGuardEvaluator, or remove the guard from the deployment");
    }

    /// Returns the first discovered guard that [supports][GuardEvaluator#supports] the normalised `intakeCountry`.
    ///
    /// @param intakeCountry the request's Intake Country in any case; null normalises to the empty string
    /// @return the first supporting guard, empty when none matches
    Optional<ReportingGuardEvaluator> resolve(@Nullable String intakeCountry) {
        var country = intakeCountry == null ? "" : intakeCountry.toUpperCase(Locale.ROOT);
        return guards.stream().filter(guard -> guard.supports(country)).findFirst();
    }

    /// Resolves the guard for the request `request` views and vets `proposed`, returning the survivors along with the
    /// writes the guard blocked for the Enrichment Run report. With no guard resolved every fact is allowed.
    ///
    /// @param <F> the kind of fact the vetted step emits; the survivors keep it
    /// @return the survivors and any blocked writes
    <F extends EnrichmentFact> GuardVerdict<F> vet(GuardView request, List<F> proposed) {
        return resolve(request.intakeCountry()).map(guard -> guard.vetReporting(request, proposed))
                .orElseGet(() -> GuardVerdict.allowing(proposed));
    }
}
