package org.bdinetwork.asr.attribute.exceptions;

import org.bdinetwork.asr.attribute.EvidenceLifecycleAction;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when a lifecycle action does not apply to an evidence record's current status.
 */
public class IllegalEvidenceTransitionException extends ConflictProblemException {

    public IllegalEvidenceTransitionException(Evidence.Status from, EvidenceLifecycleAction action) {
        super("Illegal evidence transition: " + from + " -> " + action);
    }

    @Override
    public String getTitle() {
        return "Illegal evidence transition";
    }
}
