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
import org.bdinetwork.asr.document.DocumentService;

/// A details provider for `TermsAndConditionsSignature` evidence. It reports the signed version, the signer's user id
/// (`signerUserId`) beside the signer as one [EvidenceCreatorResp] (`signedBy`: their id, name and how far they could be
/// named) and, when the document is still stored, that document's id and file name — the same `documentId`/`fileName`
/// pair [org.bdinetwork.marketplace.asr.document.internal.DocumentEvidenceDetailsProvider] reports for an uploaded
/// document, so a consumer needs no per-evidence-type branch to find a document to view. An audience that may not see
/// account holders gets none of [#accountHolderDetails()].
@ApplicationScoped
public class TermsAndConditionsSignatureEvidenceDetailsProvider implements EvidenceDetailsSPI {

    private final DocumentService documents;
    private final IdentityResolver identities;

    @Inject
    public TermsAndConditionsSignatureEvidenceDetailsProvider(DocumentService documents, IdentityResolver identities) {
        this.documents = documents;
        this.identities = identities;
    }

    @Override
    public boolean supports(String type) {
        return EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE.equals(type);
    }

    /// The signer is a user of the applicant or participant, not an association admin: the applicant reading their own
    /// request sees who signed, a member reading the organisation profile does not.
    @Override
    public Set<String> accountHolderDetails() {
        return Set.of("signerUserId", "signedBy");
    }

    @Override
    public Map<String, Object> getDetails(Evidence evidence) {
        return details(evidence, true);
    }

    /// An audience that may not see account holders gets none of [#accountHolderDetails()]. The signer is not looked up
    /// for it while `signedBy` is hidden.
    @Override
    public Map<String, Object> getDetails(Evidence evidence, EvidenceAudience audience) {
        var hidden = hiddenDetails(audience);
        return EvidenceDetailsSPI.withoutKeys(details(evidence, !hidden.contains("signedBy")), hidden);
    }

    private Map<String, Object> details(Evidence evidence, boolean resolvingSigner) {
        var details = new HashMap<String, Object>();
        if (evidence.termsAndConditionsSignature != null) {
            var tc = evidence.termsAndConditionsSignature.termsAndConditions;
            details.put("version", tc.version);
            var signerUserId = evidence.termsAndConditionsSignature.signerUserId;
            if (signerUserId != null) {
                details.put("signerUserId", signerUserId);
                if (resolvingSigner) {
                    details.put("signedBy", EvidenceCreatorResp.of(signerUserId, identities.resolve(signerUserId)));
                }
            }
            documents.find(tc.documentId).ifPresent(doc -> {
                details.put("documentId", doc.id());
                details.put("fileName", doc.fileName());
            });
        }
        return details;
    }
}
