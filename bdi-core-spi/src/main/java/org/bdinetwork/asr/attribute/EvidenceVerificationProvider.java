package org.bdinetwork.asr.attribute;

/// A provider that verifies evidence on an Onboarding Request. A caller works through one of the two sub-interfaces:
/// [InteractiveEvidenceVerificationProvider] for a user-present browser round-trip and
/// [BackendEvidenceVerificationProvider] for a user-absent server-to-server lookup.
///
/// @apiNote Where this seam sits and who implements
///          it: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface EvidenceVerificationProvider {

    /// Returns the Validation Source this provider attests under, e.g. `eherkenning`. The value is recorded on every
    /// piece of evidence the provider produces.
    String validationSource();
}
