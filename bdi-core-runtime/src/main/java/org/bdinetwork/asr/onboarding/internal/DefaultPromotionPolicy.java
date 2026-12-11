package org.bdinetwork.asr.onboarding.internal;

import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.onboarding.PromotionMode;
import org.bdinetwork.asr.onboarding.PromotionPolicy;
import org.bdinetwork.asr.onboarding.PromotionSelector;

/// Core's [PromotionPolicy]: approve verifies every declared decision, the primary identifier and every derived
/// identifier.
///
/// @implNote A plain bean, so any association `@Alternative` with a `@Priority` replaces it.
@ApplicationScoped
class DefaultPromotionPolicy implements PromotionPolicy {

    @Override
    public Set<PromotionSelector> selectors() {
        return Set.of(PromotionSelector.ALL_DECISION_ATTRIBUTES, PromotionSelector.PRIMARY_IDENTIFIER,
                PromotionSelector.DERIVED_IDENTIFIERS);
    }

    @Override
    public PromotionMode mode() {
        return PromotionMode.VERIFY_ON_PROMOTION;
    }
}
