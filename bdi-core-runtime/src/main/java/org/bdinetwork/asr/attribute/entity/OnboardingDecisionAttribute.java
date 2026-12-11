package org.bdinetwork.asr.attribute.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.persistence.MetaEntity;

/// One Onboarding Decision Attribute of a request (ADR-00032 §1): the admin's answer to one declared
/// [BooleanAttributeId], opened `Pending` at submit — or, for [#TERMS_AND_CONDITIONS_ACCEPTED], at signing, carrying the
/// signature evidence — and moved by the answer and the approve fill; or an admin judgement of one check, flagged
/// [#judgement].
///
/// This row carries no outbound reference to the `org.bdinetwork.asr.onboarding.entity.OnboardingRequest` or
/// `org.bdinetwork.asr.participant.entity.Participant` that holds it — either reaches it through its own join entity
/// instead
/// ([org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute], `participant.entity.ParticipantDecisionAttribute`),
/// so this row survives independently of both and is never cascade-deleted by either aggregate. The request-scoped
/// uniqueness invariant — at most one join row flagged live per request and [#type] — is enforced on the onboarding-side
/// join table, which is what actually carries the request reference; see that entity's javadoc for why.
@Entity
@Table(name = "onboarding_decision_attribute")
public class OnboardingDecisionAttribute extends MetaEntity implements AttributeWithEvidence {

    /// The [#type] of the decision row the Terms and Conditions signature is recorded on: signing creates it, and the
    /// admin answers it like any other declared decision.
    public static final String TERMS_AND_CONDITIONS_ACCEPTED = "terms-and-conditions-accepted";

    @Id
    @GeneratedValue
    @Column(name = "onboarding_decision_attribute_id")
    public UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false, columnDefinition = "text")
    public Status validationStatus = Status.Pending;

    // Oldest attestation first, so getEvidences() hands back one order on every load path, batch fetches included.
    @OneToMany(mappedBy = "onboardingDecisionAttribute", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC, id ASC")
    private List<Attestation> attestations = new ArrayList<>();

    @Override
    public void addEvidence(Evidence evidence, Collection<String> attestationTypes) {
        for (String type : Attestation.requireTypes(attestationTypes)) {
            if (!Attestation.attests(attestations, evidence, type)) {
                attestations.add(Attestation.of(evidence, this, type));
            }
        }
    }

    @Override
    public void removeEvidence(Evidence evidence) {
        attestations.removeIf(attestation -> attestation.evidence == evidence);
    }

    @Override
    public void removeAttestation(Attestation attestation) {
        attestations.removeIf(existing -> existing.id.equals(attestation.id));
    }

    @Override
    public List<Evidence> getEvidences() {
        return Attestation.evidencesOf(attestations);
    }

    @Override
    public List<Attestation> getAttestations() {
        return List.copyOf(attestations);
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public Status getValidationStatus() {
        return validationStatus;
    }

    @Override
    public void setValidationStatus(Status status) {
        this.validationStatus = status;
    }

    /// The decision's stable id, e.g. `terms-and-conditions-accepted` — or, on a judgement row, the check id the
    /// judgement was recorded against, e.g. `register.manual-judgement`.
    @Column(name = "type", nullable = false)
    public String type;

    /// Marks this row as an admin-judgement attribute: [#type] holds the judged check's id, and the verdict lives on
    /// its evidence rather than in [#validationStatus].
    ///
    /// @apiNote A judgement's `type` is an open-ended check id, so this flag is what tells the row kinds apart —
    ///          including when a check id equals a declared decision id. `findAnswer`/`answersByDecisionId` exclude a
    ///          judgement row on it, and the live-pointer index on the request's join rows is split on the join's copy
    ///          of it: `uq_onboarding_decision_attribute_live` covers the false half and
    ///          `uq_onboarding_decision_attribute_live_judgement` the true half, each over (`onboardingRequest`, `type`)
    ///          where the join is live. Each gives at most one judgement ATTRIBUTE ROW per check per request, which is
    ///          weaker than at most one live judgement: the verdicts are [Evidence] rows on that attribute, and that
    ///          invariant is the judgement write path's, which locks this row before it looks for a live verdict.
    @Column(name = "is_judgement", nullable = false)
    public boolean judgement;

    /// Returns this judgement attribute's live evidence: the recorded verdict currently in force, meaning not
    /// soft-deleted, not superseded, and not [Evidence.Status#Expired].
    ///
    /// @implSpec At most one such row exists: the judgement write path locks this row before it records a verdict.
    /// @apiNote The judgement write path's reader: it answers "is there already a live verdict" before a new judgement
    ///          is recorded, and finds the verdict an expiry acts on. The judgement-backed
    ///          [org.bdinetwork.asr.onboarding.OnboardingCheck] implementations do not call it; they apply the same
    ///          in-force rule through their own attestation read.
    public Optional<Evidence> liveJudgementEvidence() {
        return getEvidences().stream().filter(e -> EvidenceTypes.ADMIN_JUDGEMENT.equals(e.type))
                .filter(e -> !e.deleted && e.supersededAt == null && e.validationStatus != Evidence.Status.Expired)
                .findFirst();
    }
}
