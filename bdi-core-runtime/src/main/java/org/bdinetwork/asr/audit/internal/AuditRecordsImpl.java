package org.bdinetwork.asr.audit.internal;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecords;
import org.bdinetwork.asr.audit.dto.AuditEntryResp;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;

/// Default [AuditRecords]: a thin mapping over [AuditRecordRepository], publishing [AuditEntryResp] rather than the
/// internal [AuditRecord] entity.
@ApplicationScoped
public class AuditRecordsImpl implements AuditRecords {

    private final AuditRecordRepository auditRecords;

    AuditRecordsImpl(AuditRecordRepository auditRecords) {
        this.auditRecords = auditRecords;
    }

    @Override
    public List<AuditEntryResp> listForEntity(String entityType, String entityKey) {
        return auditRecords.listForEntity(entityType, entityKey).stream().map(AuditRecordsImpl::toResp).toList();
    }

    @Override
    public List<AuditEntryResp> listForEntities(String entityType, List<String> entityKeys) {
        return auditRecords.listForEntities(entityType, entityKeys).stream().map(AuditRecordsImpl::toResp).toList();
    }

    @Override
    public List<AuditEntryResp> listForEntities(String entityType, List<String> entityKeys, Set<Action> actions) {
        return auditRecords.listForEntities(entityType, entityKeys, actions).stream().map(AuditRecordsImpl::toResp)
                .toList();
    }

    @Override
    public List<AuditEntryResp> listForEntityTypeByPayloadRequestId(String entityType, UUID requestId) {
        return auditRecords.listForEntityTypeByPayloadRequestId(entityType, requestId).stream()
                .map(AuditRecordsImpl::toResp).toList();
    }

    @Override
    public List<AuditEntryResp> listRecentForEntityType(String entityType, int limit) {
        return auditRecords.listRecentForEntityType(entityType, limit).stream().map(AuditRecordsImpl::toResp)
                .toList();
    }

    private static AuditEntryResp toResp(AuditRecord record) {
        return new AuditEntryResp(record.id, record.entityType, record.entityKey, record.action, record.performedBy,
                record.reason,
                record.actorRole, record.payload, record.createdAt);
    }
}
