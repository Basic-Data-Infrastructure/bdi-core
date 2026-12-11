package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.DerivedIdentifierPolicy;
import org.bdinetwork.asr.attribute.IdentifierView;
import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.onboarding.DerivedIdentifier;
import org.bdinetwork.asr.onboarding.GuardView;
import org.jboss.logging.Logger;

/// A [GuardStep] that decides, per proposed [DerivedIdentifier], whether the value may be written at all. It compares
/// each value with the identifiers the request already carries, before the step that proposed it writes anything:
///
/// - the same value already present under that scheme is dropped, so re-running enrichment adds no duplicate identifier
///   or Evidence; every other value the step proposes under that scheme is dropped with it, because the step still
///   endorses the present value and switching to a sibling would flip the stored value on every pass;
/// - a differing value collides with an identifier whose status is
///   [org.bdinetwork.asr.attribute.AttributeWithEvidence.Status#Verified], or with an intake value the requestor
///   submitted: the fact is blocked and reported as a [BlockedIdentifierWrite], which the Enrichment Run persists and
///   the review screen shows as a discrepancy;
/// - a differing value against an unverified identifier that evidence attests as derived survives, and the writer
///   overwrites that earlier derivation in place;
/// - a value under a scheme the request carries no identifier for survives, and the writer attaches it.
///
/// @apiNote A block reports a discrepancy for a reviewer; it rejects nothing. Fact kinds other than
///          [DerivedIdentifier] are append-only, so they pass through untouched. Which collisions are overwritable and
///          how a surviving write inherits trust from its `source` are [DerivedIdentifierPolicy]'s decisions.
@ApplicationScoped
class VerifiedIdentifierWriteGuardStep implements GuardStep {

    private static final Logger LOG = Logger.getLogger(VerifiedIdentifierWriteGuardStep.class);

    @Override
    public <F extends EnrichmentFact> GuardVerdict<F> vet(GuardView request, List<F> proposed) {
        var present = request.identifiers().stream().map(IdentifierView::identifierUri)
                .collect(Collectors.toSet());
        var endorsedSchemes = proposed.stream().filter(DerivedIdentifier.class::isInstance)
                .map(fact -> ((DerivedIdentifier) fact).identifier()).filter(present::contains)
                .map(IdentifierUri::scheme).collect(Collectors.toSet());
        var survivors = new ArrayList<F>();
        var blocked = new ArrayList<BlockedIdentifierWrite>();
        for (var fact : proposed) {
            if (!(fact instanceof DerivedIdentifier derived)) {
                survivors.add(fact); // append-only kinds never collide
                continue;
            }
            var identifier = derived.identifier();
            if (endorsedSchemes.contains(identifier.scheme())) {
                continue; // the step re-proposes the present value: a no-op, siblings included
            }
            var sameScheme = request.identifiers().stream()
                    .filter(existing -> existing.identifierUri().scheme().equals(identifier.scheme())).toList();
            var protectedExisting = sameScheme.stream()
                    .filter(existing -> !DerivedIdentifierPolicy.isOverwritable(existing)).findFirst();
            if (protectedExisting.isPresent()) {
                var existing = protectedExisting.get();
                LOG.infof(
                        "Enrichment write blocked for request %s: derived %s collides with protected %s (TDR-CORE-0113 B3)",
                        request.requestId(), identifier, existing.identifierUri());
                blocked.add(new BlockedIdentifierWrite(identifier.scheme().value(), identifier.value(),
                        existing.identifierUri().value()));
                continue;
            }
            survivors.add(fact); // new scheme, or overwrite of an unverified earlier derivation
        }
        return new GuardVerdict<>(survivors, blocked);
    }
}
