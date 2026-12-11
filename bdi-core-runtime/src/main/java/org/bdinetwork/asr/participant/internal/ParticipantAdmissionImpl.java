package org.bdinetwork.asr.participant.internal;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.IdentifierRanking;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.bdinetwork.asr.participant.ParticipantAdmission;
import org.bdinetwork.asr.participant.ParticipantOrganizations;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.entity.ParticipantDecisionAttribute;
import org.bdinetwork.asr.participant.exceptions.IdentifierAlreadyHeldException;
import org.bdinetwork.asr.participant.internal.persistence.Contact;
import org.bdinetwork.asr.participant.internal.persistence.ContactRepository;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntity;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantDecisionAttributeRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.jboss.logging.Logger;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/// The single hidden implementation of [ParticipantAdmission].
///
/// @implNote Deliberately carries no `@Transactional`: admission joins the approve transaction so a failure here leaves
///           the request NeedsReview with its identifiers intact.
@ApplicationScoped
class ParticipantAdmissionImpl implements ParticipantAdmission {

    private static final Logger log = Logger.getLogger(ParticipantAdmissionImpl.class);

    /// The maximum length of Keycloak's `ORG.NAME` column (`VARCHAR(255)`).
    private static final int MAX_ORGANIZATION_NAME_LENGTH = 255;

    private final ParticipantRepository participants;
    private final LegalEntityRepository legalEntities;
    private final ContactRepository contacts;
    private final ParticipantDecisionAttributeRepository decisionAttributes;
    private final ParticipantOrganizations organizations;
    private final OrganizationAliasSchemes schemes;
    private final TransactionSynchronizationRegistry transactions;
    private final AuditRecorder auditRecorder;

    ParticipantAdmissionImpl(
            ParticipantRepository participants,
            LegalEntityRepository legalEntities,
            ContactRepository contacts,
            ParticipantDecisionAttributeRepository decisionAttributes,
            ParticipantOrganizations organizations,
            OrganizationAliasSchemes schemes,
            TransactionSynchronizationRegistry transactions,
            AuditRecorder auditRecorder) {
        this.participants = participants;
        this.legalEntities = legalEntities;
        this.contacts = contacts;
        this.decisionAttributes = decisionAttributes;
        this.organizations = organizations;
        this.schemes = schemes;
        this.transactions = transactions;
        this.auditRecorder = auditRecorder;
    }

    @Override
    public Participant admit(OnboardingRequest request, Actor actor) {
        refuseIdentifierHeldElsewhere(request);
        var owner = applicantOf(request);

        var participant = createParticipant(request, owner, actor);
        recordAdmission(request, participant, actor);
        var legalEntity = createLegalEntity(request, participant, actor);
        createPrimaryContact(request, owner, legalEntity, actor);
        recordProfileAttributes(request, participant);
        giveAttributesTo(request, participant, actor);
        grantOrganization(request, participant, owner);
        return participant;
    }

    /// Writes the `Added` audit record of the new Participant, naming the request it was admitted from. It joins the
    /// approve transaction, so a failure anywhere later in that transaction leaves no record.
    private void recordAdmission(OnboardingRequest request, Participant participant, Actor actor) {
        auditRecorder.record("Participant", participant.id.toString(), Action.Added, actor.sub().toString(),
                null, Map.of("onboardingRequestId", request.id.toString()));
    }

    /// Refuses the admission when a Participant already holds one of the request's business register identifiers,
    /// naming that identifier.
    ///
    /// @throws IdentifierAlreadyHeldException when any of the request's identifiers is held by a Participant
    private void refuseIdentifierHeldElsewhere(OnboardingRequest request) {
        for (LegalEntityIdentifier requested : request.legalEntityIdentifiersViaJoin()) {
            if (participants.isIdentifierHeld(requested.identifierUri)) {
                throw new IdentifierAlreadyHeldException(
                        SchemeDisplay.defaults().label(requested.identifierUri) + " is already held by a participant");
            }
        }
    }

    /// The applicant's account, which becomes the owner and the Primary contact. Every intake path creates or links it
    /// before a request can be submitted; a contact's name and e-mail come from that account and are not entered
    /// anywhere else.
    ///
    /// @throws IllegalStateException when the request carries no applicant account
    private static UUID applicantOf(OnboardingRequest request) {
        var applicant = request.applicantUserId;
        if (applicant == null) {
            throw new IllegalStateException("Onboarding request " + request.id
                    + " has no applicant account, so it has no owner or primary contact and cannot be admitted");
        }
        return applicant;
    }

    /// Mints the participant's own organization, records its id and seats the applicant in it.
    ///
    /// @implNote The compensating delete is registered on the surrounding transaction rather than wrapped around these
    ///           calls: the approve transaction extends past admission (the sibling sweep, the status event), and an
    ///           organization minted here must not survive a rollback triggered anywhere in it.
    private void grantOrganization(OnboardingRequest request, Participant participant, UUID owner) {
        var organizationAlias = "participant-" + participant.id;
        var organizationName = nameOf(request);
        var description = "Admitted from onboarding request " + request.id;

        // Copy legal identifiers to Keycloak (TDR-CORE-0039). Only verified ones.
        var verifiedIdentifiers = participant.identifiersViaJoin().stream()
                .filter(id -> id.validationStatus == AttributeWithEvidence.Status.Verified).map(id -> id.identifierUri)
                .toList();

        var organizationId = organizations.createOrganization(organizationName, organizationAlias, description,
                verifiedIdentifiers);
        compensateOnRollback(organizationId, organizationAlias);
        participant.keycloakOrganizationId = organizationId;
        organizations.addUnmanagedMember(organizationId, owner);
    }

    /// Derives the Keycloak organization name: the applicant's legal name disambiguated by its primary business
    /// register identifier in human-readable form (e.g. `Acme B.V. (KvK 12345678)`), bounded to 255 characters to fit
    /// Keycloak's `ORG.NAME` column (TDR-CORE-0054).
    ///
    /// ## Invariants and Review Notes
    /// - **Verified & existing identifier**: `AliasSchemeIdentifierCheck` enforces that any approvable onboarding
    ///   request possesses its primary business register identifier, and approval verifies a still-pending primary
    ///   identifier (TDR-CORE-0060). Therefore, the identifier selected for `name` is always verified, active, and
    ///   present.
    /// - **Uniqueness & collision prevention**: Because official business register identifiers (e.g., KvK, KBO) are
    ///   globally unique per registered legal entity, the disambiguated name prevents duplicate-name 409 collisions in
    ///   Keycloak.
    /// - **Orphan cleanup**: Compensating transaction synchronization (`compensateOnRollback`) removes created Keycloak
    ///   organizations if the admission transaction fails or rolls back, preventing orphaned organizations from blocking
    ///   subsequent retries.
    private String nameOf(OnboardingRequest request) {
        var legalName = request.legalName != null ? request.legalName : "";
        var ranking = IdentifierRanking.forCountry(schemes, request.rankingCountry());
        var ranked = ranking.rank(request.legalEntityIdentifiersViaJoin());
        var primaryIdentifier = ranked.stream().filter(ranking::isPrimary).findFirst()
                .or(() -> ranked.stream().findFirst());
        if (primaryIdentifier.isPresent()) {
            var label = SchemeDisplay.defaults().label(primaryIdentifier.get().identifierUri);
            if (legalName.isEmpty()) {
                return truncate(label, MAX_ORGANIZATION_NAME_LENGTH);
            }
            var suffix = " (" + label + ")";
            if (suffix.length() >= MAX_ORGANIZATION_NAME_LENGTH) {
                return truncate(suffix, MAX_ORGANIZATION_NAME_LENGTH);
            }
            var maxLegalNameLength = MAX_ORGANIZATION_NAME_LENGTH - suffix.length();
            var truncatedLegalName = legalName.length() > maxLegalNameLength
                    ? legalName.substring(0, maxLegalNameLength)
                    : legalName;
            return truncatedLegalName + suffix;
        }
        return truncate(legalName, MAX_ORGANIZATION_NAME_LENGTH);
    }

    private static String truncate(String text, int maxLength) {
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }

    /// Registers the compensating delete: if the approve transaction ends in anything but a commit, the organization
    /// this admission minted is removed again.
    ///
    /// @implNote A failing compensation is logged at WARN with the organization's id and alias and swallowed. It runs
    ///           after the transaction has already completed, so rethrowing would replace the failure that caused the
    ///           rollback with a secondary one.
    private void compensateOnRollback(UUID organizationId, String organizationAlias) {
        transactions.registerInterposedSynchronization(new Synchronization() {

            @Override
            public void beforeCompletion() {
                // Nothing to do: the compensation is decided by the outcome, which is only known afterwards.
            }

            @Override
            public void afterCompletion(int status) {
                if (status == Status.STATUS_COMMITTED) {
                    return;
                }
                try {
                    organizations.deleteOrganization(organizationId);
                } catch (RuntimeException compensationFailed) {
                    log.warnf("Could not delete the Keycloak organization of a rolled-back admission: id=%s alias=%s "
                            + "(%s). Mitigation: the orphan organization has no participant and can be removed by a "
                            + "realm administrator.", organizationId, organizationAlias, compensationFailed.toString());
                }
            }
        });
    }

    private Participant createParticipant(OnboardingRequest request, UUID owner, Actor actor) {
        var participant = new Participant();
        participant.status = Participant.Status.Active;
        participant.admittedAt = approvalTimeOf(request);
        participant.ownerUserId = owner;
        participant.createdBy = actor.sub();
        participants.persist(participant);
        return participant;
    }

    /// The approval decision is the admission, so both carry the one instant approve stamped. Checked against the
    /// status rather than the mere presence of a review time: resubmit, send back, reject and archive stamp one too.
    ///
    /// @throws IllegalStateException when the request is not Approved
    private static Instant approvalTimeOf(OnboardingRequest request) {
        if (request.status() != OnboardingRequest.Status.Approved) {
            throw new IllegalStateException(
                    "Onboarding request " + request.id + " is " + request.status() + ", so it cannot be admitted");
        }
        return Objects.requireNonNull(request.reviewedAt, () -> "Approved onboarding request " + request.id
                + " carries no review time");
    }

    private LegalEntity createLegalEntity(OnboardingRequest request, Participant participant, Actor actor) {
        var legalEntity = new LegalEntity();
        legalEntity.participant = participant;
        legalEntity.primaryLegalName = request.legalName;
        legalEntity.street = request.street;
        legalEntity.houseNumber = request.houseNumber;
        legalEntity.addition = request.addition;
        legalEntity.postalCode = request.postalCode;
        legalEntity.city = request.city;
        legalEntity.countryCode = request.mailCountry();
        legalEntity.createdBy = actor.sub();
        legalEntities.persist(legalEntity);
        return legalEntity;
    }

    /// Makes the owner the legal entity's Primary contact, by reference (TDR-CORE-0084): the contact carries the
    /// owner's Keycloak user id and no name or e-mail of its own, so mail and profile follow whatever Keycloak holds for
    /// the owner. Only the representative's phone, which Keycloak does not hold, is stored.
    private void createPrimaryContact(OnboardingRequest request, UUID owner, LegalEntity legalEntity, Actor actor) {
        var contact = new Contact();
        contact.legalEntity = legalEntity;
        contact.contactType = Contact.ContactType.Primary;
        contact.keycloakUserId = owner;
        contact.phone = request.representativePhone;
        contact.createdBy = actor.sub();
        contacts.persist(contact);
    }

    /// Writes the request's website into the Participant's schema-backed profile attributes (TDR-CORE-0050), keyed by
    /// `website` — the same key `participant_profile_attribute_schema` seeds. Null/empty answers are simply omitted,
    /// leaving the key absent rather than writing an empty/null value.
    private void recordProfileAttributes(OnboardingRequest request, Participant participant) {
        var attributes = JsonNodeFactory.instance.objectNode();
        if (request.website != null && !request.website.isEmpty()) {
            attributes.put("website", request.website);
        }
        participant.profileAttributes = attributes;
    }

    /// Gives the Participant the request's attributes: every business register identifier and every decision row, the
    /// signed Terms and Conditions among them. Judgements stay with the request. Each attribute keeps its id: this joins
    /// the Participant to the same row the request already holds, through its own join entity, rather than copying it.
    ///
    /// @implNote Nothing removes an identifier from an approved request today: the only such caller is the identifier
    ///           edit, which refuses outside `Created`/`InProgress`.
    private void giveAttributesTo(OnboardingRequest request, Participant participant, Actor actor) {
        for (LegalEntityIdentifier identifier : List.copyOf(request.legalEntityIdentifiersViaJoin())) {
            identifier.updatedBy = actor.sub();
            participant.addIdentifier(identifier, actor.sub());
        }
        // A decision row keeps its own updatedBy: it names the admin who answered, or the approve that filled it.
        for (OnboardingDecisionAttribute attribute : request.liveDecisionAndTermsAttributes()) {
            var join = new ParticipantDecisionAttribute();
            join.participant = participant;
            join.onboardingDecisionAttribute = attribute;
            join.createdBy = actor.sub();
            decisionAttributes.persist(join);
        }
    }
}
