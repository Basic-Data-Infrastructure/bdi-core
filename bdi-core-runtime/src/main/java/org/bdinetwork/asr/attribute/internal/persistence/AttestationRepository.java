package org.bdinetwork.asr.attribute.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.entity.Attestation;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// Panache repository for [Attestation], the link rows from evidence to the attributes it attests.
@ApplicationScoped
public class AttestationRepository implements PanacheRepositoryBase<Attestation, UUID> {
}
