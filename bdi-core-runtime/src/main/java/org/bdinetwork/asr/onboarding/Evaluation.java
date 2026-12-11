package org.bdinetwork.asr.onboarding;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.bdinetwork.asr.common.Rollup;

/// The judgement an [OnboardingEvaluator] produces for one onboarding request: one [CheckResult] per onboarding
/// requirement of that country, plus the country's declared [AttributeRequirement] groups. Derived on demand and never
/// persisted; a single Evaluation serves the submit gate, the admin stoplight, the approve checklist and the enrichment
/// delta.
///
/// @apiNote Where this seam sits: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
/// @param checks                the check results, in the order the evaluator composed them, each result appearing once
///                              however many decisions its requirement backs
/// @param attributeRequirements the country's declared acceptance decisions with their backing checks (see the
///                              [onboarding decision
///                              record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)),
///                              in the order the evaluator composed them — a decision with no requirement at all stays
///                              discoverable here
public record Evaluation(List<CheckResult> checks, List<AttributeRequirement> attributeRequirements) {

    /// An Evaluation with no declared decisions — used where the caller has composed none (e.g. an empty Evaluation for
    /// a country with no evaluator at all).
    public Evaluation(List<CheckResult> checks) {
        this(checks, List.of());
    }

    /// Runs the requirements of every decision group against the request and collects the results, keeping the groups.
    ///
    /// @apiNote A country evaluator states its [AttributeRequirement] groups as a list and the caller passes them here.
    ///          The backing is many-to-many, so a requirement listed under two attributes is evaluated once and yields
    ///          one [CheckResult]; group order then requirement order fixes where that result lands.
    /// @param attributes the country's decision groups
    /// @throws IllegalStateException if one checkId is composed by two different requirements across the decision groups
    ///                               — an evaluator may legally list the same check under several attributes, but a
    ///                               check backing two gates states both severities on the one requirement (ADR-00024),
    ///                               never as a second list entry
    public static Evaluation evaluate(CheckView request, List<AttributeRequirement> attributes) {
        var requirements = attributes.stream()
                .flatMap(decisionAttribute -> decisionAttribute.requirements().stream())
                .distinct()
                .toList();
        var requirementsByCheckId = requirements.stream()
                .collect(Collectors.groupingBy(requirement -> requirement.check().checkId(), LinkedHashMap::new,
                        Collectors.toList()));
        requireOneRequirementPerCheck(requirementsByCheckId);
        var checks = requirementsByCheckId.values().stream().map(group -> group.get(0).evaluate(request)).toList();
        return new Evaluation(checks, attributes);
    }

    private static void requireOneRequirementPerCheck(Map<String, List<OnboardingRequirement>> requirementsByCheckId) {
        for (var entry : requirementsByCheckId.entrySet()) {
            if (entry.getValue().size() > 1) {
                throw new IllegalStateException(("checkId '%s' is composed by %d different requirements across the "
                        + "decision groups — a check may back several decisions, but only as the one requirement "
                        + "(ADR-00024): a check gating two gates states both severities on that single requirement")
                        .formatted(entry.getKey(), entry.getValue().size()));
            }
        }
    }

    /// Returns whether submit and resubmit must be blocked: some check is not good at [Severity#BLOCKS] or
    /// [Severity#BLOCKS_TECHNICAL] on its `submitObs`. Fixed and not country-configurable (ADR-00024) — there is no
    /// admin at Submit time to exercise an override.
    public boolean blocksSubmit() {
        return !submitBlockers().isEmpty();
    }

    /// The not-good checks whose `submitObs` is at least [Severity#BLOCKS] (ADR-00024): the submit gate reads this to
    /// decide whether to refuse, and the refusal surfaces the very same entries — checkId, messageKey, defaultMessage —
    /// as its named violations, so the reason submit is blocked is never recomputed from scratch. Result order mirrors
    /// the requirements order; empty when nothing blocks submit.
    public List<CheckResult> submitBlockers() {
        return checks.stream().filter(check -> check.isBlocking() && check.submitObs() != Severity.ADVISORY).toList();
    }

    /// Returns whether approve must be blocked: some check is not good above [Severity#ADVISORY] on its `acceptObs`,
    /// with no overrides applied.
    public boolean blocksApproval() {
        return checks.stream().anyMatch(check -> check.isBlocking() && check.acceptObs() != Severity.ADVISORY);
    }

    /// Returns whether approve must still be blocked once the admin's overrides are applied against the country's
    /// override ceiling.
    ///
    /// @apiNote Judge this against an Evaluation computed inside the approve transaction. The override set is not
    ///          persisted here.
    /// @param overriddenCheckIds      the check ids the admin explicitly overrides with this approval
    /// @param approvalOverrideCeiling the resolved country's [OnboardingEvaluator#approvalOverrideCeiling()]
    public boolean blocksApproval(Set<String> overriddenCheckIds, Severity approvalOverrideCeiling) {
        return !approvalBlockers(overriddenCheckIds, approvalOverrideCeiling).isEmpty();
    }

    /// The not-good checks above [Severity#ADVISORY] on `acceptObs` that the given overrides leave standing: the
    /// approve gate reads this to decide whether to refuse, and the refusal surfaces the same entries — checkId,
    /// messageKey, defaultMessage — as its named violations. Result order mirrors the requirements order; empty when
    /// approval is clear.
    ///
    /// @apiNote Mirrors [#submitBlockers] for the approve gate, so the reason approval is blocked is stated once.
    /// @param overriddenCheckIds      the check ids the admin explicitly overrides with this approval
    /// @param approvalOverrideCeiling the resolved country's [OnboardingEvaluator#approvalOverrideCeiling()]
    public List<CheckResult> approvalBlockers(Set<String> overriddenCheckIds, Severity approvalOverrideCeiling) {
        return checks.stream()
                .filter(check -> check.isBlocking() && check.acceptObs() != Severity.ADVISORY
                        && !isCleared(check, overriddenCheckIds, approvalOverrideCeiling))
                .toList();
    }

    /// Returns the ids of every not-good check, at any severity — the ids an override may legitimately target.
    public Set<String> blockingCheckIds() {
        return checks.stream().filter(CheckResult::isBlocking).map(CheckResult::checkId)
                .collect(Collectors.toUnmodifiableSet());
    }

    private boolean isCleared(CheckResult check, Set<String> overriddenCheckIds, Severity approvalOverrideCeiling) {
        return overriddenCheckIds.contains(check.checkId())
                && overridableAtApproval(check, approvalOverrideCeiling);
    }

    /// Returns whether an admin's approve-time override can clear this check's block, given the resolved country's
    /// override ceiling: its `acceptObs` is not [Severity#BLOCKS_TECHNICAL] — an absolute floor no ceiling ever admits —
    /// and is at most `approvalOverrideCeiling`.
    ///
    /// @apiNote This is a property of how the country composed the check, not of its current outcome, so a good check
    ///          answers the same as a failing one. It is what a client needs in order to offer the admin the overrides
    ///          the approve gate will actually honour. The approve verb still refuses an override naming a check that is
    ///          not blocking, so a client offers these only for a not-good check — see [#blockingCheckIds].
    /// @param approvalOverrideCeiling the resolved country's [OnboardingEvaluator#approvalOverrideCeiling()]
    public boolean overridableAtApproval(CheckResult check, Severity approvalOverrideCeiling) {
        return check.acceptObs() != Severity.BLOCKS_TECHNICAL
                && check.acceptObs().compareTo(approvalOverrideCeiling) <= 0;
    }

    /// Returns the admin stoplight for this Evaluation: which [Rollup] value the current check results add up to.
    ///
    /// @apiNote [Rollup#ATTENTION] needs every remaining [Severity#BLOCKS] `acceptObs` block to be
    ///          [CheckOutcome#AWAITING_JUDGEMENT]. One [CheckOutcome#PENDING], [CheckOutcome#MISSING] or
    ///          [CheckOutcome#FAILED] among them makes it [Rollup#WAITING] instead.
    public Rollup rollup() {
        if (blocksSubmit() || blockingAtAcceptObs(Severity.BLOCKS_TECHNICAL)) {
            return Rollup.RED;
        }
        if (!blocksApproval()) {
            return Rollup.GREEN;
        }
        return onlyAwaitsJudgement() ? Rollup.ATTENTION : Rollup.WAITING;
    }

    /// The check results backing one declared decision, in that decision's own requirement order. A result the decision
    /// shares with another decision appears under both.
    public List<CheckResult> checksOf(AttributeRequirement attributeRequirement) {
        var byId = checks.stream()
                .collect(Collectors.toMap(CheckResult::checkId, check -> check, (first, next) -> first,
                        LinkedHashMap::new));
        var seenCheckIds = new LinkedHashSet<String>();
        return attributeRequirement.requirements().stream().map(requirement -> requirement.check().checkId())
                .filter(seenCheckIds::add).map(byId::get).filter(Objects::nonNull).toList();
    }

    /// The suggested outcome of one declared decision (see the [onboarding decision
    /// record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)):
    /// the same worst-first [Rollup] order as [#rollup], read over that decision's own backing checks. Advisory towards
    /// the admin's judgement — the approve gate stays [#rollup] and the severity rule behind it.
    ///
    /// @apiNote Unlike the global rollup, every not-good check counts towards [Rollup#ATTENTION] and
    ///          [Rollup#WAITING], [Severity#ADVISORY] included: a decision the admin must answer is unsettled while any
    ///          of its backing checks is unsettled, even where nothing there blocks approval.
    /// @return the suggestion, or empty for a decision with no backing check at all — there is nothing to suggest from
    public Optional<Rollup> rollupOf(AttributeRequirement attributeRequirement) {
        var groupChecks = checksOf(attributeRequirement);
        if (groupChecks.isEmpty()) {
            return Optional.empty();
        }
        if (groupChecks.stream().anyMatch(check -> check.isBlocking()
                && (check.submitObs() != Severity.ADVISORY || check.acceptObs() == Severity.BLOCKS_TECHNICAL))) {
            return Optional.of(Rollup.RED);
        }
        var notGood = groupChecks.stream().filter(CheckResult::isBlocking).toList();
        if (notGood.isEmpty()) {
            return Optional.of(Rollup.GREEN);
        }
        return Optional.of(notGood.stream().allMatch(check -> check.outcome() == CheckOutcome.AWAITING_JUDGEMENT)
                ? Rollup.ATTENTION
                : Rollup.WAITING);
    }

    private boolean blockingAtAcceptObs(Severity severity) {
        return checks.stream().anyMatch(check -> check.isBlocking() && check.acceptObs() == severity);
    }

    private boolean onlyAwaitsJudgement() {
        return checks.stream().filter(check -> check.isBlocking() && check.acceptObs() != Severity.ADVISORY)
                .allMatch(check -> check.outcome() == CheckOutcome.AWAITING_JUDGEMENT);
    }
}
