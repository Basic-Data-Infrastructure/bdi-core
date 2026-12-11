package org.bdinetwork.asr.onboarding;

import java.util.List;

/// An assembled producer of derived onboarding data, for one Intake Country and one trigger family. Its whole
/// contribution is the ordered list of atomic [EnrichmentStep]s it composes. Implementations are CDI beans.
///
/// @apiNote The trigger family is the resolution axis: [SubmissionEnricher] or [ReviewEnricher]. How a run resolves an
///          enricher and drives its steps is described
///          in `bdi-core/docs/arc42/05-building-blocks/onboarding-enrichment-seam.md`.
public interface OnboardingEnricher {

    /// Returns this enricher's stable name, recorded on the Enrichment Run outcome.
    ///
    /// @implSpec Return a fixed value, by convention the simple class name. A `getClass()`-derived name would surface
    ///           the CDI `_ClientProxy` alias for a normal-scoped bean.
    String getName();

    /// Returns whether this enricher derives data for the given Intake Country.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2 country code, canonical upper case
    boolean supports(String intakeCountry);

    /// Returns the atomic steps this enricher composes, in execution order. A later step vets and writes against the
    /// facts an earlier step persisted.
    ///
    /// @apiNote Each step keeps its own fact kind, which the wildcard leaves unnamed: the run hands a step's facts back
    ///          to that step's [EnrichmentStep#write], so kinds line up per step rather than across the list.
    /// @implSpec Compose a credential- or flag-gated step (a paid register poll, GLEIF) only when it resolves, so a
    ///           deployment without that credential simply omits the step.
    /// @return the composed steps, empty when the enricher composes none
    List<EnrichmentStep<?>> steps();
}
