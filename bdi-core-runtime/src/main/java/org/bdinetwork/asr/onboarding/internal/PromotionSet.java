package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bdinetwork.asr.attribute.AttestationType;
import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.onboarding.PromotionMode;
import org.bdinetwork.asr.onboarding.PromotionPolicy;
import org.bdinetwork.asr.onboarding.PromotionSelector;
import org.bdinetwork.asr.onboarding.PromotionSelector.AllDecisionAttributes;
import org.bdinetwork.asr.onboarding.PromotionSelector.DerivedIdentifiers;
import org.bdinetwork.asr.onboarding.PromotionSelector.PrimaryIdentifier;
import org.bdinetwork.asr.participant.IdentifierRanking;

/// The attributes one approve promotes, resolved from a [PromotionPolicy] against one onboarding request, and the
/// refusals its mode raises over them. A value: resolving it reads the request and moves nothing.
final class PromotionSet {

    private final PromotionMode mode;
    private final List<LegalEntityIdentifier> identifiers;
    private final List<DecisionAdvice> decisions;
    private final Map<String, Status> answers;

    private PromotionSet(
            PromotionMode mode,
            List<LegalEntityIdentifier> identifiers,
            List<DecisionAdvice> decisions,
            Map<String, Status> answers) {
        this.mode = mode;
        this.identifiers = List.copyOf(identifiers);
        this.decisions = List.copyOf(decisions);
        this.answers = Map.copyOf(answers);
    }

    /// Resolves `policy`'s selectors against the request's `identifiers` and `declared` decisions.
    ///
    /// @param ranking  the request's ranking country's ranking, which names the primary identifier
    /// @param declared the advice of every decision the request's evaluator declares, in declaration order
    /// @param answers  the request's decision statuses by decision id; a declared decision absent here reads `Pending`
    static PromotionSet of(
            PromotionPolicy policy,
            IdentifierRanking ranking,
            Collection<LegalEntityIdentifier> identifiers,
            List<DecisionAdvice> declared,
            Map<String, Status> answers) {
        var selectors = policy.selectors();
        var selected = ranking.rank(identifiers).stream()
                .filter(identifier -> selectors.stream().anyMatch(selector -> selects(selector, identifier, ranking)))
                .toList();
        var decisions = selectors.contains(PromotionSelector.ALL_DECISION_ATTRIBUTES) ? declared
                : List.<DecisionAdvice>of();
        return new PromotionSet(policy.mode(), selected, decisions, answers);
    }

    /// Returns the selected identifiers, primary first.
    List<LegalEntityIdentifier> identifiers() {
        return identifiers;
    }

    /// Returns the selected decisions, in the evaluator's declaration order.
    List<DecisionAdvice> decisions() {
        return decisions;
    }

    /// Returns one violation per selected attribute whose status the mode refuses, identifiers first; empty when
    /// approve may promote the set.
    List<ViolationError> refusals() {
        var refusals = new ArrayList<ViolationError>();
        for (var identifier : identifiers) {
            if (mode.refuses(identifier.validationStatus)) {
                refusals.add(refusal(identifier.identifierUri.uri(), "Legal entity identifier",
                        identifier.validationStatus));
            }
        }
        for (var decision : decisions) {
            var status = answers.getOrDefault(decision.decisionId(), Status.Pending);
            if (mode.refuses(status)) {
                refusals.add(refusal(decision.decisionId(), "Acceptance decision", status));
            }
        }
        return List.copyOf(refusals);
    }

    private static boolean selects(
            PromotionSelector selector,
            LegalEntityIdentifier identifier,
            IdentifierRanking ranking) {
        return switch (selector) {
        case PrimaryIdentifier _ -> ranking.isPrimary(identifier);
        case DerivedIdentifiers _ -> identifier.isAttestedAs(AttestationType.DERIVED);
        case AllDecisionAttributes _ -> false;
        };
    }

    private static ViolationError refusal(String field, String kind, Status status) {
        return new ViolationError(field, kind + " " + field + " is " + status,
                "onboarding.approval.attribute." + status.name().toLowerCase(Locale.ROOT));
    }
}
