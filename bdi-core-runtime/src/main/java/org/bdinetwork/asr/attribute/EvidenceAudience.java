package org.bdinetwork.asr.attribute;

/// Who an evidence view is built for, which decides whom it names.
public enum EvidenceAudience {

    /// An association administrator, or the register itself: every detail, everyone named.
    Admin,

    /// The applicant of an onboarding request reading their own request: sees the source and the time, and that an
    /// association admin recorded or judged something, but never who. Their own side's users, such as who signed the
    /// Terms and Conditions, stay named. See [EvidenceDetailsSPI#associationAdminDetails()].
    Requestor,

    /// A member of a participant reading its own organisation profile: sees the source and the time, but no person and
    /// no account identifier at all — neither the association admin nor any user of the participant. See
    /// [EvidenceDetailsSPI#accountHolderDetails()].
    ProfileReader;

    /// Returns whether a view for this audience names who recorded the evidence and the association admin who
    /// judged it.
    public boolean namesAssociationAdmins() {
        return this == Admin;
    }

    /// Returns whether a view for this audience names the participant's or applicant's own users, such as who signed.
    public boolean namesAccountHolders() {
        return this != ProfileReader;
    }
}
