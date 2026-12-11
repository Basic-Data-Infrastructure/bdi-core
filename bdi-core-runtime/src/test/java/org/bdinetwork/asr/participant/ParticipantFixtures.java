package org.bdinetwork.asr.participant;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.internal.persistence.LegalEntityIdentifierRepository;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.FailingParticipantAdmission;
import org.bdinetwork.asr.participant.internal.persistence.ContactRepository;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.jspecify.annotations.Nullable;

import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;

/// The test-side seam for admission failure and for reading what admission stored: lets a `@QuarkusTest` in another
/// module make [ParticipantAdmission] fail without reaching into `participant.internal` and without a test profile of
/// its own, so it keeps sharing the default Quarkus boot.
public final class ParticipantFixtures {

    /// The message every failed admission carries, for tests that match on it.
    public static final String ADMISSION_FAILURE = FailingParticipantAdmission.FAILURE;

    private ParticipantFixtures() {
    }

    /// Makes every [ParticipantAdmission#admit] throw for the rest of the calling test method. Quarkus removes the mock
    /// again after the test, so the next test sees the real admission.
    public static void failEveryAdmission() {
        QuarkusMock.installMockForType(new FailingParticipantAdmission(), ParticipantAdmission.class);
    }

    /// One live contact of a participant's legal entity, as stored: an account-backed one carries `keycloakUserId` and
    /// no name or e-mail (TDR-CORE-0084).
    public record StoredContact(
            String contactType,
            @Nullable UUID keycloakUserId,
            @Nullable String fullName,
            @Nullable String email,
            @Nullable String phone) {
    }

    /// The live contacts stored for `participantId`'s legal entity, empty when it has none.
    public static List<StoredContact> storedContactsOf(UUID participantId) {
        var legalEntities = Arc.container().instance(LegalEntityRepository.class).get();
        var contacts = Arc.container().instance(ContactRepository.class).get();
        return QuarkusTransaction.requiringNew().call(() -> legalEntities.findByParticipant(participantId)
                .map(legalEntity -> contacts.findByLegalEntity(legalEntity.id).stream()
                        .map(contact -> new StoredContact(contact.contactType.name(), contact.keycloakUserId,
                                contact.fullName, contact.email, contact.phone))
                        .toList())
                .orElse(List.of()));
    }

    /// Whether a legal entity row with this id exists, so a seed's fixed ids can be checked without its participant.
    public static boolean legalEntityExists(UUID legalEntityId) {
        var legalEntities = Arc.container().instance(LegalEntityRepository.class).get();
        return QuarkusTransaction.requiringNew().call(() -> legalEntities.findByIdOptional(legalEntityId).isPresent());
    }

    /// Whether a contact row with this id exists, so a seed's fixed ids can be checked without its legal entity.
    public static boolean contactExists(UUID contactId) {
        var contacts = Arc.container().instance(ContactRepository.class).get();
        return QuarkusTransaction.requiringNew().call(() -> contacts.findByIdOptional(contactId).isPresent());
    }

    /// Persists an active participant holding `identifier`, so intake refuses a new request for it, and returns its id.
    public static UUID anActiveParticipantHolding(IdentifierUri identifier) {
        var participants = Arc.container().instance(ParticipantRepository.class).get();
        var identifiers = Arc.container().instance(LegalEntityIdentifierRepository.class).get();
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participants.persist(participant);
            var held = new LegalEntityIdentifier();
            participant.addIdentifier(held);
            held.identifierUri = identifier;
            identifiers.persist(held);
            return participant.id;
        });
    }

    /// Persists an active participant with no profile and returns its id.
    public static UUID anActiveParticipant() {
        var participants = Arc.container().instance(ParticipantRepository.class).get();
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participants.persist(participant);
            return participant.id;
        });
    }
}
