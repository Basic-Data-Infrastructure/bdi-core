/// Attribute module. The root holds the seam: [AttributeLifecycle] (the validation-status transition policy every
/// evidence-carrying attribute answers to) and [DerivedIdentifierPolicy] (the identifier trust/overwrite rules for a
/// derivation), the [EvidenceService] interface, its seam value types ([EvidenceLifecycleAction], [NewEvidence]), and
/// the [AttributeWithEvidence] contract that evidence-carrying attributes such as `LegalEntityIdentifier` implement.
/// Sibling modules inject the interface and read the entity zone rather than reaching into `internal..`. Non-null by
/// default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.attribute;

import org.jspecify.annotations.NullMarked;
