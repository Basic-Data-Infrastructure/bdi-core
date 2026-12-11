package org.bdinetwork.asr.onboarding;

import java.util.Locale;

/**
 * The types of reminders an admin can send to an applicant (COMP-649).
 */
public enum OnboardingReminderType {

    /** The "activate your account" reminder sent when an applicant has not yet claimed their account. */
    ACTIVATE_ACCOUNT;

    /** The kebab-case representation used in the audit payload and activity kind. */
    public String kebab() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
