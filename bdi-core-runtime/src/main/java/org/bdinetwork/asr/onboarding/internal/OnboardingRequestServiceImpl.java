package org.bdinetwork.asr.onboarding.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.Transactional;
import jakarta.validation.Validator;
import jakarta.validation.groups.Default;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.UriBuilder;

import org.bdinetwork.asr.attribute.AttributeLifecycle;
import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.attribute.exceptions.IllegalAttributeTransitionException;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.AccountDetails;
import org.bdinetwork.asr.common.AccountLookupFailedException;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.Failures;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.Rollup;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.onboarding.AccountOrigin;
import org.bdinetwork.asr.onboarding.AdminIntakeChecks;
import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.ApplicantEmail;
import org.bdinetwork.asr.onboarding.ApplicantNameGuess;
import org.bdinetwork.asr.onboarding.AttributeTransitions;
import org.bdinetwork.asr.onboarding.CheckDigitValidator;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.bdinetwork.asr.onboarding.EvaluationDelta;
import org.bdinetwork.asr.onboarding.IdentifierShapes;
import org.bdinetwork.asr.onboarding.IntakeRow;
import org.bdinetwork.asr.onboarding.IntakeWarning;
import org.bdinetwork.asr.onboarding.OnboardingCallback;
import org.bdinetwork.asr.onboarding.OnboardingEnrichment;
import org.bdinetwork.asr.onboarding.OnboardingIntake;
import org.bdinetwork.asr.onboarding.OnboardingProvider;
import org.bdinetwork.asr.onboarding.OnboardingReads;
import org.bdinetwork.asr.onboarding.OnboardingRoutes;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.ProvisionedAccount;
import org.bdinetwork.asr.onboarding.Severity;
import org.bdinetwork.asr.onboarding.dto.AdminOnboardingReqResp;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.EnrichmentRunResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingCreatedResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingIntakeResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingReqResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute;
import org.bdinetwork.asr.onboarding.exceptions.AccountProvisioningFailedException;
import org.bdinetwork.asr.onboarding.exceptions.ActiveParticipantExistsException;
import org.bdinetwork.asr.onboarding.exceptions.BulkImportValidationException;
import org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException;
import org.bdinetwork.asr.onboarding.internal.persistence.EnrichmentRunRecordRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.bdinetwork.asr.participant.ParticipantService;
import org.hibernate.exception.ConstraintViolationException;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.bdinetwork.asr.audit.Action.Modified;

import io.quarkus.arc.All;
import io.quarkus.narayana.jta.QuarkusTransaction;

/// The single hidden implementation of the onboarding module's per-duty seams —
/// [OnboardingRoutes], [OnboardingIntake], [OnboardingReads], [OnboardingEnrichment] and [AttributeTransitions] — so
/// each caller injects only the duty it uses. A duplicate open business-register identifier is persisted and surfaced as
/// a warning on the response; only an existing participant fails intake, with
/// [ActiveParticipantExistsException]. Reaches no external registry, so anonymous intake is neither a cost nor a scrape
/// vector.
///
/// @apiNote This is also the core side of [org.bdinetwork.asr.onboarding.OnboardingCallback]: a country-specific
///          [org.bdinetwork.asr.onboarding.OnboardingProvider] collects the intake data and reports back here for
///          persistence and confirmation building.
@ApplicationScoped
public class OnboardingRequestServiceImpl implements OnboardingRoutes, OnboardingIntake, OnboardingReads,
        OnboardingEnrichment, AttributeTransitions, OnboardingCallback {

    private static final Logger LOG = Logger.getLogger(OnboardingRequestServiceImpl.class);

    /// The partial unique index keeping one live answer row per declared decision; matched by name so only that race is
    /// retried. Declared by the `003-decision-attribute-uniqueness` changelog.
    private static final String LIVE_ANSWER_INDEX = "uq_onboarding_decision_attribute_live";

    private final OnboardingRequestRepository repository;

    /// Every country-specific onboarding wizard CDI discovered, in discovery order.
    private final List<OnboardingProvider> providers;

    /// Mints or reuses the applicant's Keycloak identity at intake.
    private final ApplicantAccountProvisioner accountProvisioner;

    private final LegalEntityIdentifiers identifiers;
    private final ParticipantService participants;
    private final OnboardingDecisionAttributeRepository decisionRows;
    private final OnboardingRequestDecisionAttributeRepository decisionJoins;

    /// The one open-request duplicate predicate, shared with the edit path behind [OnboardingTransitions]. Intake
    /// surfaces a hit as a warning; the edit path refuses it.
    private final OpenRequestDuplicates duplicates;

    /// The ownership guard behind [#findReadable]: a non-admin reader goes through the same
    /// [OnboardingTransitions#findOwned] every requestor verb runs.
    private final OnboardingTransitions transitions;

    /// Assembles the control-evidence summary the back-office read embeds. Onboarding depends on the attribute module
    /// through this seam.
    private final EvidenceService evidenceService;

    private final AuditRecorder auditRecorder;

    /// Resolves a request's evaluator by Intake Country and evaluates it, deriving each list row's
    /// [org.bdinetwork.asr.common.Rollup] and serving the evaluation endpoint with the judgement that gates submit
    /// and approve.
    private final OnboardingEvaluations evaluations;

    /// Batches, for one admin-list page, the reads the evaluations make per request.
    private final ListPrefetch listPrefetch;

    /// Runs Submission enrichment synchronously at intake, so the fresh `Created` request already carries its offline
    /// derivations such as a minted EUID. Review enrichment runs on `submit`.
    private final EnrichmentRun enrichmentRun;

    /// Announces lifecycle state changes. Intake announces the initial `Draft` here, so the audit, email and logging
    /// listeners that observe [org.bdinetwork.asr.onboarding.OnboardingTransitions] also see request creation.
    private final Event<OnboardingStatusChangedEvent> statusChanged;

    /// Applies Bean Validation per row in [#importAll]. Self-service intake gets its validation from the JAX-RS
    /// `@Valid` boundary instead.
    private final Validator validator;

    /// The read side of the persisted Enrichment Runs the review screen reports.
    private final EnrichmentRunRecordRepository enrichmentRuns;

    /// Deserialises the run record's blocked-writes JSON back into report entries for the read side.
    private final ObjectMapper objectMapper;

    /// The business register scheme each country requires, so a read ranks the applicant's own register identifier
    /// ahead of the identifiers enrichment derived from it.
    private final OrganizationAliasSchemes schemes;

    private final TransactionSynchronizationRegistry transactions;

    OnboardingRequestServiceImpl(
            OnboardingRequestRepository repository,
            @All List<OnboardingProvider> providers,
            ApplicantAccountProvisioner accountProvisioner,
            LegalEntityIdentifiers identifiers,
            ParticipantService participants,
            OnboardingDecisionAttributeRepository decisionRows,
            OnboardingRequestDecisionAttributeRepository decisionJoins,
            OpenRequestDuplicates duplicates,
            OnboardingTransitions transitions,
            EvidenceService evidenceService,
            AuditRecorder auditRecorder,
            Event<OnboardingStatusChangedEvent> statusChanged,
            OnboardingEvaluations evaluations,
            ListPrefetch listPrefetch,
            Validator validator,
            EnrichmentRun enrichmentRun,
            EnrichmentRunRecordRepository enrichmentRuns,
            ObjectMapper objectMapper,
            OrganizationAliasSchemes schemes,
            TransactionSynchronizationRegistry transactions) {
        this.repository = repository;
        this.providers = providers;
        this.accountProvisioner = accountProvisioner;
        this.identifiers = identifiers;
        this.participants = participants;
        this.decisionRows = decisionRows;
        this.decisionJoins = decisionJoins;
        this.duplicates = duplicates;
        this.transitions = transitions;
        this.evidenceService = evidenceService;
        this.auditRecorder = auditRecorder;
        this.statusChanged = statusChanged;
        this.evaluations = evaluations;
        this.listPrefetch = listPrefetch;
        this.validator = validator;
        this.enrichmentRun = enrichmentRun;
        this.enrichmentRuns = enrichmentRuns;
        this.objectMapper = objectMapper;
        this.schemes = schemes;
        this.transactions = transactions;
    }

    /// Returns the anonymous intake route and intake field options of the first provider that supports the given
    /// country, resolving that provider exactly once.
    ///
    /// @param country ISO 3166-1 alpha-2 country code of the applicant, any case
    /// @return the chosen provider's intake route and its intake fields' fixed option sets
    /// @throws NotFoundException when no provider supports the country
    public OnboardingIntakeResp intake(String country) {
        var provider = providerFor(country);
        return new OnboardingIntakeResp(provider.entryUrl(), provider.fieldOptions());
    }

    /// Returns the authenticated applicant edit route of the first provider that supports the given country.
    ///
    /// @param country ISO 3166-1 alpha-2 country code of the applicant, any case
    /// @return the chosen provider's edit-page route, relative to the frontend's base URL
    /// @throws NotFoundException when no provider supports the country
    public String editUrl(String country) {
        return providerFor(country).editUrl();
    }

    /// Returns the first provider supporting `country`, matched case-insensitively. The code is uppercased here, once,
    /// so providers match exactly against canonical ISO codes.
    private OnboardingProvider providerFor(String country) {
        var countryCode = country.toUpperCase(Locale.ROOT);
        return providers.stream().filter(provider -> provider.supports(countryCode)).findFirst()
                .orElseThrow(() -> new NotFoundException("No onboarding provider for country " + country));
    }

    /// Persists a new onboarding request in `Created` state. A duplicate open identifier is persisted and reported as
    /// [OnboardingReqResp#warning].
    ///
    /// @implNote Shares its persist internals with [#importAll]: [#buildAndPersist] does the participant-exists refusal,
    ///           the duplicate warning and the row build. The applicant's email gets a Keycloak account —
    ///           [#provision] mints or reuses it and stamps `applicantUserId`. [#announceCreated] fires the initial
    ///           `Created` event as `SELF_SERVICE`, so no invitation follows: the applicant claims the account with the
    ///           access code in the same tab instead. When the account is already claimed (it holds a password), the
    ///           returned view omits `applicantUserId`: this is an anonymous path, and the stored request still carries
    ///           the `sub`.
    /// @param applicantEmail the anonymous applicant's email
    /// @throws ActiveParticipantExistsException when a participant already exists for any of the identifiers
    @Override
    @Transactional
    public OnboardingReqResp save(CreateOnboardingReq request, String applicantEmail) {
        var persisted = buildAndPersist(request, null);
        var account = provision(persisted.request(), applicantEmail, request.locale(), request.applicantFirstName(),
                request.applicantLastName());
        boolean claimed = markAwaitingIfClaimed(persisted.request(), account);
        // The identifiers are already attached by buildAndPersist, so an offline derivation such as the EUID is minted
        // before the applicant's confirmation. The submit transition re-runs Submission for post-intake edits.
        enrichmentRun.runSubmission(persisted.request());
        announceCreated(persisted.request(), null, account, AccountOrigin.SELF_SERVICE);
        // An anonymous caller learns a claimed account's existence (one accepted bit), never its identity: without the
        // sub the applicant is sent to log in rather than into the reset-credentials flow.
        var disclosedSub = claimed ? null : account.sub();
        return OnboardingReqResp.forConfirmation(persisted.request(), disclosedSub, persisted.warning(), schemes);
    }

    /// Marks a request awaiting its holder's confirmation when its applicant email resolved to an already-claimed
    /// account: the request names someone else's mailbox, so it waits for that account's owner. Self-service intake and
    /// bulk import share this one rule.
    ///
    /// @return true when the account is claimed and the request was marked
    private static boolean markAwaitingIfClaimed(OnboardingRequest request, ProvisionedAccount account) {
        boolean claimed = !account.created();
        if (claimed) {
            request.markAwaitingHolderConfirmation();
        }
        return claimed;
    }

    private static final SchemeDisplay SCHEMES = SchemeDisplay.defaults();

    /// The translation key for the participant-exists rule reported as a bulk row error.
    private static final String ACTIVE_PARTICIPANT_KEY = "onboarding.request.activeParticipantExists";

    private static final SchemeUri SCHEME_KBO = new SchemeUri("urn:iso6523:0208");

    private static final SchemeUri SCHEME_KVK = new SchemeUri("urn:iso6523:0106");

    private static final SchemeUri SCHEME_EUID = new SchemeUri("urn:bdi:legal-id:euid");

    private static final Pattern KVK_NUMBER = Pattern.compile(IdentifierShapes.KVK_NUMBER_PATTERN);

    private static final Pattern REGISTER_NUMBER = Pattern.compile(IdentifierShapes.REGISTER_NUMBER_PATTERN);

    /// A German register EUID, `DE<courtCode>.<registerType><registerNumber>`, capturing the register number.
    private static final Pattern GERMAN_REGISTER_EUID = Pattern
            .compile("DE[^.]+\\.(?:" + IdentifierShapes.REGISTER_TYPE_PATTERN + ")(.*)");

    /// Creates every bulk row atomically against the intake-grade gate. See [OnboardingRequestService#importAll] for
    /// the full contract.
    @Override
    @Transactional
    public List<OnboardingReqResp> importAll(List<IntakeRow> rows, UUID createdBy) {
        // One pre-flight probe, so a Keycloak outage fails with 503 before any row is touched. The in-transaction
        // compensation below is what actually guarantees atomicity.
        accountProvisioner.assertLive();

        var errors = validateRows(rows);
        if (!errors.isEmpty()) {
            throw new BulkImportValidationException(errors);
        }

        // Every row cleared the gate: persist all, then provision every account inside this one transaction with no
        // mail. A provisioning failure compensates the accounts this batch created and rethrows, rolling the whole
        // transaction back. After the commit, the listener sends each unclaimed row its invitation and each claimed
        // row, which is held for its holder, the confirm-application mail.
        var persisted = rows.stream().map(row -> buildAndPersist(row.request(), createdBy)).toList();
        var accounts = provisionAll(persisted, rows);

        var responses = new ArrayList<OnboardingReqResp>(persisted.size());
        for (int i = 0; i < persisted.size(); i++) {
            markAwaitingIfClaimed(persisted.get(i).request(), accounts.get(i));
            announceCreated(persisted.get(i).request(), createdBy, accounts.get(i), AccountOrigin.ADMIN_INVITATION);
            responses.add(
                    OnboardingReqResp.forConfirmation(persisted.get(i).request(), accounts.get(i).sub(),
                            persisted.get(i).warning(), schemes));
        }
        return List.copyOf(responses);
    }

    /// A bulk-import row's applicant email, Bean-Validated on its own because [CreateOnboardingReq] does not carry it:
    /// the same `@ApplicantEmail` contract the request records carry, so a malformed row fails the intake-grade gate
    /// like a single request does, addressed `row[N].applicantEmail`.
    private record ApplicantEmailHolder(
            @ApplicantEmail String applicantEmail) {
    }

    /// Validates every row against the intake-grade gate: Bean Validation on each [CreateOnboardingReq] and its own
    /// applicant email, plus the participant-exists rule and each identifier's register-number rule (the Belgian
    /// enterprise-number checksum, and the shape of a KvK number or a German register number).
    ///
    /// @implNote The Onboarding Evaluator is not consulted; the duplicate-open-request guard stays a warning
    ///           [#buildAndPersist] applies at persist time.
    @Override
    @Transactional
    public List<ViolationError> validateRows(List<IntakeRow> rows) {
        var errors = new ArrayList<ViolationError>();
        for (var intakeRow : rows) {
            var rowErrors = new ArrayList<ViolationError>();
            int row = intakeRow.sheetRow();
            var request = intakeRow.request();
            validator.validate(request, Default.class, AdminIntakeChecks.class).stream().map(ViolationError::from)
                    .forEach(error -> rowErrors.add(rowScoped(row, error)));
            validator.validate(new ApplicantEmailHolder(intakeRow.applicantEmail())).stream()
                    .map(ViolationError::from).forEach(error -> rowErrors.add(rowScoped(row, error)));
            for (var identifierUri : request.identifiers()) {
                if (isHeldByParticipant(identifierUri)) {
                    rowErrors.add(new ViolationError("row[" + row + "].identifiers",
                            ActiveParticipantExistsException.messageFor(SCHEMES.label(identifierUri)),
                            ACTIVE_PARTICIPANT_KEY, null, Map.of("identifier", identifierUri.uri())));
                }

                var registerNumberError = registerNumberError(identifierUri);
                if (registerNumberError != null) {
                    rowErrors.add(rowScoped(row, registerNumberError));
                }
            }
            // Bean Validation returns a row's violations in hash order; sorting keeps the report stable.
            rowErrors.sort(Comparator.comparing(ViolationError::field).thenComparing(ViolationError::message));
            errors.addAll(rowErrors);
        }
        return List.copyOf(errors);
    }

    /// Judges one identifier's register number by the rule of its register: the Belgian enterprise-number checksum, the
    /// KvK number's shape, or the shape of the register number inside a German register EUID.
    ///
    /// @apiNote The single-request records enforce the same shapes through `@Pattern` on [IdentifierShapes]; this rule
    ///          catches the bulk path, whose identifier is minted straight from a spreadsheet cell. The KvK and
    ///          register-number keys are the `patternValue` variants, whose sentence names the number; the `@Pattern`
    ///          keys carry no value.
    /// @return the error addressed to `identifiers`, carrying the entered number as a param, or null when the number
    ///         passes or its register has no rule here
    private static @Nullable ViolationError registerNumberError(IdentifierUri identifierUri) {
        var value = identifierUri.value();
        if (SCHEME_KBO.equals(identifierUri.scheme()) && !CheckDigitValidator.isValidEnterpriseNumber(value)) {
            return new ViolationError("identifiers", "The Belgian enterprise number " + value + " is not valid",
                    "onboarding.validation.enterpriseNumber.checksum", null, Map.of("enterpriseNumber", value));
        }
        if (SCHEME_KVK.equals(identifierUri.scheme()) && !KVK_NUMBER.matcher(value).matches()) {
            return new ViolationError("identifiers", "The KvK number " + value + " must be 8 digits",
                    "onboarding.validation.kvkNumber.patternValue", null, Map.of("kvkNumber", value));
        }
        if (!SCHEME_EUID.equals(identifierUri.scheme())) {
            return null;
        }
        var germanRegister = GERMAN_REGISTER_EUID.matcher(value);
        if (!germanRegister.matches()) {
            return null;
        }
        var registerNumber = germanRegister.group(1);
        if (REGISTER_NUMBER.matcher(registerNumber).matches()) {
            return null;
        }
        return new ViolationError("identifiers", "The register number " + registerNumber + " must be digits",
                "onboarding.validation.registerNumber.patternValue", null, Map.of("registerNumber", registerNumber));
    }

    /// Prefixes a [ViolationError]'s `field` with its `row[N].` scope, keeping the message and translation key, so a
    /// failure on `applicantEmail` in row 3 reads `row[3].applicantEmail`.
    private static ViolationError rowScoped(int row, ViolationError error) {
        return new ViolationError("row[" + row + "]." + error.field(), error.message(), error.key(), error.column(),
                error.params());
    }

    /// Provisions the Keycloak account for every persisted row in order, sending no mail.
    ///
    /// @implNote A provisioning failure deletes the accounts this batch minted, then rethrows it as an
    ///           [AccountProvisioningFailedException] so the transaction rolls back. Once every account exists,
    ///           [MintedAccountsRollbackCompensation] repeats that delete if the transaction is rolled back after all —
    ///           a failing in-transaction observer (the invitation's QUEUED audit write) or a failing commit would
    ///           otherwise leave the accounts behind with no request. Only [ProvisionedAccount#minted] accounts are ever
    ///           deleted: a reused account, claimed or not, can belong to another, committed request.
    /// @return the accounts, positionally aligned with `persisted`
    private List<ProvisionedAccount> provisionAll(List<PersistedRequest> persisted, List<IntakeRow> rows) {
        var accounts = new ArrayList<ProvisionedAccount>(persisted.size());
        var mintedSubs = new ArrayList<UUID>();
        for (int i = 0; i < persisted.size(); i++) {
            var pr = persisted.get(i);
            var row = rows.get(i);
            var req = row.request();
            try {
                var account = provision(pr.request(), row.applicantEmail(), req.locale(), req.applicantFirstName(),
                        req.applicantLastName());
                accounts.add(account);
                if (account.minted()) {
                    mintedSubs.add(account.sub());
                }
            } catch (RuntimeException provisioningFailed) {
                mintedSubs.forEach(accountProvisioner::deleteAccount);
                throw new AccountProvisioningFailedException(provisioningFailed);
            }
        }
        if (!mintedSubs.isEmpty()) {
            transactions.registerInterposedSynchronization(
                    new MintedAccountsRollbackCompensation(accountProvisioner, mintedSubs));
        }
        return accounts;
    }

    /// One persisted, not yet provisioned intake row.
    ///
    /// @param warning the duplicate-open-request warning, null when no duplicate was found
    private record PersistedRequest(OnboardingRequest request, @Nullable IntakeWarning warning) {
    }

    /// Builds and persists one `Created` onboarding request from the intake DTO, attaching its identifiers and
    /// provisioning nothing. Flushes, so the generated `requestId` is available to the returned view.
    ///
    /// @return the managed request with its duplicate-open-request warning
    /// @throws ActiveParticipantExistsException when a participant already exists for any of the identifiers
    private PersistedRequest buildAndPersist(CreateOnboardingReq request, @Nullable UUID createdBy) {
        for (var identifierUri : request.identifiers()) {
            if (isHeldByParticipant(identifierUri)) {
                throw new ActiveParticipantExistsException(
                        ActiveParticipantExistsException.messageFor(SCHEMES.label(identifierUri)));
            }
        }

        IntakeWarning warning = null;
        for (var identifierUri : request.identifiers()) {
            if (duplicates.existsFor(identifierUri)) {
                warning = OpenRequestDuplicates.warning(identifierUri);
                break;
            }
        }

        var onboardingRequest = new OnboardingRequest();
        onboardingRequest.createdBy = createdBy;
        onboardingRequest.legalName = request.legalName();
        onboardingRequest.applicantName = request.applicantName();
        onboardingRequest.applicantLocale = request.locale();
        onboardingRequest.street = request.street();
        onboardingRequest.houseNumber = request.houseNumber();
        onboardingRequest.addition = request.addition();
        onboardingRequest.postalCode = request.postalCode();
        onboardingRequest.city = request.city();
        onboardingRequest.countryCode = request.countryCode();
        onboardingRequest.intakeCountry = request.intakeCountry();
        onboardingRequest.representativeRole = request.representativeRole();
        onboardingRequest.representativePhone = request.representativePhone();
        onboardingRequest.website = WebsiteUrls.normalise(request.website());
        // Both intake routes (admin bulk import and self-registration) land in Created: the request sits pre-review,
        // pre-activation, until the applicant's first authenticated read promotes it (COMP-410). `submittedAt` stays
        // null here — the submit transition stamps it, so FIFO triage sorts these last.
        onboardingRequest.markCreated();

        // Every request carries at least one LegalEntityIdentifier. Persisted explicitly before the join
        // `OnboardingRequest#addIdentifier` mints: that join's own association to it carries no cascade, so it needs
        // an already-managed identifier to point at.
        for (var identifierUri : request.identifiers()) {
            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = identifierUri;
            identifiers.write(identifier);
            onboardingRequest.addIdentifier(identifier, createdBy);
        }

        repository.persist(onboardingRequest);
        repository.flush();
        return new PersistedRequest(onboardingRequest, warning);
    }

    /// Provisions the applicant's Keycloak identity for a persisted request and stamps `applicantUserId`, so every
    /// later requestor verb has a real Actor to check ownership against. Sends no mail.
    ///
    /// @implNote A provisioning failure propagates, so the caller compensates and rolls back and no committed request
    ///           carries a null `applicantUserId`. The invited applicant's invitation mail rides the
    ///           [#announceCreated] event to an after-commit observer.
    private ProvisionedAccount provision(
            OnboardingRequest onboardingRequest,
            String applicantEmail,
            @Nullable String locale,
            @Nullable String firstName,
            @Nullable String lastName) {
        onboardingRequest.applicantEmail = applicantEmail;
        // No entered name (a self-service intake hands none) or one equal to the email is no real name: the stored
        // request gets the name guessed from the email, or null when the address yields none, and never shows the raw
        // address as a name. The account is handed the entered name only when it is a real one; otherwise it falls
        // back to the same guess, not to a split of the guessed display name.
        var enteredName = onboardingRequest.applicantName;
        if (enteredName == null || enteredName.isBlank() || applicantEmail.equals(enteredName)) {
            enteredName = null;
            onboardingRequest.applicantName = ApplicantNameGuess.guess(applicantEmail).displayName().orElse(null);
        }
        var account = accountProvisioner.ensureAccount(applicantEmail, locale, enteredName, firstName, lastName);
        onboardingRequest.applicantUserId = account.sub();
        return account;
    }

    /// Announces the initial `Created` state, so the audit, email and logging listeners treat intake like any other
    /// transition. A freshly created account's `sub` and the intake's `origin` ride on the event, so an invited
    /// applicant's invitation is mailed after commit.
    ///
    /// @implNote `from` is null to mark creation. The email listener is silent on `Created`; the applicant's
    ///           confirmation belongs to the submit transition.
    /// @param createdBy the admin who ran a bulk import, or null for anonymous self-service intake
    /// @param origin    who set the intake in motion; decides whether a fresh account is mailed an invitation
    private void announceCreated(
            OnboardingRequest onboardingRequest,
            @Nullable UUID createdBy,
            ProvisionedAccount account,
            AccountOrigin origin) {
        Actor actor = createdBy != null ? new Actor(createdBy) : null;
        UUID newlyCreatedAccountSub = account.created() ? account.sub() : null;
        statusChanged.fire(new OnboardingStatusChangedEvent(onboardingRequest, null, OnboardingRequest.Status.Created,
                actor, null, List.of(), newlyCreatedAccountSub, origin, null));
    }

    /// Promotes a still-`Created` request to `InProgress` and announces the move, attributed to its own applicant.
    ///
    /// @implNote The promotion rides [OnboardingRequest#activate], so a request already past `Created`, or still
    ///           awaiting its owner's confirmation, is a no-op and announces nothing. Announcing keeps the append-only
    ///           status-change trail (ADR-00014) complete for this edge as well; the email listener is silent on
    ///           `InProgress`, so no mail rides this event.
    /// @param applicantUserId the owner's Keycloak `sub`, which is also the actor of their own activation
    private void announceActivated(OnboardingRequest onboardingRequest, UUID applicantUserId) {
        var from = onboardingRequest.status();
        onboardingRequest.activate();
        if (onboardingRequest.status() != from) {
            statusChanged.fire(new OnboardingStatusChangedEvent(onboardingRequest, from, onboardingRequest.status(),
                    new Actor(applicantUserId), null));
        }
    }

    /// Derives the applicant-facing confirmation of a completed intake: the request's back-office read URI as the
    /// location and the edit-page deep link in the body.
    ///
    /// @implNote The location is built from a constant path rather than JAX-RS `UriInfo`, because a provider may call
    ///           this back outside a resource method.
    @Override
    public IntakeConfirmation onboardingSucceeded(OnboardingReqResp saved) {
        var location = UriBuilder.fromPath("/v1/onboarding-requests/{id}").build(saved.id());
        return new IntakeConfirmation(location,
                new OnboardingCreatedResp(saved, OnboardingRoutes.editPageUrl(saved.id())));
    }

    /// Returns every non-deleted request across all statuses as view DTOs, oldest submission first, unbounded.
    ///
    /// @implNote Mapping happens inside this transaction, so the lazy `participant` association resolves against an open
    ///           persistence context.
    @Transactional
    public List<AdminOnboardingReqResp> list() {
        var requests = repository.listActiveOldestFirst();
        var identifiersByRequestId = requests.stream()
                .collect(Collectors.toMap(request -> request.id, OnboardingRequest::legalEntityIdentifiersViaJoin));
        var summaries = evidenceService.latestControlEvidence(identifiersByRequestId);
        // Each open row's rollup is derived on demand from its live Evaluation: N evaluations per page, no caching. The
        // reads those evaluations make per row are loaded for the page together: the statement count stays flat while the
        // queue's owners fit in one fetch batch and rises by one per quarkus.hibernate-orm.fetch.batch-size owners
        // after that. Computed inside the transaction so an evaluator reading a request's lazy identifiers or evidence
        // has an open persistence context.
        return listPrefetch.forRequests(requests,
                () -> requests.stream().map(request -> AdminOnboardingReqResp.forAdminList(request,
                        summaries.get(request.id), rollupFor(request), schemes)).toList());
    }

    /// Derives the list row's rollup from the request's live Evaluation.
    ///
    /// @apiNote A rollup answers who acts next, so a terminal request has none: an Approved request can otherwise render
    ///          RED. Omitting it is a view concern here, and the `/evaluation` endpoint still serves the full checklist
    ///          for a terminal request.
    /// @return the rollup, or null once the request is terminal per [OnboardingLifecycle#isTerminal]
    private @Nullable Rollup rollupFor(OnboardingRequest request) {
        if (OnboardingLifecycle.isTerminal(request.status())) {
            return null;
        }
        return evaluations.evaluate(request).rollup();
    }

    /// Returns the non-deleted requests owned by `applicantUserId`, across all statuses, for the requestor's own list.
    /// Open requests per [OnboardingLifecycle#isOpen] come first, then newest submission first within each group.
    ///
    /// @implNote The open-first partition is layered here rather than in SQL, because the `Status` enum ordinal is not
    ///           the open-then-terminal order. A stable sort over the repository's newest-first result keeps the
    ///           within-group `submittedAt` order. Mapping happens inside this transaction, so the lazy `participant`
    ///           association resolves against an open persistence context. Each row carries the [#rollupFor] rollup, so
    ///           the requestor's stoplight matches the admin's; these rows carry no control-evidence summary.
    ///
    ///           This is also the sole promotion seam for [OnboardingRequest#activate] (COMP-410): the caller's first
    ///           authenticated read of `/mine` after the underlying `GET /v1/onboarding-requests/mine` call promotes
    ///           any of their own still-`Created` requests to `InProgress` before the response is assembled, so the
    ///           returned view already reflects the promoted status. The promotion is idempotent — a request already
    ///           past `Created` is left untouched — and nothing else in the service promotes a request, so an
    ///           applicant who never authenticates stays `Created` indefinitely.
    /// @param applicantUserId the owner's Keycloak `sub`
    @Transactional
    public List<OnboardingReqResp> listOwnedBy(UUID applicantUserId) {
        var owned = repository.listOwnedByNewestFirst(applicantUserId);
        owned.forEach(request -> announceActivated(request, applicantUserId));
        owned.forEach(this::refreshGuessedApplicantName);
        return owned.stream()
                .sorted(Comparator.comparingInt(request -> OnboardingLifecycle.isOpen(request.status()) ? 0 : 1))
                .map(request -> OnboardingReqResp.forMine(request, rollupFor(request), schemes)).toList();
    }

    /// Loads a non-deleted onboarding request by id.
    ///
    /// @throws NotFoundException when no onboarding request with that id exists
    @Transactional
    public OnboardingRequest findById(UUID requestId) {
        return notDeleted(requestId, repository.findByIdOptional(requestId));
    }

    /// Loads a request whose data the admin may still write, refusing one that has reached a terminal state.
    ///
    /// @apiNote An admission hands the request's attribute rows to a Participant and leaves them reachable through the
    ///          approved request (ADR-00031). Writing them through this surface afterwards would edit the participant
    ///          register from a closed request.
    /// @throws OnboardingNotEditableException when the request is closed (Approved, Declined, Cancelled or Archived)
    private OnboardingRequest findWritable(UUID requestId) {
        return open(findById(requestId));
    }

    /// Loads a request like [#findWritable], under the row lock [OnboardingRequestRepository#findByIdForUpdate] takes,
    /// so the open-state check reads the status committed when the lock was granted.
    ///
    /// @throws OnboardingNotEditableException when the request is closed (Approved, Declined, Cancelled or Archived)
    @Override
    @Transactional
    public OnboardingRequest findWritableForUpdate(UUID requestId) {
        return open(notDeleted(requestId, repository.findByIdForUpdate(requestId)));
    }

    /// Returns the `found` request unless it is absent or soft-deleted.
    ///
    /// @throws NotFoundException when no live onboarding request with `requestId` exists
    private static OnboardingRequest notDeleted(UUID requestId, Optional<OnboardingRequest> found) {
        return found.filter(request -> !request.deleted)
                .orElseThrow(() -> new NotFoundException("No onboarding request with id " + requestId));
    }

    /// Returns `request` while it is open to the admin's writes.
    ///
    /// @throws OnboardingNotEditableException when the request is closed (Approved, Declined, Cancelled or Archived)
    private static OnboardingRequest open(OnboardingRequest request) {
        if (!OnboardingLifecycle.isOpen(request.status())) {
            throw new OnboardingNotEditableException(request.status());
        }
        return request;
    }

    /// Loads a request on the reader's behalf: an admin reads any request; anyone else goes through the same
    /// [OnboardingTransitions#findOwned] ownership guard every requestor verb runs.
    @Override
    @Transactional
    public OnboardingRequest findReadable(UUID requestId, Reader reader) {
        if (reader.admin()) {
            return findById(requestId);
        }
        var owned = transitions.findOwned(requestId, reader.actor());
        refreshGuessedApplicantName(owned);
        return owned;
    }

    /// Replaces an email-guessed `applicantName` on the owner's own unsubmitted request with the full name the account
    /// holds, so the wizard pre-fills the name the applicant entered at activation.
    ///
    /// @implNote Only a `Created` or `InProgress` request whose stored name still equals the guess for its email is
    ///           touched, so an admin-entered or wizard-saved name is never overwritten. An account with no name, or a
    ///           failing lookup, leaves the guess in place: an owner's read must not fail on it.
    private void refreshGuessedApplicantName(OnboardingRequest request) {
        if ((request.status() != OnboardingRequest.Status.Created
                && request.status() != OnboardingRequest.Status.InProgress)
                || request.applicantUserId == null || request.applicantEmail == null) {
            return;
        }
        var guess = ApplicantNameGuess.guess(request.applicantEmail).displayName().orElse(null);
        if (guess == null || !guess.equals(request.applicantName)) {
            return;
        }
        try {
            accountProvisioner.accountDetails(request.applicantUserId).map(AccountDetails::fullName)
                    .filter(name -> !name.isBlank()).ifPresent(name -> request.applicantName = name);
        } catch (AccountLookupFailedException e) {
            LOG.warnf("Could not read the account of request %s; keeping the guessed applicant name: %s", request.id,
                    Failures.reasonOf(e));
        }
    }

    /// Derives the request's live [Evaluation] through [OnboardingEvaluations], the same resolution the submit and
    /// approve guards use. Recomputes on every call, persisting and caching nothing.
    ///
    /// @implNote Runs transactional, so an evaluator reading the request's lazy identifiers or evidence has an open
    ///           persistence context.
    @Transactional
    public Evaluation evaluate(OnboardingRequest request) {
        return evaluations.evaluate(request);
    }

    /// Derives [#evaluate] plus the awaited steps' failures on the latest Enrichment Run,
    /// through [OnboardingEvaluations].
    @Transactional
    public Evaluation evaluateForReview(OnboardingRequest request) {
        return evaluations.evaluateForReview(request);
    }

    /// Composes the request's declared acceptance decision ids through [OnboardingEvaluations] without running their
    /// checks — the recognition-only half of [#evaluate].
    ///
    /// @implNote Runs transactional for the same reason [#evaluate] does: composing the groups reads the request's
    ///           lazy associations.
    @Override
    @Transactional
    public Set<String> declaredDecisionIds(OnboardingRequest request) {
        return evaluations.declaredDecisionIds(request);
    }

    /// Resolves the request's [org.bdinetwork.asr.onboarding.OnboardingEvaluator#approvalOverrideCeiling()] through
    /// [OnboardingEvaluations], the same resolution [#evaluate] uses.
    @Override
    @Transactional
    public Severity approvalOverrideCeiling(OnboardingRequest request) {
        return evaluations.approvalOverrideCeiling(request);
    }

    /// Runs every trigger family's enrichers for `requestId` on admin demand, bracketed between a before and after
    /// [Evaluation], and returns what moved. Runs for a non-deleted request in any status.
    ///
    /// @implNote The run loop itself terminates on new facts and does not consult the evaluator, so the delta is derived
    ///           here around the whole run. The guarded writes and both bracketing evaluations share this one
    ///           persistence context. The `findById` self-call joins this transaction, because Quarkus Arc weaves
    ///           `@Transactional` by subclassing the bean.
    /// @throws NotFoundException when no non-deleted onboarding request with that id exists
    @Override
    @Transactional
    public EvaluationDelta enrichManually(UUID requestId) {
        var request = findWritable(requestId);
        var before = evaluations.evaluate(request);
        enrichmentRun.runManual(request);
        var after = evaluations.evaluate(request);
        return EvaluationDelta.between(before, after);
    }

    /// Returns the latest persisted Enrichment Run for `requestId`, mapped to its report shape.
    ///
    /// @return the latest run report, or empty when the request was never enriched
    @Override
    @Transactional
    public Optional<EnrichmentRunResp> latestEnrichmentRun(UUID requestId) {
        return enrichmentRuns.latestFor(requestId).map(this::toRunResp);
    }

    private EnrichmentRunResp toRunResp(EnrichmentRunRecord record) {
        return new EnrichmentRunResp(record.id, record.trigger.name(), record.status.name(), record.failureReason,
                blockedWritesOf(record), enricherOutcomesOf(record), record.createdAt);
    }

    private List<EnrichmentRunResp.BlockedWriteResp> blockedWritesOf(EnrichmentRunRecord record) {
        if (record.blockedWrites == null) {
            return List.of();
        }
        try {
            List<BlockedIdentifierWrite> entries = objectMapper.readValue(record.blockedWrites, new TypeReference<>() {
            });
            return entries.stream().map(entry -> new EnrichmentRunResp.BlockedWriteResp(entry.scheme(),
                    entry.attemptedValue(), entry.existingValue(), entry.reasonOrCollision().name())).toList();
        } catch (JsonProcessingException corrupted) {
            // The write side serialised this JSON itself; unreadable content means a corrupted row, not bad input.
            throw new IllegalStateException("Corrupted blocked_writes JSON on enrichment run " + record.id, corrupted);
        }
    }

    /// Maps the record's per-enricher outcomes from JSON into report entries, as [#blockedWritesOf] does.
    ///
    /// @return the outcomes, empty when the record stores none
    private List<EnrichmentRunResp.EnricherOutcomeResp> enricherOutcomesOf(EnrichmentRunRecord record) {
        if (record.enricherOutcomes == null) {
            return List.of();
        }
        try {
            List<EnricherOutcome> outcomes = objectMapper.readValue(record.enricherOutcomes, new TypeReference<>() {
            });
            return outcomes.stream().map(outcome -> new EnrichmentRunResp.EnricherOutcomeResp(outcome.enricher(),
                    outcome.outcome().name(), outcome.failureReason(), outcome.failedStep())).toList();
        } catch (JsonProcessingException corrupted) {
            // The write side serialised this JSON itself; unreadable content means a corrupted row, not bad input.
            throw new IllegalStateException("Corrupted enricher_outcomes JSON on enrichment run " + record.id,
                    corrupted);
        }
    }

    /// Transitions an identifier's validation status according to [AttributeLifecycle], and records the change on the
    /// audit trail. An identifier with no status yet transitions from `Pending`.
    ///
    /// @apiNote Attribute-lifecycle validation is an onboarding concern and lives on this surface; evidence-status
    ///          transitions live behind the evidence seam. The audit payload is an [IdentifierVerdict], which names the
    ///          request and the identifier's label so the verdict outlives the identifier row.
    /// @throws NotFoundException                   when the identifier is not found in the given request
    /// @throws IllegalAttributeTransitionException when the action is not legal from the current status
    @Transactional
    public void transitionIdentifier(
            UUID requestId,
            UUID identifierId,
            AttributeLifecycleAction action,
            String reason,
            Actor actor) {
        var request = findWritable(requestId);
        var identifier = request.legalEntityIdentifiersViaJoin().stream().filter(i -> i.id.equals(identifierId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException(
                        "No identifier with id " + identifierId + " found in onboarding request " + requestId));

        var transition = AttributeLifecycle.transition(identifier.validationStatus, action);
        identifier.validationStatus = transition.to();
        identifiers.write(identifier);

        auditRecorder.record(IdentifierVerdict.ENTITY_TYPE, identifier.id.toString(), Modified,
                actor.sub().toString(), reason,
                IdentifierVerdict.of(requestId, identifier, transition.from().name(), transition.to().name(),
                        reason));
    }

    /// Returns the request's acceptance decisions, refusing an unknown or soft-deleted request so an empty map is never
    /// mistaken for "this request holds no decision rows yet".
    @Override
    @Transactional
    public Map<String, AttributeWithEvidence.Status> decisionAnswers(UUID requestId) {
        findById(requestId);
        return decisionRows.answersByDecisionId(requestId);
    }

    /// Moves the admin's answer to one declared acceptance decision: the answer *is* the decision attribute's
    /// validation status, so answering revises the `Pending` row submit opened rather than writing a second one, and
    /// answering again overwrites that same row. A request that reached review without the row gets it created on the
    /// first answer; a partial unique index keeps it at exactly one live row per declared decision either way.
    ///
    /// Re-affirming the answer already standing changes nothing, so it writes nothing, audits nothing and is judged
    /// against no advice; only a genuine change of mind moves the row and lands on the trail. The previous answers are
    /// not kept in this table: the audit trail is the answer's history (TDR-CORE-0018).
    ///
    /// @implNote Each answer runs in a fresh transaction that locks the request before it reads the status or the row,
    ///           as `approve` does. Two answers therefore run one after the other, and an answer waiting on an approve
    ///           that commits is refused, because the request it then reads is Approved. A submit or resubmit opening
    ///           the row takes no such lock, so a first answer can still race it: the loser's transaction dies on
    ///           `uq_onboarding_decision_attribute_live` and is retried once, where it finds that row and revises it.
    @Override
    public void transitionDecision(
            UUID requestId,
            String decisionId,
            AttributeLifecycleAction action,
            @Nullable String reason,
            Actor actor) {
        try {
            QuarkusTransaction.requiringNew().run(() -> answerDecision(requestId, decisionId, action, reason, actor));
        } catch (RuntimeException lostTheInsertRace) {
            if (!isDuplicateLiveAnswer(lostTheInsertRace)) {
                throw lostTheInsertRace;
            }
            QuarkusTransaction.requiringNew().run(() -> answerDecision(requestId, decisionId, action, reason, actor));
        }
    }

    /// The one answer upsert [#transitionDecision] runs, in a transaction of its own.
    ///
    /// @apiNote The audit entry is keyed by the owning *request*, not by the row, under
    ///          [AttributeTransitions#DECISION_AUDIT_ENTITY_TYPE] — so the request's activity feed reads its answer
    ///          history with one query, exactly as the verdict trail it replaces did.
    private void answerDecision(
            UUID requestId,
            String decisionId,
            AttributeLifecycleAction action,
            @Nullable String reason,
            Actor actor) {
        var request = findWritableForUpdate(requestId);
        if (!declaredDecisionIds(request).contains(decisionId)) {
            throw new NotFoundException(
                    "Onboarding request " + requestId + " declares no acceptance decision " + decisionId);
        }

        var existing = decisionRows.findAnswer(requestId, decisionId);
        var answer = existing.orElseGet(() -> {
            var fresh = new OnboardingDecisionAttribute();
            fresh.type = decisionId;
            fresh.createdBy = actor.sub();
            return fresh;
        });

        var transition = AttributeLifecycle.decisionAnswer(answer.validationStatus, action);
        if (transition.from() == transition.to()) {
            return;
        }
        var evaluation = evaluations.evaluate(request);
        var advice = DecisionAdvice.of(evaluation, decisionId).orElseThrow();
        advice.guardAnswer(action, reason, evaluation, evaluations.approvalOverrideCeiling(request));

        answer.validationStatus = transition.to();
        answer.updatedBy = actor.sub();
        decisionRows.persist(answer);
        if (existing.isEmpty()) {
            decisionJoins.persist(OnboardingRequestDecisionAttribute.of(request, answer, true, actor.sub()));
        }

        var overrideReason = advice.isOverriddenBy(action) ? reason : null;
        auditRecorder.record(AttributeTransitions.DECISION_AUDIT_ENTITY_TYPE, requestId.toString(), Modified,
                actor.sub().toString(), reason,
                new AttributeTransitions.DecisionAnswer(decisionId, transition.from().name(), transition.to().name(),
                        overrideReason, advice.overriddenCheckIds(action), reason));
    }

    /// Returns whether `thrown` is the answer row losing an insert race, told apart by the index's own name so an
    /// unrelated violation is never retried into a second failure.
    private static boolean isDuplicateLiveAnswer(Throwable thrown) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && LIVE_ANSWER_INDEX.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private boolean isHeldByParticipant(IdentifierUri identifierUri) {
        return participants.isIdentifierHeld(identifierUri);
    }
}
