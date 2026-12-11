package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.CompanyNames;
import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.DerivedIdentifier;
import org.bdinetwork.asr.onboarding.GuardView;
import org.jboss.logging.Logger;

/// A [GuardStep] that writes an identifier found by an external lookup only when a name the source reports for its
/// company matches the request's legal name. Any other looked-up identifier is blocked as a
/// [BlockedIdentifierWrite.Reason#NAME_MISMATCH], which the admin sees under `register.no-blocked-writes`.
///
/// @apiNote A lookup on a number that is unique only locally (a German HRB per court, or a GLEIF `registeredAs` match)
///          can return another company's record, even as its only hit; the name is what tells them apart. A hit whose
///          source reports no name cannot be confirmed and is blocked too. A [DerivedIdentifier] without a
///          [org.bdinetwork.asr.onboarding.ReportedSubject] is a deterministic derivation and passes untouched, as does
///          every fact on a request without a legal name. It runs after [VerifiedIdentifierWriteGuardStep], so a value
///          the request already carries never reaches it.
/// @implNote A block is reported, not a conflict: the Enrichment Run carries on, and only a collision with a protected
///           identifier ends it (ADR-00032 §6). Because nothing is written, the next run proposes and blocks it again
///           until the admin resolves the discrepancy.
@ApplicationScoped
class NameMatchGuardStep implements GuardStep {

    private static final Logger LOG = Logger.getLogger(NameMatchGuardStep.class);

    @Override
    public <F extends EnrichmentFact> GuardVerdict<F> vet(GuardView request, List<F> proposed) {
        var legalName = request.legalName();
        if (legalName == null || legalName.isBlank()) {
            return GuardVerdict.allowing(proposed);
        }
        var comparableLegalName = CompanyNames.of(legalName);
        var survivors = new ArrayList<F>();
        var blocked = new ArrayList<BlockedIdentifierWrite>();
        for (var fact : proposed) {
            if (fact instanceof DerivedIdentifier derived && derived.subject() != null
                    && !namesCompany(derived, comparableLegalName)) {
                LOG.infof("Enrichment write blocked for request %s: none of the names %s the source reports for %s"
                        + " matches the legal name", request.requestId(), reportedNames(derived), derived.identifier());
                blocked.add(new BlockedIdentifierWrite(derived.identifier().scheme().value(),
                        derived.identifier().value(), legalName, BlockedIdentifierWrite.Reason.NAME_MISMATCH));
                continue;
            }
            survivors.add(fact);
        }
        return new GuardVerdict<>(survivors, blocked);
    }

    /// Returns whether one of the names the source reports for `derived` names the request's company.
    private static boolean namesCompany(DerivedIdentifier derived, CompanyNames.ComparableName legalName) {
        return reportedNames(derived).stream().anyMatch(legalName::sameCompanyAs);
    }

    private static List<String> reportedNames(DerivedIdentifier derived) {
        var subject = derived.subject();
        return subject == null ? List.of() : subject.names();
    }
}
