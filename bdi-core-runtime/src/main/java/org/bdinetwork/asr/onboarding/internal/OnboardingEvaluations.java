package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.onboarding.CheckResult;
import org.bdinetwork.asr.onboarding.CheckView;
import org.bdinetwork.asr.onboarding.EnrichmentRuns;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.bdinetwork.asr.onboarding.OnboardingCheck;
import org.bdinetwork.asr.onboarding.OnboardingEvaluator;
import org.bdinetwork.asr.onboarding.OnboardingRequirement;
import org.bdinetwork.asr.onboarding.Severity;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

import io.quarkus.arc.All;

/// The one place a request is resolved to its per-country [OnboardingEvaluator] and evaluated. Every consumer — the
/// submit and approve guards, the admin-list rollup, the evaluation endpoint — shares this resolution.
///
/// @apiNote Core ships no floor evaluator, so a country no discovered evaluator supports fails open to an empty
///          [Evaluation] with no requirements. A deployment tightens that by shipping a low-priority catch-all
///          marketplace plugin that claims every otherwise-unclaimed country.
@ApplicationScoped
class OnboardingEvaluations {

    /// All CDI-discovered per-country evaluators, highest priority first. A deployment's catch-all floor plugin, when
    /// present, sits last on this list.
    private final List<OnboardingEvaluator> evaluators;
    private final AwaitingStepResolver awaitingSteps;
    private final EnrichmentRuns enrichmentRuns;

    OnboardingEvaluations(
            @All List<OnboardingEvaluator> evaluators,
            AwaitingStepResolver awaitingSteps,
            EnrichmentRuns enrichmentRuns) {
        this.evaluators = evaluators;
        this.awaitingSteps = awaitingSteps;
        this.enrichmentRuns = enrichmentRuns;
    }

    /// Resolves the request's [OnboardingEvaluator] by Intake Country and evaluates it, naming on each `PENDING` or
    /// `MISSING` result the enrichment step it waits for. Every call recomputes, and nothing is persisted.
    ///
    /// @apiNote Resolution matches the Intake Country upper-cased, and an unstamped country normalises to the empty
    ///          string, matching [org.bdinetwork.asr.onboarding.OnboardingRoutes#intake(java.lang.String)]. Reads no
    ///          Enrichment Run: [#evaluateForReview] adds what the latest one says about the awaited steps.
    /// @return the derived Evaluation, empty when no evaluator supports the country
    Evaluation evaluate(OnboardingRequest request) {
        return evaluatorOf(request)
                .map(evaluator -> withAwaitingSteps(request, evaluator.evaluationOf(CheckView.of(request))))
                .orElseGet(() -> new Evaluation(List.of()));
    }

    /// Returns [#evaluate], each awaited step also carrying whether it failed or timed out on the latest Enrichment Run
    /// — what the admin's review shows next to a check that is still pending.
    Evaluation evaluateForReview(OnboardingRequest request) {
        var evaluation = evaluate(request);
        // Only a check awaiting a composed step can have a step failure to show, so an evaluation without one reads no
        // run at all.
        if (evaluation.checks().stream().noneMatch(OnboardingEvaluations::awaitsComposedStep)) {
            return evaluation;
        }
        return enrichmentRuns.latestFor(request.id)
                .map(run -> new Evaluation(
                        evaluation.checks().stream().map(result -> withStepFailure(result, run)).toList(),
                        evaluation.attributeRequirements()))
                .orElse(evaluation);
    }

    private Evaluation withAwaitingSteps(OnboardingRequest request, Evaluation evaluation) {
        var checksById = evaluation.attributeRequirements().stream()
                .flatMap(attribute -> attribute.requirements().stream()).map(OnboardingRequirement::check)
                .collect(Collectors.toMap(OnboardingCheck::checkId, Function.identity(), (first, next) -> first));
        var withSteps = evaluation.checks().stream().map(result -> {
            var check = checksById.get(result.checkId());
            return check == null
                    ? result
                    : result.withAwaitingStep(awaitingSteps.awaitingStep(request, check, result.outcome()));
        }).toList();
        return new Evaluation(withSteps, evaluation.attributeRequirements());
    }

    private static boolean awaitsComposedStep(CheckResult result) {
        return result.awaitingStep() != null && !CheckResult.NOT_CONFIGURED.equals(result.awaitingStep());
    }

    /// Returns `result` carrying its awaited step's failure or timeout on `run`, unchanged when the step did neither.
    private static CheckResult withStepFailure(CheckResult result, EnrichmentRuns.LatestRun run) {
        var step = result.awaitingStep();
        if (step == null || !awaitsComposedStep(result)) {
            return result;
        }
        return run.step(step)
                .filter(EnrichmentRuns.StepReport::failedOrTimedOut)
                .map(report -> result.withAwaitingStepFailure(report.outcome(), report.failureReason()))
                .orElse(result);
    }

    /// The ids of the acceptance decisions the request's evaluator declares, composed but not run.
    ///
    /// @apiNote Same resolution as [#evaluate], stopping one step earlier: composing the decision groups is free, while
    ///          evaluating them runs every check.
    /// @implNote Builds a full [CheckView] only to read static decision ids, so it pays the builder's lazy loads (every
    ///           identifier's attestations and evidence, the signed-terms and judgement attributes) although no
    ///           evaluator reads the view in [OnboardingEvaluator#getAttributeRequirements(CheckView)]. The cost is
    ///           accepted until a slimmer composition seam exists (TDR-CORE-0099).
    Set<String> declaredDecisionIds(OnboardingRequest request) {
        return evaluatorOf(request)
                .map(evaluator -> evaluator.getAttributeRequirements(CheckView.of(request)).stream()
                        .map(requirement -> requirement.decision().id())
                        .collect(Collectors.toUnmodifiableSet()))
                .orElseGet(Set::of);
    }

    /// The resolved country's [OnboardingEvaluator#approvalOverrideCeiling()] (ADR-00024), the strictest `acceptObs`
    /// its admin may still override at Accept.
    ///
    /// @apiNote Same resolution as [#evaluate]. Defaults to [Severity#ADVISORY] when no evaluator supports the country,
    ///          admitting no override at all — matching the fail-open empty [Evaluation] that country gets.
    Severity approvalOverrideCeiling(OnboardingRequest request) {
        return evaluatorOf(request).map(OnboardingEvaluator::approvalOverrideCeiling).orElse(Severity.ADVISORY);
    }

    /// Resolves the request's [OnboardingEvaluator] by Intake Country, or empty when no evaluator supports it.
    private Optional<OnboardingEvaluator> evaluatorOf(OnboardingRequest request) {
        var country = request.intakeCountry == null ? "" : request.intakeCountry.toUpperCase(Locale.ROOT);
        return evaluators.stream().filter(candidate -> candidate.supports(country)).findFirst();
    }
}
