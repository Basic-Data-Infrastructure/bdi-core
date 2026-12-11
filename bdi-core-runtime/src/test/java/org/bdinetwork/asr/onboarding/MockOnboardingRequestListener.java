package org.bdinetwork.asr.onboarding;

import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.internal.OnboardingStatusChangedEvent;
import org.jspecify.annotations.Nullable;

/// A test double that records every onboarding status-change event it observes, for assertions on what a transition
/// published.
///
/// An event for a request whose applicant email is [#FAILING_EMAIL] makes it throw instead, standing in for any
/// in-transaction observer (such as the invitation's QUEUED audit write) failing after the accounts were provisioned.
@ApplicationScoped
public class MockOnboardingRequestListener {

    /// Sentinel applicant email whose status-change event makes this in-transaction observer throw.
    public static final String FAILING_EMAIL = "observer-fails@example.test";

    public record Event(
            OnboardingRequest request,
            @Nullable Status from,
            Status to,
            @Nullable Actor actor,
            @Nullable String note) {
    }

    private final List<Event> events = new ArrayList<>();

    public void onStatusChanged(@Observes OnboardingStatusChangedEvent event) {
        if (FAILING_EMAIL.equals(event.request().applicantEmail)) {
            throw new IllegalStateException("Simulated in-transaction observer failure");
        }
        events.add(new Event(event.request(), event.from(), event.to(), event.actor(), event.note()));
    }

    public List<Event> getEvents() {
        return events;
    }

    public void clear() {
        events.clear();
    }
}
