package org.bdinetwork.asr.attribute;

import java.time.LocalDate;
import java.util.List;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.common.IdentifierUri;
import org.jspecify.annotations.Nullable;

/// One [EnrichmentFact] kind: what an external business register said about the company when a run asked it.
///
/// @apiNote Persisted as the register-extract snapshot the pure `register.*` checks read offline, via
///          [RegisterExtracts].
/// @param source                the national identifier the register was consulted under, such as the intake KvK number
/// @param absence               why the register returned no entry, or null when it returned one
/// @param registrationNumber    the registration identifier as returned by the register (e.g. KvK or CBE number)
/// @param officialName          the register's official company name
/// @param statutoryName         the company's statutory name
/// @param legalForm             the registered legal form
/// @param establishmentNumber   the main-establishment number (vestigingsnummer), or null
/// @param address               the main-establishment address as one display line, or null when the register returned
///                              none
/// @param registrationStartDate when the registration started, or null
/// @param registrationEndDate   when the registration ended, or null while open-ended; a past date means deregistered
/// @param alternativeNames      every further name the register carries, such as the Belgian multilingual and typed
///                              denominations; empty for a register that returns one name
public record RegisterFacts(
        IdentifierUri source,
        @Nullable Absence absence,
        @Nullable String registrationNumber,
        @Nullable String officialName,
        @Nullable String statutoryName,
        @Nullable String legalForm,
        @Nullable String establishmentNumber,
        @Nullable String address,
        @Nullable LocalDate registrationStartDate,
        @Nullable LocalDate registrationEndDate,
        List<String> alternativeNames) implements EnrichmentFact {

    /// Why a register returned no entry for the number it was asked about.
    public enum Absence {
        /// The register holds no entry under the number.
        NOT_FOUND,
        /// The register refused the number itself as invalid, e.g. a KvK number failing its check digit.
        REJECTED_AS_INVALID
    }

    /// Copies `alternativeNames` into an unmodifiable list.
    public RegisterFacts {
        alternativeNames = List.copyOf(alternativeNames);
    }

    /// Whether the company entry was found in the register.
    public boolean entryFound() {
        return absence == null;
    }

    /// Creates register facts for a register that returned a positive extract with extended fields.
    public RegisterFacts(
            IdentifierUri source,
            @Nullable String registrationNumber,
            @Nullable String officialName,
            @Nullable String statutoryName,
            @Nullable String legalForm,
            @Nullable String establishmentNumber,
            @Nullable String address,
            @Nullable LocalDate registrationStartDate,
            @Nullable LocalDate registrationEndDate,
            List<String> alternativeNames) {
        this(source, null, registrationNumber, officialName, statutoryName, legalForm, establishmentNumber, address,
                registrationStartDate, registrationEndDate, alternativeNames);
    }

    /// Creates register facts for a register that returned a positive extract.
    public RegisterFacts(
            IdentifierUri source,
            String officialName,
            @Nullable String address,
            @Nullable LocalDate registrationEndDate,
            List<String> alternativeNames) {
        this(source, null, source.value(), officialName, null, null, null, address, null, registrationEndDate,
                alternativeNames);
    }

    /// Creates register facts for a register that returns a single name.
    public RegisterFacts(
            IdentifierUri source,
            String officialName,
            @Nullable String address,
            @Nullable LocalDate registrationEndDate) {
        this(source, null, source.value(), officialName, null, null, null, address, null, registrationEndDate,
                List.of());
    }

    /// Creates negative register facts when an entity was not found in the register.
    public static RegisterFacts notFound(IdentifierUri source) {
        return absent(source, Absence.NOT_FOUND);
    }

    /// Creates negative register facts when the register refused the number as invalid.
    public static RegisterFacts rejectedAsInvalid(IdentifierUri source) {
        return absent(source, Absence.REJECTED_AS_INVALID);
    }

    private static RegisterFacts absent(IdentifierUri source, Absence absence) {
        return new RegisterFacts(source, absence, null, null, null, null, null, null, null, null, List.of());
    }
}
