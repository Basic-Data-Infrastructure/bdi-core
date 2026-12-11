package org.bdinetwork.asr.participant.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.persistence.MetaEntity;

/// Joins a [Participant] to one `onboarding.entity.OnboardingDecisionAttribute` row it holds — a decision row or the
/// signed Terms and Conditions, admitted from the onboarding request that carried it. Participant does not own the
/// attribute row itself: it survives independently of this join, so removing a join row never cascades a delete onto the
/// attribute it points at.
///
/// @implNote The partial unique index `uq_participant_decision_attribute_live` on `(participant_id,
///           onboarding_decision_attribute_id) WHERE is_deleted = false` guarantees a Participant holds each attribute
///           through at most one live join. It is keyed by the attribute rather than by a type: each of the
///           Participant's attributes is a distinct row, so no `type` copy is needed here, unlike
///           [org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute].
@Entity
@Table(name = "participant_decision_attribute")
public class ParticipantDecisionAttribute extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "participant_decision_attribute_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false)
    public Participant participant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "onboarding_decision_attribute_id", nullable = false)
    public OnboardingDecisionAttribute onboardingDecisionAttribute;
}
