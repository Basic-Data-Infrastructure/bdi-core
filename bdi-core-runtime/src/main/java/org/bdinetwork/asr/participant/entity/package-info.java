/// Published persistence types of the participant module:
/// [ParticipantDecisionAttribute][org.bdinetwork.asr.participant.entity.ParticipantDecisionAttribute], the join entity
/// through which a Participant reaches a shared `onboarding.entity.OnboardingDecisionAttribute` row without owning it.
/// The repository stays in `internal.persistence`. Non-null by default (JSpecify `@NullMarked`), with genuinely optional
/// fields marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.participant.entity;

import org.jspecify.annotations.NullMarked;
