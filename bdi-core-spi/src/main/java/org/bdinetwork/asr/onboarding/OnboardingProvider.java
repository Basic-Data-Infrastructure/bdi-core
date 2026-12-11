package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.Map;

/// A CDI bean that runs the onboarding flow for one or more countries. The provider declares the frontend routes of its
/// own intake and edit pages, and reports intake results back through the [OnboardingCallback] it is
/// constructor-injected with.
///
/// @apiNote Provider dispatch and the surrounding
///          seam: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface OnboardingProvider {

    /// @param countryCode ISO 3166-1 alpha-2 country code of the applicant
    /// @return true when this provider runs the onboarding flow for that country
    boolean supports(String countryCode);

    /// Returns the frontend route of this provider's anonymous intake entry page.
    ///
    /// @return the intake entry route, relative to the frontend's base URL
    String entryUrl();

    /// Returns the frontend route of this provider's authenticated applicant edit page.
    ///
    /// @return the edit-page route, relative to the frontend's base URL
    String editUrl();

    /// Returns the fixed option sets of this provider's intake fields, keyed by the intake field's own name.
    ///
    /// @return field name → the values that field offers, in the order the intake should present them; empty when no
    ///         field of this provider's intake picks from a fixed set
    /// @apiNote Defaulted to empty, so this seam teaches the core only that a field *may* have options; where those
    ///          options come from stays the provider's own knowledge, and a provider without such a field
    ///          implements nothing.
    default Map<String, List<FieldOption>> fieldOptions() {
        return Map.of();
    }
}
