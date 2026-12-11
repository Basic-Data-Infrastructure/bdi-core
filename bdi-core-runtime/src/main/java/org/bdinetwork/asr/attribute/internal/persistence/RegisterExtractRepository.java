package org.bdinetwork.asr.attribute.internal.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.RegisterExtract;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [RegisterExtract] rows, keyed by UUID.
@ApplicationScoped
public class RegisterExtractRepository implements PanacheRepositoryBase<RegisterExtract, UUID> {

    /// Returns the extract recorded with `evidence`, empty when it carries none.
    ///
    /// @apiNote A soft-deleted extract row is returned like any other: liveness is judged on the parent evidence,
    ///          not here.
    public Optional<RegisterExtract> findByEvidence(Evidence evidence) {
        return find("evidence", evidence).firstResultOptional();
    }

    /// Returns the extract recorded with the evidence `evidenceId` names, empty when it carries none.
    ///
    /// @apiNote Liveness is judged on the parent evidence, not here, as in [#findByEvidence(Evidence)].
    public Optional<RegisterExtract> findByEvidenceId(UUID evidenceId) {
        return find("evidence.id", evidenceId).firstResultOptional();
    }

    /// Returns the extracts recorded with any of `evidences`, read in one statement.
    public List<RegisterExtract> findByEvidences(Collection<Evidence> evidences) {
        return list("select e from RegisterExtract e join fetch e.evidence where e.evidence in ?1", evidences);
    }
}
