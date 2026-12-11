package org.bdinetwork.asr.attribute;

import java.util.Map;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.attribute.exceptions.IllegalAttributeTransitionException;

/// The state-machine transitions of an attribute's validation [Status]. It owns the legal manual `(from, action) -> to`
/// edges — `Pending` is the only state an action moves — except for the revisable acceptance-decision answer
/// [#decisionAnswer] governs. The derived-identifier judgements on [Status#Verified] — inheriting it and deciding
/// whether it may be overwritten — belong to [DerivedIdentifierPolicy], not here.
public final class AttributeLifecycle {

    private static final Map<Edge, Status> EDGES = Map.of(new Edge(Status.Pending, AttributeLifecycleAction.verify),
            Status.Verified, new Edge(Status.Pending, AttributeLifecycleAction.reject), Status.Rejected);

    private AttributeLifecycle() {
    }

    /// Applies the legal manual edge and returns where the attribute came from and where it landed.
    ///
    /// @throws IllegalAttributeTransitionException when no edge moves `from` under `action`
    public static Transition transition(Status from, AttributeLifecycleAction action) {
        var to = EDGES.get(new Edge(from, action));
        if (to == null) {
            throw new IllegalAttributeTransitionException(from, action);
        }
        return new Transition(from, to);
    }

    /// Applies the policy for the reviewing admin's answer to an acceptance decision and returns where the answer came
    /// from and where it landed. Unlike [#transition], this is not one-way: an admin who opens a request again may
    /// change her mind, and the new answer replaces the old one. Re-affirming the same answer lands where it started,
    /// which the caller reads as "nothing changed" rather than as an error.
    ///
    /// @apiNote Deliberately a policy of its own rather than extra edges on [#transition]: an identifier's and a signed
    ///          T&C's verification stay final, and only the admin's own working judgement is revisable. The decision's
    ///          earlier answers are not kept here — the audit trail carries that history.
    public static Transition decisionAnswer(Status from, AttributeLifecycleAction action) {
        // Exhaustive switch, not a `verify ? Verified : Rejected` ternary: a fourth action added later — the "clear the
        // answer" verb this policy invites — must fail to compile here rather than be recorded as a rejection.
        var to = switch (action) {
        case verify -> Status.Verified;
        case reject -> Status.Rejected;
        };
        return new Transition(from, to);
    }

    /// One applied manual edge: the status the attribute held and the status the action moved it to.
    public record Transition(Status from, Status to) {
    }

    private record Edge(Status from, AttributeLifecycleAction action) {
    }
}
