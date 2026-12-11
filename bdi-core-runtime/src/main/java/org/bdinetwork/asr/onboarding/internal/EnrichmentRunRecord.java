package org.bdinetwork.asr.onboarding.internal;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/// The persisted record of one Enrichment Run: which trigger ran, whether it succeeded, why it failed, and which
/// identifier writes the guard blocked. Every column is insert-only; a re-run appends a new record.
///
/// @apiNote A FAILED register poll lands here instead of vanishing with the async event, so the admin review screen can
///          show why register data is absent. Recovery is the manual "Enrich now" trigger, which runs again and appends.
@Entity
@Table(name = "enrichment_run")
public class EnrichmentRunRecord extends MetaEntity {

    /// The lifecycle trigger family that started the run.
    public enum TriggerKind {
        SUBMISSION, REVIEW, MANUAL
    }

    /// How the run ended: CONFLICT when a guard blocked a write and so ended it, FAILED when an enricher threw, else
    /// SUCCEEDED. CONFLICT outranks FAILED.
    public enum Status {
        SUCCEEDED, FAILED, CONFLICT
    }

    @Id
    @GeneratedValue
    @Column(name = "enrichment_run_id")
    public UUID id;

    @Column(name = "onboarding_request_id", nullable = false, updatable = false)
    public UUID requestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_kind", nullable = false, columnDefinition = "text", updatable = false)
    public TriggerKind trigger;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "text", updatable = false)
    public Status status;

    /// Why the run ended CONFLICT (naming the step whose guard verdict blocked a write) or FAILED (e.g. the register
    /// poll threw), or null on success.
    @Column(name = "failure_reason", columnDefinition = "text", updatable = false)
    public @Nullable String failureReason;

    /// JSON array of [BlockedIdentifierWrite], or null when the guard blocked nothing.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "blocked_writes", updatable = false)
    public @Nullable String blockedWrites;

    /// JSON array of [EnricherOutcome], one entry per enricher the run resolved, or null when it resolved none. A
    /// partial failure names the enricher that broke while the rest of the run stays visible as succeeded.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "enricher_outcomes", updatable = false)
    public @Nullable String enricherOutcomes;
}
