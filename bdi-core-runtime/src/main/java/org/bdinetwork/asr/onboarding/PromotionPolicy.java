package org.bdinetwork.asr.onboarding;

import java.util.Set;

/// An association's rule for which attributes approving an onboarding request promotes, and whether approve verifies
/// them or requires them verified already.
///
/// @implSpec Implementations are CDI beans. Core ships a default; an association overrides it with an `@Alternative`
///           carrying a `@Priority`.
public interface PromotionPolicy {

    /// Returns the attribute groups approve promotes.
    Set<PromotionSelector> selectors();

    /// Returns how approve treats an attribute in the set that is not yet `Verified`.
    PromotionMode mode();
}
