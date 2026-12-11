package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.EmailRequest;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@Tag("requires-database")
class EmailOnboardingRequestListenerTest {

    @Inject
    OnboardingCallback service;

    @Inject
    OnboardingIntake intake;

    @Inject
    OnboardingReads reads;

    @Inject
    OnboardingTransitions transitions;

    @Inject
    FakeEmailProvider emailProvider;

    @Inject
    FakeApplicantAccountProvisioner accountProvisioner;

    @Inject
    OnboardingFixtures fixtures;

    @ConfigProperty(name = "asr.onboarding.participant-portal.base-uri")
    String portalBaseUrl = "";

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    private final Actor admin = new Actor(UUID.randomUUID());

    @BeforeEach
    void setup() {
        emailProvider.clear();
    }

    /// Intake sends no status mail: the request lands in Created and the listener stays silent — the applicant is
    /// mid-wizard, or was just sent the invitation. The confirmation fires on the applicant's explicit submit (Created
    /// -> NeedsReview).
    @Test
    void noStatusMailOnIntake_confirmationSentOnSubmit() {
        var intake = CreateOnboardingReq
                .builder("Legal Name", List.of(new IdentifierUri(new SchemeUri("urn:iso6523:0106"), "12345678")),
                        "Applicant Name")
                .street("Line 1").houseNumber("1").postalCode("1234").city("City").countryCode("NL").intakeCountry("NL")
                .build();

        var resp = service.save(intake, "email@example.com");

        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();

        // Intake carries no terms; the wizard's Step 3 tick does. Stand in for it, terms.signed being
        // submitObs=BLOCKS.
        fixtures.acceptTerms(resp.id());
        transitions.submit(resp.id(), ownerOf(resp.id()));

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).hasSize(1);

        EmailRequest sent = emailProvider.getSentRequests().get(0);
        assertThat(sent.to()).isEqualTo("email@example.com");
        assertThat(sent.subject()).isEqualTo("email_onboarding_subject_needsreview");
        assertThat(sent.templateId()).isEqualTo("onboarding-needs-review.html");
        assertThat(sent.data()).containsEntry("status", "NeedsReview");
        assertThat(sent.data()).containsEntry("applicantName", "Applicant Name");
    }

    @Test
    void emailIsSentOnRejectWithNote() {
        var intake = CreateOnboardingReq
                .builder("Legal Name", List.of(new IdentifierUri(new SchemeUri("urn:iso6523:0106"), "12345678")),
                        "Applicant Name")
                .street("Line 1").houseNumber("1").postalCode("1234").city("City").countryCode("NL").intakeCountry("NL")
                .build();
        var resp = service.save(intake, "email3@example.com");
        // Intake carries no terms; the wizard's Step 3 tick does. Stand in for it, terms.signed being
        // submitObs=BLOCKS.
        fixtures.acceptTerms(resp.id());
        transitions.submit(resp.id(), ownerOf(resp.id()));
        waitForEmails(1);
        emailProvider.clear();

        transitions.reject(resp.id(), admin, "Incomplete evidence");

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        EmailRequest sent = emailProvider.getSentRequests().get(0);
        assertThat(sent.templateId()).isEqualTo("onboarding-declined.html");
        assertThat(sent.subject()).isEqualTo("email_onboarding_subject_declined");
        assertThat(sent.data()).containsEntry("status", "Declined");
        assertThat(sent.data()).containsEntry("note", "Incomplete evidence");
    }

    /// A superseded rival is rejected by machine, not by an admin typing a note — so the note the approve sweep sets
    /// has to reach the very same rejection mail a hand-written rejection sends (COMP-379).
    @Test
    void emailIsSentOnSupersessionWithTheMachineSetNote() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        fixtures.aRequest().applicant("Rival Applicant", "rival@example.com")
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview);
        var winner = fixtures.aRequest().identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        emailProvider.clear();

        transitions.approve(winner.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        waitForEmails(2);
        EmailRequest sent = emailProvider.getSentRequests().stream()
                .filter(mail -> "rival@example.com".equals(mail.to())).findFirst().orElseThrow();
        assertThat(sent.templateId()).isEqualTo("onboarding-declined.html");
        assertThat(sent.subject()).isEqualTo("email_onboarding_subject_declined");
        assertThat(sent.data()).hasEntrySatisfying("note",
                note -> assertThat(note.toString()).contains("urn:iso6523:0106:" + kvkNumber));
    }

    /// COMP-649 reversed COMP-411's silence on cancel: the applicant gets a written record of why the process stopped,
    /// and the association's own mailbox is told the request closed. Two mails, one act — so this pins that both go out
    /// and that they are addressed differently, which is the whole point of adding the second one.
    @Test
    void cancel_mailsTheApplicantARecordAndNotifiesTheAdminMailbox() {
        var intake = CreateOnboardingReq
                .builder("Legal Name",
                        List.of(new IdentifierUri(new SchemeUri("urn:iso6523:0106"),
                                OnboardingFixtures.uniqueKvkNumber())),
                        "Applicant Name")
                .street("Line 1").houseNumber("1").postalCode("1234").city("City").countryCode("NL").intakeCountry("NL")
                .build();
        var resp = service.save(intake, "email-cancel@example.com");
        settle();
        emailProvider.clear();

        transitions.cancel(resp.id(), ownerOf(resp.id()));

        waitForEmails(2);
        assertThat(emailProvider.getSentRequests()).hasSize(2);

        EmailRequest applicantMail = emailProvider.getSentRequests().stream()
                .filter(mail -> "email-cancel@example.com".equals(mail.to())).findFirst().orElseThrow();
        assertThat(applicantMail.templateId()).isEqualTo("onboarding-cancelled.html");
        assertThat(applicantMail.subject()).isEqualTo("email_onboarding_subject_cancelled");
        assertThat(applicantMail.data()).containsEntry("status", "Cancelled");

        EmailRequest adminMail = emailProvider.getSentRequests().stream()
                .filter(mail -> !"email-cancel@example.com".equals(mail.to())).findFirst().orElseThrow();
        assertThat(adminMail.to()).isEqualTo("asr-admin@test.example");
        assertThat(adminMail.templateId()).isEqualTo("onboarding-cancelled-admin.html");
        assertThat(adminMail.subject()).isEqualTo("email_onboarding_subject_cancelledadmin");
        assertThat(adminMail.data()).containsEntry("requestId", resp.id().toString());
    }

    /// COMP-649: the first authenticated read promotes a Created request to InProgress, and that promotion is where the
    /// applicant is told their application is started but unfinished. This overrides the earlier "activation is silent"
    /// stance — a silent promotion left the applicant with nothing telling them there was more to do.
    @Test
    void activation_mailsTheApplicantToCompleteTheirApplication() {
        var owner = UUID.randomUUID();
        var request = fixtures.aRequest().applicant("Applicant Name", "email-inprogress@example.com").ownedBy(owner)
                .in(Status.Created);
        emailProvider.clear();

        reads.listOwnedBy(owner);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        EmailRequest sent = emailProvider.getSentRequests().get(0);
        assertThat(sent.to()).isEqualTo("email-inprogress@example.com");
        assertThat(sent.templateId()).isEqualTo("onboarding-in-progress.html");
        assertThat(sent.subject()).isEqualTo("email_onboarding_subject_inprogress");
        assertThat(sent.data()).containsEntry("status", "InProgress");
        assertThat(reads.findById(request.id).status()).isEqualTo(Status.InProgress);
    }

    /// COMP-572: archiving is now a real transition, so the from==to guard no longer covers it — what keeps it silent
    /// is [org.bdinetwork.asr.onboarding.internal.EmailOnboardingRequestListener#templateIdFor] returning empty for
    /// `Archived`. The soft reject deliberately has no copy of its own yet, and it must not borrow the hard reject's
    /// `Declined` wording, which tells the applicant the opposite of what a soft reject means.
    @Test
    void noStatusMailOnArchive() {
        var underReview = fixtures.aRequest().applicant("Applicant Name", "email-archive@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);

        transitions.archive(underReview.id, admin);

        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();
    }

    /// Delete still fires a from==to event, purely for the audit and activity feeds. Without the from==to guard it
    /// would mail the applicant a status notice for a request that no longer exists.
    @Test
    void noStatusMailOnDelete() {
        var underReview = fixtures.aRequest().applicant("Applicant Name", "email-delete@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        transitions.archive(underReview.id, admin);
        settle();
        emailProvider.clear();

        transitions.delete(underReview.id, admin);

        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();
    }

    /// COMP-413: flag and unflag fire the same from==to event as delete, for the same reason — a marker that never
    /// touches `status` should never re-send the mail the applicant already received for it.
    @Test
    void noStatusMailOnFlagOrUnflag() {
        var approved = fixtures.aRequest().applicant("Applicant Name", "email-flag@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        transitions.approve(approved.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);
        waitForEmails(1);
        emailProvider.clear();

        transitions.flag(approved.id, admin, "Needs a second look");
        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();

        transitions.unflag(approved.id, admin);
        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();
    }

    /// COMP-415: sendReminder mails the applicant, in the applicant's own locale, distinct from the status-changed
    /// listener's own mails.
    ///
    /// COMP-649 split the reminder copy in two. The manual admin reminder sends the "activate" half: what stalls a
    /// request an admin is looking at is an unactivated account. The "complete" half has no trigger yet — its schedule
    /// is separate work — so nothing here sends it.
    @Test
    void sendReminder_mailsApplicantInOwnLocale() {
        var submitted = fixtures.aRequest().applicant("Applicant Name", "email-reminder@example.com")
                .in(Status.NeedsReview);
        emailProvider.clear();

        transitions.sendReminder(submitted.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).hasSize(1);

        EmailRequest sent = emailProvider.getSentRequests().get(0);
        assertThat(sent.to()).isEqualTo("email-reminder@example.com");
        assertThat(sent.subject()).isEqualTo("email_onboarding_subject_reminder_activate");
        assertThat(sent.templateId()).isEqualTo("onboarding-reminder-activate.html");
        assertThat(sent.data()).containsEntry("applicantName", "Applicant Name");
    }

    /// The call-to-action link is pinned where it is built: the listener puts `ctaUrl` into the mail data from the
    /// configured portal base URL. The %test base URL is not the dev default, so a link built from a hard-coded host
    /// fails here. Actionable mails (in progress, sent back, reminder) point at the edit page, the approved mail at the
    /// post-login dispatch.
    @Test
    void statusAndReminderMails_carryTheCtaUrlBuiltFromTheConfiguredBaseUrl() {
        assertThat(portalBaseUrl).isNotEqualTo("http://localhost:8081");

        var owner = UUID.randomUUID();
        var created = fixtures.aRequest().applicant("Applicant Name", "email-cta-a@example.com").ownedBy(owner)
                .in(Status.Created);
        emailProvider.clear();
        reads.listOwnedBy(owner);
        waitForEmails(1);
        assertThat(onlyMail().data()).containsEntry("ctaUrl", portalBaseUrl + OnboardingRoutes.editPageUrl(created.id));

        var underReview = fixtures.aRequest().applicant("Applicant Name", "email-cta-b@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        emailProvider.clear();
        transitions.sendBack(underReview.id, admin, "Please add the extract");
        waitForEmails(1);
        assertThat(onlyMail().data()).containsEntry("ctaUrl",
                portalBaseUrl + OnboardingRoutes.editPageUrl(underReview.id));

        emailProvider.clear();
        transitions.sendReminder(underReview.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);
        waitForEmails(1);
        assertThat(onlyMail().data()).containsEntry("ctaUrl",
                portalBaseUrl + OnboardingRoutes.editPageUrl(underReview.id));

        var approvable = fixtures.aRequest().applicant("Applicant Name", "email-cta-c@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        emailProvider.clear();
        transitions.approve(approvable.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);
        waitForEmails(1);
        assertThat(onlyMail().data()).containsEntry("ctaUrl",
                portalBaseUrl + OnboardingRoutes.POST_LOGIN_DISPATCH_PATH);
    }

    private EmailRequest onlyMail() {
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        return emailProvider.getSentRequests().get(0);
    }

    /// A request with no applicant email is skipped, the same as the status-changed listener.
    @Test
    void sendReminder_noApplicantEmail_skipsMail() {
        var submitted = fixtures.aRequest().applicant("Applicant Name", "email-noreminder@example.com")
                .in(Status.NeedsReview);
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
            var request = reads.findById(submitted.id);
            request.applicantEmail = null;
        });
        emailProvider.clear();

        transitions.sendReminder(submitted.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();
    }

    /// The account's own locale outranks the locale the filer chose at intake: intake in German, account switched to
    /// English, the next status mail is English.
    @Test
    void statusChanged_accountLocaleDiffersFromIntake_accountWins() {
        var sub = accountProvisioner.ensureAccount("email-locale-a@example.com", "en", null).sub();
        var request = fixtures.aRequest().applicant("Applicant Name", "email-locale-a@example.com").ownedBy(sub)
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
            reads.findById(request.id).applicantLocale = "de";
        });
        emailProvider.clear();

        transitions.approve(request.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests().get(0).locale()).isEqualTo(Locale.ENGLISH);
    }

    /// The same ladder serves the reminder: intake German, account English, the reminder is English.
    @Test
    void sendReminder_accountLocaleDiffersFromIntake_accountWins() {
        var sub = accountProvisioner.ensureAccount("email-locale-r@example.com", "en", null).sub();
        var request = fixtures.aRequest().applicant("Applicant Name", "email-locale-r@example.com").ownedBy(sub)
                .in(Status.NeedsReview);
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
            reads.findById(request.id).applicantLocale = "de";
        });
        emailProvider.clear();

        transitions.sendReminder(request.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests().get(0).locale()).isEqualTo(Locale.ENGLISH);
    }

    /// The intake locale is the second rung: it is used only when the account has no locale.
    @Test
    void statusChanged_accountHasNoLocale_intakeLocaleIsUsed() {
        var sub = accountProvisioner.seedExistingAccount("email-locale-b@example.com");
        var request = fixtures.aRequest().applicant("Applicant Name", "email-locale-b@example.com").ownedBy(sub)
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
            reads.findById(request.id).applicantLocale = "fr";
        });
        emailProvider.clear();

        transitions.approve(request.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests().get(0).locale()).isEqualTo(Locale.forLanguageTag("fr"));
    }

    /// With no account locale and no intake locale, the language of the organisation's address country is used when
    /// supported, and English otherwise, never the JVM default. The intake country is set to the other one, so reading
    /// it instead of the address country fails both assertions.
    @Test
    void statusChanged_noLocaleAnywhere_fallsBackToCountryLanguageOrEnglish() {
        var previous = Locale.getDefault();
        Locale.setDefault(Locale.JAPAN);
        try {
            var dutch = fixtures.aRequest().applicant("Applicant Name", "email-locale-c@example.com")
                    .in(Status.NeedsReview);
            var belgian = fixtures.aRequest().applicant("Applicant Name", "email-locale-d@example.com")
                    .in(Status.NeedsReview);
            io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
                var nl = reads.findById(dutch.id);
                nl.applicantLocale = null;
                nl.countryCode = "NL";
                nl.intakeCountry = "BE";
                var be = reads.findById(belgian.id);
                be.applicantLocale = null;
                be.countryCode = "BE";
                be.intakeCountry = "NL";
            });
            emailProvider.clear();

            transitions.sendReminder(dutch.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);
            transitions.sendReminder(belgian.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

            waitForEmails(2);
            assertThat(emailProvider.sentTo("email-locale-c@example.com").get(0).locale())
                    .isEqualTo(Locale.forLanguageTag("nl"));
            assertThat(emailProvider.sentTo("email-locale-d@example.com").get(0).locale())
                    .isEqualTo(Locale.ENGLISH);
        } finally {
            Locale.setDefault(previous);
        }
    }

    /// An unreachable account backend reads as no account locale: the stored German is skipped, the mail still goes out
    /// in the address country's language, and the transition completes.
    @Test
    void statusChanged_accountBackendUnreachable_fallsBackToCountryLanguage() {
        var sub = accountProvisioner.ensureAccount("email-locale-f@example.com", "de", null).sub();
        var request = fixtures.aRequest().applicant("Applicant Name", "email-locale-f@example.com").ownedBy(sub)
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
            var stored = reads.findById(request.id);
            stored.applicantLocale = null;
            stored.countryCode = "NL";
        });
        emailProvider.clear();
        accountProvisioner.setLookupOutage(true);
        try {
            transitions.approve(request.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

            waitForEmails(1);
            assertThat(emailProvider.getSentRequests().get(0).locale()).isEqualTo(Locale.forLanguageTag("nl"));
        } finally {
            accountProvisioner.setLookupOutage(false);
        }
    }

    /// A status mail looks the account locale up read-only: it never creates or invites an account.
    @Test
    void statusChanged_neverCreatesAnAccount() {
        var request = fixtures.aRequest().applicant("Applicant Name", "email-locale-e@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        emailProvider.clear();
        var before = accountProvisioner.createOrInviteCalls();

        transitions.approve(request.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        waitForEmails(1);
        assertThat(accountProvisioner.createOrInviteCalls()).isEqualTo(before);
    }

    /// COMP-583: a request with no applicant email dispatches no mail at all on a status change, the same as
    /// [#sendReminder_noApplicantEmail_skipsMail]. The guard runs synchronously before the async send is even scheduled,
    /// but that alone does not make a wait-free negative assertion meaningful: without settling, the assertion could
    /// pass merely because the (still-dispatched) async task had not yet run. Settle first, the same as the sibling
    /// reminder test, so the empty result actually pins "nothing was dispatched".
    @Test
    void noStatusMailOnStatusChange_noApplicantEmail_skipsMail() {
        var request = fixtures.aRequest().applicant("Applicant Name", "email-nostatus@example.com")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview);
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> {
            reads.findById(request.id).applicantEmail = null;
        });
        emailProvider.clear();

        transitions.approve(request.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();
    }

    /// An intake against a claimed account's email asks that account's owner to answer it: one mail, in the request's
    /// locale, whose call to action leads to the requests list. An unclaimed intake sends nothing
    /// ([#noStatusMailOnIntake_confirmationSentOnSubmit]).
    @Test
    void intakeOfAwaitingRequest_mailsTheHolderOnceToReviewInTheirLocale() {
        accountProvisioner.seedExistingAccount("holder-confirm@example.com", "nl");
        var intake = CreateOnboardingReq
                .builder("Legal Name",
                        List.of(new IdentifierUri(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber())),
                        "Applicant Name")
                .street("Line 1").houseNumber("1").postalCode("1234").city("City").countryCode("NL").intakeCountry("NL")
                .locale("de").build();

        service.save(intake, "holder-confirm@example.com");

        waitForEmails(1);
        settle();
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        var mail = emailProvider.getSentRequests().get(0);
        assertThat(mail.to()).isEqualTo("holder-confirm@example.com");
        assertThat(mail.templateId()).isEqualTo("onboarding-confirm-application.html");
        assertThat(mail.subject()).isEqualTo("email_onboarding_subject_confirm_application");
        // The filer chose German at intake; the holder's own account says Dutch, and the holder reads this mail.
        assertThat(mail.locale()).isEqualTo(Locale.forLanguageTag("nl"));
        assertThat(mail.data()).containsEntry("ctaUrl", portalBaseUrl.replaceAll("/$", "") + "/my-requests");
    }

    /// A bulk-imported row against a claimed account is held for that account's owner: exactly one confirm-application
    /// mail and no invitation.
    @Test
    void importOfClaimedRow_mailsTheHolderOnceToConfirmAndNoInvitation() {
        accountProvisioner.seedExistingAccount("import-holder@example.com", "nl");

        intake.importAll(List.of(new IntakeRow(2, OnboardingFixtures.bulkImportRequest(), "import-holder@example.com")),
                admin.sub());

        waitForEmails(1);
        settle();
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        var mail = emailProvider.getSentRequests().get(0);
        assertThat(mail.to()).isEqualTo("import-holder@example.com");
        assertThat(mail.templateId()).isEqualTo("onboarding-confirm-application.html");
    }

    /// A bulk-imported row whose account the import mints is invited, and the applicant is not asked to confirm.
    @Test
    void importOfUnclaimedRow_mailsTheInvitationAndNoConfirmation() {
        intake.importAll(List.of(new IntakeRow(2, OnboardingFixtures.bulkImportRequest(), "import-new@example.com")),
                admin.sub());

        waitForEmails(1);
        settle();
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        assertThat(emailProvider.getSentRequests().get(0).templateId()).isEqualTo("applicant-invitation.html");
    }

    /// The owner declining closes the request as their own answer: the association's mailbox is told, and the
    /// withdrawal record meant for an applicant is not echoed back to the person who just clicked decline.
    @Test
    void holderDecline_notifiesTheAdminMailboxAndNoOneElse() {
        var owner = UUID.randomUUID();
        var requestId = fixtures.aRequest().applicant("Applicant Name", "holder-decline@example.com").ownedBy(owner)
                .awaitingHolderConfirmation().in(Status.Created).id;
        emailProvider.clear();

        transitions.declineHolder(requestId, new Actor(owner));

        waitForEmails(1);
        settle();
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        var adminMail = emailProvider.getSentRequests().get(0);
        assertThat(adminMail.to()).isEqualTo("asr-admin@test.example");
        assertThat(adminMail.templateId()).isEqualTo("onboarding-cancelled-admin.html");
        assertThat(adminMail.data()).containsEntry("requestId", requestId.toString());
    }

    /// The acting owner of a request: intake stamped `applicantUserId` from the (fake) account provisioner, and the
    /// owner-guarded submit verb demands exactly that sub.
    private Actor ownerOf(UUID requestId) {
        return new Actor(Objects.requireNonNull(reads.findById(requestId).applicantUserId));
    }

    /// A short settle window for the async AFTER_SUCCESS mail observer, so a stray Draft mail would have landed before
    /// the negative assertion runs.
    private void settle() {
        try {
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private void waitForEmails(int count) {
        long start = System.currentTimeMillis();
        while (emailProvider.getSentRequests().size() < count && System.currentTimeMillis() - start < 5000) {
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        }
    }
}
