package org.bdinetwork.asr.onboarding;

import java.util.List;

/// A per-country judge of an onboarding request, deriving the [Evaluation] of that request against the country's
/// onboarding requirements. Implementations are CDI beans, resolved by [#supports(String)] in priority order, highest
/// first. A country that no evaluator supports yields an empty Evaluation, so every one of its requests passes.
///
/// @apiNote A deployment that wants a floor under unclaimed countries ships a lowest-priority evaluator supporting every
///          country. Where this seam sits: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface OnboardingEvaluator {

    /// Returns whether this evaluator owns the onboarding requirements of the given country.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2 Intake Country, canonical upper case
    boolean supports(String intakeCountry);

    /// Composes this country's acceptance decisions with the requirements that back them (see the [onboarding decision
    /// record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)).
    /// The caller turns the groups into an [Evaluation] via [Evaluation#evaluate].
    ///
    /// @implSpec Derive the groups from the view alone. Callers call this on every read — the submit and approve guards,
    ///           the evaluation endpoint, the admin-list rollup, the enrichment delta — so persist nothing and call
    ///           nothing external. The same [OnboardingRequirement] may be listed under several decisions; it is still
    ///           evaluated once.
    List<AttributeRequirement> getAttributeRequirements(CheckView request);

    /// The strictest `acceptObs` this country's admin may still override at Accept, with a reason (ADR-00024). Defaults
    /// to [Severity#ADVISORY] — the strictest default, since [Severity#ADVISORY] never blocks and so admits no override
    /// at all. [Severity#BLOCKS_TECHNICAL] is an absolute floor no ceiling ever admits, regardless of this value.
    ///
    /// @apiNote The ceiling is uniform per country, not per check; a country that wants a stricter or looser answer for
    ///          one specific check states that directly in the check's own `acceptObs` instead.
    default Severity approvalOverrideCeiling() {
        return Severity.ADVISORY;
    }

    /// Runs this evaluator's decision groups against the request and returns the [Evaluation] every consumer reads —
    /// the submit and approve guards, the evaluation endpoint, the admin-list rollup, the enrichment delta.
    default Evaluation evaluationOf(CheckView request) {
        return Evaluation.evaluate(request, getAttributeRequirements(request));
    }
}
