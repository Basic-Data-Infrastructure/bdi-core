package org.bdinetwork.asr.audit;

import java.time.Instant;
import java.util.List;

import jakarta.persistence.EntityManager;

import org.bdinetwork.asr.audit.internal.FailingAuditRecorder;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.jspecify.annotations.Nullable;

import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;

/// The test-side seam for the audit trail: lets a `@QuarkusTest` in another module make it fail, place entries in time,
/// or empty it without reaching into `audit.internal` and without a test profile of its own, so it keeps sharing the
/// default Quarkus boot.
public final class AuditFixtures {

    private AuditFixtures() {
    }

    /// Makes every [AuditRecorder#record] throw for the rest of the calling test method. Quarkus removes the mock again
    /// after the test, so the next test sees the real recorder.
    public static void failEveryRecord() {
        QuarkusMock.installMockForType(new FailingAuditRecorder(), AuditRecorder.class);
    }

    /// Records one audit entry through the real recorder, then places it at `at` instead of now, so a test can put
    /// entries on chosen calendar days. `created_at` is generated on insert, hence the update afterwards.
    public static void recordAt(
            String entityType,
            String entityKey,
            Action action,
            @Nullable String actor,
            @Nullable Object payload,
            Instant at) {
        var recorder = Arc.container().instance(AuditRecorder.class).get();
        var entityManager = Arc.container().instance(EntityManager.class).get();
        QuarkusTransaction.requiringNew().run(() -> {
            recorder.record(entityType, entityKey, action, actor, null, payload);
            entityManager.flush();
            entityManager.createNativeQuery("""
                    update audit_record set created_at = :ts
                    where audit_record_id = (select audit_record_id from audit_record
                                             where entity_type = :type and entity_key = :key and action = :action
                                             order by created_at desc, audit_record_id limit 1)
                    """).setParameter("ts", at).setParameter("type", entityType).setParameter("key", entityKey)
                    .setParameter("action", action.name()).executeUpdate();
        });
    }

    /// One stored audit record's actor, as the row holds it.
    ///
    /// @param performedBy the acting `sub`, null for a system action
    /// @param actorRole   the role the actor acted under, null when no authenticated identity of the actor wrote it
    public record StoredActor(@Nullable String performedBy, @Nullable String actorRole) {
    }

    /// The actor of every stored audit record for one entity.
    public static List<StoredActor> actorsOf(String entityType, String entityKey) {
        var records = Arc.container().instance(AuditRecordRepository.class).get();
        return QuarkusTransaction.requiringNew()
                .call(() -> records.list("entityType = ?1 and entityKey = ?2", entityType, entityKey).stream()
                        .map(record -> new StoredActor(record.performedBy, record.actorRole)).toList());
    }

    /// How many audit records are stored, whatever their entity.
    public static long countAll() {
        var records = Arc.container().instance(AuditRecordRepository.class).get();
        return QuarkusTransaction.requiringNew().call(records::count);
    }

    /// Empties the audit trail, so a test that reads the newest-100 page of `GET /v1/audit-records` sees only its
    /// own records.
    public static void deleteAllRecords() {
        var records = Arc.container().instance(AuditRecordRepository.class).get();
        QuarkusTransaction.requiringNew().run(records::deleteAll);
    }
}
