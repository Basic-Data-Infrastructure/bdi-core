package org.bdinetwork.asr.audit.internal;

import java.util.Objects;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves the write collaborator persists a change as one [AuditRecord] with the given coordinates and a serialized
/// payload, and that a null actor / null payload are stored as SQL NULL. The domain call sites that use it end-to-end
/// are covered by [org.bdinetwork.asr.onboarding.AttributeLifecycleIT] and
/// [org.bdinetwork.asr.document.DocumentAuthorizationTest].
@QuarkusTest
@Tag("requires-database")
class AuditRecorderTest {

    @Inject
    AuditRecorder auditRecorder;

    @Inject
    AuditRecordRepository auditRecords;

    /// A typed payload, serialized by the recorder via AuditPayloads (TDR-CORE-0005).
    private record StatusChange(String field, String from, String to) {
    }

    private AuditRecord findByKey(String entityKey) {
        return QuarkusTransaction.requiringNew().call(() -> auditRecords.find("entityKey", entityKey).firstResult());
    }

    @Test
    void record_persistsAuditRecord_withCoordinatesAndSerializedPayload() {
        var key = UUID.randomUUID().toString();

        QuarkusTransaction.requiringNew().run(() -> auditRecorder.record("Verification", key, Action.Modified,
                "admin-sub-1", null, new StatusChange("status", "Approved", "Revoked")));

        var audit = findByKey(key);
        assertThat(audit.entityType).isEqualTo("Verification");
        assertThat(audit.entityKey).isEqualTo(key);
        assertThat(audit.action).isEqualTo(Action.Modified);
        assertThat(audit.performedBy).isEqualTo("admin-sub-1");
        assertThat(audit.createdAt).isNotNull();
        var payload = Objects.requireNonNull(audit.payload);
        assertThat(payload.path("field").asText()).isEqualTo("status");
        assertThat(payload.path("from").asText()).isEqualTo("Approved");
        assertThat(payload.path("to").asText()).isEqualTo("Revoked");
    }

    @Test
    void record_withNullActorAndNullPayload_storesSqlNull() {
        var key = UUID.randomUUID().toString();

        QuarkusTransaction.requiringNew()
                .run(() -> auditRecorder.record("OnboardingRequest", key, Action.Added, null, null, null));

        var audit = findByKey(key);
        assertThat(audit.performedBy).as("actor-less action stored as SQL NULL").isNull();
        assertThat(audit.payload).as("no payload stored as SQL NULL, not a JSON null literal").isNull();
        assertThat(audit.reason).as("no reason stored as SQL NULL").isNull();
    }

    /// The reason is the actor's own "why" for the action, held on the record itself rather than inside the payload
    /// (TDR-CORE-0080), so a reader finds it in the same place whichever entity type wrote it.
    @Test
    void record_withReason_storesReasonOnTheRecord() {
        var key = UUID.randomUUID().toString();

        QuarkusTransaction.requiringNew().run(() -> auditRecorder.record("System", key, Action.Suspended,
                "admin-sub-1", "Leaked client secret", null));

        var audit = findByKey(key);
        assertThat(audit.reason).isEqualTo("Leaked client secret");
        assertThat(audit.payload).isNull();
    }

    /// A blank coordinate is rejected before any row is written: entityType/entityKey are both free-form Strings, so a
    /// transposed or empty one would otherwise persist a wrong-but-plausible row to the append-only trail.
    @Test
    void record_withBlankEntityKey_isRejected() {
        assertThatThrownBy(() -> auditRecorder.record("Verification", "  ", Action.Modified, "admin-sub-1", null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("entityKey");
    }
}
