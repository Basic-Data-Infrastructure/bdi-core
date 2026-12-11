package org.bdinetwork.asr.participant.entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.bdinetwork.asr.system.System;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// A dataspace participant, the ASR aggregate root. The link to the Keycloak organization is an id reference across
/// systems, with no database foreign key.
@Entity
@Table(name = "participant")
public class Participant extends MetaEntity {

    @Schema(name = "ParticipantStatus")
    public enum Status {
        Active, Suspended
    }

    @Id
    @GeneratedValue
    @Column(name = "participant_id")
    public UUID id;

    /// The Keycloak organization id. An id reference, not a foreign key.
    @Column(name = "keycloak_organization_id", unique = true)
    public @Nullable UUID keycloakOrganizationId;

    /// The Keycloak user id of the owner, who is the initial admin. An id reference, not a foreign key.
    @Column(name = "owner_user_id")
    public @Nullable UUID ownerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "text")
    public Status status;

    /// When this participant became active: the approval that admitted it, or its creation time for a participant that
    /// predates the column. Reactivating after a suspension is a re-admission and moves it to the reactivation;
    /// suspending leaves it.
    @Column(name = "admitted_at")
    public @Nullable Instant admittedAt;

    /// The join rows anchoring this participant's business register identifiers (COMP-1059 dropped
    /// [LegalEntityIdentifier]'s own outbound association, so this join is the only path to them now).
    /// [#addIdentifier] mints a join row for every identifier it anchors; [#removeIdentifier] drops it again, cascading
    /// to the identifier row itself — see that field's own javadoc for why the cascade lives here.
    @OneToMany(mappedBy = "participant", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<ParticipantLegalEntityIdentifier> legalEntityIdentifierJoins = new ArrayList<>();

    @OneToMany(mappedBy = "participant", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<System> systems = new ArrayList<>();

    /// Consortium-defined profile attributes (TDR-CORE-0050), keyed by [ParticipantProfileAttributeSchema#key]. A JSON
    /// object, e.g. `{"website": "https://example.org"}`; null when none are set.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "profile_attributes")
    public @Nullable JsonNode profileAttributes;

    /// [#addIdentifier(LegalEntityIdentifier, UUID)], leaving the minted join's `createdBy` unset — for a caller with
    /// no [org.bdinetwork.asr.common.Actor] to attribute it to.
    public void addIdentifier(LegalEntityIdentifier identifier) {
        addIdentifier(identifier, null);
    }

    /// Anchors `identifier` to this participant: sets the direct association and mints the corresponding
    /// [ParticipantLegalEntityIdentifier] join row, stamping its `createdBy` with `createdBy`. The single funnel every
    /// writer of the direct association goes through, so the join can never fall behind it.
    public void addIdentifier(LegalEntityIdentifier identifier, @Nullable UUID createdBy) {
        var join = ParticipantLegalEntityIdentifier.of(this, identifier);
        join.createdBy = createdBy;
        legalEntityIdentifierJoins.add(join);
    }

    /// [#identifiers], reached through [#legalEntityIdentifierJoins] instead of the identifiers' own direct association
    /// — same identifiers, same `List` shape, a different path to them.
    public List<LegalEntityIdentifier> identifiersViaJoin() {
        var result = new ArrayList<LegalEntityIdentifier>();
        for (var join : legalEntityIdentifierJoins) {
            result.add(join.legalEntityIdentifier);
        }
        return result;
    }

    /// Detaches `identifier` from this participant: drops the matching [ParticipantLegalEntityIdentifier] join row, the
    /// counterpart of [#addIdentifier]. Cascades to delete the identifier row itself (see that join field's javadoc), so
    /// this is the only call a caller needs to make to give up an identifier entirely.
    public void removeIdentifier(LegalEntityIdentifier identifier) {
        legalEntityIdentifierJoins.removeIf(join -> identifier.equals(join.legalEntityIdentifier));
    }

    public void addSystem(System system) {
        systems.add(system);
        system.participant = this;
    }

    public void removeSystem(System system) {
        systems.remove(system);
    }
}
