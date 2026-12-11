package org.bdinetwork.asr.system.exceptions;

import java.util.UUID;

import org.bdinetwork.asr.error.ConflictProblemException;

/// Thrown when a change is asked of an archived System; archive is terminal, so no edit applies to it.
public class SystemArchivedException extends ConflictProblemException {

    public SystemArchivedException(UUID systemId) {
        super("System %s is archived and cannot be changed".formatted(systemId));
    }

    @Override
    public String getTitle() {
        return "System archived";
    }
}
