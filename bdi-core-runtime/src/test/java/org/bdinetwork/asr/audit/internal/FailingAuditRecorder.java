package org.bdinetwork.asr.audit.internal;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditActor;
import org.jspecify.annotations.Nullable;

/// A `QuarkusMock`-installable [AuditRecorderImpl] whose every [#record] and [#recordAs] throws, standing in for a
/// failing audit write. It extends the production bean because Quarkus requires a mock to be assignable to the resolved
/// bean's own class, not merely its interface. Install it through
/// [org.bdinetwork.asr.audit.AuditFixtures#failEveryRecord].
public class FailingAuditRecorder extends AuditRecorderImpl {

    @SuppressWarnings("NullAway") // never reached: record() is overridden and touches no collaborator
    public FailingAuditRecorder() {
        super(null, null, null);
    }

    @Override
    public void record(
            String entityType,
            String entityKey,
            Action action,
            @Nullable String actor,
            @Nullable String reason,
            @Nullable Object payload) {
        throw new RuntimeException("Simulated DB failure");
    }

    /// Captures no role: the real capture reads an identity this collaborator-less instance does not have.
    @Override
    public AuditActor captureActor(@Nullable String actor) {
        return new AuditActor(actor, null);
    }

    @Override
    public void recordAs(
            String entityType,
            String entityKey,
            Action action,
            AuditActor actor,
            @Nullable String reason,
            @Nullable Object payload) {
        throw new RuntimeException("Simulated DB failure");
    }
}
