package org.bdinetwork.asr.attribute;

/// A user-absent [EvidenceVerificationProvider] that verifies through a server-to-server register lookup, such as KvK,
/// VIES or GLEIF.
public interface BackendEvidenceVerificationProvider extends EvidenceVerificationProvider {

    /// Verifies the subject against the register in one synchronous call, without a browser round-trip.
    ///
    /// @return the verified facts; the carrier type is not fixed yet
    Object verify(AttributeWithEvidence subject);
}
