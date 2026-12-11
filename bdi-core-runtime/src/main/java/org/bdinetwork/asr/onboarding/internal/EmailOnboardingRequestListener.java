package org.bdinetwork.asr.onboarding.internal;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

import org.bdinetwork.asr.common.EmailProvider;
import org.bdinetwork.asr.common.EmailRequest;
import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.OnboardingRoutes;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

/// An observer that mails the applicant on each onboarding-request status change, in the applicant's own locale, and
/// notifies the association's own mailbox when an applicant cancels.
///
/// @implNote Sends on a [CompletableFuture] after the transaction has committed, so a send failure never reaches the
///           caller that triggered the transition. A request without an applicant email is skipped.
@ApplicationScoped
public class EmailOnboardingRequestListener {

    private static final Logger LOG = Logger.getLogger(EmailOnboardingRequestListener.class);

    /// The internal cancelled-notification template. Not derived from a status like the applicant-facing ones: it is a
    /// second, differently addressed mail about the same status, so the derivation has no room for it.
    private static final String ADMIN_CANCELLED_TEMPLATE = "onboarding-cancelled-admin.html";

    /// The mail that asks the owner of an already-claimed account to answer a request filed against their email.
    static final String CONFIRM_APPLICATION_TEMPLATE = "onboarding-confirm-application.html";

    /// The reminder about an account that was never activated — the one a manual admin reminder sends today.
    static final String REMINDER_ACTIVATE_TEMPLATE = "onboarding-reminder-activate.html";

    private final EmailProvider emailProvider;
    private final ApplicantAccountProvisioner accountProvisioner;
    private final ManagedExecutor managedExecutor;

    /// The participant portal's base URL, the host every call-to-action link in a mail is built on. The same setting
    /// the invitation's link is built on, so the two never disagree about where the portal lives.
    private final String portalBaseUrl;

    /// The association's own mailbox for internal notifications; empty when the deployment configured none, which
    /// silences those mails rather than failing the transitions that would have sent them.
    private final Optional<String> adminNotificationEmail;

    @Inject
    public EmailOnboardingRequestListener(
            EmailProvider emailProvider,
            ApplicantAccountProvisioner accountProvisioner,
            ManagedExecutor managedExecutor,
            @ConfigProperty(name = "asr.onboarding.participant-portal.base-uri") String portalBaseUrl,
            @ConfigProperty(name = "asr.onboarding.admin-notification-email") Optional<String> adminNotificationEmail) {
        this.emailProvider = emailProvider;
        this.accountProvisioner = accountProvisioner;
        this.managedExecutor = managedExecutor;
        this.portalBaseUrl = portalBaseUrl;
        this.adminNotificationEmail = adminNotificationEmail;
    }

    public void onStatusChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OnboardingStatusChangedEvent event) {
        LOG.debugf("Observed status change for request %s to %s", event.request().id, event.to());

        if (event.to() == event.from()) {
            // delete/flag/unflag fire a from==to event so the audit and activity feeds still see the act;
            // the status itself never changed, so there is nothing new to tell the applicant.
            LOG.debugf("Status unchanged (%s) for request %s, skipping email", event.to(), event.request().id);
            return;
        }

        var to = event.to();
        if (event.from() == null && to == OnboardingRequest.Status.Created) {
            mailHolderToConfirm(event.request());
            return;
        }
        var templateId = templateIdFor(to);
        if (templateId.isEmpty()) {
            LOG.debugf("No template for status %s, skipping email", to);
            return;
        }

        // A HashMap rather than Map.of: `note` is nullable, and the templates' `{#if note}` must keep seeing null
        // rather than an empty string, which would render an empty blockquote.
        Map<String, Object> statusData = new HashMap<>();
        statusData.put("status", to.name());
        statusData.put("note", event.note());
        statusData.put("ctaUrl", ctaUrlFor(to, portalBaseUrl, event.request().id));

        if (!declinedByHolder(event.request())) {
            mailApplicant(event.request(), templateId.get(),
                    "email_onboarding_subject_" + to.name().toLowerCase(Locale.ROOT), statusData,
                    "status mail (status: %s)".formatted(to));
        }

        if (to == OnboardingRequest.Status.Cancelled) {
            notifyAdminOfCancellation(event.request());
        }
    }

    /// Whether the account holder declined the request: they just answered it themselves, so the withdrawal mail meant
    /// for an applicant would only echo their own click.
    private static boolean declinedByHolder(OnboardingRequest request) {
        return request.cancellationReason == OnboardingRequest.CancellationReason.HolderDeclined;
    }

    /// Asks the owner of the claimed account a new request names to log in and answer it. Silent for every other
    /// intake, whose applicant is mid-wizard and has an invitation or is claiming the account in their own tab.
    private void mailHolderToConfirm(OnboardingRequest request) {
        if (!request.awaitingHolderConfirmation) {
            return;
        }
        mailApplicant(request, CONFIRM_APPLICATION_TEMPLATE, "email_onboarding_subject_confirm_application",
                Map.of("status", OnboardingRequest.Status.Created.name(), "ctaUrl", requestsListCtaUrl(portalBaseUrl)),
                "confirm-application mail");
    }

    /// The absolute link to the applicant's requests list, where the owner answers a request awaiting confirmation.
    static String requestsListCtaUrl(String portalBaseUrl) {
        return ApplicantMail.portalUrl(portalBaseUrl, OnboardingRoutes.REQUESTS_LIST_PATH);
    }

    /// Tells the association's own mailbox that an applicant withdrew their request (COMP-649). Internal staff mail, so
    /// it is separate from the applicant's own cancellation record and renders in the system locale rather than the
    /// applicant's.
    ///
    /// Skipped, with a log line, when no admin mailbox is configured: a deployment that never sets one has opted out,
    /// and refusing the transition over it would punish the applicant for an operator's omission.
    private void notifyAdminOfCancellation(OnboardingRequest request) {
        if (adminNotificationEmail.isEmpty() || adminNotificationEmail.get().isBlank()) {
            LOG.debugf("No admin notification mailbox configured, skipping cancelled-notification for request %s",
                    request.id);
            return;
        }

        Map<String, Object> data = new HashMap<>();
        data.put("status", OnboardingRequest.Status.Cancelled.name());
        data.put("applicantName", ApplicantMail.greetingName(request));
        data.put("legalName", request.legalName);
        data.put("requestId", String.valueOf(request.id));

        send(adminNotificationEmail.get(), Locale.getDefault(), ADMIN_CANCELLED_TEMPLATE,
                "email_onboarding_subject_cancelledadmin", data, "admin cancelled-notification mail", request.id);
    }

    /// The Qute template for a `to` status-changed mail, or empty when the transition needs no mail (COMP-579: a mailed
    /// status's non-null name is *derived* from the enum member itself, so the template can never carry a name that has
    /// silently drifted from its own status — [EmailTemplateRenderingTest] enumerates every status and pins both this
    /// derivation and the subject-key naming next to it).
    ///
    /// @apiNote Created needs no mail: the applicant is mid-wizard, and an invited applicant has just received the
    ///          invitation. `InProgress` and `Cancelled` both do carry one: activation is where the applicant learns
    ///          their application is started but unfinished, and a cancellation is a written record of why the process
    ///          stopped rather than news of it. Archived carries none yet: its soft-reject copy was never commissioned,
    ///          so it stays silent rather than borrow the hard reject's `Declined` wording, which says the opposite of
    ///          what a soft reject means.
    public static Optional<String> templateIdFor(OnboardingRequest.Status to) {
        return switch (to) {
        case Created, Archived -> Optional.empty();
        case InProgress, NeedsReview, SentBack, Approved, Declined, Cancelled -> Optional.of(derivedTemplateId(to));
        };
    }

    /// The absolute link a status mail's call-to-action button points at. Mails that ask the applicant to act
    /// (`InProgress`, `SentBack`) get the edit page, `Approved` the post-login dispatch, the rest the portal root.
    ///
    /// @param portalBaseUrl the participant portal's base URL, with or without a trailing slash
    static String ctaUrlFor(OnboardingRequest.Status to, String portalBaseUrl, UUID requestId) {
        return switch (to) {
        case InProgress, SentBack -> editPageCtaUrl(portalBaseUrl, requestId);
        case Approved -> ApplicantMail.portalUrl(portalBaseUrl, OnboardingRoutes.POST_LOGIN_DISPATCH_PATH);
        case Created, NeedsReview, Declined, Cancelled, Archived ->
            ApplicantMail.portalUrl(portalBaseUrl, "/");
        };
    }

    private static String editPageCtaUrl(String portalBaseUrl, UUID requestId) {
        return ApplicantMail.portalUrl(portalBaseUrl, OnboardingRoutes.editPageUrl(requestId));
    }

    private static String derivedTemplateId(OnboardingRequest.Status status) {
        // The template files stay kebab-case (onboarding-needs-review.html).
        return "onboarding-" + splitCamelCase(status.name(), '-') + ".html";
    }

    /// Splits a CamelCase enum name into lower-case words joined by `separator` (e.g. `NeedsReview` -> `needs-review`
    /// or `needs_review`), so a file name or a message-bundle key can keep its own separator convention independent of
    /// the enum's own naming.
    private static String splitCamelCase(String camelCase, char separator) {
        return camelCase.replaceAll("(?<!^)(?=[A-Z])", String.valueOf(separator)).toLowerCase(Locale.ROOT);
    }

    /// Mails the applicant a reminder about their stalled request, in the applicant's own locale. Skips a request with
    /// no applicant email, the same as [#onStatusChanged].
    ///
    /// @apiNote COMP-649 split the reminder copy in two, "activate your account" and "complete your application". Only
    ///          the first has a trigger: this observer serves the admin's manual reminder, and what stalls a request an
    ///          admin looks at is an unactivated account. The second template's schedule is separate, later work, so
    ///          nothing sends it yet — the copy exists so the schedule has something to send when it lands.
    public void onReminderSent(@Observes(during = TransactionPhase.AFTER_SUCCESS) OnboardingReminderSentEvent event) {
        LOG.debugf("Observed reminder sent for request %s", event.request().id);

        mailApplicant(event.request(), REMINDER_ACTIVATE_TEMPLATE, "email_onboarding_subject_reminder_activate",
                Map.of("ctaUrl", editPageCtaUrl(portalBaseUrl, event.request().id)), "reminder mail");
    }

    /// Mails the applicant one templated message off the request thread, resolving their locale and the two fields
    /// every onboarding template renders. Shared by both observers so the detach rule and the failure handling land once
    /// rather than in each observer separately; the locale ladder and the greeting are [ApplicantMail]'s.
    ///
    /// @param templateId  the Qute template to render
    /// @param subjectKey  the message-bundle key of the subject line
    /// @param extraData   template data beyond `applicantName` and `legalName`
    /// @param description what this mail is, for the log lines — read by an operator following up a failed send
    private void mailApplicant(
            OnboardingRequest request,
            String templateId,
            String subjectKey,
            Map<String, Object> extraData,
            String description) {
        // Extract data before going async (ADR-00012): the entity is detached after commit, so accessing it
        // from another thread might fail if it's a proxy.
        var requestId = request.id;
        var applicantEmail = request.applicantEmail;
        var legalName = request.legalName;

        if (applicantEmail == null) {
            LOG.warnf("No applicant email for request %s, skipping %s", requestId, description);
            return;
        }

        Locale locale = ApplicantMail.localeFor(request, accountProvisioner);

        Map<String, Object> data = new HashMap<>(extraData);
        data.put("applicantName", ApplicantMail.greetingName(request));
        data.put("legalName", legalName);

        send(applicantEmail, locale, templateId, subjectKey, data, description, requestId);
    }

    /// Sends one already-assembled mail off the request thread, logging a failure rather than letting it reach the
    /// caller that triggered the transition.
    ///
    /// @param requestId the request this mail is about, named in the log lines an operator follows up on
    private void send(
            String to,
            Locale locale,
            String templateId,
            String subjectKey,
            Map<String, Object> data,
            String description,
            @Nullable UUID requestId) {
        managedExecutor.runAsync(() -> {
            try {
                LOG.infof("Sending onboarding %s for request %s (template: %s)", description, requestId, templateId);
                emailProvider.send(new EmailRequest(to, subjectKey, templateId, data, locale));
            } catch (Exception e) {
                LOG.errorf(e, "Failed to send onboarding %s for request %s. Manual follow-up required.", description,
                        requestId);
            }
        });
    }
}
