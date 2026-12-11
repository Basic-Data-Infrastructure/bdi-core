package org.bdinetwork.asr.audit.internal.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.audit.Action;
import org.jspecify.annotations.Nullable;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Page;
import io.quarkus.panache.common.Sort;

/// A Panache repository for [AuditRecord] rows, keyed by UUID, reading them newest first.
@ApplicationScoped
public class AuditRecordRepository implements PanacheRepositoryBase<AuditRecord, UUID> {

    /// Returns one page of audit records, newest first by `created_at`.
    ///
    /// @implNote The `id` tiebreaker orders records written in the same instant, keeping a page boundary deterministic.
    ///
    /// @param pageIndex the zero-based page index
    /// @param pageSize  the page size
    /// @return the requested page, newest first; empty when the page lies past the end
    public List<AuditRecord> page(int pageIndex, int pageSize) {
        return findAll(Sort.by("createdAt", Sort.Direction.Descending).and("id")).page(Page.of(pageIndex, pageSize))
                .list();
    }

    /// Returns one page of the records of one `entityType` and, within it, an optional `entityKey`, newest first. A
    /// `null` key matches every key of the type.
    ///
    /// @implNote Orders like [#page] (`id` ascending tiebreak) so a filtered page and the unfiltered one agree.
    public List<AuditRecord> pageForEntity(
            String entityType,
            @Nullable String entityKey,
            int pageIndex,
            int pageSize) {
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id");
        var hql = "entityType = ?1";
        var params = new ArrayList<Object>(List.of(entityType));
        if (entityKey != null) {
            hql += " and entityKey = ?2";
            params.add(entityKey);
        }
        return find(hql, sort, params.toArray()).page(Page.of(pageIndex, pageSize)).list();
    }

    /// Returns every audit record for one entity, newest first, unbounded (COMP-424: a single request's activity feed
    /// reads its whole history, never a page of it).
    ///
    /// @implNote Ties (rows written in the same instant) are broken by `id` descending. {@link AuditRecord#id} is a
    ///           Hibernate-generated random UUID, so this tiebreak carries no insertion-order information — it exists
    ///           only to keep repeated calls deterministic, not to reconstruct write order. It also does not match
    ///           {@link #page}, which breaks ties by `id` ascending; the two methods serve different callers and were
    ///           never meant to agree.
    public List<AuditRecord> listForEntity(String entityType, String entityKey) {
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id", Sort.Direction.Descending);
        return find("entityType = ?1 and entityKey = ?2", sort, entityType, entityKey).list();
    }

    /// Returns every audit record for many entities of the same `entityType`, newest first, unbounded (COMP-524).
    /// `entityKeys` empty answers `[]` without a query.
    public List<AuditRecord> listForEntities(String entityType, List<String> entityKeys) {
        if (entityKeys.isEmpty()) {
            return List.of();
        }
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id", Sort.Direction.Descending);
        return find("entityType = ?1 and entityKey in ?2", sort, entityType, entityKeys).list();
    }

    /// [#listForEntities(String, List)] narrowed to the records with one of `actions`. `entityKeys` or `actions` empty
    /// answers `[]` without a query.
    public List<AuditRecord> listForEntities(String entityType, List<String> entityKeys, Set<Action> actions) {
        if (entityKeys.isEmpty() || actions.isEmpty()) {
            return List.of();
        }
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id", Sort.Direction.Descending);
        return find("entityType = ?1 and entityKey in ?2 and action in ?3", sort, entityType, entityKeys, actions)
                .list();
    }

    /// Returns every record of `entityType` whose JSON payload has `requestId` as its `requestId` field, newest first,
    /// unbounded. Ties break by `id` descending, the same as {@link #listForEntity}.
    public List<AuditRecord> listForEntityTypeByPayloadRequestId(String entityType, UUID requestId) {
        return getEntityManager().createNativeQuery("""
                select * from audit_record
                where entity_type = :entityType and payload ->> 'requestId' = :requestId
                order by created_at desc, audit_record_id desc
                """, AuditRecord.class).setParameter("entityType", entityType)
                .setParameter("requestId", requestId.toString()).getResultList();
    }

    /// Returns the newest `limit` records across every entity of `entityType`, newest first (COMP-431). Ties break by
    /// `id` descending, the same as {@link #listForEntity}.
    public List<AuditRecord> listRecentForEntityType(String entityType, int limit) {
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id", Sort.Direction.Descending);
        return find("entityType = ?1", sort, entityType).page(Page.ofSize(limit)).list();
    }

}
