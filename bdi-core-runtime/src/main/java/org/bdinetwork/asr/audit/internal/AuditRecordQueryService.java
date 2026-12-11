package org.bdinetwork.asr.audit.internal;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.audit.AuditRecordQuery;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.jspecify.annotations.Nullable;

/// Read side of the audit trail: serves paged, newest-first windows of it. Writes go through
/// [org.bdinetwork.asr.audit.AuditRecorder] instead. The caller chooses which page and how large.
///
/// @apiNote Both [org.bdinetwork.asr.audit.rest.AuditRecordResource] and
///          [org.bdinetwork.asr.system.rest.SystemResource] are callers, and the service maps the internal
///          [AuditRecord] entities onto wire DTOs through [AuditRecordResp#from].
@ApplicationScoped
public class AuditRecordQueryService implements AuditRecordQuery {

    private final AuditRecordRepository auditRecords;

    AuditRecordQueryService(AuditRecordRepository auditRecords) {
        this.auditRecords = auditRecords;
    }

    @Override
    public List<AuditRecordResp> page(int pageIndex, int pageSize) {
        return auditRecords.page(pageIndex, pageSize).stream().map(AuditRecordResp::from).toList();
    }

    @Override
    public List<AuditRecordResp> pageForEntity(
            String entityType,
            @Nullable String entityKey,
            int pageIndex,
            int pageSize) {
        return auditRecords.pageForEntity(entityType, entityKey, pageIndex, pageSize).stream()
                .map(AuditRecordResp::from).toList();
    }

    /// Returns the full audit trail for a specific entity, newest first.
    ///
    /// @param entityType the entity type, e.g. `System`
    /// @param entityKey  the entity key, e.g. its UUID
    /// @return the audit records for that entity
    public List<AuditRecordResp> listForEntity(String entityType, String entityKey) {
        return auditRecords.listForEntity(entityType, entityKey).stream().map(AuditRecordResp::from).toList();
    }
}
