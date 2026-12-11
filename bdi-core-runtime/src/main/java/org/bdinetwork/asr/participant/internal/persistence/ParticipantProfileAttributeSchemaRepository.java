package org.bdinetwork.asr.participant.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [ParticipantProfileAttributeSchema] rows, keyed by attribute key.
@ApplicationScoped
public class ParticipantProfileAttributeSchemaRepository
        implements PanacheRepositoryBase<ParticipantProfileAttributeSchema, UUID> {
}
