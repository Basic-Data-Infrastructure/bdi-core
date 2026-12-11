package org.bdinetwork.asr.audit;

import java.util.List;

import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.jspecify.annotations.Nullable;

/// Read side of the audit trail: serves paged, newest-first windows of it.
///
/// @apiNote This is the module's public read seam (ADR-00022).
public interface AuditRecordQuery {

    /// Returns one page of audit records, newest first.
    ///
    /// @param pageIndex the zero-based page index
    /// @param pageSize  the number of records to return
    /// @return the requested page, empty when it lies past the end of the trail
    List<AuditRecordResp> page(int pageIndex, int pageSize);

    /// Returns one page of the audit records matching an entity filter, newest first.
    ///
    /// @param entityType the entity type to match, e.g. `System`
    /// @param entityKey  the entity key to match, e.g. its UUID; `null` matches every key of the type
    /// @param pageIndex  the zero-based page index
    /// @param pageSize   the number of records to return
    /// @return the requested page, empty when nothing matches or the page lies past the end
    List<AuditRecordResp> pageForEntity(
            String entityType,
            @Nullable String entityKey,
            int pageIndex,
            int pageSize);

    /// Returns the full audit trail for a specific entity, newest first.
    ///
    /// @param entityType the entity type, e.g. `System`
    /// @param entityKey  the entity key, e.g. its UUID
    /// @return the audit records for that entity
    List<AuditRecordResp> listForEntity(String entityType, String entityKey);
}
