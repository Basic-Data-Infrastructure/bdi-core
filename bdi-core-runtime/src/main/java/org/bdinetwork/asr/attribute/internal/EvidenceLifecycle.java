package org.bdinetwork.asr.attribute.internal;

import java.util.Map;
import java.util.Optional;

import org.bdinetwork.asr.attribute.EvidenceLifecycleAction;
import org.bdinetwork.asr.attribute.entity.Evidence.Status;

/// The legal status transitions of a piece of evidence, as a lookup from `(status, action)` to the next status.
public final class EvidenceLifecycle {

    private static final Map<Edge, Status> EDGES = Map.ofEntries(
            Map.entry(new Edge(Status.Pending, EvidenceLifecycleAction.approve), Status.Approved),
            Map.entry(new Edge(Status.Approved, EvidenceLifecycleAction.expire), Status.Expired),
            Map.entry(new Edge(Status.Pending, EvidenceLifecycleAction.reject), Status.Rejected));

    private EvidenceLifecycle() {
    }

    /// Returns the target state for a legal `(from, action)` edge.
    ///
    /// @return the target state, empty when the edge does not exist
    /// @apiNote The empty result is the caller's signal to fail loudly: [EvidenceServiceImpl] turns it into an
    ///          [org.bdinetwork.asr.attribute.exceptions.IllegalEvidenceTransitionException].
    public static Optional<Status> transition(Status from, EvidenceLifecycleAction action) {
        return Optional.ofNullable(EDGES.get(new Edge(from, action)));
    }

    private record Edge(Status from, EvidenceLifecycleAction action) {
    }
}
