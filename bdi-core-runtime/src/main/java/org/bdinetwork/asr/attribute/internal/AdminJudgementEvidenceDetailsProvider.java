package org.bdinetwork.asr.attribute.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.EvidenceAudience;
import org.bdinetwork.asr.attribute.EvidenceDetailsSPI;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.dto.EvidenceCreatorResp;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.common.IdentityResolver;

/// A details provider for `AdminJudgement` evidence: who judged it (`judgedBy`, one [EvidenceCreatorResp] carrying the
/// judge's id, name and how far they could be named), when, the mandatory rationale, and the examined artefact's
/// evidence id.
///
/// @apiNote The artefact key is present when the judgement carries one. A judgement reached without examining a specific
///          artefact is a valid shape, and omits the key.
@ApplicationScoped
public class AdminJudgementEvidenceDetailsProvider implements EvidenceDetailsSPI {

    private final IdentityResolver identities;

    @Inject
    public AdminJudgementEvidenceDetailsProvider(IdentityResolver identities) {
        this.identities = identities;
    }

    @Override
    public boolean supports(String type) {
        return EvidenceTypes.ADMIN_JUDGEMENT.equals(type);
    }

    /// The judge is an administrator, whose name must not reach the requestor.
    @Override
    public Set<String> associationAdminDetails() {
        return Set.of("judgedBy");
    }

    @Override
    public Map<String, Object> getDetails(Evidence evidence) {
        return details(evidence, true);
    }

    /// An audience that may not see association admins gets none of [#associationAdminDetails()]. The judge is not
    /// looked up for it while `judgedBy` is among them.
    @Override
    public Map<String, Object> getDetails(Evidence evidence, EvidenceAudience audience) {
        var hidden = hiddenDetails(audience);
        return EvidenceDetailsSPI.withoutKeys(details(evidence, !hidden.contains("judgedBy")), hidden);
    }

    private Map<String, Object> details(Evidence evidence, boolean namingJudge) {
        var details = new HashMap<String, Object>();
        if (namingJudge && evidence.createdBy != null) {
            details.put("judgedBy", EvidenceCreatorResp.of(evidence.createdBy, identities.resolve(evidence.createdBy)));
        }
        if (evidence.createdAt != null) {
            details.put("judgedAt", evidence.createdAt);
        }
        if (evidence.reason != null) {
            details.put("rationale", evidence.reason);
        }
        if (evidence.examinedEvidenceId != null) {
            details.put("examinedEvidenceId", evidence.examinedEvidenceId);
        }
        return details;
    }
}
