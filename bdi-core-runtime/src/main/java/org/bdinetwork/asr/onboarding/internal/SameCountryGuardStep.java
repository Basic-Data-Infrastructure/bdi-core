package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.DerivedIdentifier;
import org.bdinetwork.asr.onboarding.GuardView;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

/// A [GuardStep] that never attaches an identifier a source says belongs to a company in another country than the
/// request's Intake Country, such as the LEI of a foreign sister or subsidiary that a register lookup also returned.
///
/// @apiNote The write is blocked as a [BlockedIdentifierWrite.Reason#FOREIGN_COUNTRY], which the admin sees under
///          `register.no-blocked-writes`. A [DerivedIdentifier] without a reported country, and a request without an
///          Intake Country, pass untouched: the applicant-typed address country is presentation data and never decides a
///          write.
/// @implNote A block is reported, not a conflict: the Enrichment Run carries on, and only a collision with a protected
///           identifier ends it (ADR-00032 §6). Because nothing is written, the next run proposes and blocks it again
///           until the admin resolves the discrepancy.
@ApplicationScoped
class SameCountryGuardStep implements GuardStep {

    private static final Logger LOG = Logger.getLogger(SameCountryGuardStep.class);

    @Override
    public <F extends EnrichmentFact> GuardVerdict<F> vet(GuardView request, List<F> proposed) {
        var intakeCountry = request.intakeCountry();
        if (intakeCountry == null || intakeCountry.isBlank()) {
            return GuardVerdict.allowing(proposed);
        }
        var survivors = new ArrayList<F>();
        var blocked = new ArrayList<BlockedIdentifierWrite>();
        for (var fact : proposed) {
            if (fact instanceof DerivedIdentifier derived && isForeign(derived, intakeCountry)) {
                LOG.infof("Enrichment write blocked for request %s: the source places %s in %s, not intake country %s",
                        request.requestId(), derived.identifier(), reportedCountry(derived), intakeCountry);
                blocked.add(new BlockedIdentifierWrite(derived.identifier().scheme().value(),
                        derived.identifier().value(), intakeCountry, BlockedIdentifierWrite.Reason.FOREIGN_COUNTRY));
                continue;
            }
            survivors.add(fact);
        }
        return new GuardVerdict<>(survivors, blocked);
    }

    private static boolean isForeign(DerivedIdentifier derived, String requestCountry) {
        var country = reportedCountry(derived);
        return country != null && !country.isBlank() && !country.equalsIgnoreCase(requestCountry);
    }

    private static @Nullable String reportedCountry(DerivedIdentifier derived) {
        var subject = derived.subject();
        return subject == null ? null : subject.country();
    }
}
