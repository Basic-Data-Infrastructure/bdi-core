package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [OnboardingRequestDecisionAttribute] join rows.
@ApplicationScoped
public class OnboardingRequestDecisionAttributeRepository
        implements
        PanacheRepositoryBase<OnboardingRequestDecisionAttribute, UUID> {
}
