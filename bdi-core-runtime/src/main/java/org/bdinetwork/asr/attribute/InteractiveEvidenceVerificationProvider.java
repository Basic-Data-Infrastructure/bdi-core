package org.bdinetwork.asr.attribute;

/// A user-present [EvidenceVerificationProvider] that proves control through an interactive browser redirect, such as
/// eHerkenning. A round calls [#start] to send the user to the broker, then [#complete] to classify what comes back.
///
/// @param <C> the broker-specific carrier of proven claims handed to [#complete]
public interface InteractiveEvidenceVerificationProvider<C> extends EvidenceVerificationProvider {

    /// Begins an interactive step-up that must prove control over the given subject.
    ///
    /// @implSpec Return a route relative to the frontend base URL; the service does not know the frontend origin.
    /// @return the frontend route of the broker redirect entry page
    String start(AttributeWithEvidence subject);

    /// Classifies one broker round by comparing the identifier the broker proved against the subject.
    ///
    /// @return the matched, mismatched or abandoned [EvidenceOutcome] of the round
    EvidenceOutcome complete(AttributeWithEvidence subject, C claims);
}
