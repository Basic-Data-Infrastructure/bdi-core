/// Participant module. The root holds the seam: today [org.bdinetwork.asr.participant.ParticipantAdmission], the one
/// verb that admits an approved applicant as a Participant. Sibling modules inject the interface rather than reaching
/// into `internal..`. Non-null by default (JSpecify `@NullMarked`).
///
/// @apiNote `Participant` and kin still live in the `model` and `repository` parking packages, and migrate here:
///          `Participant` into a published `entity/` zone, the rest into `internal.persistence`. The module layout is
///          described in `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
@NullMarked
package org.bdinetwork.asr.participant;

import org.jspecify.annotations.NullMarked;
