package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.onboarding.entity.OnboardingNote;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Page;
import io.quarkus.panache.common.Sort;

/// A Panache repository for [OnboardingNote] rows, keyed by UUID.
@ApplicationScoped
public class OnboardingNoteRepository implements PanacheRepositoryBase<OnboardingNote, UUID> {

    /// Returns a request's notes, newest first; `id` breaks a tied `createdAt` deterministically.
    public List<OnboardingNote> listByRequestNewestFirst(UUID requestId) {
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id", Sort.Direction.Descending);
        return find("onboardingRequest.id = ?1", sort, requestId).list();
    }

    /// Returns the newest `limit` notes across every request, newest first (COMP-431: the dashboard's cross-request
    /// recent-activity read).
    public List<OnboardingNote> listRecentAcrossRequests(int limit) {
        var sort = Sort.by("createdAt", Sort.Direction.Descending).and("id", Sort.Direction.Descending);
        return findAll(sort).page(Page.ofSize(limit)).list();
    }
}
