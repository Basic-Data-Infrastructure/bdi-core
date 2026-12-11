package org.bdinetwork.asr.participant;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.jboss.logging.Logger;

/// Row-level authorization for a participant profile read: is the requested participant one the [Caller] is a member
/// of? A named, separately-testable component rather than logic inlined in a resource method — with an explicit id in
/// the path this guard is the only thing standing between a caller and another participant's row (COMP-385 Q6).
///
/// @apiNote ADR-00027 Amendment 1 point 3: the edge stays coarse (`authenticated`); role and row-level authorization
///          live here, in asr-service.
@ApplicationScoped
public class OwnParticipantGuard {

    private static final Logger log = Logger.getLogger(OwnParticipantGuard.class);

    private final ParticipantRepository participants;

    public OwnParticipantGuard(ParticipantRepository participants) {
        this.participants = participants;
    }

    /// Resolves `participantId` as one of `caller`'s own participants for read operations.
    ///
    /// Preserves access even if the participant is suspended (TDR-CORE-0063).
    ///
    /// @implSpec Matches by `keycloakOrganizationId`, the only relationship
    ///           [ParticipantRepository#findByKeycloakOrganizationId] exposes — no alias decoding, no `ownerUserId`
    ///           fallback. A path id that exists but belongs to another organization is indistinguishable from one that
    ///           does not exist at all: both are `404`, so a caller cannot use this endpoint to probe which participant
    ///           ids are taken.
    /// @return the participant, when `participantId` is among `caller`'s organizations
    /// @throws ForbiddenException           when the claim is absent, empty, or unparseable — an unparseable claim also
    ///                                      logs a `WARN`
    /// @throws NotFoundException            when `participantId` does not resolve to one of `caller`'s organizations,
    ///                                      whether or not it exists
    /// @throws InternalServerErrorException when `participantId` resolves to a participant with no
    ///                                      `keycloakOrganizationId` at all — a broken invariant post-COMP-388, logged
    ///                                      at `ERROR`
    public Participant resolveRead(Caller caller, UUID participantId) {
        if (caller.unparseable()) {
            log.warnf("Unparseable organization claim for actor %s requesting participant %s; refusing",
                    caller.actor().sub(),
                    participantId);
            throw new ForbiddenException();
        }
        if (caller.organizationIds().isEmpty()) {
            throw new ForbiddenException();
        }

        for (UUID organizationId : caller.organizationIds()) {
            Participant candidate = participants.findByKeycloakOrganizationId(organizationId).orElse(null);
            if (candidate != null && candidate.id.equals(participantId)) {
                return candidate;
            }
        }

        Participant requested = participants.findByIdOptional(participantId).orElse(null);
        if (requested != null && requested.keycloakOrganizationId == null) {
            log.errorf("Participant %s has no keycloakOrganizationId; no caller can ever be authorized against it",
                    participantId);
            throw new InternalServerErrorException();
        }
        throw new NotFoundException();
    }

    /// Alias for [#resolveRead(Caller, UUID)] retained for backwards compatibility.
    public Participant resolve(Caller caller, UUID participantId) {
        return resolveRead(caller, participantId);
    }

    /// Resolves `participantId` as one of `caller`'s own participants for mutating operations.
    ///
    /// Enforces that the participant is active; suspended participants are rejected with `403 Forbidden`
    /// (TDR-CORE-0063).
    ///
    /// @return the participant, when `participantId` is among `caller`'s organizations and is active
    /// @throws ForbiddenException if caller has invalid claim or participant is suspended
    /// @throws NotFoundException  if `participantId` does not resolve to caller's organization
    public Participant resolveWrite(Caller caller, UUID participantId) {
        Participant participant = resolveRead(caller, participantId);
        if (participant.status == Participant.Status.Suspended) {
            throw new ForbiddenException("Participant is suspended");
        }
        return participant;
    }

    /// Resolves `participantId` for an association administrator: any live participant, regardless of which Keycloak
    /// organizations the caller is a member of.
    ///
    /// The by-id counterpart of the admin list-all ([ParticipantRepository#listLive]) the back office reaches a profile
    /// from — without it an administrator can list every participant but read only the one organization they happen to
    /// sit in, and every other row in their own list answers `404`.
    ///
    /// @implSpec A separate entry point rather than a role branch inside [#resolve]: which roles reach which rule is the
    ///           resource's concern, the row-level rule itself is this class's. Soft-deleted rows are filtered
    ///           explicitly, matching `listLive` — no `@SQLRestriction` exists anywhere in the model (COMP-395).
    /// @return the participant, when it exists and is not soft-deleted
    /// @throws NotFoundException when `participantId` names no participant, or names a soft-deleted one
    public Participant resolveAsAssociationAdmin(UUID participantId) {
        Participant participant = participants.findByIdOptional(participantId).orElse(null);
        if (participant == null || participant.deleted) {
            throw new NotFoundException();
        }
        return participant;
    }
}
