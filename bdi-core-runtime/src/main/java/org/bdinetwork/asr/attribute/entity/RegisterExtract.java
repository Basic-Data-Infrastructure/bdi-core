package org.bdinetwork.asr.attribute.entity;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// The snapshot of what an external business register said about a company at the moment a review enrichment run asked
/// — official name, main-establishment address, registration end date. A specialised satellite of the base
/// [Evidence] row, which carries `type = RegisterExtract` and `source = Automatic`.
///
/// @apiNote Each row is written once. A re-run records a fresh Evidence and extract pair, so successive register answers
///          accumulate and the offline `register.*` checks judge from the most recent one.
@Entity
@Table(name = "register_extract")
public class RegisterExtract extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "register_extract_id")
    public UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evidence_id", nullable = false)
    public Evidence evidence;

    /// Whether the company entry was found in the business register.
    @Column(name = "entry_found", nullable = false, updatable = false)
    public boolean entryFound = true;

    /// The business register's registration identifier (e.g. KvK number, CBE enterprise number).
    @Column(name = "registration_number", columnDefinition = "text", updatable = false)
    public @Nullable String registrationNumber;

    /// The register's official company name (KVK Basisprofiel `naam`), or null when entry was not found.
    @Column(name = "official_name", columnDefinition = "text", updatable = false)
    public @Nullable String officialName;

    /// The statutory company name (KVK Basisprofiel `statutaireNaam`), or null when none.
    @Column(name = "statutory_name", columnDefinition = "text", updatable = false)
    public @Nullable String statutoryName;

    /// The legal form description or code (KVK Basisprofiel `rechtsvorm`), or null when none.
    @Column(name = "legal_form", columnDefinition = "text", updatable = false)
    public @Nullable String legalForm;

    /// The RSIN (Rechtspersonen en Samenwerkingsverbanden Informatienummer), or null. No enrichment writes it, so only
    /// an extract recorded by an earlier one carries a value.
    @Column(name = "rsin", columnDefinition = "text", updatable = false)
    public @Nullable String rsin;

    /// The establishment number (vestigingsnummer), or null when none.
    @Column(name = "establishment_number", columnDefinition = "text", updatable = false)
    public @Nullable String establishmentNumber;

    /// The main-establishment address as the register's single display line, or null when the register returned none.
    @Column(name = "address", columnDefinition = "text", updatable = false)
    public @Nullable String address;

    /// The registration start date, or null when not recorded.
    @Column(name = "registration_start_date", updatable = false)
    public @Nullable LocalDate registrationStartDate;

    /// The registration end date, or null while the registration is open-ended; a past date means deregistered.
    @Column(name = "registration_end_date", updatable = false)
    public @Nullable LocalDate registrationEndDate;

    /// The register's further company names, such as Belgian multilingual denominations, newline-joined in register
    /// order, or null when the register returned a single name. Register names are single-line, so
    /// [org.bdinetwork.asr.attribute.RegisterExtracts] splits this value back into the original list for the
    /// offline checks.
    @Column(name = "alternative_names", columnDefinition = "text", updatable = false)
    public @Nullable String alternativeNames;
}
