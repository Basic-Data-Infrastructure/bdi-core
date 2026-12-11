package org.bdinetwork.asr.participant.internal;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

import org.bdinetwork.asr.common.AccountDetails;
import org.bdinetwork.asr.common.AccountLookup;
import org.bdinetwork.asr.common.EmailProvider;
import org.bdinetwork.asr.common.EmailRequest;
import org.bdinetwork.asr.common.Failures;
import org.bdinetwork.asr.common.RecipientLocales;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.Contact;
import org.bdinetwork.asr.participant.internal.persistence.ContactRepository;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntity;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

/// An observer that mails the participant's primary contact when an admin suspends or reactivates the participant
/// (COMP-980), the same after-commit, fire-and-forget shape
/// [org.bdinetwork.asr.onboarding.internal.EmailOnboardingRequestListener] already uses for the applicant-facing
/// onboarding mail.
///
/// @implNote There is no single "the participant's email": unlike an onboarding request, a `Participant` carries no
///           applicant address of its own. This resolves the recipient from the legal entity's `Primary` [Contact], the
///           same contact the self-service profile's Contact tab already surfaces: an account-backed one at the address
///           Keycloak holds now, a free one at its stored address (TDR-CORE-0084). It skips the mail, with a log line,
///           when the participant has none recorded or its account cannot be read, mirroring how the onboarding listener
///           skips a request with no applicant email rather than failing the transition that triggered it.
@ApplicationScoped
public class ParticipantEmailNotificationListener {

    private static final Logger LOG = Logger.getLogger(ParticipantEmailNotificationListener.class);

    static final String SUSPENDED_TEMPLATE = "participant-suspended.html";
    static final String REACTIVATED_TEMPLATE = "participant-reactivated.html";

    private final EmailProvider emailProvider;
    private final LegalEntityRepository legalEntities;
    private final ContactRepository contacts;
    private final ManagedExecutor managedExecutor;
    private final AccountLookup accounts;

    @Inject
    public ParticipantEmailNotificationListener(
            EmailProvider emailProvider,
            LegalEntityRepository legalEntities,
            ContactRepository contacts,
            ManagedExecutor managedExecutor,
            AccountLookup accounts) {
        this.emailProvider = emailProvider;
        this.legalEntities = legalEntities;
        this.contacts = contacts;
        this.managedExecutor = managedExecutor;
        this.accounts = accounts;
    }

    public void onStatusChanged(
            @Observes(during = TransactionPhase.AFTER_SUCCESS) ParticipantStatusChangedEvent event) {
        Participant participant = event.participant();
        LOG.debugf("Observed status change for participant %s to %s", participant.id, event.to());

        LegalEntity legalEntity = legalEntities.findByParticipant(participant.id).orElse(null);
        @Nullable
        Contact primary = legalEntity == null ? null : primaryContact(legalEntity);
        if (legalEntity == null || primary == null) {
            LOG.warnf("No primary contact email for participant %s, skipping %s notification", participant.id,
                    event.to());
            return;
        }
        @Nullable
        Recipient recipient = resolve(primary, participant.id, event.to());
        if (recipient == null) {
            return;
        }

        String templateId = event.to() == Participant.Status.Suspended ? SUSPENDED_TEMPLATE : REACTIVATED_TEMPLATE;
        String subjectKey = event.to() == Participant.Status.Suspended ? "email_participant_subject_suspended"
                : "email_participant_subject_reactivated";

        Map<String, Object> data = new HashMap<>();
        data.put("reason", event.reason());
        data.put("motivation", event.motivation());
        // The mail names the organisation in its title and footer; the legal entity is where its name lives.
        data.put("legalName",
                legalEntity.primaryLegalName);

        var participantId = participant.id;
        // Resolved on the committing thread (ADR-00012), so the async task only sends.
        Locale locale = RecipientLocales.resolve(Optional.ofNullable(recipient.accountLocale()), Optional.empty(),
                legalEntity.countryCode);
        managedExecutor.runAsync(() -> {
            try {
                LOG.infof("Sending participant %s notification for participant %s (template: %s)", event.to(),
                        participantId, templateId);
                emailProvider.send(new EmailRequest(recipient.email(), subjectKey, templateId, data, locale));
            } catch (Exception e) {
                LOG.errorf(e,
                        "Failed to send participant %s notification for participant %s. Manual follow-up required.",
                        event.to(), participantId);
            }
        });
    }

    /// Where a mail to `primary` goes, and the locale of the account behind it.
    private record Recipient(String email, @Nullable Locale accountLocale) {
    }

    /// Resolves the contact's address by its kind (TDR-CORE-0084): an account-backed contact reads it from the account
    /// as it is now, a free contact uses the one it stores.
    ///
    /// @return null when the account cannot be read or carries no e-mail; that is logged at WARN naming the participant
    ///         and the user, and the mail is skipped rather than failing the transition that triggered it
    private @Nullable Recipient resolve(Contact primary, UUID participantId, Participant.Status to) {
        var userId = primary.keycloakUserId;
        if (userId == null) {
            var stored = Objects.requireNonNull(primary.email, "a mailable free contact has an e-mail");
            return new Recipient(stored, accountLocale(stored).orElse(null));
        }
        Optional<AccountDetails> account;
        try {
            account = accounts.accountDetails(userId);
        } catch (RuntimeException e) {
            LOG.warnf("Could not read account %s, the primary contact of participant %s (%s); skipping %s "
                    + "notification", userId, participantId, Failures.reasonOf(e), to);
            return null;
        }
        var email = account.map(AccountDetails::email).filter(address -> !address.isBlank());
        if (email.isEmpty()) {
            LOG.warnf("Account %s, the primary contact of participant %s, is gone or has no e-mail; skipping %s "
                    + "notification", userId, participantId, to);
            return null;
        }
        return new Recipient(email.get(), account.map(AccountDetails::locale).orElse(null));
    }

    /// The recipient's account locale. A free contact carries no `sub`, so it is found by e-mail, read-only: this never
    /// creates an account. An unreachable backend reads as no locale, so the mail still goes out.
    private Optional<Locale> accountLocale(String email) {
        try {
            return accounts.localeForEmail(email);
        } catch (RuntimeException e) {
            LOG.warnf("Account locale lookup failed, falling back to the country language: %s", Failures.reasonOf(e));
            return Optional.empty();
        }
    }

    /// The legal entity's first Primary contact that can be mailed at all: account-backed, or free with an e-mail.
    private @Nullable Contact primaryContact(LegalEntity legalEntity) {
        return contacts.findByLegalEntity(legalEntity.id).stream()
                .filter(contact -> contact.contactType == Contact.ContactType.Primary)
                .filter(contact -> contact.keycloakUserId != null
                        || (contact.email != null && !contact.email.isBlank()))
                .findFirst().orElse(null);
    }
}
