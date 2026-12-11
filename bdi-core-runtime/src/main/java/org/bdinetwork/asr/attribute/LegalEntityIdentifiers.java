package org.bdinetwork.asr.attribute;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;

/// The attribute module's seam onto [LegalEntityIdentifier] rows: every caller outside `attribute` resolves and writes
/// an identifier through here, never through its repository directly.
public interface LegalEntityIdentifiers {

    /// Returns the identifier with exactly this full URI. Globally unique — one business register identifier denotes
    /// one legal entity — so the list holds at most one element.
    List<LegalEntityIdentifier> findByIdentifierUri(IdentifierUri identifierUri);

    /// Whether an identifier row with this id is still stored — false once its last holder's orphan-removal has
    /// dropped it.
    boolean existsById(UUID id);

    /// Persists a new identifier row, without flushing.
    void write(LegalEntityIdentifier identifier);

    /// Persists a new identifier row and flushes immediately, for a caller that must see the row (or its constraint
    /// violations) before its own transaction ends.
    void writeAndFlush(LegalEntityIdentifier identifier);
}
