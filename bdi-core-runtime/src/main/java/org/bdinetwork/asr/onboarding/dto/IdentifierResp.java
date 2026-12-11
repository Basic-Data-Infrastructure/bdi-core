package org.bdinetwork.asr.onboarding.dto;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.bdinetwork.asr.participant.IdentifierRanking;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/// One business-register identifier on an onboarding request, shared by every role-specific view: it carries its
/// self-describing `identifierUri`, the human-readable `label` from [SchemeDisplay] (e.g. `KvK 68750110`), and the
/// stable `id` evidence links to. `primary` marks the one the request's own country issues.
@Schema(name = "IdentifierResp")
public record IdentifierResp(
        IdentifierUri identifierUri,
        String label,
        UUID id,
        AttributeWithEvidence.Status validationStatus,
        List<EvidenceResp> evidences,
        boolean primary) {

    private static final SchemeDisplay DISPLAY = SchemeDisplay.defaults();

    /// Returns `identifiers` as wire views in `ranking`'s order, each flagged by that same ranking. A client reading
    /// only the first entry therefore reads the country's own register identifier.
    public static List<IdentifierResp> ranked(
            Collection<LegalEntityIdentifier> identifiers,
            Function<Evidence, EvidenceResp> evidenceMapper,
            IdentifierRanking ranking) {
        return ranking.rank(identifiers).stream()
                .map(identifier -> from(identifier, evidenceMapper, ranking.isPrimary(identifier))).toList();
    }

    private static IdentifierResp from(
            LegalEntityIdentifier i,
            Function<Evidence, EvidenceResp> evidenceMapper,
            boolean primary) {
        var evidences = i.getEvidences().stream().map(evidenceMapper).toList();
        return new IdentifierResp(i.identifierUri, DISPLAY.label(i.identifierUri), i.id, i.validationStatus, evidences,
                primary);
    }
}
