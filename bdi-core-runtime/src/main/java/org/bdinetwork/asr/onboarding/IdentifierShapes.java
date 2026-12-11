package org.bdinetwork.asr.onboarding;

/// The shapes of the business register numbers the intake-grade gate ([OnboardingIntake#validateRows]) checks.
///
/// @apiNote Declared in core so the gate can enforce them without depending on an association's country packages; the
///          country `*IdentifierRules` re-export these constants for their `@Pattern`s, so each shape still has
///          one source.
public final class IdentifierShapes {

    /// KvK number: exactly eight digits.
    public static final String KVK_NUMBER_PATTERN = "\\d{8}";

    /// German register type: one of the six registers a German EUID can name.
    public static final String REGISTER_TYPE_PATTERN = "HRA|HRB|GnR|PR|VR|GsR";

    /// German commercial register number: digits only.
    public static final String REGISTER_NUMBER_PATTERN = "\\d+";

    private IdentifierShapes() {
    }
}
