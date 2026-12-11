package org.bdinetwork.asr.onboarding.exceptions;

import java.net.URI;

import org.bdinetwork.asr.error.ConflictProblemException;
import org.bdinetwork.asr.error.Failures;

/// Thrown when a send-back would hand the applicant a request they cannot fix: one of its identifiers is rejected, and
/// per TDR-CORE-0071 an identifier cannot be edited after submission. Decline is the path for such a request.
public class SendBackBlockedException extends ConflictProblemException {

    public SendBackBlockedException(String message) {
        super(message);
    }

    @Override
    public URI getType() {
        return Failures.urn("send-back-blocked");
    }

    @Override
    public String getTitle() {
        return "Send back blocked";
    }
}
