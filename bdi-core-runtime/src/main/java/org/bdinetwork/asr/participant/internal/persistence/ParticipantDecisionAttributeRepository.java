package org.bdinetwork.asr.participant.internal.persistence;

import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.participant.entity.ParticipantDecisionAttribute;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [ParticipantDecisionAttribute] join rows.
@ApplicationScoped
public class ParticipantDecisionAttributeRepository
        implements
        PanacheRepositoryBase<ParticipantDecisionAttribute, UUID> {

    /// Returns the live (not soft-deleted) `terms-and-conditions-accepted` row a participant holds, if any — reached
    /// through its own join to [ParticipantDecisionAttribute] rather than a direct association.
    ///
    /// @implNote Picked out by type: a participant holds its request's decision rows through this same join. Admission
    ///           joins the one signed row its request holds, so `singleResultOptional`, not `firstResult`: a second one
    ///           showing up here is a broken invariant that should be read as such rather than silently picked between.
    public Optional<OnboardingDecisionAttribute> findTermsAndConditionsSignedForParticipant(UUID participantId) {
        return find("participant.id = ?1 and deleted = false and onboardingDecisionAttribute.type = ?2 "
                + "and onboardingDecisionAttribute.deleted = false", participantId,
                OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED).singleResultOptional()
                .map(join -> join.onboardingDecisionAttribute);
    }
}
