package org.bdinetwork.asr.onboarding.internal;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;

/// The transition core of the onboarding request lifecycle. It holds the legal `(from, action) -> to` edges and derives
/// the open/terminal partition from them. The class uses no JPA, CDI, or I/O.
///
/// @apiNote The entity's `transitionTo` and the intake duplicate guard both read this topology, so they move together.
///          The signatory-verification detour a request takes when it cannot complete its own verification is not here:
///          Milestone 2 brings that state and its edges in together, so the vocabulary never carries a label no verb
///          can reach.
public final class OnboardingLifecycle {

    /// The legal edges, keyed by `(from, action)`. A pair absent from this map is an illegal edge, which is what rules
    /// out approving straight out of `Created`, submitting a request that is already in review, and any move out of a
    /// terminal state.
    private static final Map<Edge, Status> EDGES = Map.ofEntries(
            Map.entry(new Edge(Status.Created, OnboardingLifecycleAction.activate), Status.InProgress),
            Map.entry(new Edge(Status.Created, OnboardingLifecycleAction.submit), Status.NeedsReview),
            Map.entry(new Edge(Status.InProgress, OnboardingLifecycleAction.submit), Status.NeedsReview),
            Map.entry(new Edge(Status.NeedsReview, OnboardingLifecycleAction.sendBack), Status.SentBack),
            Map.entry(new Edge(Status.SentBack, OnboardingLifecycleAction.resubmit), Status.NeedsReview),
            Map.entry(new Edge(Status.SentBack, OnboardingLifecycleAction.submit), Status.NeedsReview),
            Map.entry(new Edge(Status.NeedsReview, OnboardingLifecycleAction.approve), Status.Approved),
            Map.entry(new Edge(Status.NeedsReview, OnboardingLifecycleAction.reject), Status.Declined),
            Map.entry(new Edge(Status.NeedsReview, OnboardingLifecycleAction.archive), Status.Archived),
            Map.entry(new Edge(Status.Created, OnboardingLifecycleAction.archive), Status.Archived),
            Map.entry(new Edge(Status.InProgress, OnboardingLifecycleAction.archive), Status.Archived),
            Map.entry(new Edge(Status.SentBack, OnboardingLifecycleAction.archive), Status.Archived),
            Map.entry(new Edge(Status.Created, OnboardingLifecycleAction.expire), Status.Declined),
            Map.entry(new Edge(Status.InProgress, OnboardingLifecycleAction.expire), Status.Declined),
            Map.entry(new Edge(Status.SentBack, OnboardingLifecycleAction.expire), Status.Declined),
            Map.entry(new Edge(Status.Created, OnboardingLifecycleAction.supersede), Status.Declined),
            Map.entry(new Edge(Status.InProgress, OnboardingLifecycleAction.supersede), Status.Declined),
            Map.entry(new Edge(Status.SentBack, OnboardingLifecycleAction.supersede), Status.Declined),
            Map.entry(new Edge(Status.NeedsReview, OnboardingLifecycleAction.supersede), Status.Declined),
            Map.entry(new Edge(Status.Created, OnboardingLifecycleAction.cancel), Status.Cancelled),
            Map.entry(new Edge(Status.InProgress, OnboardingLifecycleAction.cancel), Status.Cancelled),
            Map.entry(new Edge(Status.SentBack, OnboardingLifecycleAction.cancel), Status.Cancelled),
            Map.entry(new Edge(Status.NeedsReview, OnboardingLifecycleAction.cancel), Status.Cancelled));

    private OnboardingLifecycle() {
    }

    /// Returns the target state `verb` reaches from `from`.
    ///
    /// @return the target state, empty when the pair is not a legal edge
    public static Optional<Status> transition(Status from, OnboardingLifecycleAction verb) {
        return Optional.ofNullable(EDGES.get(new Edge(from, verb)));
    }

    /// Returns whether some legal action moves `from` to `to`.
    ///
    /// @apiNote The entity's `transitionTo` locks against the target state, leaving the justifying action to the shell.
    ///          This scans the same edges [#transition] indexes, so both answers move with the topology.
    public static boolean allows(Status from, Status to) {
        return EDGES.entrySet().stream().anyMatch(entry -> entry.getKey().from() == from && entry.getValue() == to);
    }

    /// Returns whether `status` has no outgoing edge in the table, which holds for `Approved`, `Declined`, `Cancelled`
    /// and `Archived`.
    ///
    /// @apiNote Reading the answer from the topology keeps a newly added state classified without a second edit.
    public static boolean isTerminal(Status status) {
        return EDGES.keySet().stream().noneMatch(edge -> edge.from() == status);
    }

    /// Returns whether a request in `status` is still in progress: `Created`, `InProgress`, `SentBack`,
    /// or `NeedsReview`.
    public static boolean isOpen(Status status) {
        return !isTerminal(status);
    }

    /// Returns the states `verb` has a legal outgoing edge from, empty when no state offers it.
    ///
    /// @apiNote A shell guard that refuses a verb before calling `transitionTo` reads its legal from-states here, so the
    ///          guard and the topology cannot drift apart into a state one calls legal and the other does not.
    public static Set<Status> statesAllowing(OnboardingLifecycleAction verb) {
        return EDGES.keySet().stream().filter(edge -> edge.action() == verb).map(Edge::from)
                .collect(Collectors.toUnmodifiableSet());
    }

    /// Returns whether an admin's flag/unflag verb may act on a request in `status`. Flag is a marker orthogonal to
    /// `status`: it never travels an edge here, and it carries no state restriction either — every status, open or
    /// terminal, is flaggable, since the marker exists to hold an admin's attention regardless of where the request
    /// sits.
    ///
    /// @apiNote The entity's `flag`/`unflag` call this rather than hardcoding `true`, so a future story that does want
    ///          to restrict flagging has one place to change and a lifecycle test to update.
    public static boolean isFlaggable(Status status) {
        return true;
    }

    /// Returns the set of open states, derived from the topology.
    ///
    /// @apiNote The intake duplicate guard and the partial-index pin test both read the open set here, which keeps the
    ///          SQL predicate and the lifecycle in step.
    public static Set<Status> openStates() {
        return Arrays.stream(Status.values()).filter(OnboardingLifecycle::isOpen)
                .collect(Collectors.toUnmodifiableSet());
    }

    private record Edge(Status from, OnboardingLifecycleAction action) {
    }
}
