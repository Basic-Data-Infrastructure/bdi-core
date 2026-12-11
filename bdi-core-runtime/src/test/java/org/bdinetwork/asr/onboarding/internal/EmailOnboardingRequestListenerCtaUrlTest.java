package org.bdinetwork.asr.onboarding.internal;

import java.util.UUID;

import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/// Which portal page an onboarding mail's button opens, by the status the mail announces.
class EmailOnboardingRequestListenerCtaUrlTest {

    private static final String BASE = "https://portal.example.test";
    private static final UUID REQUEST_ID = UUID.fromString("8bf3a1c0-0000-0000-0000-000000000001");

    @Test
    void ctaUrlFor_sendsActionableMailsToTheEditPageApprovedToTheDispatchAndTheRestToThePortalRoot() {
        assertThat(EmailOnboardingRequestListener.ctaUrlFor(Status.SentBack, BASE, REQUEST_ID))
                .isEqualTo(BASE + "/my-requests/apply?requestId=" + REQUEST_ID);
        assertThat(EmailOnboardingRequestListener.ctaUrlFor(Status.InProgress, BASE, REQUEST_ID))
                .isEqualTo(BASE + "/my-requests/apply?requestId=" + REQUEST_ID);
        assertThat(EmailOnboardingRequestListener.ctaUrlFor(Status.Approved, BASE, REQUEST_ID))
                .isEqualTo(BASE + "/home");
        assertThat(EmailOnboardingRequestListener.ctaUrlFor(Status.Declined, BASE + "/", REQUEST_ID))
                .isEqualTo(BASE + "/");
    }
}
