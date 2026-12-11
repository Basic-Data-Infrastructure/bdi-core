package org.bdinetwork.asr.participant.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.EvidenceAudience;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.common.AccountDetails;
import org.bdinetwork.asr.common.AccountLookup;
import org.bdinetwork.asr.common.Failures;
import org.bdinetwork.asr.participant.IdentifierRanking;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp.ContactResp;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp.IdentifierResp;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp.LegalEntityResp;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp.LinkedSystemsResp;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp.TermsAndConditionsResp;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.Contact;
import org.bdinetwork.asr.participant.internal.persistence.ContactRepository;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntity;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantDecisionAttributeRepository;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.dto.SystemResp;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// Builds a [ParticipantProfileResp] from a resolved [Participant]. Reads that skip soft-deleted rows explicitly, since
/// no `@Where`/`@SQLRestriction` exists anywhere in the model and a mapped association would otherwise surface them
/// (COMP-385 "Defect risk to test, not assume"; the repo-wide fix is COMP-395, out of scope here).
@ApplicationScoped
public class ParticipantProfileAssembler {

    private static final Logger LOG = Logger.getLogger(ParticipantProfileAssembler.class);

    private final LegalEntityRepository legalEntities;
    private final ContactRepository contacts;
    private final ParticipantDecisionAttributeRepository decisionAttributes;
    private final EvidenceService evidenceService;
    private final SystemService systems;
    private final OrganizationAliasSchemes schemes;
    private final AccountLookup accounts;

    public ParticipantProfileAssembler(
            LegalEntityRepository legalEntities,
            ContactRepository contacts,
            ParticipantDecisionAttributeRepository decisionAttributes,
            EvidenceService evidenceService,
            SystemService systems,
            OrganizationAliasSchemes schemes,
            AccountLookup accounts) {
        this.legalEntities = legalEntities;
        this.contacts = contacts;
        this.decisionAttributes = decisionAttributes;
        this.evidenceService = evidenceService;
        this.systems = systems;
        this.schemes = schemes;
        this.accounts = accounts;
    }

    /// @param audience who reads the profile, which decides whether its evidence may name an association admin
    public ParticipantProfileResp assemble(Participant participant, EvidenceAudience audience) {
        LegalEntity legalEntity = legalEntities.findByParticipant(participant.id).orElse(null);

        return new ParticipantProfileResp(participant.id, participant.status, participant.createdAt,
                participant.admittedAt,
                legalEntitySection(legalEntity, participant),
                identifierSections(participant, legalEntity, audience),
                termsAndConditionsSection(participant.id, audience),
                contactSections(legalEntity), linkedSystemsSection(participant));
    }

    private LinkedSystemsResp linkedSystemsSection(Participant participant) {
        List<System> operated = systems.findByParticipant(participant.id);
        List<SystemResp> m2mClients = SystemResp.ofAll(operated, systems.states(operated));
        return new LinkedSystemsResp(List.of(), m2mClients);
    }

    private LegalEntityResp legalEntitySection(@Nullable LegalEntity legalEntity, Participant participant) {
        // website is TDR-CORE-0050's schema-seeded attribute; it is written by admission whenever the
        // applicant's onboarding request carried one, and stays null when it did not.
        String website = textAttribute(participant, "website");
        if (legalEntity == null) {
            return new LegalEntityResp(null, null, null, null, null, null, null, false, website);
        }
        return new LegalEntityResp(legalEntity.primaryLegalName, legalEntity.street, legalEntity.houseNumber,
                legalEntity.addition, legalEntity.postalCode, legalEntity.city, legalEntity.countryCode,
                legalEntity.verified, website);
    }

    /// Reads a string-typed attribute value out of [Participant#profileAttributes] (TDR-CORE-0050), or null when the
    /// participant carries no profile attributes at all, or none under `key`.
    private static @Nullable String textAttribute(Participant participant, String key) {
        JsonNode value = attribute(participant, key);
        return value == null ? null : value.asText();
    }

    private static @Nullable JsonNode attribute(Participant participant, String key) {
        JsonNode profileAttributes = participant.profileAttributes;
        if (profileAttributes == null || !profileAttributes.hasNonNull(key)) {
            return null;
        }
        return profileAttributes.get(key);
    }

    private List<IdentifierResp> identifierSections(
            Participant participant,
            @Nullable LegalEntity legalEntity,
            EvidenceAudience audience) {
        var ranking = IdentifierRanking.forCountry(schemes, legalEntity == null ? null : legalEntity.countryCode);
        var live = participant.identifiersViaJoin().stream().filter(identifier -> !identifier.deleted).toList();
        return ranking.rank(live).stream()
                .map(identifier -> identifierSection(identifier, ranking.isPrimary(identifier), audience))
                .toList();
    }

    private IdentifierResp identifierSection(
            LegalEntityIdentifier identifier,
            boolean primary,
            EvidenceAudience audience) {
        return new IdentifierResp(identifier.id, identifier.identifierUri.uri(), identifier.validationStatus,
                liveEvidence(identifier.getEvidences(), audience), primary);
    }

    private @Nullable TermsAndConditionsResp termsAndConditionsSection(UUID participantId, EvidenceAudience audience) {
        return decisionAttributes.findTermsAndConditionsSignedForParticipant(participantId)
                .map(signed -> termsAndConditionsSection(signed, audience)).orElse(null);
    }

    private TermsAndConditionsResp termsAndConditionsSection(
            OnboardingDecisionAttribute signed,
            EvidenceAudience audience) {
        return new TermsAndConditionsResp(signed.validationStatus, signed.createdAt,
                liveEvidence(signed.getEvidences(), audience));
    }

    /// Maps a mapped-association evidence list to its wire view, dropping soft-deleted rows first: no
    /// `@Where`/`@SQLRestriction` filters them out at the mapping (COMP-395 is the deferred repo-wide fix).
    private List<EvidenceResp> liveEvidence(List<Evidence> evidences, EvidenceAudience audience) {
        return evidences.stream().filter(evidence -> !evidence.deleted)
                .map(evidence -> evidenceService.toEvidenceResp(evidence, audience)).toList();
    }

    private List<ContactResp> contactSections(@Nullable LegalEntity legalEntity) {
        if (legalEntity == null) {
            return List.of();
        }
        return contacts.findByLegalEntity(legalEntity.id).stream().map(this::contactSection).toList();
    }

    /// An account-backed contact shows the name and e-mail its account holds now, a free one what it stores
    /// (TDR-CORE-0084). An account that cannot be read shows no name or e-mail rather than failing the profile read.
    private ContactResp contactSection(Contact contact) {
        var userId = contact.keycloakUserId;
        if (userId == null) {
            return new ContactResp(contact.contactType, contact.fullName, contact.email, contact.phone,
                    contact.otherContact);
        }
        var account = accountDetails(userId);
        return new ContactResp(contact.contactType, account.map(AccountDetails::fullName).orElse(null),
                account.map(AccountDetails::email).orElse(null), contact.phone, contact.otherContact);
    }

    private Optional<AccountDetails> accountDetails(UUID userId) {
        try {
            return accounts.accountDetails(userId);
        } catch (RuntimeException e) {
            LOG.warnf("Could not read account %s for a contact; showing it without name or e-mail: %s", userId,
                    Failures.reasonOf(e));
            return Optional.empty();
        }
    }
}
