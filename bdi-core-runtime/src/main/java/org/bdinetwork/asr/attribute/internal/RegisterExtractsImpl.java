package org.bdinetwork.asr.attribute.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.RegisterExtracts;
import org.bdinetwork.asr.attribute.RegisterFacts;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.RegisterExtract;
import org.bdinetwork.asr.attribute.internal.persistence.RegisterExtractRepository;
import org.bdinetwork.asr.common.ScopedBatch;
import org.jspecify.annotations.Nullable;

/// The hidden implementation of the [RegisterExtracts] seam, beside the evidence internals because the extract row is a
/// `@OneToOne` satellite of [Evidence].
///
/// @implNote Callers reach it through the interface: the Evidence write path records, the `register.*` checks read.
@ApplicationScoped
class RegisterExtractsImpl implements RegisterExtracts {

    /// The [#withPrefetched] batch the current call runs in, keyed by evidence id.
    private static final ScopedBatch<UUID, RegisterExtract> PREFETCHED = new ScopedBatch<>();

    private final RegisterExtractRepository repository;

    RegisterExtractsImpl(RegisterExtractRepository repository) {
        this.repository = repository;
    }

    @Override
    public void record(Evidence evidence, RegisterFacts facts) {
        var extract = new RegisterExtract();
        extract.evidence = evidence;
        extract.entryFound = facts.entryFound();
        extract.registrationNumber = facts.registrationNumber();
        extract.officialName = facts.officialName();
        extract.statutoryName = facts.statutoryName();
        extract.legalForm = facts.legalForm();
        extract.establishmentNumber = facts.establishmentNumber();
        extract.address = facts.address();
        extract.registrationStartDate = facts.registrationStartDate();
        extract.registrationEndDate = facts.registrationEndDate();
        extract.alternativeNames = facts.alternativeNames().isEmpty() ? null
                : String.join("\n", facts.alternativeNames());
        repository.persist(extract);
    }

    @Override
    public Optional<RegisterView> extractOf(UUID evidenceId) {
        Optional<RegisterExtract> extract = PREFETCHED.read(evidenceId, Optional::of, Optional.empty(),
                () -> repository.findByEvidenceId(evidenceId));
        return extract.map(row -> new RegisterView(row.entryFound, row.registrationNumber, row.officialName,
                row.statutoryName, row.legalForm, row.establishmentNumber, row.address, row.registrationStartDate,
                row.registrationEndDate, splitNames(row.alternativeNames)));
    }

    @Override
    public <T> T withPrefetched(Collection<Evidence> evidences, Supplier<T> body) {
        var evidenceIds = evidences.stream().map(evidence -> evidence.id).toList();
        return PREFETCHED.prefetch(evidenceIds, () -> repository.findByEvidences(evidences).stream()
                .collect(Collectors.toMap(extract -> extract.evidence.id, Function.identity())), body);
    }

    /// Splits the newline-joined names written by [#record].
    ///
    /// @implNote Register names carry no line breaks of their own, which is what makes the round-trip lossless.
    private static List<String> splitNames(@Nullable String joined) {
        return joined == null || joined.isBlank() ? List.of() : List.of(joined.split("\n"));
    }
}
