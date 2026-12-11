package org.bdinetwork.asr.onboarding;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.bdinetwork.asr.onboarding.dto.EnrichmentRunResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// The onboarding module's evaluation and Enrichment Run seam: the live checklist a request is judged by, the admin's
/// on-demand Enrichment Run, and the latest persisted run report.
///
/// @apiNote Callers inject this interface rather than the implementation hidden in `onboarding.internal`.
public interface OnboardingEnrichment {

    /// Derives the request's live [Evaluation] on demand, through the
    /// [org.bdinetwork.asr.onboarding.OnboardingEvaluator] resolved by Intake Country, or the Default-Evaluator floor
    /// when no country evaluator claims it. The same resolution gates submit and approve.
    ///
    /// @implSpec Recompute on every call; the result is neither persisted nor cached.
    /// @apiNote The caller passes an already access-checked aggregate, so this method authorizes nothing. Call it inside
    ///          a transaction, where the request's lazy associations load.
    Evaluation evaluate(OnboardingRequest request);

    /// Returns [#evaluate], each `PENDING` or `MISSING` check also saying whether the step it awaits failed or timed
    /// out on the latest Enrichment Run — the admin's review read.
    ///
    /// @apiNote Reads the latest Enrichment Run, which [#evaluate] does not: the guards, the list rollup and the
    ///          requestor never show a step failure.
    Evaluation evaluateForReview(OnboardingRequest request);

    /// Returns the ids of the acceptance decisions the request's resolved evaluator declares, without running any of
    /// their checks — the same ids [#evaluate] would carry on its
    /// [org.bdinetwork.asr.onboarding.Evaluation#attributeRequirements].
    ///
    /// @apiNote For a caller that only has to recognise a decision id, such as the verdict seam's declared-decision
    ///          guard. Evaluating the whole request to answer that runs every check for nothing.
    /// @return the declared decision ids, empty when no evaluator supports the request's Intake Country
    Set<String> declaredDecisionIds(OnboardingRequest request);

    /// Returns the request's resolved
    /// [org.bdinetwork.asr.onboarding.OnboardingEvaluator#approvalOverrideCeiling()] (ADR-00024) — the strictest
    /// `acceptObs` its admin may still override at Accept — without running any check.
    ///
    /// @return the resolved ceiling, or [Severity#ADVISORY] when no evaluator supports the request's Intake Country
    Severity approvalOverrideCeiling(OnboardingRequest request);

    /// Runs every trigger family's enrichers for `requestId` synchronously in one transaction, on admin demand, and
    /// returns what moved. Runs for a non-deleted request in any open status.
    ///
    /// @apiNote An approved request's attributes belong to the admitted Participant, so a run is refused once the
    ///          decision lands (ADR-00031).
    /// @return the onboarding checks whose outcome the run changed, empty when nothing changed
    /// @throws jakarta.ws.rs.NotFoundException                                         when no non-deleted onboarding
    ///                                                                                 request with that id exists
    /// @throws org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException when the request has reached a
    ///                                                                                 terminal state
    EvaluationDelta enrichManually(UUID requestId);

    /// Returns the latest persisted Enrichment Run for `requestId`. The admin review screen reads it to show a failed
    /// register poll with its reason, and the identifier writes the write-guard blocked.
    ///
    /// @return the latest run report, or empty when the request was never enriched
    Optional<EnrichmentRunResp> latestEnrichmentRun(UUID requestId);
}
