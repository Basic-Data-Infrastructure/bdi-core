package org.bdinetwork.asr.onboarding.internal;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditActor;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.EmailProvider;
import org.bdinetwork.asr.common.EmailRequest;
import org.bdinetwork.asr.onboarding.AccountOrigin;
import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.OnboardingRoutes;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.eclipse.microprofile.context.ThreadContext;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.smallrye.context.api.ManagedExecutorConfig;

/// An observer that mails an invited applicant their invitation after the intake transaction commits (TDR-CORE-0076).
/// Only an [AccountOrigin#ADMIN_INVITATION] with an unclaimed account's `sub` is mailed; a self-service applicant claims
/// the account in the tab they submitted from. The invitation links into that same email-OTP claim
/// ([OnboardingRoutes#claimAccountUrl]), so the access code follows as a second mail.
///
/// Every invitation leaves an `ApplicantInvitation` audit trail keyed by the request id: a `QUEUED` entry
/// ([Action#Added]) written inside the intake transaction, then one terminal `SENT` or `FAILED` entry
/// ([Action#Modified]) once the dispatch ran or could not be scheduled. A `QUEUED` entry without a terminal one is an
/// invitation lost in flight — for instance by a restart while it waited in the queue — and needs a re-invite.
///
/// @implNote Dispatches the send onto a [ManagedExecutor] after the intake transaction commits (TDR-CORE-0077), so large
///           bulk imports return immediately without proxy timeouts. Concurrency is bounded to protect Keycloak and
///           SMTP; the queue is not, because a queued invite is a few small references and a full queue would drop
///           invites the import already reported as created. A rolled-back intake never reaches the dispatch. The
///           dispatch thread starts without the importing request's CDI context, so it never sees that request's
///           identity: the actor and role are captured on the committing thread and carried to the terminal entry.
@ApplicationScoped
public class ApplicantInvitationListener {

    private static final Logger LOG = Logger.getLogger(ApplicantInvitationListener.class);
    private static final String AUDIT_ENTITY_TYPE = "ApplicantInvitation";

    static final String INVITATION_TEMPLATE = "applicant-invitation.html";
    static final String INVITATION_SUBJECT_KEY = "email_onboarding_subject_invitation";

    private final EmailProvider emailProvider;
    private final ApplicantAccountProvisioner accountProvisioner;
    private final ManagedExecutor managedExecutor;
    private final AuditRecorder auditRecorder;

    /// The participant portal's base URL, the host the invitation's link is built on — the same setting every status
    /// mail's call-to-action uses.
    private final String portalBaseUrl;

    ApplicantInvitationListener(
            EmailProvider emailProvider,
            ApplicantAccountProvisioner accountProvisioner,
            @ManagedExecutorConfig(maxAsync = 10, maxQueued = -1, cleared = { ThreadContext.CDI,
                    ThreadContext.TRANSACTION }) ManagedExecutor managedExecutor,
            AuditRecorder auditRecorder,
            @ConfigProperty(name = "asr.onboarding.participant-portal.base-uri") String portalBaseUrl) {
        this.emailProvider = emailProvider;
        this.accountProvisioner = accountProvisioner;
        this.managedExecutor = managedExecutor;
        this.auditRecorder = auditRecorder;
        this.portalBaseUrl = portalBaseUrl;
    }

    /// Records the owed invitation in the intake transaction, so it commits — or rolls back — with the account.
    public void onStatusChangedInTransaction(@Observes OnboardingStatusChangedEvent event) {
        if (isInvitation(event)) {
            auditRecorder.record(AUDIT_ENTITY_TYPE, event.request().id.toString(), Action.Added, actorSub(event),
                    null,
                    new InvitationDispatched(InvitationStatus.QUEUED, event.request().applicantEmail));
        }
    }

    public void onStatusChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OnboardingStatusChangedEvent event) {
        if (!isInvitation(event)) {
            return;
        }
        var task = inviteTaskFor(event);
        try {
            managedExecutor.runAsync(() -> dispatchInvite(task));
        } catch (RejectedExecutionException e) {
            LOG.errorf(e, "Could not schedule the invitation for request %s (sub: %s)", task.requestId(), task.sub());
            recordOutcome(task, InvitationStatus.FAILED);
        }
    }

    private static boolean isInvitation(OnboardingStatusChangedEvent event) {
        return event.newlyCreatedAccountSub() != null && event.accountOrigin() == AccountOrigin.ADMIN_INVITATION;
    }

    private static @Nullable String actorSub(OnboardingStatusChangedEvent event) {
        return event.actor() != null ? event.actor().sub().toString() : null;
    }

    /// Reads everything the mail and its audit entry need on the committing thread; only the locale, which may ask the
    /// account backend, is left to the dispatch.
    private InviteTask inviteTaskFor(OnboardingStatusChangedEvent event) {
        var request = event.request();
        var sub = Objects.requireNonNull(event.newlyCreatedAccountSub());

        // A HashMap rather than Map.of: `legalName` is nullable, and the template reads a missing name as the
        // no-organisation wording.
        Map<String, Object> data = new HashMap<>();
        data.put("applicantName", ApplicantMail.greetingName(request));
        data.put("legalName", request.legalName);
        data.put("ctaUrl", ApplicantMail.portalUrl(portalBaseUrl, OnboardingRoutes.claimAccountUrl(request.id, sub)));

        return new InviteTask(request.id, sub, request, request.applicantEmail, data,
                auditRecorder.captureActor(actorSub(event)));
    }

    private void dispatchInvite(InviteTask task) {
        try {
            if (task.applicantEmail() == null) {
                // Provisioning stamps the email on every row it provisions, so this is a bug, not an input to handle.
                throw new IllegalStateException("Invited applicant on request " + task.requestId() + " has no email");
            }
            Locale locale = ApplicantMail.localeFor(task.request(), accountProvisioner);
            LOG.infof("Sending invitation for request %s", task.requestId());
            emailProvider.send(new EmailRequest(task.applicantEmail(), INVITATION_SUBJECT_KEY, INVITATION_TEMPLATE,
                    task.data(), locale));
            recordOutcome(task, InvitationStatus.SENT);
        } catch (Exception e) {
            LOG.errorf(e, "Failed to send the invitation for request %s (sub: %s)", task.requestId(), task.sub());
            recordOutcome(task, InvitationStatus.FAILED);
        }
    }

    private void recordOutcome(InviteTask task, InvitationStatus status) {
        try {
            QuarkusTransaction.requiringNew().run(() -> auditRecorder.recordAs(AUDIT_ENTITY_TYPE,
                    task.requestId().toString(), Action.Modified, task.actor(),
                    null,
                    new InvitationDispatched(status, task.applicantEmail())));
        } catch (Exception e) {
            LOG.warnf(e, "Failed to record %s audit entry for the invitation of request %s (sub: %s)", status,
                    task.requestId(), task.sub());
        }
    }

    /// @param request the committed request, read after commit only for its own column values
    /// @param actor   the inviting actor and role, captured on the committing thread
    private record InviteTask(
            UUID requestId,
            UUID sub,
            OnboardingRequest request,
            @Nullable String applicantEmail,
            Map<String, Object> data,
            AuditActor actor) {
    }

    /// Audit payload for an applicant invitation's lifecycle.
    ///
    /// @param status where the invitation is: queued in the intake transaction, then sent or failed
    /// @param email  the recipient email address
    public record InvitationDispatched(InvitationStatus status, @Nullable String email) {
    }

    /// Status of an applicant invitation.
    public enum InvitationStatus {
        QUEUED,
        SENT,
        FAILED
    }
}
