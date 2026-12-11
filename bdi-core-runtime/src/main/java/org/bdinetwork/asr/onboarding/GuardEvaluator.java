package org.bdinetwork.asr.onboarding;

import java.util.List;

import org.bdinetwork.asr.common.EnrichmentFact;

/// A country-resolved guard on the enrichment write path. It vets the facts a step proposed and returns the subset
/// allowed to be written.
///
/// @implNote Core accepts only a guard that also reports the identifier writes it blocks, through its internal reporting
///           extension, and refuses any other at startup: a guard conflict ends the Enrichment Run only on a reported
///           blocked write. A guard shipped outside core needs that reporting opened on this SPI first.
public interface GuardEvaluator {

    /// Returns whether this guard vets requests for the given Intake Country.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2, canonical upper case; empty when the request is unstamped
    boolean supports(String intakeCountry);

    /// Vets the facts `proposed` for the request `request` views, returning the subset allowed to be written. All of
    /// them allows the write, none blocks it, a subset filters it.
    ///
    /// @implSpec Drop facts; never fabricate one. Survivors must return as the kind `F` the step proposed — erasure does
    ///           not enforce this, and a guard that casts its way to a foreign fact throws `ClassCastException` inside
    ///           another step's `write`. Pass a kind this guard does not recognise through untouched.
    /// @param <F>      the kind of fact the vetted step emits; the survivors keep it
    /// @param request  the view of the request being enriched, built just before this vet
    /// @param proposed the facts a step derived, in processing order
    /// @return the surviving facts, in processing order
    <F extends EnrichmentFact> List<F> vet(GuardView request, List<F> proposed);
}
