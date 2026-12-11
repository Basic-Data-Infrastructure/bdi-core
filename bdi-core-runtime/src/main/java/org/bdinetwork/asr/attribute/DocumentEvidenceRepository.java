package org.bdinetwork.asr.attribute;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.entity.DocumentEvidence;

import io.quarkus.hibernate.orm.panache.PanacheRepository;

/// A Panache repository for [DocumentEvidence] rows.
@ApplicationScoped
public class DocumentEvidenceRepository implements PanacheRepository<DocumentEvidence> {
}
