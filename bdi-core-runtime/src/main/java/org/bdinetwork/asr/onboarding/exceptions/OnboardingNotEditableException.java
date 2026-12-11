package org.bdinetwork.asr.onboarding.exceptions;

import java.net.URI;

import org.bdinetwork.asr.error.ConflictProblemException;
import org.bdinetwork.asr.error.Failures;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;

/**
 * Thrown when an edit of a request is refused, for one of three reasons: its state forbids edits; the state allows them
 * but the request still awaits the account holder's confirmation; or the edit changes the business register
 * identifiers, which may only change while Created or InProgress. The detail names whichever reason applies.
 */
public class OnboardingNotEditableException extends ConflictProblemException {

    public OnboardingNotEditableException(Status status) {
        super("An onboarding request may only be edited while Created, InProgress or SentBack, not while "
                + status);
    }

    private OnboardingNotEditableException(String detail) {
        super(detail);
    }

    /// The request sits in an editable status but is waiting for the account holder's confirmation, so the status
    /// message would contradict itself.
    public static OnboardingNotEditableException awaitingHolderConfirmation() {
        return new OnboardingNotEditableException(
                "An onboarding request cannot be edited while it awaits confirmation by the account holder");
    }

    /// An identifier change was attempted outside the narrower window in which identifiers may change; names that
    /// window instead of the wider one that governs the other fields.
    public static OnboardingNotEditableException identifiersFrozen(Status status) {
        return new OnboardingNotEditableException(
                "Identifiers may only be edited while Created or InProgress, not while " + status);
    }

    @Override
    public URI getType() {
        return Failures.urn("not-editable");
    }

    @Override
    public String getTitle() {
        return "Request not editable";
    }
}
