package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.DerivedIdentifier;
import org.bdinetwork.asr.onboarding.GuardView;

/// A [GuardStep] that keeps at most one derived value per scheme out of a single enrichment step's output. It walks the
/// proposed facts in order, admits the first [DerivedIdentifier] seen for a scheme, drops a later one for that same
/// scheme, and passes every other fact through untouched.
///
/// `NlEuidEnricher` on a request carrying two KvK numbers mints two EUIDs under the one EUID scheme, so the second does
/// not survive:
///
/// ```
/// proposed  = [urn:bdi:legal-id:euid:NLNHR.68750110, urn:bdi:legal-id:euid:NLNHR.12345678, VatValidity]
/// survivors = [urn:bdi:legal-id:euid:NLNHR.68750110, VatValidity]
/// ```
///
/// @apiNote The bookkeeping is one [HashSet] per [#vet] call, so the scope is one step's result. Collisions with
///          identifiers the request already carries or an earlier pass persisted belong to
///          [VerifiedIdentifierWriteGuardStep]. Enrichment steps convert every match instead of picking one, which is
///          what leaves the admission rule to a guard. A duplicate is filtered, not reported as a discrepancy.
/// @implNote List order is the ordering contract of an [org.bdinetwork.asr.onboarding.EnrichmentResult], so "first wins"
///           is deterministic; the facts carry no trust or recency metadata to rank on instead.
///
///           First-wins holds within one step's output. Across two steps of the same enricher this step never compares
///           the values, and [VerifiedIdentifierWriteGuardStep]'s overwrite-an-unverified-derivation rule makes the
///           later step win instead — the opposite order. Composing one enricher from two steps that mint the same
///           scheme would expose that inversion; the NL and BE submission and review enrichers each mint distinct
///           schemes, so no composition does so today.
///
///           A guard step is handed every fact kind — VAT verdicts, register snapshots, mixed lists — so the
///           [DerivedIdentifier] test is what selects the identifiers to narrow.
@ApplicationScoped
class OneDerivedValuePerSchemeGuardStep implements GuardStep {

    @Override
    public <F extends EnrichmentFact> GuardVerdict<F> vet(GuardView request, List<F> proposed) {
        var admittedSchemes = new HashSet<SchemeUri>();
        var survivors = new ArrayList<F>();
        for (var fact : proposed) {
            if (fact instanceof DerivedIdentifier derived && !admittedSchemes.add(derived.identifier().scheme())) {
                continue; // a later value for a scheme already admitted from this list; first in order wins
            }
            survivors.add(fact);
        }
        return GuardVerdict.allowing(survivors);
    }
}
