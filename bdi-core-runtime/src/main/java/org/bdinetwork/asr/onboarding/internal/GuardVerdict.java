package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import org.bdinetwork.asr.common.EnrichmentFact;

/// A [GuardStep]'s decision about a proposed [EnrichmentFact] list: the facts that survive to be written, plus the
/// identifier writes it refused. The record is an immutable value, so a caller reads the blocked writes straight from
/// it.
///
/// @apiNote The [org.bdinetwork.asr.onboarding.GuardEvaluator] SPI returns survivors alone, which keeps it
///          kind-agnostic; reporting blocked writes on the Enrichment Run is a core concern and rides here instead.
/// @param <F>       the kind of fact the vetted step proposed, which the survivors keep because vetting only drops facts
/// @param survivors the facts allowed to be written, in processing order; empty when the whole result was blocked
/// @param blocked   the refused identifier writes, for the run record; empty when nothing collided
record GuardVerdict<F extends EnrichmentFact>(List<F> survivors, List<BlockedIdentifierWrite> blocked) {

    GuardVerdict {
        survivors = List.copyOf(survivors);
        blocked = List.copyOf(blocked);
    }

    /// Returns a verdict that admits every proposed fact with no blocked writes.
    static <F extends EnrichmentFact> GuardVerdict<F> allowing(List<F> survivors) {
        return new GuardVerdict<>(survivors, List.of());
    }
}
