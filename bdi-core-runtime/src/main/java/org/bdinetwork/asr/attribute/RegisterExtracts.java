package org.bdinetwork.asr.attribute;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.jspecify.annotations.Nullable;

/// The store of register-extract snapshots: what a register said about a company when an Enrichment Run asked it. A
/// Review run writes one snapshot through [#record]; a `register.*` check reads back the snapshot behind the attestation
/// it judges through [#extractOf].
///
/// @implNote The snapshot is a `@OneToOne` satellite row of its base [Evidence], so the implementation lives beside the
///           evidence internals.
public interface RegisterExtracts {

    /// Attaches `facts` to `evidence` as a register-extract row and persists it.
    ///
    /// @param evidence a base row of type `RegisterExtract` and source `Automatic`, already persisted by the caller
    ///                 through the [org.bdinetwork.asr.attribute.EvidenceService] seam
    void record(Evidence evidence, RegisterFacts facts);

    /// Returns the register snapshot recorded with `evidence`.
    ///
    /// @return empty when `evidence` carries no register-extract row
    default Optional<RegisterView> extractOf(Evidence evidence) {
        return extractOf(evidence.id);
    }

    /// Returns the register snapshot recorded with the evidence `evidenceId` names, as a check reads it from an
    /// [EvidenceView].
    ///
    /// @return empty when that evidence carries no register-extract row
    Optional<RegisterView> extractOf(UUID evidenceId);

    /// Loads the register snapshots of `evidences` in one statement and runs `body`, in which [#extractOf] answers for
    /// any of them from that batch.
    ///
    /// @apiNote The batch is visible to `body` on the calling thread only, and to nothing after `body` returns or
    ///          throws. A store that does not batch just runs `body`.
    default <T> T withPrefetched(Collection<Evidence> evidences, Supplier<T> body) {
        return body.get();
    }

    /// The offline read model the register checks judge from.
    ///
    /// @param entryFound            whether the company entry was found in the register
    /// @param registrationNumber    the registration identifier as returned by the register (e.g. KvK or CBE number)
    /// @param officialName          the register's official company name, or null when not found
    /// @param statutoryName         the statutory name, or null when none
    /// @param legalForm             the registered legal form, or null when none
    /// @param establishmentNumber   the main-establishment number (vestigingsnummer), or null when none
    /// @param address               the main-establishment address as one display line, or null when the register
    ///                              returned none
    /// @param registrationStartDate when the registration started, or null
    /// @param registrationEndDate   when the registration ended, or null while open-ended
    /// @param alternativeNames      every further name the register carries, such as the Belgian multilingual and typed
    ///                              denominations, all of which a name match considers; empty for a register that
    ///                              returns one name
    record RegisterView(
            boolean entryFound,
            @Nullable String registrationNumber,
            @Nullable String officialName,
            @Nullable String statutoryName,
            @Nullable String legalForm,
            @Nullable String establishmentNumber,
            @Nullable String address,
            @Nullable LocalDate registrationStartDate,
            @Nullable LocalDate registrationEndDate,
            List<String> alternativeNames) {

        /// Copies `alternativeNames` into an unmodifiable list.
        public RegisterView {
            alternativeNames = List.copyOf(alternativeNames);
        }

        /// Creates a view for a register that returned an extract with entryFound flag and legacy fields.
        public RegisterView(
                boolean entryFound,
                @Nullable String officialName,
                @Nullable String address,
                @Nullable LocalDate registrationEndDate,
                List<String> alternativeNames) {
            this(entryFound, null, officialName, null, null, null, address, null, registrationEndDate,
                    alternativeNames);
        }

        /// Creates a view for a register that returned a positive extract with extended fields.
        public RegisterView(
                @Nullable String registrationNumber,
                @Nullable String officialName,
                @Nullable String statutoryName,
                @Nullable String legalForm,
                @Nullable String establishmentNumber,
                @Nullable String address,
                @Nullable LocalDate registrationStartDate,
                @Nullable LocalDate registrationEndDate,
                List<String> alternativeNames) {
            this(true, registrationNumber, officialName, statutoryName, legalForm, establishmentNumber, address,
                    registrationStartDate, registrationEndDate, alternativeNames);
        }

        /// Creates a view for a register that returned a positive extract without extended fields.
        public RegisterView(
                String officialName,
                @Nullable String address,
                @Nullable LocalDate registrationEndDate,
                List<String> alternativeNames) {
            this(true, null, officialName, null, null, null, address, null, registrationEndDate,
                    alternativeNames);
        }

        /// Creates a view for a register that returns a single name.
        public RegisterView(String officialName, @Nullable String address, @Nullable LocalDate registrationEndDate) {
            this(true, null, officialName, null, null, null, address, null, registrationEndDate, List.of());
        }
    }
}
