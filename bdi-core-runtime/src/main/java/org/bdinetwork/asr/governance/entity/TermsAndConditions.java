package org.bdinetwork.asr.governance.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;

/// A version of the Terms and Conditions that participants accept, linked by id to the document holding its text.
@Entity
@Table(name = "terms_and_conditions")
public class TermsAndConditions extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "terms_and_conditions_id")
    public UUID id;

    /// The version string, e.g. `1.0.0`.
    @Column(name = "version", nullable = false)
    public String version;

    /// The locale of these Terms and Conditions (e.g., "en", "nl", "de").
    @Column(name = "locale", nullable = false)
    public String locale;

    /// Whether this is the active version for new acceptances. At most one row carries it, held by a partial
    /// unique index.
    @Column(name = "is_current", nullable = false)
    public boolean isCurrent;

    /// The id of the document holding the full text, a bare id backed by a database foreign key. The Document entity is
    /// internal to its module, so its metadata is read through the `DocumentService` seam.
    @Column(name = "document_id", nullable = false)
    public UUID documentId;
}
