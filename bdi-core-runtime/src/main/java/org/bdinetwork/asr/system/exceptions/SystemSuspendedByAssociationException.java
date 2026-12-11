package org.bdinetwork.asr.system.exceptions;

import java.util.UUID;

import org.bdinetwork.asr.error.ProblemException;

/// Thrown when a member asks to lift a suspension the association imposed on a System directly; only an association
/// admin may lift it (TDR-CORE-0040).
public class SystemSuspendedByAssociationException extends ProblemException {

    public SystemSuspendedByAssociationException(UUID systemId) {
        super("System %s was suspended by the association; only an association admin can lift the suspension"
                .formatted(systemId));
    }

    @Override
    public String getTitle() {
        return "System suspended by association";
    }

    @Override
    public int getStatus() {
        return 403;
    }
}
