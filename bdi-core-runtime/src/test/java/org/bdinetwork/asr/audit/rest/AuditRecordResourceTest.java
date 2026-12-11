package org.bdinetwork.asr.audit.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.bdinetwork.asr.config.Roles;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

/// Tests the admin read API over audit records (issue #148): status codes, role enforcement, newest-first ordering, the
/// latest-100 cap, and payload-as-JSON rendering. The write path (who writes what payload) is tested at the service
/// interface in [org.bdinetwork.asr.audit.internal.AuditRecorderTest].
@QuarkusTest
class AuditRecordResourceTest {

    private static final String PATH = "/v1/audit-records";

    @Inject
    AuditRecordRepository auditRecords;

    private static JsonNode statusChangePayload() {
        return JsonNodeFactory.instance.objectNode().put("field", "status").put("from", "Approved").put("to",
                "Revoked");
    }

    private UUID seedRecord(
            String entityType,
            String entityKey,
            Action action,
            @Nullable String performedBy,
            @Nullable JsonNode payload) {
        var record = new AuditRecord();
        record.entityType = entityType;
        record.entityKey = entityKey;
        record.action = action;
        record.performedBy = performedBy;
        record.payload = payload;
        QuarkusTransaction.requiringNew().run(() -> auditRecords.persist(record));
        return record.id;
    }

    /// Overrides the `@CreationTimestamp`-generated `created_at` after insert (Hibernate ignores any value set through
    /// the entity), so the newest-first ordering can be asserted deterministically rather than racing the clock.
    private void backdate(UUID id, Instant when) {
        QuarkusTransaction.requiringNew()
                .run(() -> auditRecords.getEntityManager()
                        .createNativeQuery("update audit_record set created_at = :ts where audit_record_id = :id")
                        .setParameter("ts", when).setParameter("id", id).executeUpdate());
    }

    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_asAssociationAdmin_returns200_ok() {
        var id = seedRecord("Verification", UUID.randomUUID().toString(), Action.Modified, "admin-sub-1",
                statusChangePayload());

        given().when().get(PATH).then().statusCode(200)
                // bare JSON array root, not an envelope object
                .body("$", instanceOf(List.class)).body("id", hasItem(id.toString()));
    }

    /// The reason is a first-class field of every record on the wire (TDR-CORE-0080), not something a reader digs out
    /// of the payload.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_recordWithReason_exposesReason_returns200_ok() {
        var record = new AuditRecord();
        record.entityType = "System";
        record.entityKey = UUID.randomUUID().toString();
        record.action = Action.Suspended;
        record.performedBy = "admin-sub-1";
        record.reason = "Leaked client secret";
        QuarkusTransaction.requiringNew().run(() -> auditRecords.persist(record));

        given().when().get(PATH).then().statusCode(200)
                .body("find { it.id == '%s' }.reason".formatted(record.id), is("Leaked client secret"));
    }

    /// A valid token lacking the admin role is forbidden (403), not 401 — the audit trail is admin-only.
    @Test
    @TestSecurity(user = "bob", roles = "user")
    void list_asRegularUser_returns403_forbidden() {
        given().when().get(PATH).then().statusCode(403);
    }

    /// No token is unauthorized (401): the endpoint falls under authenticated-by-default.
    @Test
    void list_withoutToken_returns401_unauthorized() {
        given().when().get(PATH).then().statusCode(401);
    }

    /// Ordering contract: newest `created_at` first. Seeded out of order and backdated to fixed instants in the far
    /// future, so the assert proves the sort rather than insertion order and records from other tests sharing the table
    /// do not push them past the top-100 page.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_ordersNewestFirst_returns200_ok() {
        var base = Instant.parse("2099-01-01T00:00:00Z");
        var oldest = seedRecord("Verification", UUID.randomUUID().toString(), Action.Modified, "s", null);
        var newest = seedRecord("Verification", UUID.randomUUID().toString(), Action.Modified, "s", null);
        var middle = seedRecord("Verification", UUID.randomUUID().toString(), Action.Modified, "s", null);
        backdate(oldest, base.plusSeconds(100));
        backdate(middle, base.plusSeconds(200));
        backdate(newest, base.plusSeconds(300));

        List<String> ids = given().when().get(PATH).then().statusCode(200).extract().jsonPath().getList("id");

        assertThat(ids).contains(newest.toString(), middle.toString(), oldest.toString());
        assertThat(ids.indexOf(newest.toString())).as("newest before middle")
                .isLessThan(ids.indexOf(middle.toString()));
        assertThat(ids.indexOf(middle.toString())).as("middle before oldest")
                .isLessThan(ids.indexOf(oldest.toString()));
    }

    /// The response is hard-capped at the latest 100 records. Seeds 101 so at least 101 exist, then proves the endpoint
    /// never returns more than 100.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_capsAtLatest100_returns200_ok() {
        QuarkusTransaction.requiringNew().run(() -> {
            for (int i = 0; i < 101; i++) {
                var record = new AuditRecord();
                record.entityType = "Verification";
                record.entityKey = UUID.randomUUID().toString();
                record.action = Action.Added;
                auditRecords.persist(record);
            }
        });

        given().when().get(PATH).then().statusCode(200).body("size()", is(100));
    }

    /// The entity filter returns only that object's records, newest first, and leaves other entities' rows out.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filteredByEntity_returnsOnlyThatEntityNewestFirst_returns200_ok() {
        var key = UUID.randomUUID().toString();
        var base = Instant.parse("2099-02-01T00:00:00Z");
        var older = seedRecord("FilterType", key, Action.Added, "s", null);
        var newer = seedRecord("FilterType", key, Action.Modified, "s", null);
        var otherKey = seedRecord("FilterType", UUID.randomUUID().toString(), Action.Added, "s", null);
        var otherType = seedRecord("OtherType", key, Action.Added, "s", null);
        backdate(older, base.plusSeconds(1));
        backdate(newer, base.plusSeconds(2));
        backdate(otherKey, base.plusSeconds(3));
        backdate(otherType, base.plusSeconds(4));

        List<String> ids = given().queryParam("entityType", "FilterType").queryParam("entityKey", key).when()
                .get(PATH).then().statusCode(200).extract().jsonPath().getList("id");

        assertThat(ids).containsExactly(newer.toString(), older.toString());
    }

    /// The filter keeps the 100-record page cap.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filteredByEntity_capsAtLatest100_returns200_ok() {
        var key = UUID.randomUUID().toString();
        QuarkusTransaction.requiringNew().run(() -> {
            for (int i = 0; i < 101; i++) {
                var record = new AuditRecord();
                record.entityType = "CapType";
                record.entityKey = key;
                record.action = Action.Added;
                auditRecords.persist(record);
            }
        });
        var oldest = seedRecord("CapType", key, Action.Modified, "s", null);
        backdate(oldest, Instant.parse("2000-01-01T00:00:00Z"));

        List<String> ids = given().queryParam("entityType", "CapType").queryParam("entityKey", key).when()
                .get(PATH).then().statusCode(200).body("size()", is(100)).extract().jsonPath().getList("id");

        assertThat(ids).doesNotContain(oldest.toString());
    }

    /// `entityType` alone narrows to that type, across every key.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filteredByTypeOnly_returnsOnlyThatType_returns200_ok() {
        var mine = seedRecord("TypeOnlyType", UUID.randomUUID().toString(), Action.Added, "s", null);
        seedRecord("SomethingElse", UUID.randomUUID().toString(), Action.Added, "s", null);

        given().queryParam("entityType", "TypeOnlyType").when().get(PATH).then().statusCode(200)
                .body("id", is(List.of(mine.toString()))).body("entityType", is(List.of("TypeOnlyType")));
    }

    /// A key names an object only within a type, so a key alone is a client error.
    @Test
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_entityKeyWithoutEntityType_returns400_badRequest() {
        given().queryParam("entityKey", UUID.randomUUID().toString()).when().get(PATH).then().statusCode(400);
    }

    /// An entity that has no records is an empty page, not an error.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filteredByUnknownEntity_returnsEmptyArray_returns200_ok() {
        given().queryParam("entityType", "NoSuchType").queryParam("entityKey", "no-such-key").when().get(PATH).then()
                .statusCode(200).body("size()", is(0));
    }

    /// The filtered read is as admin-only as the unfiltered one.
    @Test
    @TestSecurity(user = "bob", roles = "user")
    void list_filteredAsRegularUser_returns403_forbidden() {
        given().queryParam("entityType", "System").queryParam("entityKey", "k").when().get(PATH).then()
                .statusCode(403);
    }

    /// The filtered read is as authenticated-by-default as the unfiltered one.
    @Test
    void list_filteredWithoutToken_returns401_unauthorized() {
        given().queryParam("entityType", "System").queryParam("entityKey", "k").when().get(PATH).then()
                .statusCode(401);
    }

    /// A blank `entityType` counts as missing, so a key beside it is a key without a type.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_blankEntityTypeWithEntityKey_returns400_badRequest() {
        given().queryParam("entityType", " ").queryParam("entityKey", "k").when().get(PATH).then().statusCode(400);
        given().queryParam("entityType", "").queryParam("entityKey", "k").when().get(PATH).then().statusCode(400);
    }

    /// A blank `entityKey` counts as missing, so the filter is the type alone and never the empty key.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_blankEntityKey_filtersByTypeOnly_returns200_ok() {
        var first = seedRecord("BlankKeyType", UUID.randomUUID().toString(), Action.Added, "s", null);
        var second = seedRecord("BlankKeyType", UUID.randomUUID().toString(), Action.Added, "s", null);

        List<String> ids = given().queryParam("entityType", "BlankKeyType").queryParam("entityKey", " ").when()
                .get(PATH).then().statusCode(200).extract().jsonPath().getList("id");

        assertThat(ids).containsExactlyInAnyOrder(first.toString(), second.toString());
    }

    /// Both parameters blank is the unfiltered read.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_bothBlank_isUnfiltered_returns200_ok() {
        var id = seedRecord("BothBlankType", UUID.randomUUID().toString(), Action.Added, "s", null);
        backdate(id, Instant.parse("2099-05-01T00:00:00Z"));

        given().queryParam("entityType", " ").queryParam("entityKey", " ").when().get(PATH).then().statusCode(200)
                .body("id", hasItem(id.toString()));
    }

    /// A value longer than the cap is a client error, for either parameter.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_overlongFilterValue_returns400_badRequest() {
        var tooLong = "x".repeat(AuditRecordResource.MAX_FILTER_LENGTH + 1);

        given().queryParam("entityType", tooLong).when().get(PATH).then().statusCode(400);
        given().queryParam("entityType", "System").queryParam("entityKey", tooLong).when().get(PATH).then()
                .statusCode(400);
    }

    /// A value at the cap is accepted.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filterValueAtCap_returns200_ok() {
        var atCap = "x".repeat(AuditRecordResource.MAX_FILTER_LENGTH);

        given().queryParam("entityType", atCap).queryParam("entityKey", atCap).when().get(PATH).then()
                .statusCode(200).body("size()", is(0));
    }

    /// PostgreSQL cannot store or compare a NUL byte in text, so one in either parameter is a client error rather than
    /// a database failure.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filterValueWithNulByte_returns400_badRequest() {
        given().queryParam("entityType", "Sys\u0000tem").when().get(PATH).then().statusCode(400);
        given().queryParam("entityType", "System").queryParam("entityKey", "k\u0000ey").when().get(PATH).then()
                .statusCode(400);
    }

    /// Records of one object sharing a `created_at` come back in `id` ascending order, the tiebreak the unfiltered
    /// read uses.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_filteredByEntity_sameCreatedAt_ordersByIdAscending_returns200_ok() {
        var key = UUID.randomUUID().toString();
        var when = Instant.parse("2099-03-01T00:00:00Z");
        var seeded = new java.util.ArrayList<String>();
        for (int i = 0; i < 6; i++) {
            var id = seedRecord("TieType", key, Action.Modified, "s", null);
            backdate(id, when);
            seeded.add(id.toString());
        }

        List<String> ids = given().queryParam("entityType", "TieType").queryParam("entityKey", key).when()
                .get(PATH).then().statusCode(200).extract().jsonPath().getList("id");

        assertThat(ids).containsExactlyElementsOf(seeded.stream().sorted().toList());
    }

    /// Payload is emitted as a JSON object (the writer's snapshot), not a pre-serialized string: `payload.field` is
    /// reachable as nested JSON. A null payload and a null actor come back as JSON `null`, not `"—"` or a sentinel.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void list_rendersPayloadAsJsonObject_returns200_ok() {
        var withPayload = UUID.randomUUID().toString();
        seedRecord("Verification", withPayload, Action.Modified, "admin-sub-1", statusChangePayload());
        var actorlessNoPayload = UUID.randomUUID().toString();
        seedRecord("Document", actorlessNoPayload, Action.Added, null, null);

        given().when().get(PATH).then().statusCode(200)
                .body("find { it.entityKey == '%s' }.payload.field".formatted(withPayload), is("status"))
                .body("find { it.entityKey == '%s' }.payload.to".formatted(withPayload), is("Revoked"))
                .body("find { it.entityKey == '%s' }.payload".formatted(actorlessNoPayload), nullValue())
                .body("find { it.entityKey == '%s' }.performedBy".formatted(actorlessNoPayload), nullValue());
    }

    /// A row inserted without the column, as one written before it existed, reads back with a null `actorRole`.
    @Test
    @Tag("requires-database")
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void recordInsertedWithoutRolesColumn_readsBackNull() {
        var key = UUID.randomUUID().toString();
        QuarkusTransaction.requiringNew().run(() -> auditRecords.getEntityManager().createNativeQuery(
                "insert into audit_record (audit_record_id, entity_type, entity_key, action, created_at) "
                        + "values (:id, 'Verification', :key, 'Added', now())")
                .setParameter("id", UUID.randomUUID()).setParameter("key", key).executeUpdate());

        given().when().get(PATH).then().statusCode(200)
                .body("find { it.entityKey == '%s' }.actorRole".formatted(key), nullValue());
    }
}
