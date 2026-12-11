package org.bdinetwork.asr.attribute.internal.persistence;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.entity.Participant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Persistence round-trip of [IdentifierUri] (via its auto-applied JPA converter) against a real Postgres.
@QuarkusTest
@Tag("requires-database")
class LegalEntityIdentifierRepositoryTest {

    @Inject
    LegalEntityIdentifierRepository repository;

    @Test
    void findByIdentifierUri_persistedIdentifier_roundTripsThroughConverter() {
        var uri = IdentifierUri.of("urn:iso6523:0106:68750110");
        persistIdentifier(uri);

        var found = repository.findByIdentifierUri(uri);

        assertThat(found).hasSize(1);
        assertThat(found.get(0).identifierUri).isEqualTo(uri);
    }

    @Test
    void findByIdentifierUri_unknownUri_returnsEmpty() {
        assertThat(repository.findByIdentifierUri(IdentifierUri.of("urn:iso6523:0106:99999999"))).isEmpty();
    }

    private void persistIdentifier(IdentifierUri uri) {
        QuarkusTransaction.requiringNew().run(() -> {
            var entityManager = repository.getEntityManager();

            var participant = new Participant();
            participant.status = Participant.Status.Active;
            entityManager.persist(participant);

            var identifier = new LegalEntityIdentifier();
            participant.addIdentifier(identifier);
            identifier.identifierUri = uri;
            repository.persist(identifier);
        });
    }
}
