package org.bdinetwork.asr.system;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// A software system operated by a participant. Each system correlates with exactly one client in Keycloak.
@Entity
@Table(name = "system")
public class System extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "system_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false)
    public Participant participant;

    /// The name of the software product.
    @Column(name = "name", nullable = false)
    public String name;

    /// The Keycloak client id, held without a database foreign key.
    @Column(name = "keycloak_client_id", unique = true, nullable = false)
    public UUID keycloakClientId;

    /// An optional free-form note/reference the participant records against the system (e.g. an internal asset tag or a
    /// contract reference), COMP-986. Capped at [org.bdinetwork.asr.error.ViolationMessages#SYSTEM_NOTE_MAX_LENGTH] by
    /// the request DTOs; the column itself carries no length limit.
    @Column(name = "note", columnDefinition = "text")
    public @Nullable String note;
}
