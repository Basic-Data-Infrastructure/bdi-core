package org.bdinetwork.asr.error;

/// The project's own Bean Validation message templates, one constant per constraint a request DTO declares.
///
/// A constraint's `message` is both the i18n key and the rendered prose: [ViolationError#from] strips the braces and
/// publishes what is left as [ViolationError#key], the identifier a client keys its translations off independent of
/// server locale. Declaring the templates here rather than inline keeps that key set discoverable and typo-proof, and
/// keeps it in a namespace we own — Jakarta's built-in defaults (`jakarta.validation.constraints.NotBlank.message`)
/// would tie the published contract to the validation API's own naming.
///
/// Each key needs a matching entry in `ValidationMessages.properties`; without one Hibernate Validator leaves the
/// template unresolved and the literal `{onboarding.validation....}` reaches the client as its message.
public final class ViolationMessages {

    /// The `legalName` length cap every onboarding create/edit DTO's `@Size(max = ...)` enforces, defined once so the
    /// eight annotations that repeat it (and the frontend's mirrored `LEGAL_NAME_MAX_LENGTH`) share one source.
    public static final int LEGAL_NAME_MAX_LENGTH = 127;

    public static final String LEGAL_NAME_NOT_BLANK = "{onboarding.validation.legalName.notBlank}";
    public static final String LEGAL_NAME_SIZE = "{onboarding.validation.legalName.size}";
    public static final int APPLICANT_NAME_MAX_LENGTH = 127;
    public static final String APPLICANT_NAME_SIZE = "{onboarding.validation.applicantName.size}";

    public static final String IDENTIFIERS_NOT_EMPTY = "{onboarding.validation.identifiers.notEmpty}";
    public static final String IDENTIFIER_NOT_NULL = "{onboarding.validation.identifiers.notNull}";

    public static final String APPLICANT_NAME_NOT_BLANK = "{onboarding.validation.applicantName.notBlank}";
    public static final int ADDRESS_FIELD_MAX_LENGTH = 127;
    public static final int HOUSE_NUMBER_MAX_LENGTH = 16;
    public static final int POSTAL_CODE_MAX_LENGTH = 16;
    public static final String ADDRESS_STREET_SIZE = "{onboarding.validation.address.street.size}";
    public static final String ADDRESS_HOUSE_NUMBER_SIZE = "{onboarding.validation.address.houseNumber.size}";
    public static final String ADDRESS_ADDITION_SIZE = "{onboarding.validation.address.addition.size}";
    public static final String ADDRESS_POSTAL_CODE_SIZE = "{onboarding.validation.address.postalCode.size}";
    public static final String ADDRESS_CITY_SIZE = "{onboarding.validation.address.city.size}";
    public static final String ADDRESS_POSTAL_CODE_PATTERN = "{onboarding.validation.address.postalCode.pattern}";

    public static final String APPLICANT_EMAIL_NOT_BLANK = "{onboarding.validation.applicantEmail.notBlank}";
    public static final String APPLICANT_EMAIL_MALFORMED = "{onboarding.validation.applicantEmail.email}";
    public static final String APPLICANT_EMAIL_DOMAIN = "{onboarding.validation.applicantEmail.domain}";

    public static final String COUNTRY_CODE_NOT_ISO = "{onboarding.validation.isoCountryCode}";

    public static final String KVK_NUMBER_NOT_NULL = "{onboarding.validation.kvkNumber.notNull}";
    public static final String KVK_NUMBER_SHAPE = "{onboarding.validation.kvkNumber.pattern}";

    public static final String ENTERPRISE_NUMBER_NOT_NULL = "{onboarding.validation.enterpriseNumber.notNull}";
    public static final String ENTERPRISE_NUMBER_SHAPE = "{onboarding.validation.enterpriseNumber.pattern}";
    public static final String ENTERPRISE_NUMBER_CHECKSUM = "{onboarding.validation.enterpriseNumber.checksum}";

    public static final String REGISTER_COURT_NOT_BLANK = "{onboarding.validation.registerCourt.notBlank}";
    public static final String REGISTER_COURT_UNRESOLVABLE = "{onboarding.validation.resolvableRegisterCourt}";

    public static final String REGISTER_TYPE_NOT_NULL = "{onboarding.validation.registerType.notNull}";
    public static final String REGISTER_TYPE_SHAPE = "{onboarding.validation.registerType.pattern}";

    public static final String REGISTER_NUMBER_NOT_NULL = "{onboarding.validation.registerNumber.notNull}";
    public static final String REGISTER_NUMBER_SHAPE = "{onboarding.validation.registerNumber.pattern}";

    public static final String REGISTER_IDENTIFIER_INCOMPLETE = "{onboarding.validation.registerIdentifier.incomplete}";

    public static final String REJECTION_NOTE_NOT_BLANK = "{onboarding.validation.note.notBlank}";

    public static final String FLAG_REASON_NOT_BLANK = "{onboarding.validation.flagReason.notBlank}";

    public static final String NOTE_TEXT_NOT_BLANK = "{onboarding.validation.noteText.notBlank}";

    public static final String OVERRIDE_REASON_NOT_BLANK = "{onboarding.validation.overrideReason.notBlank}";

    public static final String JUDGEMENT_RATIONALE_NOT_BLANK = "{onboarding.validation.judgementRationale.notBlank}";
    public static final String JUDGEMENT_VERDICT_NOT_NULL = "{onboarding.validation.judgementVerdict.notNull}";

    public static final String SUSPEND_REASON_NOT_BLANK = "{participant.validation.suspendReason.notBlank}";

    public static final String REACTIVATE_REASON_NOT_BLANK = "{participant.validation.reactivateReason.notBlank}";
    public static final String REACTIVATE_MOTIVATION_NOT_BLANK = "{participant.validation.reactivateMotivation.notBlank}";

    public static final String SYSTEM_REASON_NOT_BLANK = "{system.validation.reason.notBlank}";

    public static final String SYSTEM_NAME_NOT_BLANK = "{system.validation.name.notBlank}";

    /// The `note` length cap the create/update DTOs' `@Size(max = ...)` enforces (COMP-986), defined once so both
    /// annotations share one source.
    public static final int SYSTEM_NOTE_MAX_LENGTH = 500;
    public static final String SYSTEM_NOTE_SIZE = "{system.validation.note.size}";

    public static final String PARTICIPANT_ID_NOT_NULL = "{system.validation.participantId.notNull}";

    public static final String EHERKENNING_TOKEN_NOT_BLANK = "{eherkenning.validation.token.notBlank}";

    /// The `website` length cap every onboarding create/edit DTO's `@Size(max = ...)` enforces (COMP-988), defined once
    /// so the eight annotations that repeat it share one source.
    public static final int WEBSITE_MAX_LENGTH = 255;
    public static final String WEBSITE_SIZE = "{onboarding.validation.website.size}";
    public static final String WEBSITE_NO_WHITESPACE = "{onboarding.validation.website.noWhitespace}";
    public static final String WEBSITE_URL = "{onboarding.validation.website.url}";

    /// A locale outside the set the portals offer ([org.bdinetwork.asr.common.SupportedLocales]).
    public static final String LOCALE_SUPPORTED = "{common.validation.locale.supported}";

    private ViolationMessages() {
    }
}
