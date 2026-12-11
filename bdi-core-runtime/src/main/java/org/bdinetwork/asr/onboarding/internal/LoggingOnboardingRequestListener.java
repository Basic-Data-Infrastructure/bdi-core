package org.bdinetwork.asr.onboarding.internal;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;

import org.jboss.logging.Logger;

/// An observer that logs each onboarding-request status change at INFO once the transaction has committed.
@ApplicationScoped
public class LoggingOnboardingRequestListener {

    private static final Logger LOG = Logger.getLogger(LoggingOnboardingRequestListener.class);

    public void onStatusChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OnboardingStatusChangedEvent event) {
        var request = event.request();
        var from = event.from();
        var to = event.to();
        var actor = event.actor();
        var note = event.note();

        String actorSub = (actor != null) ? actor.sub().toString() : "system/intake";
        String notePart = (note != null && !note.isBlank()) ? String.format(" [Note: %s]", note) : "";

        LOG.infof("Onboarding request %s changed status from %s to %s by %s%s", request.id,
                (from != null ? from : "None"), to, actorSub, notePart);
    }
}
