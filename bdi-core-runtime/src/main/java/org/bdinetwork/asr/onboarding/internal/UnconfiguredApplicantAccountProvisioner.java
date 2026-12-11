package org.bdinetwork.asr.onboarding.internal;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.AccountDetails;
import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.ProvisionedAccount;

import io.quarkus.arc.DefaultBean;

/// A fallback [ApplicantAccountProvisioner] that lets the application boot without a live Keycloak adapter. As a
/// [DefaultBean] it yields to any other implementation, including the Keycloak Admin API adapter and the test fake.
///
/// @implNote Every call fails fast instead of fabricating an account. A real applicant identity has to come from
///           Keycloak, and returning a made-up `sub` would leave requests nobody can log in to, so intake errors loudly
///           until the live adapter is wired in.
@DefaultBean
@ApplicationScoped
public class UnconfiguredApplicantAccountProvisioner implements ApplicantAccountProvisioner {

    private static final String NOT_CONFIGURED = "Applicant account provisioning is not configured: no Keycloak "
            + "ApplicantAccountProvisioner adapter is wired in (TDR-CORE-0110 Phase 1)";

    @Override
    public ProvisionedAccount ensureAccount(
            String email,
            @org.jspecify.annotations.Nullable String locale,
            @org.jspecify.annotations.Nullable String applicantName,
            @org.jspecify.annotations.Nullable String firstName,
            @org.jspecify.annotations.Nullable String lastName) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }

    @Override
    public Optional<Locale> getLocale(UUID sub) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }

    /// Empty rather than a failure: a mail must still go out, in the country or English fallback, without an
    /// account backend.
    @Override
    public Optional<Locale> localeForEmail(String email) {
        return Optional.empty();
    }

    /// Empty rather than a failure, for the same reason as [#localeForEmail]: a profile must still render, and an
    /// unresolved contact reads as one with no name or e-mail.
    @Override
    public Optional<AccountDetails> accountDetails(UUID sub) {
        return Optional.empty();
    }

    @Override
    public void assertLive() {
        throw new IllegalStateException(NOT_CONFIGURED);
    }

    @Override
    public void deleteAccount(UUID sub) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }
}
