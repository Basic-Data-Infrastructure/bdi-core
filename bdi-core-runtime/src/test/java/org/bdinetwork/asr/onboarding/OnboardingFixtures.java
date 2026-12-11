package org.bdinetwork.asr.onboarding;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import org.awaitility.Awaitility;
import org.bdinetwork.asr.attribute.AttestationType;
import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.DocumentEvidenceRepository;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.entity.DocumentEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.attribute.entity.RegisterExtract;
import org.bdinetwork.asr.attribute.internal.persistence.AttestationRepository;
import org.bdinetwork.asr.attribute.internal.persistence.EvidenceRepository;
import org.bdinetwork.asr.attribute.internal.persistence.LegalEntityIdentifierRepository;
import org.bdinetwork.asr.attribute.internal.persistence.RegisterExtractRepository;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentTypes;
import org.bdinetwork.asr.document.NewDocument;
import org.bdinetwork.asr.governance.internal.persistence.TermsAndConditionsRepository;
import org.bdinetwork.asr.governance.internal.persistence.TermsAndConditionsSignatureRepository;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.CheckOverrideReq;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequestLegalEntityIdentifier;
import org.bdinetwork.asr.onboarding.internal.EnrichmentInFlight;
import org.bdinetwork.asr.onboarding.internal.EnrichmentRunRecord;
import org.bdinetwork.asr.onboarding.internal.persistence.EnrichmentRunRecordRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingNoteRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestLegalEntityIdentifierRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.entity.ParticipantDecisionAttribute;
import org.bdinetwork.asr.participant.entity.ParticipantLegalEntityIdentifier;
import org.bdinetwork.asr.participant.internal.persistence.ContactRepository;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntity;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantDecisionAttributeRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantLegalEntityIdentifierRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.SystemRepository;
import org.hibernate.SessionFactory;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

import io.quarkus.narayana.jta.QuarkusTransaction;

/// The one test-side owner of persisted onboarding state: "give me an Onboarding Request in state X with
/// identifiers Y", plus the read-back and wipe surfaces the DB-backed tests assert through. Seeding walks the entity's
/// legal lifecycle edges (ADR-00012) and only the persistence itself touches `internal.persistence` — the single
/// sanctioned place, so a persistence reshape lands here instead of in every test class.
///
/// @apiNote Inject into a `@QuarkusTest` and seed with `fixtures.aRequest().ownedBy(owner).in(Status.NeedsReview)`. A
///          request seeded past submit holds a decision row per declared decision, as the real verbs leave it:
///          `Verified` once Approved or Archived, `Pending` in every other state. Defaults give a submittable NL
///          request: an address, accepted consortium terms, and one fresh **verified** KvK identifier, which satisfies
///          the resolved NL evaluator's checks above `ADVISORY` and stays clear of the partial unique index
///          `uq_onboarding_open_identifier` across the shared DevServices Postgres.
@ApplicationScoped
public class OnboardingFixtures {

    /// Mirrors the marketplace signing-authority plugin's check id (`TermsSignatoryAuthorizedCheck.CHECK_ID`); Core's
    /// tests cannot import the plugin, so a rename there must be repeated here.
    private static final String SIGNATORY_AUTHORIZED_CHECK_ID = "terms.signatory-authorized";

    /// Mirrors the "Mandate" evidence type of Core's `DefaultEvidenceTypeCatalogue` and the marketplace document
    /// plugin's `DocumentEvidenceTypes.EVIDENCE_TYPE`.
    private static final String MANDATE_EVIDENCE_TYPE = "Mandate";

    private static final Duration ENRICHMENT_SETTLE_TIMEOUT = Duration.ofSeconds(20);

    @Inject
    EnrichmentInFlight enrichmentInFlight;

    /// The reason [#APPROVE_WITH_REASON] carries.
    public static final String APPROVE_REASON = "Register extract and signatory checked by hand";

    /// An approve that also overrides `terms.signatory-authorized`, for a request seeded without signing authority:
    /// that check is `BLOCKS` on accept, so such a request cannot be approved without the override.
    public static final ApproveOnboardingReq APPROVE_OVERRIDING_SIGNING_AUTHORITY = new ApproveOnboardingReq(
            APPROVE_REASON,
            List.of(new CheckOverrideReq(SIGNATORY_AUTHORIZED_CHECK_ID,
                    "Signatory checked by hand")));

    /// An approve carrying a reason. A seeded request leaves decisions advised against, so the approve fills them as
    /// overrides, which need one.
    public static final ApproveOnboardingReq APPROVE_WITH_REASON = new ApproveOnboardingReq(APPROVE_REASON, List.of());

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");
    /// The states a request can hold before its submit, and so the ones that cannot carry a `submittedAt`.
    private static final Set<Status> PRE_SUBMIT_STATES = EnumSet.of(Status.Created, Status.InProgress);
    /// The states whose seed carries the decision rows approve leaves: every one filled to `Verified`.
    private static final Set<Status> APPROVED_STATES = EnumSet.of(Status.Approved, Status.Archived);
    /// Backs [#uniqueKvkNumber]. A System property, not a static field: Quarkus gives each `@TestProfile` its own
    /// classloader, so a static counter restarts at zero per app instance while the dev-services Keycloak and Postgres
    /// live on for the whole JVM. That handed the same KvK — and so the same derived organization alias — to two test
    /// classes, and the second admission died on a Keycloak HTTP 409. `System` is bootstrap-loaded, so it
    /// survives the split.
    private static final String KVK_SEQUENCE_PROPERTY = "asr.test.kvk-sequence";

    @Inject
    OnboardingRequestRepository requests;

    @Inject
    OnboardingNoteRepository notes;

    @Inject
    OnboardingDecisionAttributeRepository decisionAcceptances;

    @Inject
    OnboardingRequestDecisionAttributeRepository decisionAttributeRequestJoins;

    @Inject
    ParticipantDecisionAttributeRepository decisionAttributeParticipantJoins;

    @Inject
    AuditRecordRepository auditRecords;

    @Inject
    EnrichmentRunRecordRepository enrichmentRuns;

    @Inject
    LegalEntityIdentifierRepository identifiers;

    @Inject
    OnboardingRequestLegalEntityIdentifierRepository requestIdentifierJoins;

    @Inject
    ParticipantLegalEntityIdentifierRepository participantIdentifierJoins;

    @Inject
    TermsAndConditionsSignatureRepository tcSignatures;

    @Inject
    TermsAndConditionsRepository tcRepository;

    @Inject
    org.bdinetwork.asr.document.DocumentService documentService;

    @Inject
    EvidenceRepository evidences;

    @Inject
    AttestationRepository attestations;

    @Inject
    DocumentEvidenceRepository documentEvidences;

    /// Cleanup hooks an association assembly contributes for tables its own plugins fill; see [CleanupContributor].
    @Inject
    Instance<CleanupContributor> cleanupContributors;

    @Inject
    TermsAndConditionsSignatureRepository termsSignatures;

    @Inject
    RegisterExtractRepository registerExtracts;

    @Inject
    ParticipantRepository participants;

    @Inject
    LegalEntityRepository legalEntities;

    @Inject
    ContactRepository contacts;

    @Inject
    SystemRepository systems;

    /// `Instance<SessionFactory>`, not a direct field injection: the `fast` rung's no-docker profile deactivates the
    /// persistence unit (`quarkus.hibernate-orm.active=false`), and a direct `@Inject SessionFactory` field is validated
    /// eagerly against that inactive bean the moment ANY test class injecting this fixture boots — failing every one of
    /// them at startup, not just the handful that call
    /// [#statementCountLoadingRequestsWithDecisionAttributes]. `Instance` defers resolution to that one call site.
    @Inject
    Instance<SessionFactory> sessionFactory;

    @Inject
    AttestationTypeResolver attestationTypes;

    @Inject
    OnboardingEnrichment enrichment;

    /// Starts a seed; finish with [Seed#in] to persist.
    public Seed aRequest() {
        return new Seed();
    }

    private static final AtomicInteger DOCUMENT_KVK_SEQUENCE = new AtomicInteger(40_000_000);

    /// The ids a document read goes through.
    public record DocumentSeed(UUID requestId, UUID identifierId, UUID evidenceId, UUID documentId) {
    }

    /// An in-progress request owned by `owner`, holding one document evidence whose document was uploaded by `owner`.
    public DocumentSeed aRequestWithDocument(UUID owner, String fileName, String content) {
        var ids = anInProgressRequestWithIdentifier(owner);
        return attachDocument(ids.requestId(), ids.identifierId(), owner, fileName, content);
    }

    /// An in-progress request owned by `owner` whose one document evidence links the already stored `documentId`, so
    /// the document is shared with every other request that links it — the shape of the current Terms and
    /// Conditions document.
    public DocumentSeed aRequestLinkingDocument(UUID owner, UUID documentId) {
        var ids = anInProgressRequestWithIdentifier(owner);
        return QuarkusTransaction.requiringNew()
                .call(() -> linkDocument(ids.requestId(), ids.identifierId(), owner, documentId));
    }

    /// An in-progress request owned by `owner` carrying a T&C-signed attribute whose signature evidence is linked to a
    /// freshly stored document — what the signing path records. The seed's `evidenceId` is that compliance evidence;
    /// `identifierId` is the request's identifier.
    public DocumentSeed aRequestWithComplianceDocument(UUID owner, String fileName, String content) {
        var ids = anInProgressRequestWithIdentifier(owner);
        return QuarkusTransaction.requiringNew().call(() -> {
            var document = documentService.store(new CallerContext(owner, Set.of()),
                    new NewDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", fileName, null),
                    new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
            var request = requests.findById(ids.requestId());
            signTerms(request, Evidence.Status.Pending);
            requests.flush();
            var signature = Objects.requireNonNull(request.termsAndConditionsSigned()).getEvidences().iterator().next();
            var link = new DocumentEvidence();
            link.evidence = signature;
            link.documentId = document.id();
            link.createdBy = owner;
            documentEvidences.persist(link);
            return new DocumentSeed(ids.requestId(), ids.identifierId(), signature.id, document.id());
        });
    }

    /// Adds one more document evidence to an identifier of an existing request.
    public DocumentSeed attachDocument(
            UUID requestId,
            UUID identifierId,
            UUID uploader,
            String fileName,
            String content) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var document = documentService.store(new CallerContext(uploader, Set.of()),
                    new NewDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", fileName, null),
                    new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
            return linkDocument(requestId, identifierId, uploader, document.id());
        });
    }

    private record RequestIds(UUID requestId, UUID identifierId) {
    }

    private RequestIds anInProgressRequestWithIdentifier(UUID owner) {
        var request = new OnboardingRequest();
        request.applicantUserId = owner;
        request.markCreated();
        request.transitionTo(OnboardingRequest.Status.InProgress);
        request.submittedAt = Instant.now();
        var identifier = new LegalEntityIdentifier();
        identifier.identifierUri = IdentifierUri.of("urn:iso6523:0106:" + DOCUMENT_KVK_SEQUENCE.incrementAndGet());
        request.addIdentifier(identifier);
        QuarkusTransaction.requiringNew().run(() -> {
            identifiers.persist(identifier);
            requests.persist(request);
        });
        return new RequestIds(request.id, identifier.id);
    }

    private DocumentSeed linkDocument(UUID requestId, UUID identifierId, UUID uploader, UUID documentId) {
        var identifier = identifiers.findById(identifierId);
        var evidence = new Evidence();
        evidence.type = MANDATE_EVIDENCE_TYPE;
        evidence.validationStatus = Evidence.Status.Pending;
        evidence.source = Evidence.Source.ByParticipant;
        evidence.createdBy = uploader;
        identifier.addEvidence(evidence, Set.of(AttestationType.SIGNATORY));
        evidences.persist(evidence);
        var link = new DocumentEvidence();
        link.evidence = evidence;
        link.documentId = documentId;
        link.createdBy = uploader;
        documentEvidences.persist(link);
        return new DocumentSeed(requestId, identifierId, evidence.id, documentId);
    }

    /// Attaches a signed-terms attribute to a request a test built by hand rather than through [Seed], carrying a
    /// signature an administrator already accepted. Anonymous intake carries no terms — the applicant ticks them in the
    /// wizard's Step 3 — so a hand-rolled request that means to be submittable and approvable has to say so,
    /// `terms.signed` being `submitObs=BLOCKS` and `terms.signature-accepted` `acceptObs=BLOCKS`.
    public static OnboardingRequest acceptTerms(OnboardingRequest request) {
        return approveSigningAuthority(signTerms(request, Evidence.Status.Approved));
    }

    /// Records the administrator's approving judgement on `terms.signatory-authorized`, the composition of the
    /// eHerkenning and mandate paths. `acceptObs=BLOCKS` there, so a request that means to be approvable carries one
    /// unless the test is about signing authority itself; the paths' evidence is that subject's own fixture.
    public static OnboardingRequest approveSigningAuthority(OnboardingRequest request) {
        var judgement = new OnboardingDecisionAttribute();
        judgement.type = SIGNATORY_AUTHORIZED_CHECK_ID;
        judgement.judgement = true;
        request.addDecisionAttribute(judgement);
        var verdict = new Evidence();
        verdict.type = EvidenceTypes.ADMIN_JUDGEMENT;
        verdict.source = Evidence.Source.ByAdmin;
        verdict.validationStatus = Evidence.Status.Approved;
        judgement.addEvidence(verdict, Set.of(AttestationType.JUDGED));
        return request;
    }

    /// Attaches a signed-terms attribute carrying one Terms and Conditions signature at `signatureStatus`, attested
    /// `accepted` the way the signing path records it, and created by the applicant, who signs.
    public static OnboardingRequest signTerms(OnboardingRequest request, Evidence.Status signatureStatus) {
        var signed = new OnboardingDecisionAttribute();
        signed.type = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;
        signed.createdBy = request.applicantUserId;
        request.addDecisionAttribute(signed);
        var signature = new Evidence();
        signature.type = EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE;
        signature.source = Evidence.Source.ByParticipant;
        signature.validationStatus = signatureStatus;
        signed.addEvidence(signature, Set.of(AttestationType.ACCEPTED));
        return request;
    }

    /// Records an unjudged mandate document on the request's first identifier, the verification an NL request needs on
    /// file before submit (`verification.on-file`). A no-op for a non-NL request, one with no identifier or one that
    /// already holds a mandate, so a hand-rolled request that means to be submittable calls it once its identifiers
    /// are added.
    public static OnboardingRequest recordMandate(OnboardingRequest request) {
        var identifiers = request.legalEntityIdentifiersViaJoin();
        if (!"NL".equals(request.intakeCountry) || identifiers.isEmpty()
                || identifiers.stream().flatMap(identifier -> identifier.getEvidences().stream())
                        .anyMatch(evidence -> MANDATE_EVIDENCE_TYPE.equals(evidence.type))) {
            return request;
        }
        var mandate = new Evidence();
        mandate.type = MANDATE_EVIDENCE_TYPE;
        mandate.source = Evidence.Source.ByParticipant;
        mandate.validationStatus = Evidence.Status.Pending;
        identifiers.iterator().next().addEvidence(mandate, Set.of(AttestationType.SIGNATORY));
        return request;
    }

    /// Returns the mandate document evidence [#recordMandate] put on `request`.
    public static Evidence mandateOf(OnboardingRequest request) {
        return request.legalEntityIdentifiersViaJoin().stream()
                .flatMap(identifier -> identifier.getEvidences().stream())
                .filter(evidence -> MANDATE_EVIDENCE_TYPE.equals(evidence.type)).findFirst().orElseThrow();
    }

    /// [#acceptTerms(OnboardingRequest)] for a request already committed — the tests that reach submit through the real
    /// intake endpoint stand in for the wizard's Step 3 tick this way.
    ///
    /// An NL request is also given a mandate on file, the other half of being submittable.
    public void acceptTerms(UUID requestId) {
        QuarkusTransaction.requiringNew().run(() -> {
            var request = acceptTerms(requests.findById(requestId));
            if ("NL".equals(request.intakeCountry)) {
                recordMandate(request);
            }
        });
    }

    /// Persists a signed Terms and Conditions attribute directly onto `participant`, backed by a fresh onboarding
    /// request (the join row's `onboarding_request_id` is `NOT NULL`) — the shape a governance read reaches via
    /// [org.bdinetwork.asr.onboarding.entity.OnboardingRequest#termsAndConditionsSigned()] once admitted. `deleted` lets
    /// a caller seed the soft-deleted variant a read path's filter must still hide. The participant join's own `deleted`
    /// tracks the attribute's, so a soft-deleted seed followed by a live one both persist under the partial unique index
    /// `uq_participant_decision_attribute_live`, which scopes on live rows only.
    ///
    /// @apiNote Runs in the caller's own transaction — deliberately, so a caller seeding `participant` and this
    ///          attribute together in one still-open transaction can reference the not-yet-committed participant.
    /// @return the persisted attribute's id
    public UUID attachSignedTermsAndConditions(
            Participant participant,
            AttributeWithEvidence.Status status,
            boolean deleted) {
        var owningRequest = new OnboardingRequest();
        owningRequest.markCreated();
        requests.persist(owningRequest);

        var signed = new OnboardingDecisionAttribute();
        signed.type = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;
        signed.validationStatus = status;
        signed.deleted = deleted;
        decisionAcceptances.persist(signed);

        decisionAttributeRequestJoins
                .persist(OnboardingRequestDecisionAttribute.of(owningRequest, signed, !deleted, null));

        var participantJoin = new ParticipantDecisionAttribute();
        participantJoin.participant = participant;
        participantJoin.onboardingDecisionAttribute = signed;
        participantJoin.deleted = deleted;
        decisionAttributeParticipantJoins.persist(participantJoin);

        return signed.id;
    }

    /// Reloads the persisted row in a fresh transaction, so assertions read committed state, not the seed's instance.
    /// The identifiers collection is initialized before the session closes, so assertions can traverse it.
    public OnboardingRequest reload(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var request = requests.findById(requestId);
            request.legalEntityIdentifiersViaJoin().size();
            return request;
        });
    }

    /// Returns all non-deleted requests in the admin triage order.
    public List<OnboardingRequest> activeRequestsOldestFirst() {
        return QuarkusTransaction.requiringNew().call(requests::listActiveOldestFirst);
    }

    /// Runs the admin-queue listing's own read — [OnboardingRequestRepository#listActiveOldestFirst] followed by
    /// touching every result among `requestIds`' `decisionAttributes` through
    /// [OnboardingRequest#termsAndConditionsSigned] — in one transaction, and returns the number of prepared statements
    /// Hibernate issued doing it. `requestIds` narrows which results are touched; it does not bound the listing, which
    /// reads every active request. A caller asserting an exact count has to empty the shared DevServices Postgres first
    /// — leftover rows still enter the result set and still change Hibernate's collection-batch grouping.
    ///
    /// @apiNote The sanctioned way for a query-count regression test to exercise this read without reaching into
    ///          `internal.persistence` itself (ModuleBoundaryTest).
    public long statementCountLoadingRequestsWithDecisionAttributes(List<UUID> requestIds) {
        var statistics = sessionFactory.get().getStatistics();
        statistics.clear();
        return QuarkusTransaction.requiringNew().call(() -> {
            requests.listActiveOldestFirst().stream().filter(r -> requestIds.contains(r.id))
                    .forEach(OnboardingRequest::termsAndConditionsSigned);
            return statistics.getPrepareStatementCount();
        });
    }

    /// Runs `read` and returns the number of SQL statements Hibernate prepared while it ran — the measurement a
    /// query-count test takes around one service read.
    public long statementCountOf(Runnable read) {
        var statistics = sessionFactory.get().getStatistics();
        statistics.clear();
        read.run();
        return statistics.getPrepareStatementCount();
    }

    /// Counts the non-deleted requests carrying `identifier` — the duplicate-intake probes' read.
    public long requestCountFor(IdentifierUri identifier) {
        return QuarkusTransaction.requiringNew().call(() -> requests.count(
                "from OnboardingRequest r join r.legalEntityIdentifierJoins j join j.legalEntityIdentifier i where i.identifierUri = ?1 and r.deleted = false",
                identifier));
    }

    /// The total row count across all requests, deleted or not — a rejected-before-persisting probe's read.
    public long totalRequestCount() {
        return QuarkusTransaction.requiringNew().call(requests::count);
    }

    /// Runs `work` against the managed request inside a fresh transaction, so a caller can exercise a seam that expects
    /// a live aggregate with its lazy associations loadable.
    public <T> T withRequest(UUID requestId, Function<OnboardingRequest, T> work) {
        return QuarkusTransaction.requiringNew().call(() -> work.apply(requests.findById(requestId)));
    }

    /// [#withRequest], for a `work` that returns nothing — a caller exercising a void-returning seam (e.g. a writer)
    /// against the managed request inside a fresh transaction.
    public void withRequestDo(UUID requestId, Consumer<OnboardingRequest> work) {
        QuarkusTransaction.requiringNew().run(() -> work.accept(requests.findById(requestId)));
    }

    /// Whether the request still holds a signed Terms and Conditions attribute.
    public boolean requestHoldsSignedTerms(UUID requestId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeRequestJoins.count(
                        "onboardingRequest.id = ?1 and type = ?2", requestId,
                        OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED)) > 0;
    }

    /// Whether the request's most recently created signed-Terms-and-Conditions join row is itself soft-deleted — the
    /// unsign path's own record, as opposed to [#requestHoldsSignedTerms], which only counts join rows of that type.
    ///
    /// @implNote Orders by `createdAt desc` then `live desc`: two joins written in one transaction can share one
    ///           `createdAt`, and `createdAt desc` alone leaves Postgres free to return either for such a tie. `live`
    ///           breaks it toward the row a resign leaves live, which is the row this method's callers mean by "most
    ///           recent" whenever a tie is even possible.
    /// @throws NoSuchElementException when the request holds no such join row at all
    public boolean signedTermsJoinIsDeleted(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> decisionAttributeRequestJoins
                .find("onboardingRequest.id = ?1 and type = ?2 order by createdAt desc, live desc", requestId,
                        OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED)
                .firstResultOptional()
                .orElseThrow(() -> new NoSuchElementException(
                        "No signed Terms and Conditions join held by request " + requestId)).deleted);
    }

    /// Whether the participant holds a signed Terms and Conditions attribute.
    public boolean participantHoldsSignedTerms(UUID participantId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeParticipantJoins.count(
                        "participant.id = ?1 and onboardingDecisionAttribute.type = ?2", participantId,
                        OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED)) > 0;
    }

    /// The id, validation status and live evidence id set of the participant's signed Terms and Conditions row — the
    /// read a row-identity probe compares against the same row's pre-admission snapshot off the request.
    ///
    /// @throws NoSuchElementException when the participant holds no signed Terms and Conditions
    public SignedTermsSnapshot participantSignedTermsSnapshot(UUID participantId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var row = decisionAttributeParticipantJoins.findTermsAndConditionsSignedForParticipant(participantId)
                    .orElseThrow(() -> new NoSuchElementException(
                            "No signed Terms and Conditions held by participant " + participantId));
            return snapshotOf(row);
        });
    }

    /// [#participantSignedTermsSnapshot], read off the request instead — the pre-admission side of the same row.
    ///
    /// @throws NoSuchElementException when the request holds no signed Terms and Conditions
    public SignedTermsSnapshot requestSignedTermsSnapshot(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var request = requests.findById(requestId);
            var row = request.termsAndConditionsSigned();
            if (row == null) {
                throw new NoSuchElementException(
                        "No signed Terms and Conditions held by request " + requestId);
            }
            return snapshotOf(row);
        });
    }

    /// Returns the request's live signed-terms row with the verdicts of the live Terms and Conditions signatures that
    /// attest it as `accepted`, or empty when the request holds no live signed-terms row.
    public Optional<SignedTermsRead> signedTermsRead(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var join = requests.findById(requestId).termsAndConditionsSignedJoin();
            if (join == null || !join.live || join.deleted) {
                return Optional.empty();
            }
            var row = join.onboardingDecisionAttribute;
            var signatureVerdicts = row.getAttestations().stream()
                    .filter(attestation -> AttestationType.ACCEPTED.equals(attestation.attestationType))
                    .map(attestation -> attestation.evidence)
                    .filter(evidence -> EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE.equals(evidence.type)
                            && !evidence.deleted && evidence.supersededAt == null)
                    .map(evidence -> evidence.validationStatus)
                    .toList();
            return Optional.of(new SignedTermsRead(row.validationStatus, signatureVerdicts));
        });
    }

    /// A request's live signed-terms row: its decision status, and the verdict of every live `accepted` signature
    /// evidence attesting it.
    public record SignedTermsRead(
            AttributeWithEvidence.Status status,
            List<Evidence.Status> signatureVerdicts) {
    }

    private static SignedTermsSnapshot snapshotOf(OnboardingDecisionAttribute row) {
        var evidenceIds = row.getEvidences().stream().filter(e -> !e.deleted).map(e -> e.id)
                .collect(Collectors.toCollection(TreeSet::new));
        return new SignedTermsSnapshot(row.id, row.validationStatus, evidenceIds);
    }

    /// A signed Terms and Conditions row's identity-relevant fields, compared before and after admission to prove
    /// admission joins the same row rather than copying it.
    public record SignedTermsSnapshot(
            UUID id,
            AttributeWithEvidence.Status validationStatus,
            SortedSet<UUID> evidenceIds) {
    }

    /// Makes `version` the current Terms and Conditions for `locale`, backed by a real (tiny, fake-PDF) document — the
    /// dev-only seed (999-dev-demo-seed.yaml, context `dev`) never runs under `%test`, so the wizard's terms modal
    /// has nothing to fetch unless a test seeds it itself, the same way [TermsAndConditionsEvidenceIT] does.
    /// Retires any existing current row for the same locale first, so repeated calls across tests never leave two.
    ///
    /// @apiNote Idempotent on `(version, locale)`: two test methods sharing the same literal (the browser E2E tests do,
    ///          since only the class's own data is wiped between them, not `terms_and_conditions`) re-mark the existing
    ///          row current instead of colliding with unique index.
    public UUID ensureCurrentTerms(String locale, String version) {
        return QuarkusTransaction.requiringNew().call(() -> {
            tcRepository.update("isCurrent = false where locale = ?1 and isCurrent = true", locale);
            if (tcRepository.existsByVersionAndLocale(version, locale)) {
                var existing = tcRepository.find("version = ?1 and locale = ?2 and deleted = false", version, locale)
                        .firstResult();
                existing.isCurrent = true;
                return existing.id;
            }
            var caller = new org.bdinetwork.asr.document.CallerContext(UUID.randomUUID(), Set.of());
            var newDoc = new org.bdinetwork.asr.document.NewDocument(
                    org.bdinetwork.asr.document.DocumentTypes.TERMS_AND_CONDITIONS, "application/pdf",
                    "terms-" + locale + ".pdf", null);
            var doc = documentService.store(caller, newDoc,
                    new java.io.ByteArrayInputStream(("%PDF-1.4 " + version).getBytes()));

            var tc = new org.bdinetwork.asr.governance.entity.TermsAndConditions();
            tc.version = version;
            tc.locale = locale;
            tc.documentId = doc.id();
            tc.isCurrent = true;
            tcRepository.persist(tc);
            return tc.id;
        });
    }

    /// Retracts every current Terms and Conditions row, across every locale — the counterpart to
    /// [#ensureCurrentTerms] for a test whose subject depends on nothing being published to sign.
    /// `deleteAllOnboardingData` never touches `terms_and_conditions`, since it isn't onboarding-request data, so a
    /// version an earlier test in the same class published outlives that test's own teardown and leaks into the
    /// next one.
    public void retractAllCurrentTerms() {
        QuarkusTransaction.requiringNew().run(() -> tcRepository.update("isCurrent = false where isCurrent = true"));
    }

    /// The version string of the Terms and Conditions row a request's signature actually links to, or `null`
    /// when it holds no signed evidence at all. Proves the signature carries the exact version the applicant read, not
    /// merely "current at read time".
    @Nullable
    public String signedTermsAndConditionsVersion(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var request = requests.findById(requestId);
            var signed = request == null ? null : request.termsAndConditionsSigned();
            if (signed == null) {
                return null;
            }
            for (var evidence : signed.getEvidences()) {
                var signature = evidence.termsAndConditionsSignature;
                if (EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE.equals(evidence.type) && signature != null
                        && !evidence.deleted) {
                    return signature.termsAndConditions.version;
                }
            }
            return null;
        });
    }

    /// Returns every non-deleted Participant, with its identifiers initialized so assertions can traverse them — the
    /// admission probes' read.
    public List<Participant> allParticipants() {
        return QuarkusTransaction.requiringNew().call(() -> {
            var all = participants.listAll();
            all.forEach(participant -> participant.identifiersViaJoin().size());
            return all;
        });
    }

    /// Returns the live Legal Entity rows of `participantId`, of which admission creates exactly one. Soft-deleted rows
    /// are left out, as the contact readers leave them out, so a count over both halves counts the same thing.
    public List<LegalEntity> legalEntitiesOf(UUID participantId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> legalEntities.list("participant.id = ?1 and deleted = false", participantId));
    }

    /// The subset of [LegalEntity]'s fields a caller needs to assert admission wrote the right registered name and
    /// address, without a test reaching into `participant.internal.persistence` for a plain field read.
    public record LegalEntitySnapshot(
            UUID participantId,
            @Nullable String primaryLegalName,
            @Nullable String street,
            @Nullable String houseNumber,
            @Nullable String postalCode,
            @Nullable String city,
            @Nullable String countryCode) {
    }

    /// Returns the [LegalEntitySnapshot]s of `participantId`'s live legal entities, of which admission creates
    /// exactly one.
    public List<LegalEntitySnapshot> legalEntitySnapshotsOf(UUID participantId) {
        return legalEntitiesOf(participantId).stream()
                .map(legalEntity -> new LegalEntitySnapshot(legalEntity.participant.id, legalEntity.primaryLegalName,
                        legalEntity.street, legalEntity.houseNumber, legalEntity.postalCode, legalEntity.city,
                        legalEntity.countryCode))
                .toList();
    }

    /// Reloads one identifier row by id, so a test can assert admission anchored that row rather than copying it.
    public LegalEntityIdentifier reloadIdentifier(UUID identifierId) {
        return QuarkusTransaction.requiringNew().call(() -> identifiers.findById(identifierId));
    }

    /// Soft-deletes one participant row directly, bypassing every writer.
    public void softDeleteParticipant(UUID participantId) {
        QuarkusTransaction.requiringNew().run(() -> participants.findById(participantId).deleted = true);
    }

    /// Soft-deletes one `legal_entity_identifier` row directly, bypassing every writer — the shape a reverse-finder
    /// test needs to prove its read is not accidentally filtering on the identifier's own `deleted` flag.
    public void softDeleteIdentifier(UUID identifierId) {
        QuarkusTransaction.requiringNew().run(() -> identifiers.findById(identifierId).deleted = true);
    }

    /// Returns the ids of every attestation `evidenceId` carries, whatever attribute each names.
    public List<UUID> attestationIdsOf(UUID evidenceId) {
        return QuarkusTransaction.requiringNew().call(() -> attestations.find("evidence.id", evidenceId).stream()
                .map(attestation -> attestation.id).toList());
    }

    /// Soft-deletes one `evidence` row directly, leaving its attestations in place — the shape a reader must tell apart
    /// from live evidence.
    public void softDeleteEvidence(UUID evidenceId) {
        QuarkusTransaction.requiringNew().run(() -> evidences.findById(evidenceId).deleted = true);
    }

    /// Persists one `legal_entity_identifier` row and, for each of `participantId`/`requestId` that is non-null, the
    /// matching join row anchoring it there — either, both, or neither may be given — bypassing every writer. A test
    /// proving a join repository's read needs to assemble each anchor combination directly, the way no writer using
    /// [OnboardingRequest#addIdentifier] or [org.bdinetwork.asr.participant.entity.Participant#addIdentifier] can: both
    /// callers always anchor to exactly one owner.
    ///
    /// @return the persisted identifier's id
    public UUID persistLegalEntityIdentifierDirectly(@Nullable UUID participantId, @Nullable UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = new IdentifierUri(SCHEME_0106, uniqueKvkNumber());
            identifiers.persist(identifier);
            if (requestId != null) {
                requestIdentifierJoins
                        .persist(OnboardingRequestLegalEntityIdentifier.of(requests.findById(requestId), identifier));
            }
            if (participantId != null) {
                participantIdentifierJoins
                        .persist(ParticipantLegalEntityIdentifier.of(participants.findById(participantId), identifier));
            }
            return identifier.id;
        });
    }

    /// The number of `onboarding_request_legal_entity_identifier` join rows pointing at `identifierId` — 0 or 1, since
    /// a request never holds the same identifier twice.
    public long requestJoinCountFor(UUID identifierId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> requestIdentifierJoins.count("legalEntityIdentifier.id", identifierId));
    }

    /// The `created_by` of the `onboarding_request_legal_entity_identifier` join row pointing at `identifierId`, or
    /// null when there is no such join — a test proving who a dual-write path attributed its join to.
    public @Nullable UUID requestJoinCreatedByFor(UUID identifierId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var join = requestIdentifierJoins.find("legalEntityIdentifier.id", identifierId).firstResult();
            return join == null ? null : join.createdBy;
        });
    }

    /// [#requestJoinCountFor], for the participant-side join table.
    public long participantJoinCountFor(UUID identifierId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> participantIdentifierJoins.count("legalEntityIdentifier.id", identifierId));
    }

    /// The id of the participant holding `identifierId` through `participant_legal_entity_identifier`, or null when no
    /// such join exists — the reverse of what the join itself would otherwise require walking a collection to find.
    public @Nullable UUID participantIdFor(UUID identifierId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var join = participantIdentifierJoins.find("legalEntityIdentifier.id", identifierId).firstResult();
            return join == null ? null : join.participant.id;
        });
    }

    /// The id of the request holding `identifierId` through `onboarding_request_legal_entity_identifier`, or null when
    /// no such join exists.
    public @Nullable UUID requestIdFor(UUID identifierId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var join = requestIdentifierJoins.find("legalEntityIdentifier.id", identifierId).firstResult();
            return join == null ? null : join.onboardingRequest.id;
        });
    }

    /// Persists a bare, Active participant carrying nothing but its own row — the anchor a test needs to seed a legal
    /// entity identifier against directly, without going through admission.
    ///
    /// @return the persisted participant's id
    public UUID persistBareParticipant() {
        return persistBareParticipant(Participant.Status.Active);
    }

    /// [#persistBareParticipant()] with the participant's status under the caller's control — the shape a test needs to
    /// seed a Suspended participant holding an identifier directly.
    ///
    /// @return the persisted participant's id
    public UUID persistBareParticipant(Participant.Status status) {
        return persistBareParticipant(status, null);
    }

    /// [#persistBareParticipant(Participant.Status)] with the participant's `keycloakOrganizationId` under the caller's
    /// control — the shape an account-id-owner resolution test needs.
    ///
    /// @return the persisted participant's id
    public UUID persistBareParticipant(Participant.Status status, @Nullable UUID keycloakOrganizationId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = status;
            participant.keycloakOrganizationId = keycloakOrganizationId;
            participants.persist(participant);
            return participant.id;
        });
    }

    /// [#persistBareParticipant()] with a Legal Entity carrying `legalName`, the name the participant is shown by.
    ///
    /// @return the persisted participant's id
    public UUID persistNamedParticipant(String legalName) {
        var participantId = persistBareParticipant();
        QuarkusTransaction.requiringNew().run(() -> {
            var legalEntity = new LegalEntity();
            legalEntity.participant = participants.findById(participantId);
            legalEntity.primaryLegalName = legalName;
            legalEntities.persist(legalEntity);
        });
        return participantId;
    }

    /// Reloads a participant row by id, in its own transaction, so a caller that persisted it in an earlier
    /// already-committed transaction can pass a live reference to a fixture method that needs one.
    ///
    /// @apiNote The returned instance is detached the moment this call returns: a lazy association (e.g.
    ///          [Participant#identifiersViaJoin]) throws `LazyInitializationException` if the caller navigates it
    ///          outside a transaction of its own. A caller that needs to walk a lazy collection wants
    ///          [#withParticipant] instead, which keeps the session open for the whole of `work`.
    public Participant reloadParticipant(UUID participantId) {
        return QuarkusTransaction.requiringNew().call(() -> participants.findById(participantId));
    }

    /// Reloads a participant row by id and applies `work` to it in the same transaction, so `work` may freely navigate
    /// a lazy association (e.g. [Participant#identifiersViaJoin]) without hitting `LazyInitializationException` — unlike
    /// [#reloadParticipant], whose result is already detached by the time the caller sees it.
    public <T> T withParticipant(UUID participantId, Function<Participant, T> work) {
        return QuarkusTransaction.requiringNew().call(() -> work.apply(participants.findById(participantId)));
    }

    /// [#withParticipant], for a `work` that mutates the participant rather than reading something back from it.
    public void runWithParticipant(UUID participantId, Consumer<Participant> work) {
        QuarkusTransaction.requiringNew().run(() -> work.accept(participants.findById(participantId)));
    }

    /// Persists an Active participant carrying `keycloakOrganizationId` and one Verified identifier at `identifierUri`
    /// — the anchor an account-id-owner resolution test needs, without going through admission.
    ///
    /// @return the persisted participant's id
    public UUID persistParticipantWithVerifiedIdentifier(
            @Nullable UUID keycloakOrganizationId,
            String identifierUri) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participant.keycloakOrganizationId = keycloakOrganizationId;
            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = IdentifierUri.of(identifierUri);
            identifier.validationStatus = AttributeWithEvidence.Status.Verified;
            participant.addIdentifier(identifier);
            identifiers.persist(identifier);
            participants.persist(participant);
            return participant.id;
        });
    }

    /// Persists an Active participant holding an identifier at the given KvK number, left at its default `Pending`
    /// validation status — the shape a business-rule test needs to seed a rival active holder.
    public void persistActiveParticipantHoldingKvkNumber(String kvkNumber) {
        persistActiveParticipantHolding(new IdentifierUri(SCHEME_0106, kvkNumber));
    }

    /// Persists an Active participant holding `identifierUri`, left at its default `Pending` validation status — a
    /// rival active holder in any register.
    public void persistActiveParticipantHolding(IdentifierUri identifierUri) {
        persistParticipantHolding(identifierUri, Participant.Status.Active);
    }

    /// Persists a Suspended participant holding an identifier at the given KvK number.
    public void persistSuspendedParticipantHoldingKvkNumber(String kvkNumber) {
        persistSuspendedParticipantHolding(new IdentifierUri(SCHEME_0106, kvkNumber));
    }

    /// Persists a Suspended participant holding `identifierUri` — a holder that still counts, in any register.
    public void persistSuspendedParticipantHolding(IdentifierUri identifierUri) {
        persistParticipantHolding(identifierUri, Participant.Status.Suspended);
    }

    private void persistParticipantHolding(IdentifierUri identifierUri, Participant.Status status) {
        QuarkusTransaction.requiringNew().run(() -> {
            var participant = new Participant();
            participant.status = status;
            participants.persist(participant);

            var identifier = new LegalEntityIdentifier();
            participant.addIdentifier(identifier);
            identifier.identifierUri = identifierUri;
            identifiers.persist(identifier);
        });
    }

    /// Persists a system owned by `participantId`, correlated with `keycloakClientId` — the anchor a client-id
    /// resolution test needs.
    public void persistSystem(UUID participantId, UUID keycloakClientId) {
        QuarkusTransaction.requiringNew().run(() -> {
            var system = new org.bdinetwork.asr.system.System();
            system.participant = participants.findByIdOptional(participantId).orElseThrow();
            system.name = "Test System";
            system.keycloakClientId = keycloakClientId;
            systems.persist(system);
        });
    }

    /// Reloads one evidence row by id, in a transaction of its own, so a test reads committed state rather than the
    /// write-side's in-memory instance.
    public Evidence reloadEvidence(UUID evidenceId) {
        return QuarkusTransaction.requiringNew().call(() -> evidences.findById(evidenceId));
    }

    /// Persists a standalone `KvkCheck` evidence against the request's first identifier — a KvK number, on which the
    /// core catalogue declares that type for every Intake Country — for a test that needs an artefact to reference, e.g.
    /// the evidence a judgement's `examinedEvidenceId` names, without caring about its content.
    ///
    /// @return the persisted evidence's id
    public UUID recordArtefactEvidence(UUID requestId) {
        var request = reload(requestId);
        var identifierId = request.legalEntityIdentifiersViaJoin().iterator().next().id;
        return attachAutomaticEvidence(identifierId, EvidenceTypes.KVK_CHECK);
    }

    /// Records an uploaded signing mandate on the request's first identifier, still awaiting the administrator — the
    /// evidence the signatory check's mandate path reads.
    ///
    /// @return the mandate evidence's id
    public UUID recordMandate(UUID requestId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var identifier = requests.findById(requestId).legalEntityIdentifiersViaJoin().iterator().next();
            var evidence = new Evidence();
            evidence.type = MANDATE_EVIDENCE_TYPE;
            evidence.validationStatus = Evidence.Status.Pending;
            evidence.source = Evidence.Source.ByParticipant;
            identifier.addEvidence(evidence, Set.of(AttestationType.SIGNATORY));
            evidences.persist(evidence);
            return evidence.id;
        });
    }

    /// Attaches an additional identifier directly to the request and persists it.
    public LegalEntityIdentifier addIdentifier(
            UUID requestId,
            SchemeUri scheme,
            String value,
            AttributeWithEvidence.Status validationStatus) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var request = requests.findById(requestId);
            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = new IdentifierUri(scheme, value);
            identifier.validationStatus = validationStatus;
            request.addIdentifier(identifier);
            identifiers.persist(identifier);
            return identifier;
        });
    }

    /// Sets the validation status of the request's signed Terms and Conditions attribute.
    public void setTermsAndConditionsValidationStatus(UUID requestId, AttributeWithEvidence.Status status) {
        QuarkusTransaction.requiringNew().run(() -> {
            var request = requests.findById(requestId);
            var signed = request.termsAndConditionsSigned();
            if (signed != null) {
                signed.validationStatus = status;
            }
        });
    }

    /// Attaches an Approved automatic evidence row of `type` to an identifier, attesting what the catalogues declare
    /// for `type` on that identifier under its request's Intake Country — as a production writer would.
    ///
    /// @throws IllegalStateException when no catalogue declares `type` for the identifier's scheme there
    public UUID attachAutomaticEvidence(UUID identifierId, String type) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var identifier = identifiers.findById(identifierId);
            var intakeCountry = requestIdentifierJoins.find("legalEntityIdentifier.id", identifierId)
                    .firstResultOptional().map(join -> join.onboardingRequest.intakeCountry).orElse(null);
            return persistAutomaticEvidence(identifier, type,
                    attestationTypes.attestationTypes(type, intakeCountry, identifier));
        });
    }

    /// Attaches an Approved automatic evidence row of `type` to an identifier, attesting it under `attestationType` —
    /// for a test that pins one declared Attestation Type rather than every type the catalogue declares.
    public UUID attachAutomaticEvidence(UUID identifierId, String type, String attestationType) {
        return QuarkusTransaction.requiringNew().call(
                () -> persistAutomaticEvidence(identifiers.findById(identifierId), type, Set.of(attestationType)));
    }

    private UUID persistAutomaticEvidence(LegalEntityIdentifier identifier, String type, Set<String> attestationTypes) {
        var evidence = new Evidence();
        evidence.type = type;
        evidence.source = Evidence.Source.Automatic;
        evidence.validationStatus = Evidence.Status.Approved;
        identifier.addEvidence(evidence, attestationTypes);
        evidences.persist(evidence);
        return evidence.id;
    }

    /// A decoupled audit record view exposed to test classes without leaking internal persistence types.
    public record AuditEntry(
            String entityType,
            String entityKey,
            Action action,
            @Nullable String performedBy,
            @Nullable JsonNode payload) {
    }

    /// Queries audit records matching `entityType` and `entityKey`, oldest first.
    public List<AuditEntry> auditRecordsFor(String entityType, String entityKey) {
        return QuarkusTransaction.requiringNew().call(() -> auditRecords
                .find("entityType = ?1 and entityKey = ?2 order by createdAt, id", entityType, entityKey).stream()
                .map(r -> new AuditEntry(r.entityType, r.entityKey, r.action, r.performedBy, r.payload))
                .toList());
    }

    /// Counts the evidence rows hanging off a check's live judgement attribute — zero when the check carries no
    /// judgement attribute at all, which is what a refused write must leave behind.
    public long countJudgementEvidence(UUID requestId, String checkId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAcceptances.findJudgement(requestId, checkId)
                        .map(attribute -> (long) attribute.getEvidences().size()).orElse(0L));
    }

    /// Counts the requests filed for `applicantEmail`, in any status — the "nothing was stored" probe for a
    /// refused create.
    public long countRequestsFiledBy(String applicantEmail) {
        return QuarkusTransaction.requiringNew().call(() -> requests.count("applicantEmail", applicantEmail));
    }

    /// Counts the identifier rows carrying `identifierUri`, whoever holds them — the "one row, not copied" probe.
    public long identifierRowCountFor(IdentifierUri identifierUri) {
        return QuarkusTransaction.requiringNew().call(() -> identifiers.findByIdentifierUri(identifierUri).size());
    }

    /// Persists one `onboarding_decision_attribute` row straight through the repository, bypassing the writer that
    /// normally upserts it — the only way a test can prove what the *database* refuses rather than what the service
    /// declines to write. Lives here because this class is the sanctioned owner of `internal.persistence` access.
    ///
    /// @param deleted true to write an already soft-deleted row, the shape an unsigned T&C leaves behind
    /// @return the persisted row's id
    /// @throws RuntimeException wrapping the constraint violation when the row the database refuses is asked for
    public UUID persistDecisionAttributeDirectly(
            UUID requestId,
            String type,
            boolean deleted) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var row = new OnboardingDecisionAttribute();
            row.type = type;
            row.deleted = deleted;
            decisionAcceptances.persist(row);

            var join = OnboardingRequestDecisionAttribute.of(requests.findById(requestId), row, !deleted, null);
            decisionAttributeRequestJoins.persist(join);
            decisionAttributeRequestJoins.flush();
            return row.id;
        });
    }

    /// Persists one `participant_decision_attribute` join row straight through the repository, bypassing
    /// `ParticipantAdmissionImpl` — the sole writer today — so a rejection can only come from the database itself. Mints
    /// its own backing `OnboardingDecisionAttribute` row, since the join's FK to it is `NOT NULL` and this helper
    /// exercises the join's own uniqueness invariant, not the attribute's identity.
    ///
    /// @param deleted true to write an already soft-deleted join row
    /// @return the persisted join row's id
    /// @throws RuntimeException wrapping the constraint violation when the row the database refuses is asked for
    public UUID persistParticipantDecisionAttributeDirectly(UUID participantId, boolean deleted) {
        return persistParticipantDecisionAttributeDirectly(participantId, deleted, false);
    }

    /// [#persistParticipantDecisionAttributeDirectly(UUID, boolean)] with the pointed-at attribute's own soft-delete
    /// flag under the caller's control. [#attachSignedTermsAndConditions] ties the two together, so this is the only way
    /// to seed a live join over a soft-deleted attribute — the shape the reader's second `deleted = false` guards.
    ///
    /// @param deleted          true to write an already soft-deleted join row
    /// @param attributeDeleted true to soft-delete the attribute the join points at
    /// @return the persisted join row's id
    public UUID persistParticipantDecisionAttributeDirectly(
            UUID participantId,
            boolean deleted,
            boolean attributeDeleted) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var signed = new OnboardingDecisionAttribute();
            signed.type = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;
            signed.deleted = attributeDeleted;
            decisionAcceptances.persist(signed);

            var join = new ParticipantDecisionAttribute();
            join.participant = participants.findById(participantId);
            join.onboardingDecisionAttribute = signed;
            join.deleted = deleted;
            decisionAttributeParticipantJoins.persist(join);
            decisionAttributeParticipantJoins.flush();
            return join.id;
        });
    }

    /// Persists one `participant_decision_attribute` join row to the existing attribute `attributeId`, straight through
    /// the repository like [#persistParticipantDecisionAttributeDirectly(UUID, boolean)], so a second join to one
    /// attribute is refused by the database alone.
    ///
    /// @return the persisted join row's id
    /// @throws RuntimeException wrapping the constraint violation when the row the database refuses is asked for
    public UUID persistParticipantJoinToAttributeDirectly(UUID participantId, UUID attributeId, boolean deleted) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var join = new ParticipantDecisionAttribute();
            join.participant = participants.findById(participantId);
            join.onboardingDecisionAttribute = decisionAcceptances.findById(attributeId);
            join.deleted = deleted;
            decisionAttributeParticipantJoins.persist(join);
            decisionAttributeParticipantJoins.flush();
            return join.id;
        });
    }

    /// Persists one bare `onboarding_decision_attribute` row of `type`, joined to nothing.
    ///
    /// @return the persisted row's id
    public UUID persistBareDecisionAttribute(String type) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var row = new OnboardingDecisionAttribute();
            row.type = type;
            decisionAcceptances.persist(row);
            return row.id;
        });
    }

    /// The `type`s of every live decision attribute the participant holds through its joins, one entry per join.
    public List<String> participantDecisionAttributeTypes(UUID participantId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeParticipantJoins.find("participant.id = ?1 and deleted = false",
                        participantId).<ParticipantDecisionAttribute>stream()
                        .map(join -> join.onboardingDecisionAttribute.type).toList());
    }

    /// The ids of every live decision attribute the participant holds through its joins, one entry per join.
    public List<UUID> participantDecisionAttributeIds(UUID participantId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeParticipantJoins.find("participant.id = ?1 and deleted = false",
                        participantId).<ParticipantDecisionAttribute>stream()
                        .map(join -> join.onboardingDecisionAttribute.id).toList());
    }

    /// Counts the request's live attribute rows of one `type` — a decision answer or the signed T&C — bypassing the
    /// seam's own by-decision map, which would collapse a duplicate rather than show it. Judgement rows are excluded: a
    /// check id may equal a declared decision id, and the index counted here is the `is_judgement = false` half
    /// of `uq_onboarding_decision_attribute_live`.
    public long countLiveDecisionAttributes(UUID requestId, String type) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeRequestJoins.count(
                        "onboardingRequest.id = ?1 and type = ?2 and live = true and judgement = false", requestId,
                        type));
    }

    /// Returns the ids of the request's live decision rows, judgement rows excluded.
    public List<UUID> liveDecisionAttributeIds(UUID requestId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeRequestJoins
                        .find("onboardingRequest.id = ?1 and live = true and judgement = false", requestId)
                        .<OnboardingRequestDecisionAttribute>stream().map(join -> join.onboardingDecisionAttribute.id)
                        .toList());
    }

    /// Counts every decision attribute row joined to the request, live or not — what proves a verb wrote no row of its
    /// own, which the seam's by-decision map cannot show.
    public long decisionAttributeRowCount(UUID requestId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeRequestJoins.count("onboardingRequest.id = ?1", requestId));
    }

    /// Counts the request's live judgement attribute row for one check — the `is_judgement = true` half that
    /// [#countLiveDecisionAttributes] deliberately excludes. A refused write (a blank rationale, refused before the lazy
    /// attribute insert) must leave this at zero; [#countLiveDecisionAttributes] alone cannot show that, since it stays
    /// zero for a judgement row regardless of whether the guard ran.
    public long countLiveJudgementAttributes(UUID requestId, String checkId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> decisionAttributeRequestJoins.count(
                        "onboardingRequest.id = ?1 and type = ?2 and live = true and judgement = true", requestId,
                        checkId));
    }

    /// The `createdBy`/`updatedBy` pair off a request's live answer row for one decision — proof of who a written or
    /// filled answer is attributed to, which
    /// [org.bdinetwork.asr.onboarding.AttributeTransitions#decisionAnswers] does not carry at all.
    ///
    /// @throws NoSuchElementException when the decision carries no live answer row
    public DecisionAnswerAttribution decisionAnswerAttribution(UUID requestId, String decisionId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var join = decisionAttributeRequestJoins
                    .find("onboardingRequest.id = ?1 and type = ?2 and live = true", requestId, decisionId)
                    .<OnboardingRequestDecisionAttribute>singleResultOptional()
                    .orElseThrow(() -> new NoSuchElementException(
                            "No live answer row for decision " + decisionId + " on request " + requestId));
            var row = join.onboardingDecisionAttribute;
            return new DecisionAnswerAttribution(row.createdBy, row.updatedBy);
        });
    }

    /// The `createdBy`/`updatedBy` pair off the decision row a Participant holds for one decision, read through its
    /// live `participant_decision_attribute` join.
    ///
    /// @throws NoSuchElementException when the participant holds no live row for that decision
    public DecisionAnswerAttribution participantDecisionAnswerAttribution(UUID participantId, String decisionId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var row = decisionAttributeParticipantJoins
                    .find("participant.id = ?1 and deleted = false and onboardingDecisionAttribute.type = ?2",
                            participantId, decisionId)
                    .<ParticipantDecisionAttribute>singleResultOptional()
                    .orElseThrow(() -> new NoSuchElementException(
                            "No live row for decision " + decisionId + " on participant "
                                    + participantId)).onboardingDecisionAttribute;
            return new DecisionAnswerAttribution(row.createdBy, row.updatedBy);
        });
    }

    /// One decision answer row's attribution, read off outside the module: who created it, and who last
    /// changed it — null for either field an answer was never touched by.
    public record DecisionAnswerAttribution(@Nullable UUID createdBy, @Nullable UUID updatedBy) {
    }

    /// Counts the Evidence rows attached to the request's identifiers.
    public long evidenceCountFor(UUID requestId) {
        var identifiers = identifiersOf(requestId);
        return identifiers.isEmpty() ? 0L
                : QuarkusTransaction.requiringNew()
                        .call(() -> evidences.count(EvidenceRepository.attestedByAnyIdentifier(1), identifiers));
    }

    /// Returns the legal entity identifiers the request is joined to, as the parameter
    /// [EvidenceRepository#attestedByAnyIdentifier(int)] takes.
    public List<LegalEntityIdentifier> identifiersOf(UUID requestId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> requestIdentifierJoins.find("onboardingRequest.id", requestId).stream()
                        .map(join -> join.legalEntityIdentifier).toList());
    }

    /// Returns the legal entity identifiers the request is joined to, failing when it has none, so a query over them
    /// cannot quietly match nothing.
    ///
    /// @throws IllegalStateException when the request is joined to no identifier
    public List<LegalEntityIdentifier> requiredIdentifiersOf(UUID requestId) {
        var identifiers = identifiersOf(requestId);
        if (identifiers.isEmpty()) {
            throw new IllegalStateException(
                    "onboarding request " + requestId + " is joined to no legal entity identifier");
        }
        return identifiers;
    }

    /// Blocks until no asynchronous review-start enrichment run is in flight, so the caller reads and deletes against
    /// rows no run is still about to write.
    ///
    /// @throws org.awaitility.core.ConditionTimeoutException when a run is still in flight after the timeout
    public void awaitEnrichmentSettled() {
        Awaitility.await().atMost(ENRICHMENT_SETTLE_TIMEOUT).pollInterval(Duration.ofMillis(50))
                .until(enrichmentInFlight::isSettled);
    }

    /// Wipes every onboarding-owned row, deleting each FK layer before the layer it points at (intake auto-enriches, so
    /// an enrichment run and its register extract exist before the request can be deleted), after the in-flight
    /// asynchronous enrichment runs have settled (see [#awaitEnrichmentSettled]).
    ///
    /// @implNote The layers are: everything referencing `evidence`, then `evidence`, then everything referencing
    ///           `onboarding_decision_attribute` (both decision-attribute joins), then `onboarding_decision_attribute`
    ///           itself, then everything else referencing `onboarding_request`, then the request. A module that adds a
    ///           table pointing into any of these has to extend the matching layer, or the wipe dies on that module's
    ///           foreign key.
    public void deleteAllOnboardingData() {
        awaitEnrichmentSettled();
        QuarkusTransaction.requiringNew().run(() -> {
            registerExtracts.deleteAll();
            documentEvidences.deleteAll();
            cleanupContributors.forEach(CleanupContributor::deleteRowsReferencingOnboarding);
            attestations.deleteAll();
            evidences.deleteAll();
            enrichmentRuns.deleteAll();
            // Both legal-entity-identifier joins point at legal_entity_identifier with NO ACTION (like the
            // decision-attribute joins below), so they go before it.
            requestIdentifierJoins.deleteAll();
            participantIdentifierJoins.deleteAll();
            identifiers.deleteAll();
            termsSignatures.deleteAll();
            // fk_onboarding_note_request is RESTRICT (same convention as the identifier FK above): notes go
            // before the requests they're attributed to.
            notes.deleteAll();
            // Both decision-attribute joins point at onboarding_decision_attribute with NO ACTION, so they go before
            // it; the onboarding-side join also points at onboarding_request, so it goes before that too.
            decisionAttributeParticipantJoins.deleteAll();
            decisionAttributeRequestJoins.deleteAll();
            // onboarding_decision_attribute no longer references onboarding_request at all (moved that
            // reference onto decisionAttributeRequestJoins above); this delete only has to wait on the two joins
            // just cleared, for the NO ACTION reason already given.
            decisionAcceptances.deleteAll();
            requests.deleteAll();
            // Admission-created rows come last: onboarding_request.participant_id points at participant, so the
            // requests have to be gone before the participants they were admitted into can be. Contacts hang off
            // legal_entity, so they go before it in turn, and system.participant_id is a hard
            // foreign key too, so the systems go before the participants that operate them.
            systems.deleteAll();
            contacts.deleteAll();
            legalEntities.deleteAll();
            participants.deleteAll();
        });
    }

    /// Backdates `createdAt`/`updatedAt` to `when`, via a native SQL update since `@CreationTimestamp` /
    /// `@UpdateTimestamp` overwrite both columns again on the next managed flush. Used by the browser-e2e probes that
    /// need a genuinely aged request rather than a fresh one.
    public void backdateCreatedAndUpdatedAt(UUID requestId, Instant when) {
        QuarkusTransaction.requiringNew().run(() -> requests.getEntityManager()
                .createNativeQuery(
                        "update onboarding_request set created_at = ?1, updated_at = ?1 where request_id = ?2")
                .setParameter(1, when).setParameter(2, requestId).executeUpdate());
    }

    /// Persists one Enrichment Run for `requestId` with the given `createdAt`, soft-deleted or not, and returns its id.
    /// `createdAt` is set by a native update because `@CreationTimestamp` overwrites it on persist.
    public UUID seedEnrichmentRun(
            UUID requestId,
            EnrichmentRunRecord.Status status,
            Instant createdAt,
            boolean deleted) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var run = new EnrichmentRunRecord();
            run.requestId = requestId;
            run.trigger = EnrichmentRunRecord.TriggerKind.MANUAL;
            run.status = status;
            run.deleted = deleted;
            enrichmentRuns.persist(run);
            enrichmentRuns.flush();
            enrichmentRuns.getEntityManager()
                    .createNativeQuery("update enrichment_run set created_at = ?1 where enrichment_run_id = ?2")
                    .setParameter(1, createdAt).setParameter(2, run.id).executeUpdate();
            return run.id;
        });
    }

    /// Seeds the exact tie [#signedTermsJoinIsDeleted]'s tiebreak has to resolve: a soft-deleted signed-Terms join and
    /// a live one, both for `requestId`, backdated to one shared `createdAt` via a native SQL update for the reason
    /// [#backdateCreatedAndUpdatedAt] gives. `order by createdAt desc` alone leaves Postgres free to return either row
    /// once they tie exactly, so this rebuilds that tie on demand rather than relying on however close together two
    /// ordinary inserts happen to land.
    public void seedTiedSignedTermsJoins(UUID requestId, Instant sharedCreatedAt) {
        QuarkusTransaction.requiringNew().run(() -> {
            var request = requests.findById(requestId);

            var oldAttribute = new OnboardingDecisionAttribute();
            oldAttribute.type = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;
            oldAttribute.deleted = true;
            decisionAcceptances.persist(oldAttribute);
            var oldJoin = OnboardingRequestDecisionAttribute.of(request, oldAttribute, false, null);
            oldJoin.deleted = true;
            decisionAttributeRequestJoins.persist(oldJoin);

            var liveAttribute = new OnboardingDecisionAttribute();
            liveAttribute.type = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;
            decisionAcceptances.persist(liveAttribute);
            decisionAttributeRequestJoins
                    .persist(OnboardingRequestDecisionAttribute.of(request, liveAttribute, true, null));
            decisionAttributeRequestJoins.flush();

            decisionAttributeRequestJoins.getEntityManager()
                    .createNativeQuery("update onboarding_request_decision_attribute set created_at = ?1"
                            + " where onboarding_request_id = ?2 and type = ?3")
                    .setParameter(1, sharedCreatedAt).setParameter(2, requestId)
                    .setParameter(3, OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED).executeUpdate();
        });
    }

    /// Mints a genuinely process-unique 8-digit KvK number, prefixed `89` to stay clear of literals other tests commit
    /// into the shared DevServices Postgres. Unique across test classes too, not just within one app instance — see
    /// [#KVK_SEQUENCE_PROPERTY].
    public static synchronized String uniqueKvkNumber() {
        var next = Integer.parseInt(System.getProperty(KVK_SEQUENCE_PROPERTY, "0")) + 1;
        System.setProperty(KVK_SEQUENCE_PROPERTY, Integer.toString(next));
        return String.format("89%06d", next);
    }

    /// A scheme-less website of exactly `length` characters; it is stored completed with `https://`, 8
    /// characters longer.
    public static String schemeLessWebsite(int length) {
        return padded("www.example.nl/", length);
    }

    /// A scheme-less `host:port` website of exactly `length` characters; it is stored completed with `https://`, 8
    /// characters longer.
    public static String schemeLessHostPortWebsite(int length) {
        return padded("www.example.nl:8080/", length);
    }

    /// An `https://` website of exactly `length` characters.
    public static String httpsWebsite(int length) {
        return padded("https://www.example.nl/", length);
    }

    private static String padded(String prefix, int length) {
        return prefix + "a".repeat(length - prefix.length());
    }

    /// A minimal NL intake for one bulk-import row, under a fresh [#uniqueKvkNumber()]; the applicant's email travels
    /// separately in the row.
    public static CreateOnboardingReq bulkImportRequest() {
        return CreateOnboardingReq
                .builder("Legal Name", List.of(new IdentifierUri(SCHEME_0106, uniqueKvkNumber())), "Applicant Name")
                .street("Line 1").houseNumber("1").postalCode("1234").city("City").countryCode("NL").intakeCountry("NL")
                .build();
    }

    /// Naive free-text address split, same heuristic as the 034 Liquibase data migration: the trailing
    /// whitespace-separated token is the house number when it starts with a digit, everything before it is the street.
    private static String streetOf(String line1) {
        return line1.replaceAll("\\S+\\s*$", "").strip();
    }

    private static String houseNumberOf(String line1) {
        var matcher = Pattern.compile("(\\S+)\\s*$").matcher(line1);
        return matcher.find() && matcher.group(1).matches("^[0-9].*") ? matcher.group(1) : "";
    }

    /// One request to be seeded: override what the test cares about, then persist with [#in]. Unset parts fall back to
    /// the submittable NL defaults documented on [OnboardingFixtures].
    public class Seed {

        private String legalName = "Fixture Probe B.V.";
        private String applicantName = "Fiona Fixture";
        private String applicantEmail = "fiona@fixture.example";
        private String intakeCountry = "NL";
        private @Nullable String street = "Kade";
        private @Nullable String houseNumber = "5";
        private @Nullable String addition;
        private @Nullable String postalCode = "1011AB";
        private @Nullable String city = "Amsterdam";
        private @Nullable String countryCode;
        // Every intake path links or creates the applicant's account, so a seeded request has one unless a test says not.
        private @Nullable UUID applicantUserId = UUID.randomUUID();
        private boolean awaitingHolderConfirmation;
        private @Nullable String decisionNote;
        private @Nullable String website;
        private @Nullable String representativePhone;
        private boolean withoutIdentifier;
        private boolean signedTermsAndConditions = true;
        private boolean signingAuthorityApproved = true;
        private boolean verificationOnFile = true;
        private Evidence.Status signatureStatus = Evidence.Status.Approved;
        private boolean withRegisterExtract = true;
        private boolean registerExtractAskedFor;
        private boolean registerEntryFound = true;
        private boolean withDecisionRows = true;
        private final List<LegalEntityIdentifier> seededIdentifiers = new ArrayList<>();
        private final List<Evidence> seededEvidence = new ArrayList<>();
        private final List<RunSpec> seededRuns = new ArrayList<>();

        private record RunSpec(EnrichmentRunRecord.Status status, Instant createdAt, boolean deleted) {
        }

        /// Gives the request an older kept SUCCEEDED run and a newer soft-deleted FAILED one, so only the kept run may
        /// show as its latest.
        public Seed withSupersededEnrichmentRuns() {
            var now = Instant.now();
            return withEnrichmentRun(EnrichmentRunRecord.Status.SUCCEEDED, now.minusSeconds(3600), false)
                    .withEnrichmentRun(EnrichmentRunRecord.Status.FAILED, now.minusSeconds(60), true);
        }

        /// Gives the request an Enrichment Run created at `createdAt`, soft-deleted or not. Call it more than once for
        /// a request with several runs.
        public Seed withEnrichmentRun(EnrichmentRunRecord.Status status, Instant createdAt, boolean deleted) {
            seededRuns.add(new RunSpec(status, createdAt, deleted));
            return this;
        }

        public Seed legalName(String name) {
            this.legalName = name;
            return this;
        }

        public Seed applicant(String name, String email) {
            this.applicantName = name;
            this.applicantEmail = email;
            return this;
        }

        /// Sets the applicant's organisation website, optional.
        public Seed website(@Nullable String website) {
            this.website = website;
            return this;
        }

        /// Sets the representative's phone number, optional.
        public Seed representativePhone(@Nullable String phone) {
            this.representativePhone = phone;
            return this;
        }

        public Seed ownedBy(UUID owner) {
            this.applicantUserId = owner;
            return this;
        }

        /// Leaves the request without an applicant account, a state no intake path produces; approving it is refused.
        public Seed withoutApplicantAccount() {
            this.applicantUserId = null;
            return this;
        }

        /// Marks the request as waiting for its claimed account's owner to confirm or decline it. Meaningful for a
        /// `Created` request only.
        public Seed awaitingHolderConfirmation() {
            this.awaitingHolderConfirmation = true;
            return this;
        }

        public Seed country(String isoCountry) {
            this.intakeCountry = isoCountry;
            return this;
        }

        /// Sets the street/house-number pair, naively split from a single free-text `line1` (last whitespace token
        /// starting with a digit is the house number; `null` clears both).
        public Seed address(@Nullable String line1) {
            this.street = line1 == null ? null : streetOf(line1);
            this.houseNumber = line1 == null ? null : houseNumberOf(line1);
            return this;
        }

        /// Sets the full registered address, which admission copies onto the admitted participant's Legal Entity. A
        /// null `countryCode` is a request whose applicant gave no address country.
        public Seed address(String line1, String postalCode, String city, @Nullable String countryCode) {
            address(line1);
            this.postalCode = postalCode;
            this.city = city;
            this.countryCode = countryCode;
            return this;
        }

        /// Sets the address as already-discrete fields, bypassing the free-text split [#address] does.
        public Seed address(
                String street,
                String houseNumber,
                @Nullable String addition,
                String postalCode,
                String city,
                String countryCode) {
            this.street = street;
            this.houseNumber = houseNumber;
            this.addition = addition;
            this.postalCode = postalCode;
            this.city = city;
            this.countryCode = countryCode;
            return this;
        }

        /// Attaches a signed Terms and Conditions attribute with an accepted signature — the default, since
        /// `terms.signed` blocks submit, `terms.signature-accepted` blocks approval, and these defaults are meant to be
        /// submittable and approvable. Stays as a named call so a test asserting that admission carries the signature
        /// over says so out loud. The signature carries no signed-document link: the full signature evidence chain is
        /// [TermsAndConditionsEvidenceIT]'s subject, not this one's.
        public Seed withSignedTermsAndConditions() {
            this.signedTermsAndConditions = true;
            return this;
        }

        /// Attaches a signed Terms and Conditions attribute whose signature is at `status` — `Pending` for a signature
        /// the administrator has not yet accepted, the shape a `terms.signature-accepted` refusal needs.
        public Seed withSignatureAt(Evidence.Status status) {
            this.signedTermsAndConditions = true;
            this.signatureStatus = status;
            return this;
        }

        /// Leaves signing authority unrecorded, so the request carries neither an eHerkenning attestation, a mandate
        /// nor a judgement on `terms.signatory-authorized` — the shape that composition's refusal, and any test that
        /// needs the terms decision advised against, needs. A seed carries an approving judgement by default so that it
        /// is approvable.
        public Seed withoutSigningAuthority() {
            this.signingAuthorityApproved = false;
            return this;
        }

        /// Leaves the request with no verification on file — neither a matched eHerkenning evidence nor a mandate
        /// document — the shape a `verification.on-file` submit refusal needs. An NL seed carries an unjudged mandate by
        /// default so that it is submittable and rolls up like a verified request.
        public Seed withoutVerificationOnFile() {
            this.verificationOnFile = false;
            return this;
        }

        /// Leaves the consortium terms unaccepted — the shape a `terms.signed` submit refusal needs.
        public Seed withoutSignedTermsAndConditions() {
            this.signedTermsAndConditions = false;
            return this;
        }

        /// Omits the register extract that would otherwise be seeded on review-ready requests.
        public Seed withoutRegisterExtract() {
            this.withRegisterExtract = false;
            return this;
        }

        /// Controls whether the seeded register extract reports the company entry found or absent.
        public Seed withRegisterExtract(boolean entryFound) {
            this.withRegisterExtract = true;
            this.registerExtractAskedFor = true;
            this.registerEntryFound = entryFound;
            return this;
        }

        /// Adds an identifier, replacing the default fresh verified KvK the seed would otherwise carry.
        public Seed identifier(SchemeUri scheme, String value, AttributeWithEvidence.Status validationStatus) {
            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = new IdentifierUri(scheme, value);
            identifier.validationStatus = validationStatus;
            seededIdentifiers.add(identifier);
            return this;
        }

        /// Attaches one [Evidence] row to the seeded identifier, so a caller can exercise a surface that RENDERS
        /// verification records. A plain seed carries none: it drops a request straight into its target state and so
        /// never runs the enrichment/check pipeline that records Evidence in a real onboarding. Opt-in, because most
        /// probes do not care.
        public Seed withEvidence(String type, Evidence.Source source, Evidence.Status validationStatus) {
            var evidence = new Evidence();
            evidence.type = type;
            evidence.source = source;
            evidence.validationStatus = validationStatus;
            seededEvidence.add(evidence);
            return this;
        }

        /// Seeds a request past submit without the decision rows submit opens — the shape of a request that reached
        /// review before submit opened them.
        public Seed withoutDecisionRows() {
            this.withDecisionRows = false;
            return this;
        }

        /// Seeds no identifier at all — the missing-identifier probes' shape (e.g. a RED rollup row).
        public Seed withoutIdentifier() {
            this.withoutIdentifier = true;
            return this;
        }

        /// Sets the reviewer note the row carries after the lifecycle walk (e.g. the send-back reason a
        /// ChangesRequested request shows the applicant).
        public Seed decisionNote(String note) {
            this.decisionNote = note;
            return this;
        }

        /// Builds the request, walks it to `target` along the entity's legal lifecycle edges, and persists it in a
        /// fresh committed transaction. The pre-submit states keep `submittedAt` null; every state from
        /// `NeedsReview` onwards stamps it.
        public OnboardingRequest in(Status target) {
            var request = new OnboardingRequest();
            request.legalName = legalName;
            request.applicantName = applicantName;
            request.applicantEmail = applicantEmail;
            request.applicantUserId = applicantUserId;
            request.intakeCountry = intakeCountry;
            request.street = street;
            request.houseNumber = houseNumber;
            request.addition = addition;
            request.postalCode = postalCode;
            request.city = city;
            request.countryCode = countryCode;
            request.website = website;
            request.representativePhone = representativePhone;
            request.awaitingHolderConfirmation = awaitingHolderConfirmation;
            request.submittedAt = PRE_SUBMIT_STATES.contains(target) ? null : Instant.now();
            if (signedTermsAndConditions) {
                signTerms(request, signatureStatus);
            }
            if (signingAuthorityApproved) {
                approveSigningAuthority(request);
            }
            if (seededIdentifiers.isEmpty() && !withoutIdentifier) {
                identifier(SCHEME_0106, uniqueKvkNumber(), AttributeWithEvidence.Status.Verified);
            }
            seededIdentifiers.forEach(request::addIdentifier);
            if (verificationOnFile && "NL".equals(intakeCountry) && !withoutIdentifier
                    && seededEvidence.stream().noneMatch(evidence -> MANDATE_EVIDENCE_TYPE.equals(evidence.type))) {
                withEvidence(MANDATE_EVIDENCE_TYPE, Evidence.Source.ByParticipant, Evidence.Status.Pending);
            }
            OnboardingLifecycleSeed.driveTo(request, target);
            request.lastDecisionNote = decisionNote;
            QuarkusTransaction.requiringNew().run(() -> {
                // The join's own association to the identifier carries no PERSIST cascade (only REMOVE, so removing
                // the join can give up the identifier too) — the identifier row is this seed's to persist first.
                seededIdentifiers.forEach(identifiers::persist);
                requests.persist(request);
                if (withDecisionRows && !PRE_SUBMIT_STATES.contains(target)) {
                    openDecisions(request, APPROVED_STATES.contains(target) ? AttributeWithEvidence.Status.Verified
                            : AttributeWithEvidence.Status.Pending);
                }
                // After the request: Evidence points at a persisted identifier.
                if (!seededEvidence.isEmpty() && !request.legalEntityIdentifiersViaJoin().isEmpty()) {
                    var identifier = request.legalEntityIdentifiersViaJoin().iterator().next();
                    seededEvidence.forEach(evidence -> {
                        identifier.addEvidence(evidence,
                                attestationTypes.attestationTypes(evidence.type, request.intakeCountry, identifier));
                        evidences.persist(evidence);
                    });
                }
                if (withRegisterExtract && !withoutIdentifier && !request.legalEntityIdentifiersViaJoin().isEmpty()) {
                    var identifier = request.legalEntityIdentifiersViaJoin().iterator().next();
                    var extractTypes = registerExtractTypes(request, identifier);
                    if (extractTypes.isEmpty()) {
                        return;
                    }
                    var evidence = new Evidence();
                    evidence.type = EvidenceTypes.REGISTER_EXTRACT;
                    evidence.source = Evidence.Source.Automatic;
                    evidence.validationStatus = registerEntryFound ? Evidence.Status.Approved
                            : Evidence.Status.Rejected;
                    identifier.addEvidence(evidence, extractTypes);
                    evidences.persist(evidence);

                    var extract = new RegisterExtract();
                    extract.evidence = evidence;
                    extract.entryFound = registerEntryFound;
                    extract.officialName = registerEntryFound
                            ? (request.legalName != null ? request.legalName : "Test Company")
                            : null;
                    extract.address = registerEntryFound ? (request.street != null
                            ? (request.street + " " + (request.houseNumber != null ? request.houseNumber : ""))
                            : "Kade 5") : null;
                    registerExtracts.persist(extract);
                }
            });
            seededRuns.forEach(run -> seedEnrichmentRun(request.id, run.status(), run.createdAt(), run.deleted()));
            return request;
        }

        /// Opens one decision row in `status`, live on `request`, per decision its evaluator declares — the rows the
        /// real submit opens, attributed like it to the applicant. The signed-terms row the seed already holds is that
        /// decision's row, so it is moved to `status` rather than opened a second time.
        private void openDecisions(OnboardingRequest request, AttributeWithEvidence.Status status) {
            var signed = request.termsAndConditionsSigned();
            for (var decisionId : enrichment.declaredDecisionIds(request)) {
                if (signed != null && signed.type.equals(decisionId)) {
                    signed.validationStatus = status;
                    continue;
                }
                var row = new OnboardingDecisionAttribute();
                row.type = decisionId;
                row.validationStatus = status;
                row.createdBy = request.applicantUserId;
                decisionAcceptances.persist(row);
                decisionAttributeRequestJoins
                        .persist(OnboardingRequestDecisionAttribute.of(request, row, true, request.applicantUserId));
            }
        }

        /// Returns the Attestation Types a register extract attests on `identifier` under the request's Intake Country.
        /// A default extract is seeded only where a catalogue declares one, the way a register enricher writes one only
        /// there; empty means "seed none". An extract asked for with [#withRegisterExtract(boolean)] is always seeded,
        /// so an undeclared one fails the seed rather than vanishing.
        private Set<String> registerExtractTypes(OnboardingRequest request, LegalEntityIdentifier identifier) {
            try {
                return attestationTypes.attestationTypes(EvidenceTypes.REGISTER_EXTRACT, request.intakeCountry,
                        identifier);
            } catch (IllegalStateException undeclared) {
                if (registerExtractAskedFor) {
                    throw undeclared;
                }
                return Set.of();
            }
        }
    }
}
