package org.bdinetwork.asr.participant.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.participant.entity.ParticipantLegalEntityIdentifier;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [ParticipantLegalEntityIdentifier] join rows.
@ApplicationScoped
public class ParticipantLegalEntityIdentifierRepository
        implements
        PanacheRepositoryBase<ParticipantLegalEntityIdentifier, UUID> {
}
