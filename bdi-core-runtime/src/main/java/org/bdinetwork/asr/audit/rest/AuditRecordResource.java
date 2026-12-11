package org.bdinetwork.asr.audit.rest;

import java.util.List;

import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.audit.AuditRecordQuery;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.config.Roles;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;

import io.smallrye.common.annotation.RunOnVirtualThread;

/// Back-office read API over the append-only audit trail, open to the Association Administrator role. Audit records
/// name actors and before/after values, so administrators are their only readers.
///
/// @apiNote This resource is the audit module's HTTP boundary. It maps the persistence entities the internal
///          [AuditRecordQueryService] returns onto wire DTOs through [AuditRecordResp#from].
@Path("/v1/audit-records")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Audit Records", description = "Association back-office reads of the audit trail.")
public class AuditRecordResource {

    /// The number of records [#list] asks for.
    static final int DEFAULT_PAGE_SIZE = 100;

    /// The longest `entityType` or `entityKey` filter value [#list] accepts. The `audit_record` columns are unbounded
    /// `TEXT`; this bounds what a caller can make the database compare, and every real type name and key is far shorter.
    static final int MAX_FILTER_LENGTH = 255;

    private static final String RECORD_EXAMPLE = """
            {
              "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "createdAt": "2026-06-14T10:15:30Z",
              "entityType": "Verification",
              "entityKey": "b7c1f0e2-9d3a-4c6b-8e5f-1a2b3c4d5e6f",
              "action": "Modified",
              "performedBy": "d1e2f3a4-5b6c-7d8e-9f0a-1b2c3d4e5f60",
              "actorRole": "association-admin",
              "payload": { "field": "status", "from": "Approved", "to": "Revoked" }
            }""";

    private final AuditRecordQuery query;

    AuditRecordResource(AuditRecordQuery query) {
        this.query = query;
    }

    /// Lists the newest [#DEFAULT_PAGE_SIZE] audit records, `created_at` descending, as a bare JSON array, always page
    /// zero. The optional `entityType` and `entityKey` query parameters narrow it to one entity type, or to one object
    /// of that type.
    ///
    /// A blank filter value counts as missing, exactly like an absent one.
    ///
    /// @param entityType the entity type to filter by, e.g. `System`
    /// @param entityKey  the entity key to filter by; requires `entityType`
    /// @throws BadRequestException when `entityKey` is given without `entityType`, or a value contains a NUL character
    ///                             (a longer value than [#MAX_FILTER_LENGTH] is rejected by bean validation, also 400)
    /// @return the newest page of audit records, `[]` when the trail is empty
    @GET
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "List recent audit records (association back office)", description = """
            Returns the first page of audit records — the newest 100, newest first
            (created_at descending) — as a JSON array. The optional entityType and
            entityKey query parameters narrow the result to one entity type, or to
            one object of that type (entityKey requires entityType). A blank value
            counts as missing. Each record's payload is the writer's point-in-time
            JSON snapshot of the change, returned as-is.""")
    @APIResponse(responseCode = "200", description = "The newest page of audit records, newest first; `[]` when the trail is empty.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = AuditRecordResp.class), examples = @ExampleObject(value = "["
            + RECORD_EXAMPLE + "]")))
    @APIResponse(responseCode = "400", description = "entityKey was given without entityType, or a filter value is longer than 255 characters or contains a NUL character.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    public List<AuditRecordResp> list(
            @QueryParam("entityType") @Size(max = MAX_FILTER_LENGTH) @Parameter(description = "Only records of this entity type, e.g. `System`.") @Nullable String entityType,
            @QueryParam("entityKey") @Size(max = MAX_FILTER_LENGTH) @Parameter(description = "Only records of the object with this key; requires entityType.") @Nullable String entityKey) {
        var type = blankToNull(entityType);
        var key = blankToNull(entityKey);
        if (key != null && type == null) {
            throw new BadRequestException("entityKey requires entityType");
        }
        if (type == null) {
            return query.page(0, DEFAULT_PAGE_SIZE);
        }
        return query.pageForEntity(type, key, 0, DEFAULT_PAGE_SIZE);
    }

    /// Maps a blank filter value to `null`, and rejects one PostgreSQL cannot hold in a text value.
    private static @Nullable String blankToNull(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.indexOf('\u0000') >= 0) {
            throw new BadRequestException("filter values must not contain a NUL character");
        }
        return value;
    }
}
