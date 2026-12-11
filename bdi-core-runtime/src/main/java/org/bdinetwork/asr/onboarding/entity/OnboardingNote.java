package org.bdinetwork.asr.onboarding.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;

/// A free-text note an admin leaves on an onboarding request (COMP-423) — distinct from
/// [OnboardingRequest#lastDecisionNote], which a decision (reject/sendBack) overwrites. A note never touches `status`
/// and is visible to every admin, not only its author.
///
/// @apiNote The author and the timestamp are [MetaEntity#createdBy] and [MetaEntity#createdAt]: a note is append-only,
///          so its "created" meta-fields double as "who wrote it" and "when".
@Entity
@Table(name = "onboarding_note")
public class OnboardingNote extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "onboarding_note_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "onboarding_request_id", nullable = false)
    public OnboardingRequest onboardingRequest;

    @Column(name = "text", columnDefinition = "text", nullable = false)
    public String text;
}
