package org.bdinetwork.asr.participant;

import java.util.Collection;
import java.util.UUID;
import java.util.function.Supplier;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.entity.Participant;
import org.jspecify.annotations.Nullable;

/// The participant lifecycle module's seam: suspending and reactivating a participant's `Active`/`Suspended` status
/// (association-admin only; see [ParticipantResource][org.bdinetwork.asr.participant.rest.ParticipantResource]), plus
/// the participant reads a sibling module needs to resolve an id or check an identifier's holder.
public interface ParticipantService {

    /// Resolves `participantId` to its [Participant], for a sibling module that already has the id and needs the row.
    ///
    /// @throws jakarta.ws.rs.NotFoundException when no participant with that id exists
    Participant requireParticipant(UUID participantId);

    /// Resolves `participantId` to its [Participant] under a `PESSIMISTIC_WRITE` row lock, held until the calling
    /// transaction ends, with the row re-read so its status is the committed one at the moment the lock was granted.
    /// Every lifecycle verb on a participant's systems takes it first, so they serialize against each other and against
    /// [#suspend] and [#reactivate], which take the same lock (TDR-CORE-0063).
    ///
    /// @apiNote Call it inside a transaction (it fails fast outside one), before reading the participant's status or its
    ///          systems, so the decision rests on the state committed when the lock was granted. Pending changes in the
    ///          transaction are flushed before the re-read, so none are lost.
    /// @throws jakarta.ws.rs.NotFoundException                                    when no participant with that id
    ///                                                                            exists
    /// @throws org.bdinetwork.asr.participant.exceptions.ParticipantBusyException when the lock is not granted
    ///                                                                            within `asr.participant.lock-timeout`
    Participant requireParticipantForUpdate(UUID participantId);

    /// Whether any participant holds an identifier with this exact URI. Active, Suspended and soft-deleted holders
    /// all count.
    boolean isIdentifierHeld(IdentifierUri identifierUri);

    /// Whether any participant other than `excludedParticipantId` holds an identifier with this exact URI, under the
    /// same rule as [#isIdentifierHeld]. `excludedParticipantId` may be null, for a check with no participant of its own
    /// to exclude.
    boolean isIdentifierHeldByOtherThan(IdentifierUri identifierUri, @Nullable UUID excludedParticipantId);

    /// Loads the holders of every identifier in `identifierUris` in one statement and runs `body`, in which
    /// [#isIdentifierHeld] and [#isIdentifierHeldByOtherThan] answer for any of them from that batch.
    ///
    /// @apiNote The batch is visible to `body` on the calling thread only, and to nothing after `body` returns or
    ///          throws. A service that does not batch just runs `body`.
    default <T> T withIdentifierHoldersPrefetched(Collection<IdentifierUri> identifierUris, Supplier<T> body) {
        return body.get();
    }

    /// Suspends a participant and cascades the suspension to its connected systems.
    ///
    /// @param participantId the participant to suspend
    /// @param actor         the identity performing the suspension
    /// @param reason        why the admin is suspending this participant, written to the audit record
    /// @throws jakarta.ws.rs.NotFoundException       when no participant with that id exists
    /// @throws jakarta.ws.rs.WebApplicationException with a `409` response when the participant is not `Active`
    void suspend(UUID participantId, Actor actor, String reason);

    /// Restores a `Suspended` participant to `Active` and moves its admission time to now: a reactivation is a
    /// re-admission. Does not reactivate connected systems — those stay however the suspend cascade left them.
    ///
    /// @param participantId the participant to reactivate
    /// @param actor         the identity performing the reactivation
    /// @param reason        why the admin is reactivating this participant, written to the audit record
    /// @param motivation    why the participant now warrants being trusted again, written to the audit record
    /// @throws jakarta.ws.rs.NotFoundException       when no participant with that id exists
    /// @throws jakarta.ws.rs.WebApplicationException with a `409` response when the participant is not `Suspended`
    void reactivate(UUID participantId, Actor actor, String reason, String motivation);
}
