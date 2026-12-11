package org.bdinetwork.asr.attribute;

/// An action that moves a piece of evidence to its next status.
public enum EvidenceLifecycleAction {

    /// An admin accepts the evidence: `Pending -> Approved`.
    approve,

    /// An admin rejects the evidence: `Pending -> Rejected`.
    reject,

    /// The system expires stale evidence: `Approved -> Expired`.
    expire

}
