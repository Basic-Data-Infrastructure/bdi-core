package org.bdinetwork.asr.attribute;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.jspecify.annotations.Nullable;

/// The identifier trust/overwrite rules for a derived identifier: the status a derived identifier inherits from its
/// source, and the lock deciding whether enrichment may overwrite an earlier derivation (TDR-CORE-0113 B3). Both rules
/// read an [IdentifierView], so a guard and the writer apply them without holding the entity.
public final class DerivedIdentifierPolicy {

    private DerivedIdentifierPolicy() {
    }

    /// Returns the status a derived identifier inherits from its `source`: Verified only when the source identifier is
    /// itself Verified, otherwise Pending. A deterministic derivation only reformats its source — it proves the
    /// reformat, not the underlying fact — so it can never assert a verification the source has not earned.
    ///
    /// @apiNote The writer builds `source` from the live entity at write time, so a source verified mid-run passes its
    ///          trust on to the derivation written after it.
    /// @param source the identifier the value was derived from, or null when the request no longer carries it
    public static Status inherited(@Nullable IdentifierView source) {
        boolean sourceVerified = source != null && source.validationStatus() == Status.Verified;
        return sourceVerified ? Status.Verified : Status.Pending;
    }

    /// Returns whether enrichment may overwrite `existing`: an attestation of type [AttestationType#DERIVED] on
    /// evidence that is not soft-deleted shows a machine derived it, and its status is not [Status#Verified]. Intake
    /// values, however many checks confirmed them, and verified identifiers are never overwritten.
    ///
    /// @apiNote Reads [IdentifierView#attestationTypes()], not the live attestations: superseded evidence still shows
    ///          the derivation, so a derivation whose evidence a replacement upload superseded stays overwritable.
    public static boolean isOverwritable(IdentifierView existing) {
        boolean verified = existing.validationStatus() == Status.Verified;
        return !verified && existing.attestationTypes().contains(AttestationType.DERIVED);
    }
}
