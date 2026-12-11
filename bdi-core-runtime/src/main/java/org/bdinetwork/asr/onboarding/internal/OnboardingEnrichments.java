package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.onboarding.OnboardingEnricher;
import org.jspecify.annotations.Nullable;

import io.quarkus.arc.All;

/// Resolves the assembled [OnboardingEnricher] an Enrichment Run drives for a given trigger family. Resolution keys on
/// the family type plus [supports(country)][OnboardingEnricher#supports] and takes the first match, the same idiom
/// [OnboardingEvaluations] uses.
///
/// @apiNote A run resolves one [org.bdinetwork.asr.onboarding.SubmissionEnricher] or
///          [org.bdinetwork.asr.onboarding.ReviewEnricher] per country. Multi-country steps such as GLEIF and VIES are
///          composed inside each country's assembled enricher rather than resolved on their own.
@ApplicationScoped
class OnboardingEnrichments {

    /// All CDI-discovered assembled enrichers, highest priority first. The list holds the concrete per-(country ×
    /// trigger) classes; an atomic enrichment step is not an [OnboardingEnricher].
    private final List<OnboardingEnricher> enrichers;

    OnboardingEnrichments(@All List<OnboardingEnricher> enrichers) {
        this.enrichers = enrichers;
    }

    /// Returns the first discovered enricher of `family` that [supports][OnboardingEnricher#supports] the normalised
    /// `intakeCountry`. Where several would match, CDI priority order decides.
    ///
    /// @param intakeCountry the request's Intake Country in any case; null normalises to the empty string
    /// @param family        the trigger-family type to resolve
    /// @return the first supporting enricher of that family, empty when none matches
    Optional<OnboardingEnricher> resolve(@Nullable String intakeCountry, Class<? extends OnboardingEnricher> family) {
        var country = intakeCountry == null ? "" : intakeCountry.toUpperCase(Locale.ROOT);
        return enrichers.stream().filter(family::isInstance).filter(enricher -> enricher.supports(country)).findFirst();
    }
}
