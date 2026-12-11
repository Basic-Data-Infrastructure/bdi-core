package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when an onboarding-request marker verb ({@code flag}/{@code unflag}) is called on a request that already sits
 * in the state the verb would produce.
 */
public class MarkerAlreadyAppliedException extends ConflictProblemException {
    public MarkerAlreadyAppliedException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Marker already applied";
    }
}
