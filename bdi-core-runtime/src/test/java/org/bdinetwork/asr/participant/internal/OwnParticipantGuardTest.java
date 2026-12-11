package org.bdinetwork.asr.participant.internal;

import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.participant.Caller;
import org.bdinetwork.asr.participant.OwnParticipantGuard;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// [OwnParticipantGuard] against a real Postgres: the fail-closed matrix COMP-385 Q5 specifies. Resides in
/// `participant.internal` itself, satisfying `ModuleBoundaryTest`'s internal-zone ratchet for test classes.
@QuarkusTest
@Tag("requires-database")
class OwnParticipantGuardTest {

    @Inject
    OwnParticipantGuard guard;

    @Inject
    ParticipantRepository participants;

    private final Actor actor = new Actor(UUID.randomUUID());

    @Test
    void resolve_missingOrganizationClaim_throwsForbidden() {
        var participant = seedParticipant(UUID.randomUUID());
        var caller = new Caller(actor, Set.of(), false);

        assertThatThrownBy(() -> guard.resolve(caller, participant.id)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void resolve_unparseableClaim_throwsForbidden() {
        var participant = seedParticipant(UUID.randomUUID());
        var caller = new Caller(actor, Set.of(), true);

        assertThatThrownBy(() -> guard.resolve(caller, participant.id)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void resolve_memberOfOtherOrganization_throwsNotFound() {
        var organizationA = UUID.randomUUID();
        var organizationB = UUID.randomUUID();
        var participantOfB = seedParticipant(organizationB);
        var caller = new Caller(actor, Set.of(organizationA), false);

        assertThatThrownBy(() -> guard.resolve(caller, participantOfB.id)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void resolve_nonexistentParticipantId_throwsNotFound() {
        var organizationA = UUID.randomUUID();
        var caller = new Caller(actor, Set.of(organizationA), false);

        assertThatThrownBy(() -> guard.resolve(caller, UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void resolve_multiOrganizationCaller_resolvesEachOfTheirOwnParticipants() {
        var organizationA = UUID.randomUUID();
        var organizationB = UUID.randomUUID();
        var participantA = seedParticipant(organizationA);
        var participantB = seedParticipant(organizationB);
        var caller = new Caller(actor, Set.of(organizationA, organizationB), false);

        assertThat(guard.resolve(caller, participantA.id).id).isEqualTo(participantA.id);
        assertThat(guard.resolve(caller, participantB.id).id).isEqualTo(participantB.id);
    }

    @Test
    void resolve_participantWithNoKeycloakOrganizationId_throwsInternalServerError() {
        var organizationA = UUID.randomUUID();
        var orphan = seedParticipant(null);
        var caller = new Caller(actor, Set.of(organizationA), false);

        assertThatThrownBy(() -> guard.resolve(caller, orphan.id)).isInstanceOf(InternalServerErrorException.class);
    }

    /// The admin entry point deliberately does NOT apply the membership rule the rest of this matrix asserts: the back
    /// office's remit is every participant, so a row outside the caller's own organizations must resolve.
    @Test
    void resolveAsAssociationAdmin_participantOfAnotherOrganization_resolves() {
        var participant = seedParticipant(UUID.randomUUID());

        assertThat(guard.resolveAsAssociationAdmin(participant.id).id).isEqualTo(participant.id);
    }

    /// Lifting the membership rule must not also lift the soft-delete filter — the admin path stays consistent with
    /// [ParticipantRepository#listLive], which the profile is reached from.
    @Test
    void resolveAsAssociationAdmin_softDeletedParticipant_throwsNotFound() {
        var participant = seedParticipant(UUID.randomUUID());
        QuarkusTransaction.requiringNew().run(() -> {
            var managed = participants.findById(participant.id);
            managed.deleted = true;
            participants.persist(managed);
        });

        assertThatThrownBy(() -> guard.resolveAsAssociationAdmin(participant.id))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void resolveRead_suspendedParticipant_resolves() {
        var organization = UUID.randomUUID();
        var participant = seedParticipant(organization, Participant.Status.Suspended);
        var caller = new Caller(actor, Set.of(organization), false);

        assertThat(guard.resolveRead(caller, participant.id).id).isEqualTo(participant.id);
        assertThat(guard.resolve(caller, participant.id).id).isEqualTo(participant.id);
    }

    @Test
    void resolveWrite_activeParticipant_resolves() {
        var organization = UUID.randomUUID();
        var participant = seedParticipant(organization, Participant.Status.Active);
        var caller = new Caller(actor, Set.of(organization), false);

        assertThat(guard.resolveWrite(caller, participant.id).id).isEqualTo(participant.id);
    }

    @Test
    void resolveWrite_suspendedParticipant_throwsForbidden() {
        var organization = UUID.randomUUID();
        var participant = seedParticipant(organization, Participant.Status.Suspended);
        var caller = new Caller(actor, Set.of(organization), false);

        assertThatThrownBy(() -> guard.resolveWrite(caller, participant.id))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Participant is suspended");
    }

    @Test
    void resolveAsAssociationAdmin_nonexistentParticipantId_throwsNotFound() {
        assertThatThrownBy(() -> guard.resolveAsAssociationAdmin(UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    private Participant seedParticipant(@Nullable UUID keycloakOrganizationId) {
        return seedParticipant(keycloakOrganizationId, Participant.Status.Active);
    }

    private Participant seedParticipant(@Nullable UUID keycloakOrganizationId, Participant.Status status) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = status;
            participant.keycloakOrganizationId = keycloakOrganizationId;
            participants.persist(participant);
            return participant;
        });
    }
}
