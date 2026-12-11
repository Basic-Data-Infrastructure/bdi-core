package org.bdinetwork.asr.audit;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bdinetwork.asr.audit.dto.AuditEntryResp;

/// The audit module's read seam (COMP-424): a caller in another module that needs one entity's own trail — such as an
/// onboarding request's activity feed — asks here, rather than reaching into the audit module's internals.
/// [org.bdinetwork.asr.audit.rest.AuditRecordResource]'s own generic paged listing stays behind the audit module's own
/// internal query service; this seam exists for the narrower, per-entity read another module needs.
public interface AuditRecords {

    /// Returns every audit record for one entity, newest first, unbounded.
    List<AuditEntryResp> listForEntity(String entityType, String entityKey);

    /// Returns every audit record for many entities of the same `entityType`, newest first, unbounded (COMP-524: an
    /// onboarding request's activity feed folds in its evidence rows' own trail, one query rather than one per evidence
    /// id). `entityKeys` empty answers `[]` without a query.
    List<AuditEntryResp> listForEntities(String entityType, List<String> entityKeys);

    /// Returns the audit records with one of `actions` for many entities of the same `entityType`, newest first, in one
    /// query. `entityKeys` or `actions` empty answers `[]` without a query.
    List<AuditEntryResp> listForEntities(String entityType, List<String> entityKeys, Set<Action> actions);

    /// Returns every audit record of `entityType` whose payload carries `requestId` as its `requestId` field, newest
    /// first, unbounded: a record the writer stamped with its owning request, readable after the audited entity itself
    /// is gone.
    List<AuditEntryResp> listForEntityTypeByPayloadRequestId(String entityType, UUID requestId);

    /// Returns the newest `limit` audit records across every entity of `entityType`, newest first (COMP-431: the
    /// dashboard's cross-request recent-activity read).
    List<AuditEntryResp> listRecentForEntityType(String entityType, int limit);
}
