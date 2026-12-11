package org.bdinetwork.asr.onboarding.internal.keycloak;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ServiceUnavailableException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.common.AccountDetails;
import org.bdinetwork.asr.common.AccountLookupFailedException;
import org.bdinetwork.asr.common.Failures;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.ApplicantNameGuess;
import org.bdinetwork.asr.onboarding.ProvisionedAccount;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import io.quarkus.arc.properties.IfBuildProperty;

/// An [ApplicantAccountProvisioner] backed by the Quarkus Keycloak admin-client, reusing or creating the applicant's
/// account at intake. Keycloak and JAX-RS admin types appear here; the rest of the codebase depends on the port.
///
/// @implNote Active when `quarkus.keycloak.admin-client.enabled=true`, which the `%dev` and integration-test profiles
///           set against the dev-services Keycloak. A build without that property gets the fail-fast default
///           provisioner instead.
@ApplicationScoped
@IfBuildProperty(name = "quarkus.keycloak.admin-client.enabled", stringValue = "true")
public class KeycloakApplicantAccountProvisioner implements ApplicantAccountProvisioner {

    private static final Logger log = Logger.getLogger(KeycloakApplicantAccountProvisioner.class);

    /// User attribute Keycloak itself reads to pick the language of the mails it sends, such as the access code.
    static final String LOCALE = "locale";

    /// Prefix of the username generated for a realm that keeps usernames separate from emails.
    static final String GENERATED_USERNAME_PREFIX = "applicant-";

    private final Keycloak keycloak;
    private final String realm;

    public KeycloakApplicantAccountProvisioner(
            Keycloak keycloak,
            @org.eclipse.microprofile.config.inject.ConfigProperty(name = "asr.onboarding.keycloak.realm", defaultValue = "asr-participant") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    /// Reuses the account whose email matches exactly, otherwise creates one, under a system-generated
    /// `applicant-<uuid>` username only when the realm keeps usernames separate from emails; a realm with
    /// `registrationEmailAsUsername` stores the email as the username. Both paths leave the account holding the
    /// [Roles#REQUESTOR] realm role. Only a created account is named, from `applicantName`, or from `firstName` and
    /// `lastName` verbatim when both are given; a reused account keeps the name it has.
    ///
    /// @apiNote A reused account is reported `created=true` when it holds no password credential and no
    ///          identity-provider link, so the caller re-invites an account that was never claimed. Keycloak's
    ///          role-mapping add is idempotent, so the unconditional grant also repairs an account that lacks the role.
    /// @return the account; its `sub` is the durable link between request and account
    @Override
    public ProvisionedAccount ensureAccount(
            String email,
            @Nullable String locale,
            @Nullable String applicantName,
            @Nullable String firstName,
            @Nullable String lastName) {
        var users = users();
        var existing = users.searchByEmail(email, true);
        if (!existing.isEmpty()) {
            var sub = UUID.fromString(existing.getFirst().getId());
            grantRequestor(sub);
            var claimed = hasPasswordCredential(sub) || hasLinkedIdp(sub);
            // A claimed account's locale is its owner's choice, not the filer's to change.
            if (!claimed) {
                updateLocale(sub, locale);
            }
            return new ProvisionedAccount(sub, !claimed, false);
        }
        var sub = create(users, email, locale, applicantName, firstName, lastName);
        grantRequestor(sub);
        return new ProvisionedAccount(sub, true, true);
    }

    /// Writes `locale` onto a reused, unclaimed account in one read-modify-write round trip, leaving the stored one
    /// when `locale` is null or already stored. A failure is logged and swallowed: the locale only steers which language
    /// a mail is in, so it may not fail intake.
    private void updateLocale(UUID sub, @Nullable String locale) {
        if (locale == null) {
            return;
        }
        try {
            var resource = users().get(sub.toString());
            var user = resource.toRepresentation();
            if (locale.equals(user.firstAttribute(LOCALE))) {
                return;
            }
            var attributes = user.getAttributes() == null ? new LinkedHashMap<String, List<String>>()
                    : new LinkedHashMap<>(user.getAttributes());
            attributes.put(LOCALE, List.of(locale));
            user.setAttributes(attributes);
            resource.update(user);
        } catch (RuntimeException e) {
            log.warnf("Failed to update the locale for user %s: %s", sub, Failures.reasonOf(e));
        }
    }

    /// Returns the account's locale, empty when the attribute is unset, blank, or unreadable.
    @Override
    public Optional<Locale> getLocale(UUID sub) {
        try {
            var user = users().get(sub.toString()).toRepresentation();
            var locale = user.firstAttribute(LOCALE);
            if (locale == null || locale.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(Locale.forLanguageTag(locale));
        } catch (RuntimeException e) {
            log.warnf("Failed to fetch locale for user %s: %s", sub, Failures.reasonOf(e));
            return Optional.empty();
        }
    }

    /// Returns the locale of the account matching `email` exactly, empty when there is none, it has no locale, or the
    /// backend fails. Read-only: it never creates or changes an account.
    @Override
    public Optional<Locale> localeForEmail(String email) {
        try {
            var existing = users().searchByEmail(email, true);
            if (existing.isEmpty()) {
                return Optional.empty();
            }
            var locale = existing.getFirst().firstAttribute(LOCALE);
            if (locale == null || locale.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(Locale.forLanguageTag(locale));
        } catch (RuntimeException e) {
            log.warnf("Failed to look up the locale by email: %s", Failures.reasonOf(e));
            return Optional.empty();
        }
    }

    /// Reads the account's name, e-mail and locale as Keycloak holds them now. Read-only.
    ///
    /// @return empty when the account is gone
    /// @throws AccountLookupFailedException when Keycloak cannot be read; the caller decides how to log it
    /// @implNote The REST client reports a missing user as a plain `WebApplicationException` carrying 404, not as
    ///           `NotFoundException`, so the status is read rather than the type.
    @Override
    public Optional<AccountDetails> accountDetails(UUID sub) {
        try {
            var user = users().get(sub.toString()).toRepresentation();
            var locale = user.firstAttribute(LOCALE);
            return Optional.of(new AccountDetails(fullNameOf(user), user.getEmail(),
                    locale == null || locale.isBlank() ? null : Locale.forLanguageTag(locale)));
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                return Optional.empty();
            }
            throw new AccountLookupFailedException(sub, e);
        } catch (RuntimeException e) {
            throw new AccountLookupFailedException(sub, e);
        }
    }

    private static @Nullable String fullNameOf(UserRepresentation user) {
        var name = Stream.of(user.getFirstName(), user.getLastName()).filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining(" "));
        return name.isEmpty() ? null : name;
    }

    /// Returns whether the account holds a password credential. The applicant sets the password when claiming the
    /// account, so an unclaimed account reads as password-less — the signal [#ensureAccount] re-invites on.
    private boolean hasPasswordCredential(UUID sub) {
        return users().get(sub.toString()).credentials().stream()
                .anyMatch(credential -> CredentialRepresentation.PASSWORD.equals(credential.getType()));
    }

    /// Returns whether the account is linked to an identity provider (e.g. eHerkenning). A brokered holder signs in
    /// through that provider and may never set a password, yet the account is theirs — so it counts as claimed.
    private boolean hasLinkedIdp(UUID sub) {
        return !users().get(sub.toString()).getFederatedIdentity().isEmpty();
    }

    /// Grants the [Roles#REQUESTOR] realm role to the account as a realm-level mapping, so the issued token carries the
    /// role `@RolesAllowed` gates on. Reading the role representation needs the admin client's `view-realm` client role.
    ///
    /// @implNote A missing role or privilege surfaces as the admin-client `WebApplicationException`, failing intake
    ///           rather than provisioning an account that cannot act on its own request.
    private void grantRequestor(UUID sub) {
        RoleRepresentation requestor = keycloak.realm(realm).roles().get(Roles.REQUESTOR).toRepresentation();
        users().get(sub.toString()).roles().realmLevel().add(List.of(requestor));
    }

    /// Reads the realm representation as a cheap authenticated round-trip against the admin API.
    ///
    /// @apiNote A bulk import calls this before opening its transaction, so an outage surfaces once, before anything is
    ///          persisted, instead of per row.
    /// @throws ServiceUnavailableException when Keycloak cannot be reached
    @Override
    public void assertLive() {
        try {
            keycloak.realm(realm).toRepresentation();
        } catch (RuntimeException unreachable) {
            throw new ServiceUnavailableException(
                    "Keycloak is not reachable for account provisioning: " + Failures.reasonOf(unreachable));
        }
    }

    /// Deletes the account, compensating a mid-batch provisioning failure. A non-2xx response or transport error leaves
    /// an orphan, logged at WARN with its email and sub and otherwise swallowed.
    ///
    /// @apiNote Swallowing keeps the batch failure that triggered the compensation visible; the orphan heals through
    ///          [#ensureAccount]'s password-less reuse path. The email is read before the delete so an operator can find
    ///          the orphan even when the delete fails.
    @Override
    public void deleteAccount(UUID sub) {
        var email = emailOf(sub);
        try (Response response = users().delete(sub.toString())) {
            if (response.getStatusInfo().getFamily() != Response.Status.Family.SUCCESSFUL) {
                warnUndeletableOrphan(sub, email, "Keycloak returned HTTP " + response.getStatus());
            }
        } catch (RuntimeException transportFailure) {
            warnUndeletableOrphan(sub, email, Failures.reasonOf(transportFailure));
        }
    }

    /// Returns the account's email for the orphan WARN, or null when the lookup fails, so logging does not throw.
    private @Nullable String emailOf(UUID sub) {
        try {
            return users().get(sub.toString()).toRepresentation().getEmail();
        } catch (RuntimeException lookupFailed) {
            return null;
        }
    }

    private static void warnUndeletableOrphan(UUID sub, @Nullable String email, String cause) {
        log.warnf("Could not compensate applicant account after a failed bulk import: email=%s sub=%s (%s). "
                + "Mitigation: the orphan is self-healed on next reuse (invitation re-sent) or can be removed by an "
                + "admin.", email == null ? "<unknown>" : email, sub, cause);
    }

    private UUID create(
            UsersResource users,
            String email,
            @Nullable String locale,
            @Nullable String applicantName,
            @Nullable String firstName,
            @Nullable String lastName) {
        var user = new UserRepresentation();
        user.setUsername(usernameFor(realmUsesEmailAsUsername()));
        user.setEmail(email);
        user.setEnabled(true);
        // The applicant proves the address by claiming the account with the emailed access code.
        user.setEmailVerified(false);

        // The administrator-entered name when there is one, else a friendlier placeholder than the raw email address.
        // Separately entered names win verbatim: splitting a joined display string would only guess back what was given.
        var guess = ApplicantNameGuess.fromSeparateNames(firstName, lastName, applicantName, email);
        guess.firstName().ifPresent(user::setFirstName);
        guess.lastName().ifPresent(user::setLastName);

        if (locale != null) {
            user.setAttributes(Map.of(LOCALE, List.of(locale)));
        }

        try (Response response = users.create(user)) {
            if (response.getStatus() != Response.Status.CREATED.getStatusCode()) {
                throw new IllegalStateException(
                        "Keycloak rejected applicant account creation: HTTP " + response.getStatus());
            }
            return UUID.fromString(extractCreatedId(response));
        }
    }

    /// Returns the username to create an account under: none for a realm that stores the email as the username, else a
    /// generated `applicant-<uuid>` that stays internal and stable while the email is a mutable login alias.
    static @Nullable String usernameFor(boolean realmUsesEmailAsUsername) {
        return realmUsesEmailAsUsername ? null : GENERATED_USERNAME_PREFIX + UUID.randomUUID();
    }

    /// Returns whether the realm stores the email as the username. Read from the realm on every account creation, so
    /// the answer cannot disagree with the realm; Keycloak discards a username supplied for such a realm.
    private boolean realmUsesEmailAsUsername() {
        return Boolean.TRUE.equals(keycloak.realm(realm).toRepresentation().isRegistrationEmailAsUsername());
    }

    /// Returns the created user's id, parsed from the `Location` header (`.../users/{id}`).
    private static String extractCreatedId(Response response) {
        var location = response.getLocation();
        if (location == null) {
            throw new IllegalStateException("Keycloak create returned no Location header");
        }
        var path = location.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private UsersResource users() {
        return keycloak.realm(realm).users();
    }
}
