package org.bdinetwork.asr.audit.internal;

import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditActor;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.Roles;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;

/// The default [AuditRecorder]. Assembles one [AuditRecord] from the caller's coordinates, serializes the payload
/// through [AuditPayloads], and persists it.
///
/// @apiNote Module-internal: callers inject the [AuditRecorder] seam interface.
/// @implNote The actor's role (TDR-CORE-0080) is resolved here, on the acting request's thread, rather than passed by
///           every writer: stored only when `actor` is the current identity's own sub (derived through
///           [RequestorActor]), it is [Roles#ASSOCIATION_ADMIN] when the identity holds it, else [Roles#REQUESTOR], else
///           [AuditRecordResp#SYSTEM_ACTOR_ROLE] for the [Roles#READ_CLAIMS] service account. Any other call, such as
///           one without an authenticated identity, on behalf of a different actor, or with an identity that cannot be
///           read, stores null. A worker thread starts without the acting request's CDI context and sees no identity, so
///           a caller that records from one captures the actor on the request ([#captureActor]) and passes it to
///           [#recordAs].
@ApplicationScoped
public class AuditRecorderImpl implements AuditRecorder {

    private static final Logger LOG = Logger.getLogger(AuditRecorderImpl.class);

    private final AuditRecordRepository auditRecords;
    private final AuditPayloads payloads;
    private final CurrentIdentityAssociation identities;

    AuditRecorderImpl(
            AuditRecordRepository auditRecords,
            AuditPayloads payloads,
            CurrentIdentityAssociation identities) {
        this.auditRecords = auditRecords;
        this.payloads = payloads;
        this.identities = identities;
    }

    @Override
    public void record(
            String entityType,
            String entityKey,
            Action action,
            @Nullable String actor,
            @Nullable String reason,
            @Nullable Object payload) {
        recordAs(entityType, entityKey, action, captureActor(actor), reason, payload);
    }

    @Override
    public AuditActor captureActor(@Nullable String actor) {
        return new AuditActor(actor, actorRole(actor));
    }

    @Override
    public void recordAs(
            String entityType,
            String entityKey,
            Action action,
            AuditActor actor,
            @Nullable String reason,
            @Nullable Object payload) {
        Objects.requireNonNull(actor, "actor must not be null");
        // These three are the row's coordinates on an append-only trail, and entityType and entityKey are both
        // free-form Strings: a transposed or blank coordinate persists a wrong-but-plausible row that can never be
        // corrected. Reject it here, since JSpecify only guards at compile time.
        requireText(entityType, "entityType");
        requireText(entityKey, "entityKey");
        Objects.requireNonNull(action, "action must not be null");

        var audit = new AuditRecord();
        audit.entityType = entityType;
        audit.entityKey = entityKey;
        audit.action = action;
        audit.performedBy = actor.sub();
        audit.reason = reason;
        audit.actorRole = actor.role();
        audit.payload = payloads.of(payload);
        auditRecords.persist(audit);
    }

    private @Nullable String actorRole(@Nullable String actor) {
        if (actor == null) {
            return null;
        }
        try {
            return roleOfCurrentIdentityActingAs(actor);
        } catch (ContextNotActiveException noRequest) {
            return null;
        } catch (RuntimeException identityUnreadable) {
            // Role capture never fails the audit write, but anything beyond a missing request context is a defect to see.
            LOG.warnf(identityUnreadable, "Could not read the acting identity's role for actor %s; recording none",
                    actor);
            return null;
        }
    }

    private @Nullable String roleOfCurrentIdentityActingAs(String actor) {
        SecurityIdentity identity = identities.getIdentity();
        if (identity == null || identity.isAnonymous()
                || !actor.equals(RequestorActor.of(identity).sub().toString())) {
            return null;
        }
        if (identity.hasRole(Roles.ASSOCIATION_ADMIN)) {
            return Roles.ASSOCIATION_ADMIN;
        }
        if (identity.hasRole(Roles.REQUESTOR)) {
            return Roles.REQUESTOR;
        }
        return identity.hasRole(Roles.READ_CLAIMS) ? AuditRecordResp.SYSTEM_ACTOR_ROLE : null;
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
