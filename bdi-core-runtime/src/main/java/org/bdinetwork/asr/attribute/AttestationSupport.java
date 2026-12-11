package org.bdinetwork.asr.attribute;

import org.bdinetwork.asr.attribute.entity.Evidence;

/// Whether an attestation currently supports its attribute. An attestation has no status of its own and counts as its
/// evidence's (ADR-00032 §3), so this is derived from the evidence status on every read and never stored.
public enum AttestationSupport {

    /// The evidence is [Evidence.Status#Approved].
    Supported,

    /// The evidence is [Evidence.Status#Pending], still awaiting a verdict.
    AwaitingJudgement,

    /// The evidence is [Evidence.Status#Rejected] or [Evidence.Status#Expired], and supports nothing.
    Unsupported;

    /// Returns the support an attestation gets from evidence in `status`.
    public static AttestationSupport of(Evidence.Status status) {
        return switch (status) {
        case Approved -> Supported;
        case Pending -> AwaitingJudgement;
        case Rejected, Expired -> Unsupported;
        };
    }
}
