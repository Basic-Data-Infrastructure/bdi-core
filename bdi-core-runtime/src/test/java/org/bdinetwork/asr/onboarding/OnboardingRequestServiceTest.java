package org.bdinetwork.asr.onboarding;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ServiceUnavailableException;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.internal.persistence.LegalEntityIdentifierRepository;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecordQuery;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.common.EmailRequest;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.error.ViolationMessages;
import org.bdinetwork.asr.onboarding.dto.AdminOnboardingReqResp;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.exceptions.AccountProvisioningFailedException;
import org.bdinetwork.asr.onboarding.exceptions.BulkImportValidationException;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.awaitility.Awaitility.await;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;

/// Tests the Intake module through its own seams
/// ([org.bdinetwork.asr.onboarding.OnboardingCallback], [OnboardingIntake], [OnboardingReads]), against the real
/// database. HTTP wiring and Bean Validation are covered separately in [OnboardingRequestResourceTest].
@QuarkusTest
@Tag("requires-database")
class OnboardingRequestServiceTest {

    @Inject
    OnboardingCallback service;

    @Inject
    OnboardingIntake intake;

    @Inject
    OnboardingReads reads;

    @Inject
    OnboardingRequestRepository repository;

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    ParticipantRepository participantRepository;

    @Inject
    LegalEntityIdentifierRepository identifierRepository;

    @Inject
    FakeApplicantAccountProvisioner provisioner;

    @Inject
    AuditRecordQuery auditRecords;

    @Inject
    CurrentIdentityAssociation identities;

    @Inject
    FakeEmailProvider emailProvider;

    @ConfigProperty(name = "asr.onboarding.participant-portal.base-uri")
    String portalBaseUrl = "";

    /// The invitation an invited applicant is mailed (TDR-CORE-0076).
    private static final String INVITATION_TEMPLATE = "applicant-invitation.html";

    /// Intake country of most seeds; the stamping itself is covered by
    /// [#save_stampsProviderIntakeCountry_distinctFromAddressCountry].
    private static final String NL = "NL";

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    private static IdentifierUri identifier(String kvkNumber) {
        return new IdentifierUri(SCHEME_0106, kvkNumber);
    }

    /// A minimal NL-stamped intake request: the country provider would stamp the intake country before calling save, so
    /// the test does the same. [CreateOnboardingReq] carries no applicant email, so a test passes [#ALICE] or its own
    /// email to `save` alongside it.
    private static CreateOnboardingReq request(String kvkNumber) {
        return requestFrom(kvkNumber, null);
    }

    /// A minimal NL-stamped intake request, locale only — no applicant email, since [CreateOnboardingReq] carries none.
    /// A caller driving an account-provisioning branch (create / reuse / fail) supplies the email separately: as the
    /// second argument to `save` (single intake) or in its own `applicantEmails` list (bulk import).
    private static CreateOnboardingReq requestFrom(String kvkNumber, @Nullable String locale) {
        return CreateOnboardingReq.builder("Acme Logistics B.V.", List.of(identifier(kvkNumber)), "Alice Applicant")
                .intakeCountry(NL).locale(locale).build();
    }

    /// Pairs requests with their applicant emails as consecutive sheet rows, the first data row being row 2.
    private static List<IntakeRow> rows(List<CreateOnboardingReq> requests, List<String> applicantEmails) {
        return IntStream.range(0, requests.size())
                .mapToObj(index -> new IntakeRow(index + 2, requests.get(index), applicantEmails.get(index))).toList();
    }

    /// The default applicant email [#request] pairs with.
    private static final String ALICE = "alice@acme.example";
    private static final String INVITING_ADMIN_SUB = "4c2d9e1f-0a3b-4c5d-8e6f-7a8b9c0d1e2f";

    /// A submitted applicant name equal to the applicant's own email is a placeholder, not a real name (the calling
    /// form fell back to the address it already had): the stored name is the guessed one, never the raw address.
    @Test
    void save_applicantNameEqualsEmail_storesGuessedNameInstead() {
        var email = "jan.van.dam@acme.example";
        var request = CreateOnboardingReq.builder("Acme Logistics B.V.", List.of(identifier("86345680")), email)
                .intakeCountry(NL).build();

        var saved = service.save(request, email);

        var stored = reads.findById(saved.id());
        assertThat(stored.applicantName).as("the raw email placeholder is replaced by the guessed name")
                .isEqualTo("Jan Van Dam");
        assertThat(provisioner.applicantNameFor(email))
                .as("a placeholder name is not handed to the provisioner, so the account keeps the guessed split")
                .isNull();
    }

    /// A real submitted name reaches the provisioner as entered, so the account greets the administrator's wording.
    @Test
    void save_realApplicantName_isHandedToTheProvisioner() {
        var email = "info@acme-name.example";
        var request = CreateOnboardingReq
                .builder("Acme Logistics B.V.", List.of(identifier("86345682")), "Petra de Vries").intakeCountry(NL)
                .build();

        service.save(request, email);

        assertThat(provisioner.applicantNameFor(email)).isEqualTo("Petra de Vries");
    }

    /// A save carries no separate names, so the provisioner receives none (no regression).
    @Test
    void save_withoutSeparateNames_handsNullFirstAndLastNameToTheProvisioner() {
        var email = "info@acme-nosplit.example";
        var request = CreateOnboardingReq
                .builder("Acme Logistics B.V.", List.of(identifier("86345683")), "Petra de Vries").intakeCountry(NL)
                .build();

        service.save(request, email);

        assertThat(provisioner.firstNameFor(email)).isNull();
        assertThat(provisioner.lastNameFor(email)).isNull();
    }

    /// The mirror case: a submitted applicant name genuinely different from the email is a real name, and must survive
    /// intake unchanged.
    @Test
    void save_applicantNameDiffersFromEmail_isStoredVerbatim() {
        var email = "jan.van.dam@acme.example";
        var request = CreateOnboardingReq
                .builder("Acme Logistics B.V.", List.of(identifier("86345681")), "Alice Applicant").intakeCountry(NL)
                .build();

        var saved = service.save(request, email);

        var stored = reads.findById(saved.id());
        assertThat(stored.applicantName).as("a genuinely submitted name is never overwritten")
                .isEqualTo("Alice Applicant");
    }

    @Test
    void save_withAddress_persistsAddress() {
        var withAddress = CreateOnboardingReq
                .builder("Acme Logistics B.V.", List.of(identifier("87345689")), "Alice Applicant").street("Kade")
                .houseNumber("5").postalCode("1011AB").city("Amsterdam").countryCode("NL").intakeCountry(NL).build();

        var saved = service.save(withAddress, ALICE);

        var found = reads.findById(saved.id());
        assertThat(found.street).isEqualTo("Kade");
        assertThat(found.houseNumber).isEqualTo("5");
        assertThat(found.postalCode).isEqualTo("1011AB");
        assertThat(found.city).isEqualTo("Amsterdam");
        assertThat(found.countryCode).isEqualTo("NL");
    }

    /// The intake country records which country's provider handled the intake. It is stamped server-side and explicitly
    /// distinct from the optional address countryCode the applicant supplies.
    @Test
    void save_stampsProviderIntakeCountry_distinctFromAddressCountry() {
        var saved = service.save(request("87445672").withIntakeCountry("DE"), ALICE);

        assertThat(saved.intakeCountry()).isEqualTo("DE");
        assertThat(saved.countryCode()).isNull();
        assertThat(reads.findById(saved.id()).intakeCountry).isEqualTo("DE");
    }

    /// A Draft is an open request: a second intake for the same identifier warns exactly like the other open
    /// states — the open set is derived from the lifecycle topology, so the new state joined it automatically.
    @Test
    void save_openDraftRequestForKvk_isAllowedWithWarning() {
        seed("88545671", Status.Created, false);

        var saved = service.save(request("88545671"), ALICE);

        assertThat(saved.status()).isEqualTo(Status.Created);
        assertThat(saved.warning()).contains("88545671");
    }

    @Test
    void save_openSubmittedRequestForKvk_isAllowedWithWarning() {
        seed("88345671", Status.NeedsReview, false);

        var saved = service.save(request("88345671"), ALICE);

        assertThat(saved.status()).isEqualTo(Status.Created);
        assertThat(saved.warning()).contains("88345671");
    }

    @Test
    void save_openUnderReviewRequestForKvk_isAllowedWithWarning() {
        seed("89345672", Status.NeedsReview, false);

        var saved = service.save(request("89345672"), ALICE);

        assertThat(saved.status()).isEqualTo(Status.Created);
        assertThat(saved.warning()).isNotNull();
    }

    @Test
    void save_openChangesRequestedRequestForKvk_isAllowedWithWarning() {
        seed("88445671", Status.SentBack, false);

        var saved = service.save(request("88445671"), ALICE);

        assertThat(saved.status()).isEqualTo(Status.Created);
        assertThat(saved.warning()).contains("88445671");
    }

    @Test
    void save_priorRejectedRequestForKvk_succeeds() {
        seed("91345672", Status.Declined, false);

        var saved = service.save(request("91345672"), ALICE);

        assertThat(saved.status()).isEqualTo(Status.Created);
    }

    @Test
    void save_priorOpenRequestSoftDeleted_succeeds() {
        seed("93345675", Status.NeedsReview, true);

        var saved = service.save(request("93345675"), ALICE);

        assertThat(saved.status()).isEqualTo(Status.Created);
    }

    /// Intake provisions the applicant's Keycloak account as a side-effect (TDR-CORE-0110): a brand-new email mints an
    /// account and the returned `sub` is stored on the request. No invitation is mailed: only an invited applicant gets
    /// one, so a self-service applicant receives only the access code they claim the account with (TDR-CORE-0072).
    @Test
    void save_newApplicantEmail_provisionsAccountStoresSubAndMailsNoInvitation() {
        var email = "fresh-applicant@acme.example";
        var saved = service.save(requestFrom("90145679", "nl"), email);

        var sub = saved.applicantUserId();
        assertThat(sub).as("applicantUserId is the provisioned Keycloak sub").isNotNull();
        assertThat(reads.findById(saved.id()).applicantUserId).isEqualTo(sub);
        assertThat(provisioner.getLocale(sub)).contains(Locale.forLanguageTag("nl"));
        assertThat(invitationsTo(email)).as("no invitation on self-service intake").isEmpty();
    }

    /// The returning applicant (same email, second company): provisioning reuses the existing account, stores its
    /// stable `sub`, and mails **no** invitation (TDR-CORE-0110 reuse branch).
    @Test
    void save_returningApplicantEmail_reusesAccountAndMailsNoInvitation() {
        var reusedEmail = "returning-applicant@acme.example";
        var existingSub = provisioner.seedExistingAccount(reusedEmail);

        var saved = service.save(requestFrom("90245670", null), reusedEmail);

        assertThat(reads.findById(saved.id()).applicantUserId).isEqualTo(existingSub);
        assertThat(invitationsTo(reusedEmail)).as("no invitation on reuse").isEmpty();
    }

    /// The anonymous confirmation never discloses a claimed account's `sub`: the stored request still owns it, but the
    /// response carries none, so the applicant is sent to log in rather than into reset-credentials.
    @Test
    void save_claimedApplicantAccount_confirmationOmitsApplicantUserId() {
        var claimedSub = provisioner.seedExistingAccount("claimed-applicant@acme.example");

        var saved = service.save(requestFrom("90845676", null), "claimed-applicant@acme.example");

        assertThat(saved.applicantUserId()).as("a claimed account's sub is withheld from the anonymous caller")
                .isNull();
        assertThat(reads.findById(saved.id()).applicantUserId).isEqualTo(claimedSub);
    }

    /// An anonymous intake against a claimed account's email names a mailbox the applicant may not own, so the stored
    /// request waits for the account owner's answer.
    @Test
    void save_claimedApplicantAccount_marksRequestAwaitingHolderConfirmation() {
        provisioner.seedExistingAccount("claimed-holder@acme.example");

        var saved = service.save(requestFrom(OnboardingFixtures.uniqueKvkNumber(), null),
                "claimed-holder@acme.example");

        var stored = reads.findById(saved.id());
        assertThat(stored.status()).isEqualTo(Status.Created);
        assertThat(stored.awaitingHolderConfirmation).isTrue();
    }

    /// A brand-new account and a reused one that never got a password are both unclaimed: nobody else can be asked, so
    /// the request is not held back.
    @Test
    void save_unclaimedAccounts_doNotAwaitHolderConfirmation() {
        provisioner.seedPasswordlessAccount("unclaimed-holder@acme.example");

        var reused = service.save(requestFrom(OnboardingFixtures.uniqueKvkNumber(), null),
                "unclaimed-holder@acme.example");
        var fresh = service.save(requestFrom(OnboardingFixtures.uniqueKvkNumber(), null),
                "fresh-holder@acme.example");

        assertThat(reads.findById(reused.id()).awaitingHolderConfirmation).isFalse();
        assertThat(reads.findById(fresh.id()).awaitingHolderConfirmation).isFalse();
    }

    /// A reused account that never got a password is still unclaimed, so the confirmation keeps its `sub`: a retry
    /// after an abandoned activation gets the same reset-credentials path as the first attempt.
    @Test
    void save_unclaimedReusedApplicantAccount_confirmationCarriesApplicantUserId() {
        var unclaimedSub = provisioner.seedPasswordlessAccount("unclaimed-applicant@acme.example");

        var saved = service.save(requestFrom("90945677", null), "unclaimed-applicant@acme.example");

        assertThat(saved.applicantUserId()).isEqualTo(unclaimedSub);
    }

    /// Provisioning failure must roll the whole intake back: no request row is left behind (in particular, none with a
    /// null applicantUserId that could never be edited — TDR-CORE-0110 atomicity consequence).
    @Test
    void save_whenProvisioningThrows_rollsBackLeavingNoRequest() {
        var identifierUri = identifier("90345671");

        assertThatThrownBy(() -> service.save(requestFrom("90345671", null),
                FakeApplicantAccountProvisioner.FAILING_EMAIL)).isInstanceOf(IllegalStateException.class);

        QuarkusTransaction.requiringNew()
                .run(() -> assertThat(repository.count(
                        "from OnboardingRequest r join r.legalEntityIdentifierJoins j join j.legalEntityIdentifier i where i.identifierUri = ?1",
                        identifierUri))
                        .as("intake transaction rolled back; no orphaned request persisted").isZero());
    }

    /// An anonymous applicant is always a self-service intake — `save` hardcodes it — so even an unclaimed reused
    /// account, which an invitation would re-mail, gets no invitation from it.
    @Test
    void save_anonymousApplicantOnUnclaimedAccount_mailsNoInvitation() {
        var email = "self-service-origin@acme.example";
        provisioner.seedPasswordlessAccount(email);

        service.save(requestFrom("90445672", null), email);

        assertThat(invitationsTo(email)).isEmpty();
    }

    // --- importAll: the bulk-import seam (ADR-00025) ---

    /// All rows clear the intake-grade gate: every row is persisted in the one transaction and every request is stamped
    /// with its provisioned applicantUserId (the batch-wide provisioning invariant).
    @Test
    void importAll_allValidRows_persistsAllAndStampsApplicantUserId() {
        var createdBy = UUID.randomUUID();

        var responses = intake.importAll(rows(List.of(requestFrom("76400107", null), requestFrom("76400115", null)),
                List.of("one@bulk.example", "two@bulk.example")), createdBy);

        assertThat(responses).hasSize(2);
        assertThat(responses).allSatisfy(response -> {
            assertThat(response.applicantUserId()).as("every created row carries its provisioned sub").isNotNull();
            assertThat(reads.findById(response.id()).applicantUserId).isEqualTo(response.applicantUserId());
            assertThat(reads.findById(response.id()).createdBy).isEqualTo(createdBy);
        });
    }

    /// A bulk row with separate first and last names hands exactly those to the account backend, unjoined.
    @Test
    void importAll_rowWithSeparateNames_passesThemToTheProvisionerUnchanged() {
        var email = "separate@bulk.example";
        var base = requestFrom("76400125", null);
        var row = CreateOnboardingReq.builder(base.legalName(), base.identifiers(), "Anna Maria de Vries")
                .intakeCountry(base.intakeCountry()).locale(base.locale()).applicantFirstName("Anna Maria")
                .applicantLastName("de Vries").build();

        intake.importAll(rows(List.of(row), List.of(email)), UUID.randomUUID());

        assertThat(provisioner.firstNameFor(email)).isEqualTo("Anna Maria");
        assertThat(provisioner.lastNameFor(email)).isEqualTo("de Vries");
    }

    /// With first, last and a differing full name on the row, the account gets the separate names and the request keeps
    /// the full name as its display name.
    @Test
    void importAll_rowWithSeparateAndFullName_accountGetsSeparateNamesAndFullNameStaysDisplayName() {
        var email = "threecols@bulk.example";
        var base = requestFrom("76400133", null);
        var row = CreateOnboardingReq.builder(base.legalName(), base.identifiers(), "Jan Van Damme")
                .intakeCountry(base.intakeCountry()).locale(base.locale()).applicantFirstName("Jan Willem")
                .applicantLastName("Van Damme").build();

        intake.importAll(rows(List.of(row), List.of(email)), UUID.randomUUID());

        assertThat(provisioner.firstNameFor(email)).isEqualTo("Jan Willem");
        assertThat(provisioner.lastNameFor(email)).isEqualTo("Van Damme");
        assertThat(provisioner.applicantNameFor(email)).isEqualTo("Jan Van Damme");
    }

    /// The non-persisting gate addresses each error by the sheet row it is given, not by list position, and writes
    /// nothing — not even the valid sibling row.
    @Test
    void validateRows_invalidRow_returnsRealSheetRowErrorsAndPersistsNothing() {
        var goodKvk = OnboardingFixtures.uniqueKvkNumber();
        var badEmailKvk = OnboardingFixtures.uniqueKvkNumber();

        var errors = intake.validateRows(List.of(new IntakeRow(2, requestFrom(goodKvk, null), "good@bulk.example"),
                new IntakeRow(7, requestFrom(badEmailKvk, null), "not-an-email")));

        assertThat(errors).extracting(error -> error.field()).isNotEmpty().containsOnly("row[7].applicantEmail");
        assertThat(countFor(goodKvk)).isZero();
        assertThat(countFor(badEmailKvk)).isZero();
    }

    /// A row naming the identifier of a Suspended participant is refused as one naming an Active participant's is, by
    /// the identifier as a person reads it.
    @Test
    void validateRows_identifierHeldBySuspendedParticipant_rowErrorNamesTheKvkNumber() {
        var kvk = OnboardingFixtures.uniqueKvkNumber();
        fixtures.persistSuspendedParticipantHoldingKvkNumber(kvk);

        var errors = intake.validateRows(List.of(new IntakeRow(3, requestFrom(kvk, null), "row@bulk.example")));

        assertThat(errors).extracting(error -> error.message())
                .containsExactly("A participant with KvK " + kvk + " already exists");
    }

    /// A violation whose message names a value carries it as a parameter, so the portal can fill it into its
    /// own sentence.
    @Test
    void validateRows_invalidEnterpriseNumber_carriesTheNumberAsParam() {
        var request = CreateOnboardingReq.builder("Acme Logistics B.V.",
                List.of(new IdentifierUri(new SchemeUri("urn:iso6523:0208"), "0123456789")), "Alice Applicant")
                .intakeCountry(NL).build();

        var errors = intake.validateRows(List.of(new IntakeRow(2, request, "alice@acme.example")));

        assertThat(errors).filteredOn(error -> "onboarding.validation.enterpriseNumber.checksum".equals(error.key()))
                .singleElement().satisfies(error -> assertThat(error.params()).containsOnly(
                        entry("enterpriseNumber", "0123456789")));
    }

    /// A KvK number that is not exactly eight digits is refused by its shape, naming the entered value.
    @Test
    void validateRows_kvkNumberWithLetters_refusedCarryingTheNumberAsParam() {
        var errors = intake.validateRows(List.of(new IntakeRow(2, requestFrom("ABCDEFGH", null), ALICE)));

        assertThat(errors).filteredOn(error -> "onboarding.validation.kvkNumber.patternValue".equals(error.key()))
                .singleElement().satisfies(error -> {
                    assertThat(error.field()).isEqualTo("row[2].identifiers");
                    assertThat(error.params()).containsOnly(entry("kvkNumber", "ABCDEFGH"));
                });
    }

    /// A German register number in the EUID that is not all digits is refused by its shape, naming the entered value.
    @Test
    void validateRows_hrbNumberWithLetters_refusedCarryingTheNumberAsParam() {
        var request = CreateOnboardingReq.builder("Acme Logistik GmbH",
                List.of(new IdentifierUri(new SchemeUri("urn:bdi:legal-id:euid"), "DED2601V.HRB12AB")),
                "Alice Applicant").intakeCountry("DE").build();

        var errors = intake.validateRows(List.of(new IntakeRow(4, request, ALICE)));

        assertThat(errors).filteredOn(error -> "onboarding.validation.registerNumber.patternValue".equals(error.key()))
                .singleElement().satisfies(error -> {
                    assertThat(error.field()).isEqualTo("row[4].identifiers");
                    assertThat(error.params()).containsOnly(entry("registerNumber", "12AB"));
                });
    }

    /// The register number is judged the same way whichever German register the EUID names, so an HRA entry with
    /// letters in its number is refused exactly as an HRB one is.
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = { "HRA", "GnR", "PR", "VR", "GsR" })
    void validateRows_nonHrbRegisterNumberWithLetters_refusedCarryingTheNumberAsParam(String registerType) {
        var request = CreateOnboardingReq.builder("Acme Logistik GmbH",
                List.of(new IdentifierUri(new SchemeUri("urn:bdi:legal-id:euid"), "DED2601V." + registerType + "12a")),
                "Alice Applicant").intakeCountry("DE").build();

        var errors = intake.validateRows(List.of(new IntakeRow(4, request, ALICE)));

        assertThat(errors).filteredOn(error -> "onboarding.validation.registerNumber.patternValue".equals(error.key()))
                .singleElement().satisfies(error -> {
                    assertThat(error.field()).isEqualTo("row[4].identifiers");
                    assertThat(error.params()).containsOnly(entry("registerNumber", "12a"));
                });
    }

    /// A well-formed eight-digit KvK number and an all-digit register number pass the shape rules.
    @Test
    void validateRows_wellFormedKvkAndHrb_noShapeError() {
        var de = CreateOnboardingReq.builder("Acme Logistik GmbH",
                List.of(new IdentifierUri(new SchemeUri("urn:bdi:legal-id:euid"), "DED2601V.HRB12345")),
                "Alice Applicant").intakeCountry("DE").build();

        var errors = intake.validateRows(List.of(
                new IntakeRow(2, requestFrom(OnboardingFixtures.uniqueKvkNumber(), null), ALICE),
                new IntakeRow(3, de, ALICE)));

        assertThat(errors).extracting(ViolationError::key).doesNotContain(
                "onboarding.validation.kvkNumber.patternValue",
                "onboarding.validation.registerNumber.patternValue");
    }

    /// The participant-exists violation names the clashing identifier as a parameter.
    @Test
    void validateRows_activeParticipant_carriesTheIdentifierAsParam() {
        seedActiveParticipant("76400035");

        var errors = intake.validateRows(List.of(new IntakeRow(2, requestFrom("76400035", null), ALICE)));

        assertThat(errors).filteredOn(error -> "onboarding.request.activeParticipantExists".equals(error.key()))
                .singleElement().satisfies(error -> assertThat(error.params())
                        .containsOnly(entry("identifier", identifier("76400035").uri())));
    }

    /// A Bean Validation size violation keeps its bound through the row scoping.
    @Test
    void validateRows_tooLongLegalName_keepsTheMaxParamThroughRowScoping() {
        var request = CreateOnboardingReq.builder("A".repeat(ViolationMessages.LEGAL_NAME_MAX_LENGTH + 1),
                List.of(identifier(OnboardingFixtures.uniqueKvkNumber())), "Alice Applicant").intakeCountry(NL)
                .build();

        var errors = intake.validateRows(List.of(new IntakeRow(3, request, ALICE)));

        assertThat(errors).filteredOn(error -> "row[3].legalName".equals(error.field())).singleElement()
                .satisfies(error -> assertThat(error.params())
                        .containsEntry("max", String.valueOf(ViolationMessages.LEGAL_NAME_MAX_LENGTH)));
    }

    /// A Bean-Validation-invalid row fails the whole upload: [BulkImportValidationException] carries the row error
    /// addressed `row[N].<column>` (1-based, header row 1) and NOTHING is persisted — not even the valid sibling row.
    @Test
    void importAll_beanValidationInvalidRow_throwsRowErrorAndPersistsNothing() {
        var good = requestFrom("76400018", null);
        var badEmail = CreateOnboardingReq.builder("Bad Email B.V.", List.of(identifier("76400026")), "Bad Applicant")
                .intakeCountry(NL).build();

        assertThatExceptionOfType(BulkImportValidationException.class)
                .isThrownBy(() -> intake.importAll(rows(List.of(good, badEmail),
                        List.of("good@bulk.example", "not-an-email")), UUID.randomUUID()))
                .satisfies(ex -> assertThat(ex.errors())
                        .as("the bad row (index 1 -> sheet row 3) is addressed row[3].applicantEmail")
                        .anySatisfy(error -> assertThat(error.field()).isEqualTo("row[3].applicantEmail")));

        assertThat(countFor("76400018")).as("the valid sibling row was not persisted (all-or-nothing)").isZero();
        assertThat(countFor("76400026")).isZero();
    }

    /// a domain-less `applicantEmail` (no top-level domain) is rejected the same way as a generally malformed
    /// one — [ImportRowMapper] funnels every row's email through the same [ApplicantEmailHolder]-shaped Bean Validation
    /// [CreateOnboardingReq] itself used before the field moved off it.
    @Test
    void importAll_domainLessEmailRow_throwsRowError() {
        var domainLessEmail = CreateOnboardingReq
                .builder("No Domain B.V.", List.of(identifier("76400123")), "No Domain Applicant").intakeCountry(NL)
                .build();

        assertThatExceptionOfType(BulkImportValidationException.class)
                .isThrownBy(() -> intake.importAll(rows(List.of(domainLessEmail), List.of("nodomain@organisation")),
                        UUID.randomUUID()))
                .satisfies(ex -> assertThat(ex.errors())
                        .anySatisfy(error -> assertThat(error.field()).isEqualTo("row[2].applicantEmail")));

        assertThat(countFor("76400123")).isZero();
    }

    /// A participant-exists conflict is reported as a row error in the aggregate rejection (400 body), never as a
    /// mid-batch 409; nothing is persisted.
    @Test
    void importAll_activeParticipantRow_reportedAsRowErrorNotConflict() {
        seedActiveParticipant("76400034");

        assertThatExceptionOfType(BulkImportValidationException.class)
                .isThrownBy(() -> intake.importAll(rows(List.of(requestFrom("76400034", null)),
                        List.of("conflict@bulk.example")), UUID.randomUUID()))
                .satisfies(ex -> assertThat(ex.errors()).anySatisfy(error -> {
                    assertThat(error.field()).isEqualTo("row[2].identifiers");
                    assertThat(error.message()).contains("76400034");
                }));

        assertThat(countFor("76400034")).as("no request row persisted for the conflicting identifier").isZero();
    }

    /// A duplicate open request for an identifier stays allowed-with-warning, not an error: the row is
    /// created and its response carries the soft warning.
    @Test
    void importAll_duplicateOpenRequest_isCreatedWithWarning() {
        seed("76400042", Status.NeedsReview, false);

        var responses = intake.importAll(rows(List.of(requestFrom("76400042", null)), List.of("dup@bulk.example")),
                UUID.randomUUID());

        assertThat(responses).hasSize(1);
        assertThat(responses.getFirst().warning()).contains("already in progress");
        assertThat(countFor("76400042")).as("the duplicate-open row is still created").isEqualTo(2);
    }

    /// TDR-CORE-0076: a freshly created account's invitation is mailed by ASR only after commit (the AFTER_SUCCESS
    /// observer), off the import's thread (TDR-CORE-0077): once dispatched it has been sent exactly once. Its link
    /// enters the email-OTP claim through the participant portal's reset-credentials hand-off, which supplies client
    /// and redirect.
    @Test
    void importAll_newAccount_mailsInvitationIntoTheAccessCodeStepAfterCommit() {
        var email = "invite@bulk.example";

        var responses = intake.importAll(rows(List.of(requestFrom("76400050", "nl")), List.of(email)),
                UUID.randomUUID());

        var response = responses.getFirst();
        var sub = Objects.requireNonNull(response.applicantUserId());
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(invitationsTo(email)).isNotEmpty());
        var invitations = invitationsTo(email);
        assertThat(invitations).as("one invitation, sent once after commit").hasSize(1);
        var invitation = invitations.getFirst();
        assertThat(invitation.subject()).isEqualTo("email_onboarding_subject_invitation");
        assertThat(invitation.locale()).isEqualTo(Locale.forLanguageTag("nl"));
        assertThat(invitation.data()).containsEntry("ctaUrl", withoutTrailingSlash(portalBaseUrl)
                + "/reset-credentials?request-id=" + response.id() + "&sub=" + sub);
    }

    /// The invitation's audit trail: a QUEUED entry committed with the intake, then SENT once the async dispatch ran. A
    /// QUEUED entry left without a terminal one is how an invitation lost in flight (e.g. a restart) is found.
    @Test
    void importAll_newAccount_auditsInvitationQueuedThenSent() {
        var responses = intake.importAll(rows(List.of(requestFrom("76400051", null)), List.of("sent@bulk.example")),
                UUID.randomUUID());

        var requestId = responses.getFirst().id().toString();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(invitationTrail(requestId))
                .containsExactlyInAnyOrder("Added:QUEUED", "Modified:SENT"));
    }

    /// The importing admin's identity is set on this request's own context (not through `@TestSecurity`, whose identity
    /// is application-wide and visible on every thread), so a role on the outcome proves it was captured on that request
    /// and carried to the dispatch thread, which starts without the request's context: every audited change, the
    /// asynchronously written outcome included, records the role the actor acted under.
    @Test
    void importAll_underAnAuthenticatedAdmin_rolesOnQueuedAndOutcomeEntries() {
        identities.setIdentity(QuarkusSecurityIdentity.builder().setPrincipal(new QuarkusPrincipal(INVITING_ADMIN_SUB))
                .addRole(Roles.ASSOCIATION_ADMIN).build());

        var responses = intake.importAll(
                rows(List.of(requestFrom("76400054", null)), List.of("roles-admin@bulk.example")),
                UUID.fromString(INVITING_ADMIN_SUB));

        var requestId = responses.getFirst().id().toString();
        assertThat(invitationOutcome(requestId).actorRole()).isEqualTo(Roles.ASSOCIATION_ADMIN);
        assertThat(invitationEntry(requestId, Action.Added).actorRole()).isEqualTo(Roles.ASSOCIATION_ADMIN);
    }

    /// A failing invitation send leaves the request created and records FAILED, so the admin can re-invite.
    @Test
    void importAll_invitationSendFails_auditsInvitationQueuedThenFailed() {
        var email = "audit-fails@bulk.example";
        emailProvider.failSendsTo(email);
        try {
            var responses = intake.importAll(rows(List.of(requestFrom("76400052", null)), List.of(email)),
                    UUID.randomUUID());

            var requestId = responses.getFirst().id().toString();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(invitationTrail(requestId))
                    .containsExactlyInAnyOrder("Added:QUEUED", "Modified:FAILED"));
            assertThat(countFor("76400052")).as("the request itself stays created").isEqualTo(1);
        } finally {
            emailProvider.clear();
        }
    }

    /// Waits for the invitation's terminal SENT entry and returns it.
    private AuditRecordResp invitationOutcome(String requestId) {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(invitationTrail(requestId))
                .containsExactlyInAnyOrder("Added:QUEUED", "Modified:SENT"));
        return invitationEntry(requestId, Action.Modified);
    }

    private AuditRecordResp invitationEntry(String requestId, Action action) {
        return QuarkusTransaction.requiringNew().call(() -> auditRecords
                .listForEntity("ApplicantInvitation", requestId).stream()
                .filter(entry -> entry.action() == action).findFirst().orElseThrow());
    }

    /// Read in its own transaction: awaitility polls on a thread that carries no request context.
    private List<String> invitationTrail(String requestId) {
        return QuarkusTransaction.requiringNew().call(() -> auditRecords
                .listForEntity("ApplicantInvitation", requestId).stream()
                .map(entry -> entry.action() + ":" + Objects.requireNonNull(entry.payload()).get("status").asText())
                .toList());
    }

    /// The invitation names the organisation and greets the applicant by the name the admin entered.
    @Test
    void importAll_invitationCarriesOrganisationAndApplicantName() {
        var email = "invite-names@bulk.example";

        intake.importAll(rows(List.of(requestFrom("76400069", null)), List.of(email)), UUID.randomUUID());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(invitationsTo(email)).singleElement()
                .satisfies(invitation -> assertThat(invitation.data()).containsEntry("legalName", "Acme Logistics B.V.")
                        .containsEntry("applicantName", "Alice Applicant")));
    }

    /// TDR-CORE-0076: the invitation goes out after commit, so a failed send cannot undo the import — the dispatch logs
    /// it and records FAILED (TDR-CORE-0077), and the request stands.
    @Test
    void importAll_invitationSendFails_stillCommitsTheImport() {
        var email = "invite-fails@bulk.example";
        emailProvider.failSendsTo(email);
        try {
            var responses = intake.importAll(rows(List.of(requestFrom("76400107", null)), List.of(email)),
                    UUID.randomUUID());

            // Awaited before the finally clears the failure, or the dispatch could still run after it and succeed.
            var requestId = responses.getFirst().id().toString();
            await().atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertThat(invitationTrail(requestId)).contains("Modified:FAILED"));
            assertThat(reads.findById(responses.getFirst().id()).applicantEmail).isEqualTo(email);
            assertThat(invitationsTo(email)).isEmpty();
        } finally {
            emailProvider.clear();
        }
    }

    /// A reused account that already holds a password has an owner: it is not invited again.
    @Test
    void importAll_claimedAccount_mailsNoInvitation() {
        var email = "invite-claimed@bulk.example";
        provisioner.seedExistingAccount(email);

        intake.importAll(rows(List.of(requestFrom("76400115", null)), List.of(email)), UUID.randomUUID());

        assertThat(invitationsTo(email)).isEmpty();
    }

    /// A bulk row whose email belongs to a claimed account names someone else's mailbox: the stored request waits for
    /// that account's owner, exactly as on self-service intake.
    @Test
    void importAll_claimedAccount_marksRequestAwaitingHolderConfirmation() {
        var email = "bulk-claimed-holder@bulk.example";
        provisioner.seedExistingAccount(email);

        var responses = intake.importAll(rows(List.of(requestFrom("76400181", null)), List.of(email)),
                UUID.randomUUID());

        var stored = reads.findById(responses.getFirst().id());
        assertThat(stored.status()).isEqualTo(Status.Created);
        assertThat(stored.awaitingHolderConfirmation).isTrue();
    }

    /// A minted account and a reused-but-unclaimed one both belong to the invited applicant: neither row waits, and
    /// each is invited.
    @Test
    void importAll_unclaimedAccounts_doNotAwait() {
        var mintedEmail = "bulk-minted@bulk.example";
        var passwordlessEmail = "bulk-passwordless@bulk.example";
        provisioner.seedPasswordlessAccount(passwordlessEmail);

        var responses = intake.importAll(
                rows(List.of(requestFrom("76400199", null), requestFrom("76400207", null)),
                        List.of(mintedEmail, passwordlessEmail)),
                UUID.randomUUID());

        assertThat(responses).allSatisfy(
                response -> assertThat(reads.findById(response.id()).awaitingHolderConfirmation).isFalse());
        assertThat(invitationsTo(mintedEmail)).hasSize(1);
        assertThat(invitationsTo(passwordlessEmail)).hasSize(1);
    }

    /// The claimed decision is per row: only the claimed row of a mixed batch is marked.
    @Test
    void importAll_mixedBatch_marksOnlyClaimedRow() {
        var claimedEmail = "bulk-mixed-claimed@bulk.example";
        provisioner.seedExistingAccount(claimedEmail);

        var responses = intake.importAll(
                rows(List.of(requestFrom("76400215", null), requestFrom("76400223", null)),
                        List.of(claimedEmail, "bulk-mixed-new@bulk.example")),
                UUID.randomUUID());

        assertThat(reads.findById(responses.get(0).id()).awaitingHolderConfirmation).isTrue();
        assertThat(reads.findById(responses.get(1).id()).awaitingHolderConfirmation).isFalse();
    }

    /// A provisioning failure mid-batch compensates by deleting only the accounts THIS batch created (never a reused
    /// pre-existing one), rolls the transaction back to zero requests, and sends zero mails.
    @Test
    void importAll_provisioningFailsMidBatch_compensatesOnlyBatchAccountsAndRollsBack() {
        var reusedEmail = "reused@bulk.example";
        var reusedSub = provisioner.seedExistingAccount(reusedEmail); // pre-existing, claimed: created=false on reuse

        var reusedRow = requestFrom("76400077", null);
        var freshRow = requestFrom("76400085", null); // this batch mints it: created=true
        var failingRow = requestFrom("76400093", null);

        var deletedBefore = provisioner.deletedSubs().size();
        assertThatThrownBy(() -> intake.importAll(rows(List.of(reusedRow, freshRow, failingRow),
                List.of(reusedEmail, "fresh-batch@bulk.example", FakeApplicantAccountProvisioner.FAILING_EMAIL)),
                UUID.randomUUID())).isInstanceOf(AccountProvisioningFailedException.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        var deletedAfter = provisioner.deletedSubs();
        assertThat(deletedAfter).as("the pre-existing reused account is never compensated").doesNotContain(reusedSub);
        assertThat(deletedAfter.size() - deletedBefore).as("exactly one this-batch created account was compensated")
                .isEqualTo(1);
        // The fresh account this batch minted must not have been invited (the AFTER_SUCCESS observer never runs on a
        // rollback).
        assertThat(invitationsTo("fresh-batch@bulk.example")).as("zero invitations on rollback").isEmpty();
        assertThat(emailProvider.sentTo(reusedEmail)).as("no mail of any template to the claimed holder on rollback")
                .isEmpty();
        assertThat(countFor("76400077")).as("rolled back: zero requests, so none left awaiting its holder").isZero();
        assertThat(countFor("76400085")).isZero();
        assertThat(countFor("76400093")).isZero();
    }

    /// A failure after every account was provisioned — an in-transaction observer such as the invitation's QUEUED audit
    /// write, or the commit itself — still rolls back and deletes the accounts this batch created, so no Keycloak
    /// account is left behind without its request.
    @Test
    void importAll_failsAfterProvisioning_compensatesBatchAccountsAndRollsBack() {
        var deletedBefore = provisioner.deletedSubs().size();

        assertThatThrownBy(() -> intake.importAll(rows(List.of(requestFrom("76400131", null),
                requestFrom("76400149", null)),
                List.of("before-failure@bulk.example", MockOnboardingRequestListener.FAILING_EMAIL)),
                UUID.randomUUID())).hasStackTraceContaining("Simulated in-transaction observer failure");

        assertThat(provisioner.deletedSubs().size() - deletedBefore)
                .as("both accounts this batch created are compensated").isEqualTo(2);
        assertThat(countFor("76400131")).as("rolled back: zero requests").isZero();
        assertThat(countFor("76400149")).isZero();
    }

    /// A reused unclaimed account is `created` (it gets the set-password mail) but not minted: it can belong to
    /// another, committed request still waiting for its applicant, so a late rollback must leave it alone and delete
    /// only the account this batch minted.
    @Test
    void importAll_failsAfterProvisioning_keepsReusedUnclaimedAccount() {
        var unclaimedEmail = "unclaimed-late@bulk.example";
        var unclaimedSub = provisioner.seedPasswordlessAccount(unclaimedEmail);
        var deletedBefore = provisioner.deletedSubs().size();

        assertThatThrownBy(() -> intake.importAll(rows(List.of(requestFrom("76400157", null),
                requestFrom("76400165", null)), List.of(unclaimedEmail, MockOnboardingRequestListener.FAILING_EMAIL)),
                UUID.randomUUID())).hasStackTraceContaining("Simulated in-transaction observer failure");

        var deleted = provisioner.deletedSubs();
        assertThat(deleted).as("the reused unclaimed account is never compensated").doesNotContain(unclaimedSub);
        assertThat(deleted.size() - deletedBefore).as("only the account this batch minted").isEqualTo(1);
    }

    /// The same rule on the in-loop path: a provisioning failure deletes only the accounts this batch minted.
    @Test
    void importAll_provisioningFailsMidBatch_keepsReusedUnclaimedAccount() {
        var unclaimedEmail = "unclaimed-mid@bulk.example";
        var unclaimedSub = provisioner.seedPasswordlessAccount(unclaimedEmail);
        var deletedBefore = provisioner.deletedSubs().size();

        assertThatThrownBy(() -> intake.importAll(rows(List.of(requestFrom("76400173", null),
                requestFrom("76400181", null)), List.of(unclaimedEmail, FakeApplicantAccountProvisioner.FAILING_EMAIL)),
                UUID.randomUUID())).isInstanceOf(AccountProvisioningFailedException.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        assertThat(provisioner.deletedSubs()).as("the reused unclaimed account is never compensated")
                .doesNotContain(unclaimedSub);
        assertThat(provisioner.deletedSubs().size() - deletedBefore).isZero();
    }

    /// A single Keycloak liveness probe runs before the work: when Keycloak is down importAll fails fast with 503 (a
    /// WebApplicationException) and nothing is persisted.
    @Test
    void importAll_keycloakDown_failsFastWith503AndPersistsNothing() {
        provisioner.setLive(false);
        try {
            assertThatThrownBy(() -> intake.importAll(rows(List.of(requestFrom("76400011", null)),
                    List.of("down@bulk.example")), UUID.randomUUID())).isInstanceOf(ServiceUnavailableException.class);
            assertThat(countFor("76400011")).isZero();
        } finally {
            provisioner.setLive(true);
        }
    }

    /// The callback yields a DTO-only confirmation; the provider builds the HTTP 201 around it, so no JAX-RS type
    /// crosses the SPI seam.
    @Test
    void onboardingSucceeded_savedRequest_returnsLocationAndWrapperBody() {
        var saved = service.save(request("98345678"), ALICE);

        var confirmation = service.onboardingSucceeded(saved);

        assertThat(confirmation.location()).hasPath("/v1/onboarding-requests/" + saved.id());
        assertThat(confirmation.body().request()).isEqualTo(saved);
        // The continueUrl is the SPA edit deep link for this request (b2): the applicant lands
        // directly on their own onboarding request's edit page, carrying the requestId (TDR-CORE-0110).
        assertThat(confirmation.body().continueUrl()).contains(saved.id().toString())
                .startsWith("/my-requests/apply");
    }

    @Test
    void findById_unknownId_throwsNotFound() {
        assertThatThrownBy(() -> reads.findById(UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void findById_softDeletedRequest_throwsNotFound() {
        var requestId = seed("94345678", Status.NeedsReview, true);

        assertThatThrownBy(() -> reads.findById(requestId)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void list_ordersByOldestSubmittedFirst_withNullsLast() {
        var base = Instant.now();
        var older = seedAt("95345678", Status.NeedsReview, false, base.minus(2, ChronoUnit.HOURS));
        var newer = seedAt("95445678", Status.NeedsReview, false, base.minus(1, ChronoUnit.HOURS));
        var noTimestamp = seedAt("95545678", Status.NeedsReview, false, null);

        var ids = ids(reads.list());

        assertThat(ids).contains(older, newer, noTimestamp);
        assertThat(ids.indexOf(older)).isLessThan(ids.indexOf(newer));
        assertThat(ids.indexOf(newer)).isLessThan(ids.indexOf(noTimestamp));
    }

    @Test
    void list_sameSubmittedAt_breaksTieByRequestIdAscending() {
        var sameInstant = Instant.now().minus(3, ChronoUnit.HOURS);
        var first = seedAt("95645678", Status.NeedsReview, false, sameInstant);
        var second = seedAt("95745678", Status.NeedsReview, false, sameInstant);
        // Postgres orders the uuid type by unsigned bytes, which matches lexical
        // comparison of the canonical string — not Java's signed UUID.compareTo.
        var lower = first.toString().compareTo(second.toString()) < 0 ? first : second;
        var higher = lower.equals(first) ? second : first;

        var ids = ids(reads.list());

        assertThat(ids.indexOf(lower)).isLessThan(ids.indexOf(higher));
    }

    @Test
    void list_includesEveryStatus() {
        var submitted = seedAt("95845678", Status.NeedsReview, false, Instant.now());
        var underReview = seedAt("95945678", Status.NeedsReview, false, Instant.now());
        var approved = seedAt("96045678", Status.Approved, false, Instant.now());
        var rejected = seedAt("96145678", Status.Declined, false, Instant.now());

        var ids = ids(reads.list());

        assertThat(ids).contains(submitted, underReview, approved, rejected);
    }

    @Test
    void list_approvedRequestWithParticipant_mapsParticipantId() {
        // Guards the lazy-load boundary: from() reads the lazy participant
        // association, which must resolve inside the service transaction
        // rather than throwing once the transaction has closed.
        var participantId = seedParticipant();
        var requestId = seedApprovedWithParticipant("96345678", participantId);

        var match = reads.list().stream().filter(a -> a.id().equals(requestId)).findFirst().orElseThrow();

        assertThat(match.participantId()).isEqualTo(participantId);
    }

    @Test
    void list_excludesSoftDeleted() {
        var deleted = seedAt("96245678", Status.NeedsReview, true, Instant.now());

        var ids = ids(reads.list());

        assertThat(ids).doesNotContain(deleted);
    }

    private static List<UUID> ids(List<AdminOnboardingReqResp> responses) {
        return responses.stream().map(AdminOnboardingReqResp::id).toList();
    }

    /// How many onboarding requests hold the given KvK identifier — the persistence probe the importAll all-or-nothing
    /// tests use to assert rows were (or were not) committed.
    private long countFor(String kvkNumber) {
        return repository.count(
                "from OnboardingRequest r join r.legalEntityIdentifierJoins j join j.legalEntityIdentifier i where i.identifierUri = ?1",
                identifier(kvkNumber));
    }

    /// Seeds an active participant holding the given identifier, so the participant-exists rule fires for a request
    /// carrying that KvK (mirrors OnboardingBusinessRulesTest).
    private void seedActiveParticipant(String kvkNumber) {
        QuarkusTransaction.requiringNew().run(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participantRepository.persist(participant);

            var identifier = new LegalEntityIdentifier();
            participant.addIdentifier(identifier);
            identifier.identifierUri = identifier(kvkNumber);
            identifierRepository.persist(identifier);
        });
    }

    private UUID seedParticipant() {
        var participant = new Participant();
        participant.status = Participant.Status.Active;
        QuarkusTransaction.requiringNew().run(() -> participantRepository.persist(participant));
        return participant.id;
    }

    private UUID seedApprovedWithParticipant(String kvkNumber, UUID participantId) {
        var onboardingRequest = new OnboardingRequest();
        onboardingRequest.legalName = "Approved Co B.V.";
        onboardingRequest.applicantName = "Carol Cleared";
        onboardingRequest.applicantEmail = "carol@approved.example";
        OnboardingLifecycleSeed.driveTo(onboardingRequest, Status.Approved);
        onboardingRequest.submittedAt = Instant.now();
        onboardingRequest.deleted = false;

        var identifier = new org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier();
        identifier.identifierUri = identifier(kvkNumber);
        onboardingRequest.addIdentifier(identifier);

        QuarkusTransaction.requiringNew().run(() -> {
            onboardingRequest.participant = participantRepository.findById(participantId);
            identifierRepository.persist(identifier);
            repository.persist(onboardingRequest);
        });
        return onboardingRequest.id;
    }

    private UUID seed(String kvkNumber, Status status, boolean deleted) {
        return seedAt(kvkNumber, status, deleted, Instant.now());
    }

    private UUID seedAt(String kvkNumber, Status status, boolean deleted, @Nullable Instant submittedAt) {
        var onboardingRequest = new OnboardingRequest();
        onboardingRequest.legalName = "Old Co B.V.";
        onboardingRequest.applicantName = "Bob Bygone";
        onboardingRequest.applicantEmail = "bob@old.example";
        OnboardingLifecycleSeed.driveTo(onboardingRequest, status);
        onboardingRequest.submittedAt = submittedAt;
        onboardingRequest.deleted = deleted;

        var identifier = new org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier();
        identifier.identifierUri = identifier(kvkNumber);
        onboardingRequest.addIdentifier(identifier);

        QuarkusTransaction.requiringNew().run(() -> {
            identifierRepository.persist(identifier);
            repository.persist(onboardingRequest);
        });
        return onboardingRequest.id;
    }

    /// The invitations mailed to `email`, in send order.
    private List<EmailRequest> invitationsTo(String email) {
        return emailProvider.sentTo(email).stream()
                .filter(request -> request.templateId().equals(INVITATION_TEMPLATE)).toList();
    }

    private static String withoutTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
