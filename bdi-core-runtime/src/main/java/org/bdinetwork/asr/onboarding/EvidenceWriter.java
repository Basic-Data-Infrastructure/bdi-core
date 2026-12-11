package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// The Evidence write vocabulary an [EnrichmentStep] appends its surviving facts through. The caller passes the
/// [AttributeWithEvidence] the Evidence attaches to, which keeps this writer independent of any fact kind.
///
/// @apiNote A step attaching or overwriting a new derived identifier writes it through the
///          [org.bdinetwork.asr.onboarding.OnboardingRequestWriter]; [#appendEvidence] adds Evidence to an attribute
///          that already exists.
/// @implSpec Attach the Evidence and nothing more. A fact reaching this writer has already passed the
///           [GuardEvaluator], so collisions are settled before the write.
public interface EvidenceWriter {

    /// Appends `evidence`, sourced `Automatic`, to an attribute `request` already holds, attesting what the request's
    /// Intake Country declares for its type. Returns the created row so the caller can attach a satellite to it, as the
    /// register-extract archival does.
    ///
    /// @param on the evidence-carrying attribute, e.g. a `LegalEntityIdentifier`
    Evidence appendEvidence(OnboardingRequest request, AttributeWithEvidence on, NewEvidence evidence);
}
