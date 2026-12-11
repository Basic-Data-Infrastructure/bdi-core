package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.RegisterExtracts;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.onboarding.EnrichmentRuns;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.ParticipantService;

/// Loads, for a whole page of requests at once, the reads an evaluation makes per request: the register extract behind
/// each identifier's evidence, the latest Enrichment Run, and who holds each identifier.
///
/// @apiNote Evaluating a page without it costs a few statements per request; with it the page's statement count stays
///          flat while its owners fit in one fetch batch and rises by one per `quarkus.hibernate-orm.fetch.batch-size`
///          owners after that.
@ApplicationScoped
class ListPrefetch {

    private final RegisterExtracts registerExtracts;
    private final EnrichmentRuns enrichmentRuns;
    private final ParticipantService participants;

    ListPrefetch(RegisterExtracts registerExtracts, EnrichmentRuns enrichmentRuns, ParticipantService participants) {
        this.registerExtracts = registerExtracts;
        this.enrichmentRuns = enrichmentRuns;
        this.participants = participants;
    }

    /// Loads those reads for `requests` and runs `body`, in which the evaluations of the same requests answer from the
    /// batches.
    ///
    /// @apiNote Run those evaluations inside `body`, on the calling thread; nothing stays bound once `body` returns
    ///          or throws.
    <T> T forRequests(List<OnboardingRequest> requests, Supplier<T> body) {
        var identifiers = requests.stream().flatMap(request -> request.legalEntityIdentifiersViaJoin().stream())
                .toList();
        var registerEvidences = identifiers.stream().map(LegalEntityIdentifier::getEvidences).flatMap(List::stream)
                .filter(evidence -> EvidenceTypes.REGISTER_EXTRACT.equals(evidence.type)).distinct().toList();
        var identifierUris = identifiers.stream().map(identifier -> identifier.identifierUri).distinct().toList();
        var requestIds = requests.stream().map(request -> request.id).toList();

        return registerExtracts.withPrefetched(registerEvidences,
                () -> enrichmentRuns.withLatestPrefetched(requestIds,
                        () -> participants.withIdentifierHoldersPrefetched(identifierUris, body)));
    }
}
