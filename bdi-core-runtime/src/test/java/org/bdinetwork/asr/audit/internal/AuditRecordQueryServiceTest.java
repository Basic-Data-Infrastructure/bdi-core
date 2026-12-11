package org.bdinetwork.asr.audit.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves the read service pages the trail newest-first: successive pages return disjoint, correctly ordered windows.
/// Records are backdated into the far future so this test's own rows are the newest in the shared table, making the
/// first two pages fully predictable regardless of what other tests have written.
@QuarkusTest
@Tag("requires-database")
class AuditRecordQueryServiceTest {

    @Inject
    AuditRecordQueryService query;

    @Inject
    AuditRecordRepository auditRecords;

    private String seed() {
        var record = new AuditRecord();
        record.entityType = "Verification";
        record.entityKey = UUID.randomUUID().toString();
        record.action = Action.Modified;
        QuarkusTransaction.requiringNew().run(() -> auditRecords.persist(record));
        return record.entityKey;
    }

    private void backdate(String entityKey, Instant when) {
        QuarkusTransaction.requiringNew()
                .run(() -> auditRecords.getEntityManager()
                        .createNativeQuery("update audit_record set created_at = :ts where entity_key = :key")
                        .setParameter("ts", when).setParameter("key", entityKey).executeUpdate());
    }

    private static List<String> keysOf(List<AuditRecordResp> page) {
        return page.stream().map(AuditRecordResp::entityKey).toList();
    }

    @Test
    void page_returnsDisjointNewestFirstWindows() {
        // Far future so these five rows are the newest in the shared table; oldest..newest by created_at.
        var base = Instant.parse("2099-01-01T00:00:00Z");
        var k1 = seed();
        var k2 = seed();
        var k3 = seed();
        var k4 = seed();
        var k5 = seed();
        backdate(k1, base.plusSeconds(100));
        backdate(k2, base.plusSeconds(200));
        backdate(k3, base.plusSeconds(300));
        backdate(k4, base.plusSeconds(400));
        backdate(k5, base.plusSeconds(500));

        assertThat(keysOf(query.page(0, 2))).as("first page: two newest, newest first").containsExactly(k5, k4);
        assertThat(keysOf(query.page(1, 2))).as("second page: next two, still newest first").containsExactly(k3, k2);
    }
}
