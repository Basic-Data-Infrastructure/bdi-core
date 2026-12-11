package org.bdinetwork.asr.attribute;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.Evidence;

/// A read-only view of one live [Attestation]: the claim an evidence makes for an attribute, with the support that
/// evidence gives it (TDR-CORE-0099).
///
/// @param id              the attestation's own id
/// @param attestationType the claim, an [AttestationType] constant
/// @param support         the support the evidence gives the claim, from its verdict
/// @param evidence        the evidence behind the claim
public record AttestationView(UUID id, String attestationType, AttestationSupport support, EvidenceView evidence) {

    /// Returns the live attestations of `attribute`, in its attestation order, each with the support
    /// [AttributeWithEvidence#attestationSupport()] gives it. Live means the evidence is neither soft-deleted nor
    /// superseded.
    ///
    /// @apiNote Mapped associations are not filtered on `deleted`, so a withdrawn row is still reachable through the
    ///          attribute and is left out here rather than by the ORM. An `Expired` evidence still counts as live: it
    ///          reads as [AttestationSupport#Unsupported].
    public static List<AttestationView> liveOf(AttributeWithEvidence attribute) {
        return attribute.attestationSupport().entrySet().stream()
                .filter(entry -> isLive(entry.getKey().evidence))
                .map(entry -> new AttestationView(entry.getKey().id, entry.getKey().attestationType, entry.getValue(),
                        EvidenceView.of(entry.getKey().evidence)))
                .toList();
    }

    private static boolean isLive(Evidence evidence) {
        return !evidence.deleted && evidence.supersededAt == null;
    }
}
