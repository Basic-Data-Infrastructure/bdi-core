package org.bdinetwork.asr.onboarding;

import java.util.List;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.jspecify.annotations.Nullable;

/// Assembles a [CreateOnboardingReq] one named component at a time, so no caller passes a positional null. Obtained
/// from [CreateOnboardingReq#builder]; it validates nothing.
public final class CreateOnboardingReqBuilder {

    private final String legalName;
    private final List<IdentifierUri> identifiers;
    private final @Nullable String applicantName;
    private @Nullable String street;
    private @Nullable String houseNumber;
    private @Nullable String addition;
    private @Nullable String postalCode;
    private @Nullable String city;
    private @Nullable String countryCode;
    private @Nullable String intakeCountry;
    private @Nullable String locale;
    private @Nullable String representativeRole;
    private @Nullable String representativePhone;
    private @Nullable String website;
    private @Nullable String applicantFirstName;
    private @Nullable String applicantLastName;

    public CreateOnboardingReqBuilder(
            String legalName,
            List<IdentifierUri> identifiers,
            @Nullable String applicantName) {
        this.legalName = legalName;
        this.identifiers = identifiers;
        this.applicantName = applicantName;
    }

    public CreateOnboardingReqBuilder street(@Nullable String street) {
        this.street = street;
        return this;
    }

    public CreateOnboardingReqBuilder houseNumber(@Nullable String houseNumber) {
        this.houseNumber = houseNumber;
        return this;
    }

    public CreateOnboardingReqBuilder addition(@Nullable String addition) {
        this.addition = addition;
        return this;
    }

    public CreateOnboardingReqBuilder postalCode(@Nullable String postalCode) {
        this.postalCode = postalCode;
        return this;
    }

    public CreateOnboardingReqBuilder city(@Nullable String city) {
        this.city = city;
        return this;
    }

    public CreateOnboardingReqBuilder countryCode(@Nullable String countryCode) {
        this.countryCode = countryCode;
        return this;
    }

    public CreateOnboardingReqBuilder intakeCountry(@Nullable String intakeCountry) {
        this.intakeCountry = intakeCountry;
        return this;
    }

    public CreateOnboardingReqBuilder locale(@Nullable String locale) {
        this.locale = locale;
        return this;
    }

    public CreateOnboardingReqBuilder representativeRole(@Nullable String representativeRole) {
        this.representativeRole = representativeRole;
        return this;
    }

    public CreateOnboardingReqBuilder representativePhone(@Nullable String representativePhone) {
        this.representativePhone = representativePhone;
        return this;
    }

    public CreateOnboardingReqBuilder website(@Nullable String website) {
        this.website = website;
        return this;
    }

    public CreateOnboardingReqBuilder applicantFirstName(@Nullable String applicantFirstName) {
        this.applicantFirstName = applicantFirstName;
        return this;
    }

    public CreateOnboardingReqBuilder applicantLastName(@Nullable String applicantLastName) {
        this.applicantLastName = applicantLastName;
        return this;
    }

    public CreateOnboardingReq build() {
        return new CreateOnboardingReq(legalName, identifiers, applicantName, street, houseNumber, addition,
                postalCode, city, countryCode, intakeCountry, locale, representativeRole, representativePhone,
                website, applicantFirstName, applicantLastName);
    }
}
