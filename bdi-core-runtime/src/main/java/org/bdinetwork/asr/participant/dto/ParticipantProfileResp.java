package org.bdinetwork.asr.participant.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.Contact;
import org.bdinetwork.asr.system.dto.SystemResp;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/// A participant's own-organization profile (`GET /v1/participants/{participantId}`): one aggregate across
/// `Participant`, its `LegalEntity`, identifiers, Terms and Conditions signature and contacts, read-only. Withholds
/// `keycloakOrganizationId`, `ownerUserId` and `legalEntityId`, which the frontend has no use for (COMP-385 Q7).
public record ParticipantProfileResp(
        UUID participantId,
        Participant.Status status,
        Instant createdAt,
        @Nullable Instant admittedAt,
        LegalEntityResp legalEntity,
        List<IdentifierResp> identifiers,
        @Nullable TermsAndConditionsResp termsAndConditions,
        List<ContactResp> contacts,
        LinkedSystemsResp linkedSystems) {

    /// `website` is read from `Participant`'s schema-backed profile attributes (TDR-CORE-0050) rather than
    /// `LegalEntity` columns; `website` is null unless the applicant's onboarding request carried one.
    public record LegalEntityResp(
            @Nullable String primaryLegalName,
            @Nullable String street,
            @Nullable String houseNumber,
            @Nullable String addition,
            @Nullable String postalCode,
            @Nullable String city,
            @Nullable String countryCode,
            boolean verified,
            @Nullable String website) {
    }

    @Schema(name = "ParticipantIdentifierResp")
    public record IdentifierResp(
            UUID id,
            String identifierUri,
            Status validationStatus,
            List<EvidenceResp> evidence,
            boolean primary) {
    }

    @Schema(name = "ParticipantTermsAndConditionsResp")
    public record TermsAndConditionsResp(Status validationStatus, Instant signedAt, List<EvidenceResp> evidence) {
    }

    /// One contact person of the legal entity, read as-is from [Contact] — truthfully `[]` in production until a writer
    /// lands (COMP-385 Q7: contacts is shaped as a collection from day one for that reason).
    public record ContactResp(
            Contact.ContactType contactType,
            @Nullable String fullName,
            @Nullable String email,
            @Nullable String phone,
            @Nullable String otherContact) {
    }

    /// The systems a participant exposes to the dataspace. Both collections are truthfully empty: no production writer
    /// records an endpoint or an M2M client yet.
    public record LinkedSystemsResp(List<Object> endpoints, List<SystemResp> m2mClients) {
    }
}
