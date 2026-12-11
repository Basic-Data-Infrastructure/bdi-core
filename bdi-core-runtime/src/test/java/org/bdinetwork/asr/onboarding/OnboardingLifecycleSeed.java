package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;

/// Single test-side owner of the lifecycle-seed walk. Drives a fresh [OnboardingRequest] from intake to a target
/// [Status] through the legal transition edges only, because ADR-00012 locked the entity so `status` can no longer be
/// assigned directly — open and terminal states are reached via [OnboardingRequest#transitionTo]. Shared by the
/// DB-backed onboarding test classes (mirrors the [DevSeedFixture] convention) to keep one authoritative copy of the
/// seed walk.
public final class OnboardingLifecycleSeed {

    /// Walks `request` from intake to `target`: intake yields Created; the open/terminal states are reached
    /// through their legal edges (submit goes straight into NeedsReview folded the old two-step Submitted ->
    /// UnderReview claim into one).
    public static void driveTo(OnboardingRequest request, Status target) {
        request.markCreated();
        switch (target) {
        case Created -> {
            /* intake already left it Created */ }
        case InProgress -> request.activate();
        case NeedsReview -> request.transitionTo(Status.NeedsReview);
        case SentBack -> {
            request.transitionTo(Status.NeedsReview);
            request.transitionTo(Status.SentBack);
        }
        case Approved -> {
            request.transitionTo(Status.NeedsReview);
            request.transitionTo(Status.Approved);
        }
        case Declined -> {
            request.transitionTo(Status.NeedsReview);
            request.transitionTo(Status.Declined);
        }
        case Cancelled -> {
            request.transitionTo(Status.NeedsReview);
            request.transitionTo(Status.Cancelled);
        }
        case Archived -> {
            request.transitionTo(Status.NeedsReview);
            request.transitionTo(Status.Archived);
        }
        }
    }

    private OnboardingLifecycleSeed() {
    }
}
