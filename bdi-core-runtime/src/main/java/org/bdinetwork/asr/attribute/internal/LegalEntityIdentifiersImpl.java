package org.bdinetwork.asr.attribute.internal;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.internal.persistence.LegalEntityIdentifierRepository;
import org.bdinetwork.asr.common.IdentifierUri;

@ApplicationScoped
public class LegalEntityIdentifiersImpl implements LegalEntityIdentifiers {

    private final LegalEntityIdentifierRepository repository;

    public LegalEntityIdentifiersImpl(LegalEntityIdentifierRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<LegalEntityIdentifier> findByIdentifierUri(IdentifierUri identifierUri) {
        return repository.findByIdentifierUri(identifierUri);
    }

    @Override
    public boolean existsById(UUID id) {
        return repository.findByIdOptional(id).isPresent();
    }

    @Override
    public void write(LegalEntityIdentifier identifier) {
        repository.persist(identifier);
    }

    @Override
    public void writeAndFlush(LegalEntityIdentifier identifier) {
        repository.persistAndFlush(identifier);
    }
}
