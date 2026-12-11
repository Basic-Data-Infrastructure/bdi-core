package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Sort;

/// A Panache repository for [OnboardingRequest] rows, keyed by UUID, with the two orderings the triage and applicant
/// views read.
@ApplicationScoped
public class OnboardingRequestRepository implements PanacheRepositoryBase<OnboardingRequest, UUID> {

    /// Returns all non-deleted requests, oldest submission first for FIFO triage.
    ///
    /// @implNote An unset `submittedAt` sorts last and `id` breaks ties. The query is unbounded, with no `LIMIT`.
    public List<OnboardingRequest> listActiveOldestFirst() {
        var sort = Sort.by("submittedAt", Sort.Direction.Ascending, Sort.NullPrecedence.NULLS_LAST).and("id",
                Sort.Direction.Ascending);
        return find("deleted = false", sort).list();
    }

    /// Returns all non-deleted requests owned by `applicantUserId`, newest submission first.
    ///
    /// @implNote An unset `submittedAt` sorts last and ascending `id` breaks ties. This stays a plain owner-scoped read:
    ///           the service adds the open-first partition through
    ///           [org.bdinetwork.asr.onboarding.internal.OnboardingLifecycle#isOpen], because the `Status` ordinal does
    ///           not follow the open-then-terminal order.
    public List<OnboardingRequest> listOwnedByNewestFirst(UUID applicantUserId) {
        var sort = Sort.by("submittedAt", Sort.Direction.Descending, Sort.NullPrecedence.NULLS_LAST).and("id",
                Sort.Direction.Ascending);
        return find("applicantUserId = ?1 and deleted = false", sort, applicantUserId).list();
    }

    /// Loads the request with `id` under a row lock held until the caller's transaction ends, so a second locking load
    /// of the same request waits for it.
    ///
    /// @apiNote Call it before any other read of the request in the transaction: the row it returns is the one committed
    ///          when the lock was granted.
    public Optional<OnboardingRequest> findByIdForUpdate(UUID id) {
        return findByIdOptional(id, LockModeType.PESSIMISTIC_WRITE);
    }
}
