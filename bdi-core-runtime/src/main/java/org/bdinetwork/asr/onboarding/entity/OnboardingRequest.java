package org.bdinetwork.asr.onboarding.entity;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.ReachedAttributes;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.onboarding.exceptions.IllegalTransitionException;
import org.bdinetwork.asr.onboarding.exceptions.MarkerAlreadyAppliedException;
import org.bdinetwork.asr.onboarding.exceptions.MarkerNotApplicableException;
import org.bdinetwork.asr.onboarding.internal.OnboardingLifecycle;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/// An onboarding request of a prospective participant, created from an anonymous, minimal intake. Its
/// [#participant] reference is null until approval.
@Entity
@Table(name = "onboarding_request")
public class OnboardingRequest extends MetaEntity {

    /// The lifecycle states. The four closed ones differ by who closed the request and what a re-application meets:
    /// `Approved` admitted it, `Declined` is the admin's hard reject (a re-application is meant to raise an evaluator
    /// warning), `Archived` is the admin's soft reject (the applicant may simply re-apply), and `Cancelled` is the
    /// applicant's own withdrawal — the same shape as `Archived` under a different actor.
    @Schema(name = "OnboardingRequestStatus")
    public enum Status {
        Created, InProgress, SentBack, NeedsReview, Approved, Declined, Cancelled, Archived
    }

    /// Why a `Cancelled` request was cancelled when the applicant did not withdraw it themselves.
    public enum CancellationReason {
        /// The owner of the claimed account the request was filed against declined it.
        HolderDeclined
    }

    @Id
    @GeneratedValue
    @Column(name = "request_id")
    public UUID id;

    /// The participant this request was approved into; null before approval.
    // Debt: a published entity carries an outbound reference to `model.Participant`, which sits in the parking package
    // and has no module of its own. Re-judge the direction once it does.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participant_id")
    public @Nullable Participant participant;

    /// Keycloak user id of the applicant; null for an anonymous intake.
    @Column(name = "applicant_user_id")
    public @Nullable UUID applicantUserId;

    @Column(name = "applicant_locale", columnDefinition = "text")
    public @Nullable String applicantLocale;

    /// The applicant's own language tag (e.g. `nl`, `en-US`), as recorded at intake; empty when never set.
    ///
    /// @apiNote The single home for this request's own locale property. A caller that needs a fallback beyond it — the
    ///          Keycloak profile, the system default — builds that ladder itself; those rungs are not properties of
    ///          the request.
    public Optional<String> languageTag() {
        return Optional.ofNullable(applicantLocale);
    }

    /// [#languageTag], parsed as a [Locale]; empty under the same condition.
    public Optional<Locale> preferredLocale() {
        return languageTag().map(Locale::forLanguageTag);
    }

    @Column(name = "applicant_email", columnDefinition = "text")
    public @Nullable String applicantEmail;

    @Column(name = "applicant_name", columnDefinition = "text")
    public @Nullable String applicantName;

    /// The representative's role/function at the organisation (e.g. "Director") — collected on wizard step 1 alongside
    /// [#applicantName], optional (COMP-525).
    @Column(name = "representative_role", columnDefinition = "text")
    public @Nullable String representativeRole;

    /// The representative's phone number, optional (COMP-525).
    @Column(name = "representative_phone", columnDefinition = "text")
    public @Nullable String representativePhone;

    /// The organisation's website from the "Organisation details" wizard step, stored normalised: a value typed without
    /// a scheme is completed with `https://`; optional, null when never supplied. The stored value is copied into
    /// [org.bdinetwork.asr.participant.entity.Participant] profile attributes on admission.
    @Column(name = "website", columnDefinition = "text")
    public @Nullable String website;

    // TODO -> List<LegalEntityIdentifier>
    @Column(name = "legal_name", columnDefinition = "text")
    public @Nullable String legalName;

    @Column(name = "street", columnDefinition = "text")
    public @Nullable String street;

    @Column(name = "house_number", columnDefinition = "text")
    public @Nullable String houseNumber;

    /// Address-line addition (e.g. a suite or unit), optional even when the rest of the address is present.
    @Column(name = "addition", columnDefinition = "text")
    public @Nullable String addition;

    @Column(name = "postal_code", columnDefinition = "text")
    public @Nullable String postalCode;

    @Column(name = "city", columnDefinition = "text")
    public @Nullable String city;

    @Column(name = "country_code", columnDefinition = "text")
    public @Nullable String countryCode;

    /// The join rows anchoring this request's business register identifiers — the only path to them, since
    /// [LegalEntityIdentifier] carries no association back to its owner. [#addIdentifier] mints a join row for every
    /// identifier it anchors; [#removeIdentifier] drops it again, cascading to the identifier row itself (see that
    /// field's own javadoc for why the cascade lives here).
    ///
    /// @implNote LinkedHashSet, not HashSet: several enrichers derive one fact per identifier "in request order", which
    ///           depends on iteration preserving insertion order. A DB reload does not carry this guarantee regardless
    ///           of the Java-side collection type, but the in-memory aggregate built by intake and by tests does.
    @OneToMany(mappedBy = "onboardingRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    public Set<OnboardingRequestLegalEntityIdentifier> legalEntityIdentifierJoins = new LinkedHashSet<>();

    /// [#identifiers], reached through [#legalEntityIdentifierJoins] instead of the identifiers' own direct association
    /// — same identifiers, same `Set` shape, a different path to them.
    public Set<LegalEntityIdentifier> legalEntityIdentifiersViaJoin() {
        var result = new LinkedHashSet<LegalEntityIdentifier>();
        for (var join : legalEntityIdentifierJoins) {
            result.add(join.legalEntityIdentifier);
        }
        return result;
    }

    /// Returns the URIs of the request's rejected identifiers, empty when none is. Per TDR-CORE-0071 the applicant
    /// cannot edit an identifier after submission, so any one of them makes the request unfixable by the applicant.
    public List<String> rejectedIdentifierUris() {
        return legalEntityIdentifiersViaJoin().stream()
                .filter(identifier -> identifier.validationStatus == AttributeWithEvidence.Status.Rejected)
                .map(identifier -> identifier.identifierUri.uri())
                .toList();
    }

    /// The request's decision-attribute rows, reached through their join rather than a direct association: an
    /// [OnboardingDecisionAttribute] row is not owned by this aggregate, so this collection cascades the join rows' own
    /// lifecycle only — never a delete of the attribute it points at (see that entity's javadoc).
    @OneToMany(mappedBy = "onboardingRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    public @Nullable Set<OnboardingRequestDecisionAttribute> decisionAttributes;

    /// [#addIdentifier(LegalEntityIdentifier, UUID)], leaving the minted join's `createdBy` unset — for a caller with
    /// no [org.bdinetwork.asr.common.Actor] to attribute it to.
    public void addIdentifier(LegalEntityIdentifier identifier) {
        addIdentifier(identifier, null);
    }

    /// Anchors `identifier` to this request: sets the direct association and mints the corresponding
    /// [OnboardingRequestLegalEntityIdentifier] join row, stamping its `createdBy` with `createdBy`. The single funnel
    /// every writer of the direct association goes through, so the join can never fall behind it.
    public void addIdentifier(LegalEntityIdentifier identifier, @Nullable UUID createdBy) {
        var join = OnboardingRequestLegalEntityIdentifier.of(this, identifier);
        join.createdBy = createdBy;
        legalEntityIdentifierJoins.add(join);
        touch();
    }

    /// Marks this request as changed although no column of its own row did: a write that reaches it only through a
    /// child row (an identifier, a decision attribute, their evidence) is still a new version of the request.
    /// `@UpdateTimestamp` moves only when this row is dirty, and readers trust `updatedAt` as the request's version —
    /// the participant portal's unsaved-answers mirror restores answers only while it is unchanged. Assigning it dirties
    /// the row; the generator stamps its own now on flush.
    ///
    /// @apiNote The child-collection methods here call it themselves. A writer that changes a child row in place, which
    ///          this aggregate never sees, calls it directly.
    public void touch() {
        updatedAt = Instant.now();
    }

    /// Joins `attribute` to this request as its current live pointer for [OnboardingDecisionAttribute#type] — used for
    /// the `terms-and-conditions-accepted` row a first signature creates.
    ///
    /// @implNote Leaves the join's `createdBy` unset: this entity-level method carries no
    ///           [org.bdinetwork.asr.common.Actor], unlike every other writer of this join, which all persist through a
    ///           service that has one.
    public void addDecisionAttribute(OnboardingDecisionAttribute attribute) {
        if (decisionAttributes == null) {
            decisionAttributes = new HashSet<>();
        }
        decisionAttributes.add(OnboardingRequestDecisionAttribute.of(this, attribute, true, null));
        touch();
    }

    /// Returns the join row for the live (not soft-deleted) `terms-and-conditions-accepted` attribute among
    /// [#decisionAttributes], or null when this request carries none. Returning the join, not the attribute, lets a
    /// caller that needs to retract signature (flip the join's [OnboardingRequestDecisionAttribute#live]) reach it
    /// without a second lookup.
    public @Nullable OnboardingRequestDecisionAttribute termsAndConditionsSignedJoin() {
        if (decisionAttributes == null) {
            return null;
        }
        return decisionAttributes.stream().filter(j -> OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED
                .equals(j.onboardingDecisionAttribute.type) && !j.onboardingDecisionAttribute.deleted).findFirst()
                .orElse(null);
    }

    /// [#termsAndConditionsSignedJoin], unwrapped to the attribute itself — the same row the Participant holds once
    /// this request is admitted.
    public @Nullable OnboardingDecisionAttribute termsAndConditionsSigned() {
        var join = termsAndConditionsSignedJoin();
        return join == null ? null : join.onboardingDecisionAttribute;
    }

    /// Returns the attributes whose evidence the generic evidence verdicts may act on: every identifier the request
    /// holds, and the decision attributes of [#decisionAttributesUnderEvidenceVerdicts].
    public ReachedAttributes attributesUnderEvidenceVerdicts() {
        return new ReachedAttributes(legalEntityIdentifiersViaJoin(), decisionAttributesUnderEvidenceVerdicts());
    }

    /// Returns the request's non-deleted decision attributes whose evidence the generic evidence verdicts may act on:
    /// every one except the judgement attributes, whose evidence is an admin's verdict and moves only through the
    /// judgement verbs.
    public List<OnboardingDecisionAttribute> decisionAttributesUnderEvidenceVerdicts() {
        if (decisionAttributes == null) {
            return List.of();
        }
        return decisionAttributes.stream().map(j -> j.onboardingDecisionAttribute)
                .filter(a -> !a.judgement && !a.deleted).toList();
    }

    /// Returns the request's live, non-deleted decision attributes other than its judgements: one row per declared
    /// decision, the signed Terms and Conditions among them. These are what admission hands the Participant.
    public List<OnboardingDecisionAttribute> liveDecisionAndTermsAttributes() {
        if (decisionAttributes == null) {
            return List.of();
        }
        return decisionAttributes.stream().filter(j -> j.live).map(j -> j.onboardingDecisionAttribute)
                .filter(a -> !a.judgement && !a.deleted).toList();
    }

    /// Returns the request's non-deleted judgement attributes, one per judged check id: the rows whose evidence is the
    /// administrators' recorded verdicts.
    public List<OnboardingDecisionAttribute> judgementAttributes() {
        if (decisionAttributes == null) {
            return List.of();
        }
        return decisionAttributes.stream().map(j -> j.onboardingDecisionAttribute)
                .filter(a -> a.judgement && !a.deleted).toList();
    }

    /// Returns the live (not soft-deleted) judgement attribute for `checkId` among [#decisionAttributes], or null when
    /// this request carries none.
    ///
    /// @apiNote The reader shared by every [org.bdinetwork.asr.onboarding.OnboardingCheck] with a judgement-backed
    ///          outcome, keyed by check id.
    public @Nullable OnboardingDecisionAttribute judgementFor(String checkId) {
        if (decisionAttributes == null) {
            return null;
        }
        return decisionAttributes.stream().map(j -> j.onboardingDecisionAttribute)
                .filter(a -> a.judgement && checkId.equals(a.type) && !a.deleted).findFirst().orElse(null);
    }

    /// Detaches `identifier` from this request: drops the matching [OnboardingRequestLegalEntityIdentifier] join row,
    /// the counterpart of [#addIdentifier]. Cascades to delete the identifier row itself (see that join field's
    /// javadoc), so this is the only call a caller needs to make to give up an identifier entirely.
    public void removeIdentifier(LegalEntityIdentifier identifier) {
        if (legalEntityIdentifierJoins.removeIf(join -> identifier.equals(join.legalEntityIdentifier))) {
            touch();
        }
    }

    /// Returns whether `holder` is the participant this request was admitted into.
    ///
    /// @apiNote An admission leaves the request's identifiers on it, so a reader asking who holds an identifier needs
    ///          this to tell the request's own participant from a rival's.
    public boolean wasAdmittedInto(Participant holder) {
        return participant != null && holder.id != null && holder.id.equals(participant.id);
    }

    /// Country whose onboarding provider handled the intake (ISO 3166-1 alpha-2), stamped server-side and distinct from
    /// the applicant-supplied address [#countryCode]. Null on a row no provider stamped.
    @Column(name = "intake_country", columnDefinition = "text")
    public @Nullable String intakeCountry;

    /// Returns the country whose business register ranks this request's identifiers: the stamped [#intakeCountry], or
    /// the applicant-supplied [#countryCode] while no provider has stamped one.
    ///
    /// @apiNote Presentation only. The `identifier.alias-scheme` check reads [#intakeCountry] alone, so a request ranked
    ///          by its address country can still report its primary identifier missing.
    public @Nullable String rankingCountry() {
        return intakeCountry != null ? intakeCountry : countryCode;
    }

    /// Returns the country whose language a mail to the applicant falls back to: the applicant-supplied
    /// [#countryCode], or the stamped [#intakeCountry] while the applicant gave no address country.
    ///
    /// @apiNote The reverse order of [#rankingCountry]: the address says where the organisation is, so it beats the
    ///          country whose provider happened to handle the intake.
    public @Nullable String mailCountry() {
        return countryCode != null ? countryCode : intakeCountry;
    }

    /// Lifecycle state, package-private so that [#transitionTo], [#markCreated] and [#activate] remain its only
    /// mutators.
    ///
    /// @implNote JPA hydrates this by field access, so it needs no setter.
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "text")
    Status status;

    @Column(name = "submitted_at")
    public @Nullable Instant submittedAt;

    @Column(name = "reviewed_at")
    public @Nullable Instant reviewedAt;

    /// When an admin last decided this request (approve, decline, send back, supersede, archive). A resubmit leaves it
    /// unchanged; null until the first admin decision.
    @Column(name = "last_decided_at")
    public @Nullable Instant lastDecidedAt;

    /// Keycloak user id of the reviewer.
    @Column(name = "reviewed_by")
    public @Nullable UUID reviewedBy;

    /// The latest `sendBack` or `reject` reason, which the requestor reads as the current ask. Each decision overwrites
    /// it; null before the first decision that carries a note.
    @Column(name = "last_decision_note", columnDefinition = "text")
    public @Nullable String lastDecisionNote;

    /// Returns the current lifecycle state.
    public Status status() {
        return status;
    }

    /// When an admin flagged this request for attention; null while it is not flagged. Orthogonal to [#status] —
    /// flagging never moves the lifecycle state, so it may sit alongside any status and clears on [#unflag] without
    /// disturbing it. Set only through [#flag], never directly.
    @Column(name = "flagged_at")
    public @Nullable Instant flaggedAt;

    /// Keycloak user id of the admin who flagged this request; null while it is not flagged.
    @Column(name = "flagged_by")
    public @Nullable UUID flaggedBy;

    /// The admin's reason for flagging this request; null while it is not flagged. Mandatory on [#flag] and cleared by
    /// [#unflag].
    @Column(name = "flagged_reason", columnDefinition = "text")
    public @Nullable String flaggedReason;

    /// Returns whether an admin currently has this request flagged for attention.
    public boolean isFlagged() {
        return flaggedAt != null;
    }

    /// Flags this request for admin attention: stamps [#flaggedAt], [#flaggedBy] and [#flaggedReason], leaving
    /// [#status] untouched. A marker any admin sees, distinct from the lifecycle itself.
    ///
    /// @param actorSub the Keycloak sub of the flagging admin
    /// @param reason   the mandatory reason, shown in every admin's tooltip
    /// @throws IllegalArgumentException      when `reason` is null or blank
    /// @throws MarkerAlreadyAppliedException when the request is already flagged
    /// @throws IllegalTransitionException    when the status is not flaggable per
    ///                                       [OnboardingLifecycle#isFlaggable] (documented dead code today: every status
    ///                                       the lifecycle can be in is flaggable)
    public void flag(UUID actorSub, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
        if (isFlagged()) {
            throw new MarkerAlreadyAppliedException("This request is already flagged.");
        }
        if (!OnboardingLifecycle.isFlaggable(status)) {
            throw new IllegalTransitionException(status, status);
        }
        flaggedAt = Instant.now();
        flaggedBy = actorSub;
        flaggedReason = reason;
    }

    /// Unflags this request: clears [#flaggedAt], [#flaggedBy] and [#flaggedReason]. [#status] is untouched.
    ///
    /// @throws MarkerAlreadyAppliedException when the request is not currently flagged
    public void unflag() {
        if (!isFlagged()) {
            throw new MarkerAlreadyAppliedException("This request is already unflagged.");
        }
        flaggedAt = null;
        flaggedBy = null;
        flaggedReason = null;
    }

    /// When an admin last sent the applicant a reminder; null while none has ever been sent. Orthogonal to
    /// [#status], like [#flaggedAt] — sending a reminder never moves the lifecycle state. Set only through
    /// [#sendReminder], never directly, and never cleared: each reminder simply overwrites the previous stamp.
    @Column(name = "last_reminder_at")
    public @Nullable Instant lastReminderAt;

    /// Keycloak user id of the admin who last sent a reminder; null while none has ever been sent.
    @Column(name = "last_reminder_by")
    public @Nullable UUID lastReminderBy;

    /// Returns whether this request is still live, meaning open per [OnboardingLifecycle#isOpen]. A reminder is only
    /// worth sending to an applicant who can still act on it, so this is the eligibility [#sendReminder] gates on.
    ///
    /// @apiNote Since COMP-572 archiving is a closing rather than a marker, so `Archived` fails this the same way every
    ///          other closed status does and there is no second condition to read.
    public boolean isLive() {
        return OnboardingLifecycle.isOpen(status);
    }

    /// Sends the applicant a reminder about this stalled request: stamps [#lastReminderAt] and
    /// [#lastReminderBy], leaving [#status] untouched. Admin-only, and refused once the request is no longer [#isLive].
    ///
    /// @param actorSub the Keycloak sub of the reminding admin
    /// @throws MarkerNotApplicableException when the request is not currently live
    public void sendReminder(UUID actorSub) {
        if (!isLive()) {
            throw new MarkerNotApplicableException(
                    "This request is closed, so there is nothing left to remind the applicant about.");
        }
        lastReminderAt = Instant.now();
        lastReminderBy = actorSub;
    }

    /// Permanently deletes this request: sets [#deleted], which every read excludes from then on. Irreversible, and
    /// refused on anything but a request whose [#status] is already `Archived`, so a delete is always the second of two
    /// separately confirmed admin actions.
    ///
    /// @apiNote `Archived` is the only status this admits — not every closed status. An `Approved` request admitted a
    ///          Participant and a `Declined` one is the record a re-application's evaluator warning reads, so neither is
    ///          something an admin may erase in one step.
    /// @throws MarkerNotApplicableException when the status is not `Archived`
    public void deletePermanently() {
        if (status != Status.Archived) {
            throw new MarkerNotApplicableException(
                    "An onboarding request may only be permanently deleted once it has been archived, not while "
                            + status + ".");
        }
        deleted = true;
    }

    /// Sets the state of a freshly registered request to `Created`, where it waits for the applicant to activate their
    /// account and submit.
    ///
    /// @apiNote Intake is an initial assignment rather than a lifecycle transition, so it bypasses [#transitionTo]. It
    ///          lives on the entity so the `status` field stays package-private.
    public void markCreated() {
        status = Status.Created;
    }

    /// Whether this `Created` request was filed against an already-claimed account's email and still waits for that
    /// account's owner to confirm or decline it. Set at intake only, through [#markAwaitingHolderConfirmation], and
    /// cleared by every transition out of `Created`, so a terminal request never reads as awaiting.
    @Column(name = "awaiting_holder_confirmation", nullable = false)
    public boolean awaitingHolderConfirmation;

    /// Why this request was cancelled when it was not the applicant's own withdrawal; null for a withdrawal and for
    /// every status other than `Cancelled`.
    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_reason", columnDefinition = "text")
    public @Nullable CancellationReason cancellationReason;

    /// Marks this freshly registered request as waiting for the owner of the claimed account it names to answer.
    public void markAwaitingHolderConfirmation() {
        awaitingHolderConfirmation = true;
    }

    /// The account owner accepts the request: clears the marker and moves `Created` -> `InProgress`.
    ///
    /// @throws MarkerNotApplicableException when the request is not awaiting holder confirmation
    public void confirmByHolder() {
        requireAwaitingHolderConfirmation();
        transitionTo(Status.InProgress);
        awaitingHolderConfirmation = false;
    }

    /// The account owner refuses the request: clears the marker and cancels it as [CancellationReason#HolderDeclined].
    ///
    /// @throws MarkerNotApplicableException when the request is not awaiting holder confirmation
    public void declineByHolder() {
        requireAwaitingHolderConfirmation();
        transitionTo(Status.Cancelled);
        awaitingHolderConfirmation = false;
        cancellationReason = CancellationReason.HolderDeclined;
    }

    private void requireAwaitingHolderConfirmation() {
        if (!awaitingHolderConfirmation) {
            throw new MarkerNotApplicableException("This request is not awaiting confirmation by the account holder.");
        }
    }

    /// Promotes a `Created` request to `InProgress` on the applicant's first authenticated read, a no-op once already
    /// past `Created` so the caller never has to check first. A request awaiting holder confirmation stays `Created`:
    /// reading it is not the owner's answer.
    ///
    /// @apiNote The sole promotion trigger is `GET /v1/onboarding-requests/mine` (COMP-410): a request whose applicant
    ///          never authenticates stays `Created` indefinitely.
    public void activate() {
        if (status == Status.Created && !awaitingHolderConfirmation) {
            transitionTo(Status.InProgress);
        }
    }

    /// Advances the lifecycle state to `next`, once [OnboardingLifecycle] allows the move from the current state.
    ///
    /// @throws IllegalTransitionException when `(current, next)` is not a legal edge
    public void transitionTo(Status next) {
        if (!OnboardingLifecycle.allows(status, next)) {
            throw new IllegalTransitionException(status, next);
        }
        status = next;
        awaitingHolderConfirmation = false;
    }
}
