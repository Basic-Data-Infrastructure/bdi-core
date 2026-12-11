package org.bdinetwork.asr.attribute.exceptions;

import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when a lifecycle action does not apply to an attribute's current status.
 */
public class IllegalAttributeTransitionException extends ConflictProblemException {
    public IllegalAttributeTransitionException(AttributeWithEvidence.Status current, AttributeLifecycleAction action) {
        super("Attribute in status " + current + " cannot perform action " + action);
    }
}
