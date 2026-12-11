package org.bdinetwork.asr.backgroundtask;

/// What a Background Task does. The frontend picks the message set for a task's outcome key by its kind.
public enum TaskKind {

    /// The commit of a validated spreadsheet bulk import: one onboarding request and applicant account per data row.
    BULK_IMPORT
}
