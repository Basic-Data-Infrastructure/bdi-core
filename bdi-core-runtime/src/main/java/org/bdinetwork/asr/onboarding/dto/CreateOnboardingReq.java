package org.bdinetwork.asr.onboarding.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.onboarding.AdminIntakeChecks;
import org.bdinetwork.asr.onboarding.CreateOnboardingReqBuilder;
import org.bdinetwork.asr.onboarding.IsoCountryCode;
import org.bdinetwork.asr.onboarding.WebsiteUrl;
import org.jspecify.annotations.Nullable;

import static org.bdinetwork.asr.error.ViolationMessages.ADDRESS_ADDITION_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.ADDRESS_CITY_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.ADDRESS_FIELD_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.ADDRESS_HOUSE_NUMBER_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.ADDRESS_POSTAL_CODE_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.ADDRESS_STREET_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.APPLICANT_NAME_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.APPLICANT_NAME_NOT_BLANK;
import static org.bdinetwork.asr.error.ViolationMessages.APPLICANT_NAME_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.HOUSE_NUMBER_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.IDENTIFIERS_NOT_EMPTY;
import static org.bdinetwork.asr.error.ViolationMessages.IDENTIFIER_NOT_NULL;
import static org.bdinetwork.asr.error.ViolationMessages.LEGAL_NAME_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.LEGAL_NAME_NOT_BLANK;
import static org.bdinetwork.asr.error.ViolationMessages.LEGAL_NAME_SIZE;
import static org.bdinetwork.asr.error.ViolationMessages.POSTAL_CODE_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.WEBSITE_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.WEBSITE_NO_WHITESPACE;
import static org.bdinetwork.asr.error.ViolationMessages.WEBSITE_SIZE;

/// Country-agnostic onboarding intake the core persists. Captures what is needed to route the request; the optional
/// address block may be omitted entirely.
///
/// @apiNote The applicant name is nullable for a self-service intake, which hands the core no name so that
///          [#applicantName] is derived from the email; the name is required only under the
///          [org.bdinetwork.asr.onboarding.AdminIntakeChecks] group, which the bulk-import and admin single-request gate
///          validates alongside `Default`.
///
///          Each business register identifier is a self-describing [IdentifierUri], so the scheme travels with the value
///          and per-country shape stays in the country intake DTOs that build this record.
///
///          Carries no applicant email or other identity of who is applying: the email travels alongside
///          this request, passed separately to [org.bdinetwork.asr.onboarding.OnboardingIntake#save]. A country intake
///          DTO validates and holds its own `applicantEmail`.
/// @param intakeCountry the country whose provider handled the intake, stamped server-side via [#withIntakeCountry] and
///                      never taken from the client; null before stamping
public record CreateOnboardingReq(

        @NotBlank(message = LEGAL_NAME_NOT_BLANK) @Size(max = LEGAL_NAME_MAX_LENGTH, message = LEGAL_NAME_SIZE) String legalName,

        @NotEmpty(message = IDENTIFIERS_NOT_EMPTY) List<@NotNull(message = IDENTIFIER_NOT_NULL) IdentifierUri> identifiers,

        @Nullable @NotBlank(message = APPLICANT_NAME_NOT_BLANK, groups = AdminIntakeChecks.class) @Size(max = APPLICANT_NAME_MAX_LENGTH, message = APPLICANT_NAME_SIZE) String applicantName,

        @Nullable @Size(max = ADDRESS_FIELD_MAX_LENGTH, message = ADDRESS_STREET_SIZE) String street,
        @Nullable @Size(max = HOUSE_NUMBER_MAX_LENGTH, message = ADDRESS_HOUSE_NUMBER_SIZE) String houseNumber,
        @Nullable @Size(max = HOUSE_NUMBER_MAX_LENGTH, message = ADDRESS_ADDITION_SIZE) String addition,
        @Nullable @Size(max = POSTAL_CODE_MAX_LENGTH, message = ADDRESS_POSTAL_CODE_SIZE) String postalCode,
        @Nullable @Size(max = ADDRESS_FIELD_MAX_LENGTH, message = ADDRESS_CITY_SIZE) String city,

        @Nullable @IsoCountryCode String countryCode,
        @Nullable String intakeCountry,
        @Nullable String locale,

        /// The representative's role/function at the organisation, optional (COMP-525).
        @Nullable String representativeRole,
        /// The representative's phone number, optional (COMP-525).
        @Nullable String representativePhone,

        /// The applicant's organisation website, optional: empty, an absolute http/https URL, or a scheme-less website
        /// stored completed with `https://`.
        @Nullable @Size(max=WEBSITE_MAX_LENGTH,message=WEBSITE_SIZE)@Pattern(regexp="\\S*",message=WEBSITE_NO_WHITESPACE)@WebsiteUrl String website,

        /// The applicant's first name when given separately (a bulk-import row), else null; [#applicantName] stays the
        /// joined display string. Carried to the account so a particle in the last name is never mis-split.
        @Nullable String applicantFirstName,
        /// The applicant's last name when given separately; see [#applicantFirstName].
        @Nullable String applicantLastName) {

    /// Starts a request from its three required components; every other component is unset (null) until its named
    /// setter runs.
    ///
    /// @apiNote The builder validates nothing and rejects nothing, not even a null or blank required component: Bean
    ///          Validation behind the intake seam is the one gate, so a bulk-import row with a blank legal name is
    ///          reported as a row-scoped violation.
    public static CreateOnboardingReqBuilder builder(
            String legalName,
            List<IdentifierUri> identifiers,
            @Nullable String applicantName) {
        return new CreateOnboardingReqBuilder(legalName, identifiers, applicantName);
    }

    /// Returns a copy stamped with the country whose provider handled the intake.
    ///
    /// @apiNote This record is immutable, so a country provider rebuilds the request rather than mutating it.
    public CreateOnboardingReq withIntakeCountry(String intakeCountry) {
        return new CreateOnboardingReq(legalName, identifiers, applicantName, street, houseNumber, addition,
                postalCode, city, countryCode, intakeCountry, locale, representativeRole, representativePhone,
                website, applicantFirstName, applicantLastName);
    }
}
