package org.bdinetwork.asr.onboarding;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ServiceUnavailableException;

import org.bdinetwork.asr.common.AccountDetails;
import org.bdinetwork.asr.common.AccountLookupFailedException;
import org.jspecify.annotations.Nullable;

import io.quarkus.test.Mock;

/// In-memory [ApplicantAccountProvisioner] for tests — no live Keycloak. As an `@Mock` it is an auto-selected CDI
/// alternative during `@QuarkusTest`, standing in for the (separately delivered) live Keycloak adapter.
///
/// It exercises every branch the core must handle:
/// - **create**: a never-before-seen email mints a fresh random `sub` (`created=true`) with no password, and is
///   remembered, so a later call with the same email reuses it;
/// - **reuse (claimed)**: a remembered email that holds a password returns its stable `sub` (`created=false`);
/// - **reuse (unclaimed)**: a remembered email with **no** password returns `created=true` (ADR-00025), so the caller
///   re-invites it — matching the live adapter's credentials-aware reuse path;
/// - **throw**: the sentinel [#FAILING_EMAIL] makes [#ensureAccount] throw, so the core's provisioning-failure
///   compensation + rollback can be proven.
///
/// [#deleteAccount] records its subs so the bulk saga's compensation can be asserted, and [#assertLive] can be flipped
/// to fail so the pre-transaction liveness probe (503) can be driven.
@Mock
@ApplicationScoped
public class FakeApplicantAccountProvisioner implements ApplicantAccountProvisioner {

    /// Sentinel email whose provisioning always fails, to drive the compensation-and-rollback path.
    public static final String FAILING_EMAIL = "provisioning-fails@example.test";

    /// One in-memory account: its stable `sub` and whether its owner has set a password yet.
    private static final class Account {
        private final UUID sub;
        private boolean hasPassword;
        private @Nullable Locale locale;
        private @Nullable String fullName;

        private Account(UUID sub, boolean hasPassword, @Nullable Locale locale) {
            this.sub = sub;
            this.hasPassword = hasPassword;
            this.locale = locale;
        }
    }

    private final Map<String, Account> accountsByEmail = new HashMap<>();
    private final Map<String, @Nullable String> applicantNamesByEmail = new HashMap<>();
    private final Map<String, @Nullable String> firstNamesByEmail = new HashMap<>();
    private final Map<String, @Nullable String> lastNamesByEmail = new HashMap<>();
    private final List<UUID> deletedSubs = new ArrayList<>();
    private boolean live = true;
    private Duration provisioningDelay = Duration.ZERO;
    private boolean lookupOutage;
    private int createOrInviteCalls;

    @Override
    public synchronized ProvisionedAccount ensureAccount(
            String email,
            @Nullable String locale,
            @Nullable String applicantName,
            @Nullable String firstName,
            @Nullable String lastName) {
        createOrInviteCalls++;
        sleepFor(provisioningDelay);
        if (FAILING_EMAIL.equals(email)) {
            throw new IllegalStateException("Simulated Keycloak provisioning failure for " + email);
        }
        applicantNamesByEmail.put(email, applicantName);
        firstNamesByEmail.put(email, firstName);
        lastNamesByEmail.put(email, lastName);
        var existing = accountsByEmail.get(email);
        if (existing != null) {
            if (locale != null && !existing.hasPassword) {
                existing.locale = Locale.forLanguageTag(locale);
            }
            // A password-less (unclaimed) reused account reads as created so the caller re-invites it (ADR-00025).
            return new ProvisionedAccount(existing.sub, !existing.hasPassword, false);
        }
        var account = new Account(UUID.randomUUID(), false, locale != null ? Locale.forLanguageTag(locale) : null);
        account.fullName = firstName != null && lastName != null ? firstName + " " + lastName : applicantName;
        accountsByEmail.put(email, account);
        return new ProvisionedAccount(account.sub, true, true);
    }

    @Override
    public synchronized Optional<Locale> getLocale(UUID sub) {
        if (lookupOutage) {
            return Optional.empty();
        }
        return accountsByEmail.values().stream().filter(account -> account.sub.equals(sub)).findFirst()
                .map(account -> account.locale);
    }

    @Override
    public synchronized Optional<Locale> localeForEmail(String email) {
        if (lookupOutage) {
            return Optional.empty();
        }
        return Optional.ofNullable(accountsByEmail.get(email)).map(account -> account.locale);
    }

    @Override
    public synchronized Optional<AccountDetails> accountDetails(UUID sub) {
        if (lookupOutage) {
            throw new AccountLookupFailedException(sub, new ServiceUnavailableException("Simulated Keycloak outage"));
        }
        return accountsByEmail.entrySet().stream().filter(entry -> entry.getValue().sub.equals(sub)).findFirst()
                .map(entry -> new AccountDetails(entry.getValue().fullName, entry.getKey(), entry.getValue().locale));
    }

    /// Pre-seeds a **claimed** account for `email` carrying `fullName`, the shape an account-backed contact reads.
    public synchronized UUID seedNamedAccount(String email, @Nullable String fullName) {
        var account = new Account(UUID.randomUUID(), true, null);
        account.fullName = fullName;
        accountsByEmail.put(email, account);
        return account.sub;
    }

    /// Renames the account `sub`, as its owner would in Keycloak; nothing in the register is told.
    public synchronized void renameAccount(UUID sub, @Nullable String fullName) {
        accountsByEmail.values().stream().filter(account -> account.sub.equals(sub)).findFirst()
                .orElseThrow().fullName = fullName;
    }

    /// Changes the e-mail of the account `sub`, as its owner would in Keycloak; nothing in the register is told.
    public synchronized void changeEmail(UUID sub, String newEmail) {
        var entry = accountsByEmail.entrySet().stream().filter(candidate -> candidate.getValue().sub.equals(sub))
                .findFirst().orElseThrow();
        accountsByEmail.remove(entry.getKey());
        accountsByEmail.put(newEmail, entry.getValue());
    }

    /// How many times [#ensureAccount] ran: a read-only locale lookup must leave it untouched.
    public synchronized int createOrInviteCalls() {
        return createOrInviteCalls;
    }

    /// Makes [#getLocale], [#localeForEmail] and [#accountDetails] behave as an unreachable backend does: the locale
    /// lookups return empty, the account read throws [AccountLookupFailedException].
    public synchronized void setLookupOutage(boolean outage) {
        this.lookupOutage = outage;
    }

    @Override
    public synchronized void assertLive() {
        if (!live) {
            throw new ServiceUnavailableException("Simulated Keycloak outage");
        }
    }

    @Override
    public synchronized void deleteAccount(UUID sub) {
        deletedSubs.add(sub);
        accountsByEmail.values().removeIf(account -> account.sub.equals(sub));
    }

    /// The applicant name the last [#ensureAccount] for `email` carried (null when none was handed over) — lets a test
    /// assert what the core passes to the account backend.
    public synchronized @Nullable String applicantNameFor(String email) {
        return applicantNamesByEmail.get(email);
    }

    /// The separate first name the last [#ensureAccount] for `email` carried, or null when none was handed over.
    public synchronized @Nullable String firstNameFor(String email) {
        return firstNamesByEmail.get(email);
    }

    /// The separate last name the last [#ensureAccount] for `email` carried, or null when none was handed over.
    public synchronized @Nullable String lastNameFor(String email) {
        return lastNamesByEmail.get(email);
    }

    /// The subs [#deleteAccount] was called with, in call order — the bulk saga's compensation trail.
    public synchronized List<UUID> deletedSubs() {
        return List.copyOf(deletedSubs);
    }

    /// Makes every [#ensureAccount] take `delay` before it answers, as a slow Keycloak does, so a test can drive a
    /// commit past its transaction timeout. [Duration#ZERO] restores the immediate answer.
    public synchronized void setProvisioningDelay(Duration delay) {
        this.provisioningDelay = delay;
    }

    private static void sleepFor(Duration delay) {
        if (delay.isZero()) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /// Flips the liveness probe: `false` makes [#assertLive] throw a 503, so the pre-transaction Keycloak-down path can
    /// be driven deterministically.
    public synchronized void setLive(boolean live) {
        this.live = live;
    }

    /// Pre-seeds a **claimed** account for `email` (it already holds a password), so the next [#ensureAccount] reuses
    /// it as `created=false` and triggers no invitation — the returning-applicant branch.
    public synchronized UUID seedExistingAccount(String email) {
        var account = new Account(UUID.randomUUID(), true, null);
        accountsByEmail.put(email, account);
        return account.sub;
    }

    /// Pre-seeds a **claimed** account for `email` whose Keycloak locale is `locale`; a later [#ensureAccount] keeps
    /// it, so a test can tell the holder's locale from the one a filer chose at intake.
    public synchronized UUID seedExistingAccount(String email, String locale) {
        var account = new Account(UUID.randomUUID(), true, Locale.forLanguageTag(locale));
        accountsByEmail.put(email, account);
        return account.sub;
    }

    /// Pre-seeds an **unclaimed** account for `email` (no password yet), so the next [#ensureAccount] reuses it as
    /// `created=true` and re-sends the invitation — the ADR-00025 password-less reuse branch.
    public synchronized UUID seedPasswordlessAccount(String email) {
        var account = new Account(UUID.randomUUID(), false, null);
        accountsByEmail.put(email, account);
        return account.sub;
    }
}
