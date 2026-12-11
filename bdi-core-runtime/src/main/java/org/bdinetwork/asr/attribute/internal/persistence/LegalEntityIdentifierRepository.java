package org.bdinetwork.asr.attribute.internal.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [LegalEntityIdentifier] rows, keyed by UUID, looked up by full URI. Module-private: callers
/// outside `attribute` reach these rows through [org.bdinetwork.asr.attribute.LegalEntityIdentifiers].
@ApplicationScoped
public class LegalEntityIdentifierRepository implements PanacheRepositoryBase<LegalEntityIdentifier, UUID> {

    /// Returns the identifier with exactly this full URI. Globally unique — one business register identifier denotes
    /// one legal entity — so the list holds at most one element.
    public List<LegalEntityIdentifier> findByIdentifierUri(IdentifierUri identifierUri) {
        return list("identifierUri", identifierUri);
    }
}
