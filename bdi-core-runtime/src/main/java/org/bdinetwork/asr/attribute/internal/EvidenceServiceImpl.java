package org.bdinetwork.asr.attribute.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.attribute.DocumentEvidenceRepository;
import org.bdinetwork.asr.attribute.EvidenceAudience;
import org.bdinetwork.asr.attribute.EvidenceDetailsSPI;
import org.bdinetwork.asr.attribute.EvidenceLifecycleAction;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.ReachedAttributes;
import org.bdinetwork.asr.attribute.dto.EvidenceCreatorResp;
import org.bdinetwork.asr.attribute.dto.EvidenceDetailsResp;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.attribute.entity.DocumentEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.attribute.exceptions.IllegalEvidenceTransitionException;
import org.bdinetwork.asr.attribute.internal.persistence.AttestationRepository;
import org.bdinetwork.asr.attribute.internal.persistence.EvidenceRepository;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentService;
import org.bdinetwork.asr.document.RetrievedDocument;
import org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature;
import org.jspecify.annotations.Nullable;

import static org.bdinetwork.asr.audit.Action.Added;
import static org.bdinetwork.asr.audit.Action.Deleted;
import static org.bdinetwork.asr.audit.Action.Modified;

import io.quarkus.arc.All;

/// The behaviour behind the [EvidenceService] seam: records evidence, guards the lifecycle status transitions, and
/// summarises control evidence for the onboarding read side. Callers pass context they have already resolved — a
/// [LegalEntityIdentifier], a request id — so the attribute module calls no onboarding behaviour.
///
/// @apiNote Ownership and authorization stay with the onboarding resource, which resolves the owning request and
///          identifier before calling here.
/// @implNote Every status-changing write goes through [#changeStatus], which writes the [AuditRecorder] trail.
@ApplicationScoped
public class EvidenceServiceImpl implements EvidenceService {

    private static final String AUDIT_ENTITY_TYPE = "Evidence";
    private static final String ATTESTATION_AUDIT_ENTITY_TYPE = "Attestation";

    private final List<EvidenceDetailsSPI> detailsProviders;
    private final EvidenceRepository evidences;
    private final AttestationRepository attestations;
    private final DocumentEvidenceRepository documentEvidences;
    private final DocumentService documentService;
    private final AuditRecorder auditRecorder;
    private final IdentityResolver identities;

    /// The evidence types that some [EvidenceDetailsSPI] treats as a control attestation, computed once from the
    /// discovered providers. [#evidenceDetailsFor] and [#latestControlEvidence] summarise over these types.
    private final List<String> controlEvidenceTypes;

    EvidenceServiceImpl(
            @All List<EvidenceDetailsSPI> detailsProviders,
            EvidenceRepository evidences,
            AttestationRepository attestations,
            DocumentEvidenceRepository documentEvidences,
            DocumentService documentService,
            AuditRecorder auditRecorder,
            IdentityResolver identities) {
        this.detailsProviders = detailsProviders;
        this.evidences = evidences;
        this.attestations = attestations;
        this.documentEvidences = documentEvidences;
        this.documentService = documentService;
        this.auditRecorder = auditRecorder;
        this.identities = identities;
        this.controlEvidenceTypes = detailsProviders.stream().flatMap(spi -> spi.controlEvidenceTypes().stream())
                .distinct()
                .toList();
    }

    @Override
    public Optional<Evidence> findAmongIdentifiers(Collection<LegalEntityIdentifier> identifiers, UUID evidenceId) {
        return evidences.findAmongIdentifiers(identifiers, evidenceId);
    }

    @Override
    @Transactional
    public boolean belongsToAny(
            Collection<LegalEntityIdentifier> identifiers,
            Collection<OnboardingDecisionAttribute> decisionAttributes,
            UUID evidenceId) {
        return evidences.belongsToAny(identifiers, decisionAttributes, evidenceId);
    }

    @Override
    @Transactional
    public Evidence record(
            LegalEntityIdentifier identifier,
            NewEvidence newEvidence,
            Collection<String> attestationTypes) {
        var evidence = newEvidence(newEvidence);
        identifier.addEvidence(evidence, attestationTypes);
        evidences.persist(evidence);
        return evidence;
    }

    @Override
    @Transactional
    public void link(
            LegalEntityIdentifier identifier,
            Evidence evidence,
            Collection<String> attestationTypes) {
        identifier.addEvidence(evidence, attestationTypes);
    }

    @Override
    @Transactional
    public Evidence record(
            OnboardingDecisionAttribute attribute,
            NewEvidence newEvidence,
            Collection<String> attestationTypes) {
        var evidence = newEvidence(newEvidence);
        attribute.addEvidence(evidence, attestationTypes);
        evidences.persist(evidence);
        return evidence;
    }

    /// Returns an unpersisted [Evidence] carrying every caller-supplied field of `newEvidence`.
    private static Evidence newEvidence(NewEvidence newEvidence) {
        var evidence = new Evidence();
        evidence.type = newEvidence.type();
        evidence.source = newEvidence.source();
        evidence.validationStatus = newEvidence.validationStatus();
        evidence.createdBy = newEvidence.createdBy();
        evidence.reason = newEvidence.reason();
        evidence.reasonCode = newEvidence.reasonCode();
        evidence.examinedEvidenceId = newEvidence.examinedEvidenceId();
        return evidence;
    }

    @Override
    @Transactional
    public void linkSignature(Evidence evidence, TermsAndConditionsSignature signature) {
        evidence.termsAndConditionsSignature = signature;
    }

    @Override
    @Transactional
    public void linkDocument(Evidence evidence, UUID documentId) {
        var docEvidence = new DocumentEvidence();
        docEvidence.evidence = evidence;
        docEvidence.documentId = documentId;
        docEvidence.createdBy = evidence.createdBy;
        documentEvidences.persist(docEvidence);
    }

    @Override
    @Transactional
    public List<EvidenceResp> listEvidence(LegalEntityIdentifier identifier, EvidenceAudience audience) {
        return identifier.getEvidences().stream().map(evidence -> toEvidenceResp(evidence, audience)).toList();
    }

    @Override
    @Transactional
    public List<EvidenceResp> listEvidence(OnboardingDecisionAttribute signed, EvidenceAudience audience) {
        return signed.getEvidences().stream().map(evidence -> toEvidenceResp(evidence, audience)).toList();
    }

    @Override
    public EvidenceResp toEvidenceResp(Evidence evidence, EvidenceAudience audience) {
        return EvidenceResp.from(evidence, detailsOf(evidence, audience), creatorOf(evidence, audience));
    }

    @Override
    public Map<String, Object> detailsOf(UUID evidenceId, EvidenceAudience audience) {
        return evidences.findByIdOptional(evidenceId).map(evidence -> detailsOf(evidence, audience)).orElse(Map.of());
    }

    /// The details the first provider supporting `evidence`'s type reports, empty when none does.
    private Map<String, Object> detailsOf(Evidence evidence, EvidenceAudience audience) {
        for (var provider : detailsProviders) {
            if (provider.supports(evidence.type)) {
                return provider.getDetails(evidence, audience);
            }
        }
        return Map.of();
    }

    /// The user who recorded `evidence`, as far as the identity provider can name them. Null when no user is recorded,
    /// or when `audience` may not see names: that reader learns only the source.
    private @Nullable EvidenceCreatorResp creatorOf(Evidence evidence, EvidenceAudience audience) {
        if (evidence.createdBy == null || !audience.namesAssociationAdmins()) {
            return null;
        }
        return EvidenceCreatorResp.of(evidence.createdBy, identities.resolve(evidence.createdBy));
    }

    @Override
    @Transactional
    public RetrievedDocument downloadDocument(
            OnboardingDecisionAttribute signed,
            UUID evidenceId,
            CallerContext caller) {
        var evidence = evidences.findAmongAttributes(new ReachedAttributes(List.of(), List.of(signed)), evidenceId)
                .orElseThrow(() -> new NotFoundException("No evidence with id " + evidenceId));
        var docEv = documentEvidences.find("evidence", evidence).firstResultOptional()
                .orElseThrow(() -> new NotFoundException("No document linked to evidence " + evidenceId));
        return documentService.readTrusted(caller, docEv.documentId, evidenceId);
    }

    @Override
    @Transactional
    public Map<UUID, Set<UUID>> evidenceIdsByDocument(Collection<UUID> evidenceIds) {
        if (evidenceIds.isEmpty()) {
            return Map.of();
        }
        var documentIds = documentEvidences.list("evidence.id in ?1", List.copyOf(evidenceIds)).stream()
                .map(docEv -> docEv.documentId).distinct().toList();
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        return documentEvidences.list("documentId in ?1", documentIds).stream()
                .collect(Collectors.groupingBy(docEv -> docEv.documentId,
                        Collectors.mapping(docEv -> docEv.evidence.id, Collectors.toSet())));
    }

    @Override
    @Transactional
    public void changeStatus(UUID evidenceId, Evidence.Status target, @Nullable String reason, String actor) {
        var evidence = evidences.findByIdOptional(evidenceId)
                .orElseThrow(() -> new NotFoundException("No evidence with id " + evidenceId));
        var from = evidence.validationStatus;
        if (from == target) {
            return;
        }
        evidence.validationStatus = target;
        evidences.persist(evidence);
        auditRecorder.record(AUDIT_ENTITY_TYPE, evidence.id.toString(), Modified, actor,
                reason,
                new StatusChange("validationStatus", from.name(), target.name(), reason));
    }

    @Override
    @Transactional
    public void transition(
            ReachedAttributes reached,
            UUID evidenceId,
            EvidenceLifecycleAction action,
            String reason,
            Actor actor) {
        var evidence = evidences.findAmongAttributes(reached, evidenceId)
                .orElseThrow(() -> new NotFoundException(
                        "No evidence with id " + evidenceId + " found among the given attributes"));

        var target = EvidenceLifecycle.transition(evidence.validationStatus, action)
                .orElseThrow(() -> new IllegalEvidenceTransitionException(evidence.validationStatus, action));

        changeStatus(evidenceId, target, reason, actor.sub().toString());
    }

    @Override
    @Transactional
    public void removeAttestation(ReachedAttributes reached, UUID evidenceId, UUID attestationId, Actor actor) {
        var attestation = attestations.findByIdOptional(attestationId)
                .filter(found -> found.evidence.id.equals(evidenceId))
                .filter(found -> found.attestsAnyOf(reached))
                .orElseThrow(() -> new NotFoundException("No attestation with id " + attestationId + " of evidence "
                        + evidenceId + " found among the given attributes"));

        attestation.attribute().removeAttestation(attestation);
        auditRecorder.record(ATTESTATION_AUDIT_ENTITY_TYPE, attestation.id.toString(), Deleted,
                actor.sub().toString(),
                null,
                new AttestationRemoval(evidenceId, attestation.attributeId(), attestation.attestationType));
    }

    @Override
    @Transactional
    public @Nullable EvidenceDetailsResp evidenceDetailsFor(
            Collection<LegalEntityIdentifier> identifiers,
            EvidenceAudience audience) {
        return evidences.latestByIdentifiersAndTypes(identifiers, controlEvidenceTypes)
                .map(evidence -> of(evidence, audience)).orElse(null);
    }

    @Override
    @Transactional
    public Map<UUID, EvidenceDetailsResp> latestControlEvidence(
            Map<UUID, ? extends Collection<LegalEntityIdentifier>> identifiersByRequestId) {
        var allIdentifiers = identifiersByRequestId.values().stream().flatMap(Collection::stream).toList();
        var latestByIdentifier = evidences.latestByIdentifiersAndTypesGrouped(allIdentifiers, controlEvidenceTypes);
        var summaries = new HashMap<UUID, EvidenceDetailsResp>();
        for (var entry : identifiersByRequestId.entrySet()) {
            entry.getValue().stream().map(latestByIdentifier::get).filter(Objects::nonNull)
                    .max(Comparator.comparing(evidence -> evidence.createdAt))
                    .ifPresent(latest -> summaries.put(entry.getKey(), of(latest, EvidenceAudience.Admin)));
        }
        return summaries;
    }

    @Override
    @Transactional
    public Optional<Evidence> replaceableDocumentEvidence(LegalEntityIdentifier identifier, String evidenceType) {
        return evidences.latestByIdentifierTypeAndStatuses(identifier, evidenceType, REPLACEABLE_STATUSES);
    }

    @Override
    @Transactional
    public void supersede(Evidence predecessor, Evidence successor) {
        predecessor.supersededAt = Instant.now();
        predecessor.supersededByEvidenceId = successor.id;
        evidences.persist(predecessor);
    }

    @Override
    @Transactional
    public void auditUpload(
            Evidence evidence,
            UUID documentId,
            String fileName,
            @Nullable Evidence superseded,
            Actor actor) {
        auditRecorder.record(AUDIT_ENTITY_TYPE, evidence.id.toString(), Added, actor.sub().toString(),
                null,
                new Upload(fileName, documentId, superseded != null ? superseded.id : null));
    }

    private EvidenceDetailsResp of(Evidence evidence, EvidenceAudience audience) {
        var spi = detailsProviders.stream().filter(provider -> provider.supports(evidence.type)).findFirst();

        String assuranceLevel = spi.map(provider -> provider.getAssuranceLevel(evidence)).orElse(null);
        Map<String, Object> details = spi.map(provider -> provider.getDetails(evidence, audience))
                .orElseGet(HashMap::new);

        return EvidenceDetailsResp.of(evidence, assuranceLevel, details);
    }
}
