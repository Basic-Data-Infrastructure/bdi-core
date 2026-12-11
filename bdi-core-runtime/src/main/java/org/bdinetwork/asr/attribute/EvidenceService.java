package org.bdinetwork.asr.attribute;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.attribute.dto.EvidenceDetailsResp;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.attribute.exceptions.IllegalEvidenceTransitionException;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.RetrievedDocument;
import org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature;
import org.jspecify.annotations.Nullable;

/// The attribute module's seam: records evidence, drives its lifecycle, and reads the control-evidence summary. Every
/// method takes already-resolved context, so the caller resolves the owning request and the target attribute, and
/// decides who may see or change the evidence, before calling.
///
/// @apiNote How this seam relates to the onboarding module and the verification
///          providers: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface EvidenceService {

    /// The verdicts that leave evidence no longer standing, so new evidence of its type may supersede it. A `Pending`
    /// or `Approved` piece still stands.
    Set<Evidence.Status> REPLACEABLE_STATUSES = Set.of(Evidence.Status.Rejected, Evidence.Status.Expired);

    /// Returns whether `evidence` may be superseded by new evidence of its type: it is live, neither deleted nor
    /// already superseded, and its status is one of [#REPLACEABLE_STATUSES].
    static boolean isReplaceable(Evidence evidence) {
        return !evidence.deleted && evidence.supersededAt == null
                && REPLACEABLE_STATUSES.contains(evidence.validationStatus);
    }

    /// Records a new piece of evidence against `identifier`, attesting each of `attestationTypes` to it.
    ///
    /// @param attestationTypes the types [AttestationTypeResolver] resolves for the evidence type and the request's
    ///                         Intake Country
    /// @return the persisted [Evidence], which a caller such as a marketplace satellite may extend with its own
    ///         specialised row via a `@OneToOne`
    /// @throws IllegalArgumentException when `attestationTypes` is empty
    Evidence record(LegalEntityIdentifier identifier, NewEvidence newEvidence, Collection<String> attestationTypes);

    /// Links an already-recorded [Evidence] to `identifier`, attesting each of `attestationTypes` to it.
    ///
    /// @param attestationTypes the types [AttestationTypeResolver] resolves for the evidence type and the request's
    ///                         Intake Country
    /// @throws IllegalArgumentException when `attestationTypes` is empty
    void link(LegalEntityIdentifier identifier, Evidence evidence, Collection<String> attestationTypes);

    /// Records a new piece of evidence against an Onboarding Decision Attribute, attesting each of `attestationTypes`
    /// to it.
    ///
    /// @param attestationTypes the types [AttestationTypeResolver] resolves for the evidence type and the request's
    ///                         Intake Country
    /// @throws IllegalArgumentException when `attestationTypes` is empty
    Evidence record(
            OnboardingDecisionAttribute attribute,
            NewEvidence newEvidence,
            Collection<String> attestationTypes);

    /// Links an already-recorded [Evidence] of type `TermsAndConditionsSignature` to its signature.
    void linkSignature(Evidence evidence, TermsAndConditionsSignature signature);

    /// Links an already-recorded [Evidence] of type `Document` to a stored document.
    void linkDocument(Evidence evidence, UUID documentId);

    /// Returns all evidence for `identifier`, each entry enriched with its specialised details from the discovered
    /// `EvidenceDetailsSPI` providers, as `audience` may see them.
    List<EvidenceResp> listEvidence(LegalEntityIdentifier identifier, EvidenceAudience audience);

    /// Returns all evidence for a signed Terms and Conditions attribute, enriched as in
    /// [#listEvidence(LegalEntityIdentifier, EvidenceAudience)].
    List<EvidenceResp> listEvidence(OnboardingDecisionAttribute signed, EvidenceAudience audience);

    /// Maps one [Evidence] to its response view, enriched with its specialised details and, for an audience that may
    /// see association admins, the user who recorded it as far as the identity provider can name them. A view leaves out
    /// every detail its provider hides from `audience` (see [EvidenceDetailsSPI#hiddenDetails(EvidenceAudience)]).
    EvidenceResp toEvidenceResp(Evidence evidence, EvidenceAudience audience);

    /// Returns the specialised details of the evidence `evidenceId` names, as `audience` may see them: the
    /// [EvidenceResp#details()] of [#toEvidenceResp] without the rest of the response, for a reader holding only an
    /// [EvidenceView].
    ///
    /// @return the details, empty when no provider supports the evidence's type or no such evidence exists
    Map<String, Object> detailsOf(UUID evidenceId, EvidenceAudience audience);

    /// Returns the document linked to an evidence of `signed`, without the document module's own uploader/admin gate.
    ///
    /// @apiNote For onboarding's compliance download endpoint, which authorizes at request level and passes the
    ///          request's own T&C-signed attribute: evidence attesting to anything else is out of scope.
    /// @param caller the reader, recorded on the document's `Viewed` audit record
    /// @return the document metadata plus its byte stream
    /// @throws NotFoundException when no such evidence exists among `signed`'s evidence, or no document is linked to it;
    ///                           the two are indistinguishable and no audit record is written
    RetrievedDocument downloadDocument(OnboardingDecisionAttribute signed, UUID evidenceId, CallerContext caller);

    /// Returns each document linked to the given evidence, mapped to every evidence linked to that document — including
    /// evidence outside `evidenceIds`, so a caller can tell a document it alone holds from one it shares.
    ///
    /// @param evidenceIds the evidence ids to resolve; evidence with no linked document contributes nothing
    Map<UUID, Set<UUID>> evidenceIdsByDocument(Collection<UUID> evidenceIds);

    /// Changes an evidence's status. Does nothing when `target` equals the current status: no transition, no audit
    /// record.
    ///
    /// @implSpec On a change, persist the new status and write one audit record naming the actor, the evidence, and the
    ///           old and new status.
    /// @throws NotFoundException when no such evidence exists
    void changeStatus(UUID evidenceId, Evidence.Status target, @Nullable String reason, String actor);

    /// Transitions an evidence's status through the evidence lifecycle, scoped to the attributes it must attest.
    ///
    /// Only the evidence's status changes: its attestations gain or lose support with it, and no attribute's
    /// `validationStatus` moves.
    ///
    /// @param reached the attributes of the owning request (or other aggregate) whose evidence the caller may act on
    /// @param reason  the admin's reason for the transition, recorded on the audit trail
    /// @throws NotFoundException                  when the evidence attests none of `reached`
    /// @throws IllegalEvidenceTransitionException when `action` is not legal from the current status
    void transition(
            ReachedAttributes reached,
            UUID evidenceId,
            EvidenceLifecycleAction action,
            String reason,
            Actor actor);

    /// Returns a request's control-evidence summary: its latest control evidence reduced to
    /// type/matched/flagged/assurance/when/details, the details as `audience` may see them.
    ///
    /// @param identifiers the identifiers the request holds, resolved by the caller
    /// @return the summary, or null when no step-up has happened yet
    @Nullable
    EvidenceDetailsResp evidenceDetailsFor(Collection<LegalEntityIdentifier> identifiers, EvidenceAudience audience);

    /// Returns the control-evidence summary of [#evidenceDetailsFor] for many requests at once, for the back-office
    /// list view, so as an [EvidenceAudience#Admin] sees it.
    ///
    /// @param identifiersByRequestId each request's own held identifiers, keyed by request id and resolved by the caller
    /// @return one entry per requested id that has control evidence; a request without any is simply absent from the map
    Map<UUID, EvidenceDetailsResp> latestControlEvidence(
            Map<UUID, ? extends Collection<LegalEntityIdentifier>> identifiersByRequestId);

    /// The audit payload this module records for a status change: the evidence field that changed, and its old and new
    /// values.
    ///
    /// @apiNote Part of the seam so callers and characterization tests can read back what `AuditRecorder` serialized.
    record StatusChange(String field, String from, String to, @Nullable String reason) {

        /// A status change that records no reason.
        public StatusChange(String field, String from, String to) {
            this(field, from, to, null);
        }
    }

    /// The audit payload this module records for a document upload: the stored file, and the evidence it replaces when
    /// it is a replacement rather than a first upload.
    ///
    /// @apiNote Part of the seam so callers and characterization tests can read back what `AuditRecorder` serialized.
    record Upload(String fileName, UUID documentId, @Nullable UUID supersededEvidenceId) {
    }

    /// The audit payload this module records when one attestation is removed: the evidence, the attribute it attested,
    /// and under which Attestation Type.
    ///
    /// @apiNote Part of the seam so callers and characterization tests can read back what `AuditRecorder` serialized.
    record AttestationRemoval(UUID evidenceId, UUID attributeId, String attestationType) {
    }

    /// Removes the attestation `attestationId` of evidence `evidenceId` and audits the removal; the evidence, its
    /// status and its other attestations stay.
    ///
    /// @param reached the attributes of the owning request whose evidence the caller may act on, as for [#transition]
    /// @throws NotFoundException when the attestation does not belong to that evidence, or attests none of `reached`
    void removeAttestation(
            ReachedAttributes reached,
            UUID evidenceId,
            UUID attestationId,
            Actor actor);

    /// Returns the evidence with `evidenceId` when it attests one of `identifiers`.
    ///
    /// @apiNote For a pure membership question use [#belongsToAny].
    /// @param identifiers the identifiers the caller has already resolved as belonging to the owning request
    /// @return the evidence, or empty when none of `identifiers` holds it
    Optional<Evidence> findAmongIdentifiers(Collection<LegalEntityIdentifier> identifiers, UUID evidenceId);

    /// Returns whether `evidenceId` is evidence anchored on any of `identifiers` or `decisionAttributes`.
    ///
    /// @apiNote For validating a reference to evidence without gaining the ability to act on it. The caller resolves
    ///          which identifiers and decision attributes its request holds; this module never reaches for that itself.
    boolean belongsToAny(
            Collection<LegalEntityIdentifier> identifiers,
            Collection<OnboardingDecisionAttribute> decisionAttributes,
            UUID evidenceId);

    /// Returns the newest evidence of `evidenceType` recorded against `identifier` that [#isReplaceable] admits.
    ///
    /// @apiNote The Replace flow uses this to find what a new document upload should supersede. Scoped to the upload's
    ///          own type: superseding evidence of another type would erase what it attests, such as an automatic
    ///          register extract's "not found", which a mandate cannot stand in for. A `Pending` or `Approved`
    ///          predecessor is left alone.
    /// @return the predecessor to supersede, empty when the identifier holds none
    Optional<Evidence> replaceableDocumentEvidence(LegalEntityIdentifier identifier, String evidenceType);

    /// Marks `predecessor` superseded by `successor`, recording when and by what — the predecessor row is kept, not
    /// deleted, so an admin can still see what a Replace overwrote.
    void supersede(Evidence predecessor, Evidence successor);

    /// Writes the audit record of a document upload: one `Added` record against `evidence`, naming the uploader, the
    /// file and the evidence it supersedes, if any.
    ///
    /// @implSpec Joins the caller's transaction, so a failing audit write fails the upload and leaves no evidence row.
    /// @param superseded the evidence this upload replaces, or null for a first upload
    void auditUpload(Evidence evidence, UUID documentId, String fileName, @Nullable Evidence superseded, Actor actor);
}
