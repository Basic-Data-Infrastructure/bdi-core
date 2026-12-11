package org.bdinetwork.asr.participant;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.common.IdentifierUri;
import org.jspecify.annotations.Nullable;

/// A port that gives an admitted Participant its own organization in the identity provider, and its owner a seat in it.
/// The participant module depends on this abstraction; the live Keycloak Admin API adapter is the only place Keycloak
/// types appear, and a fake stands in for tests.
///
/// @apiNote Owned by the participant module rather than reused from the onboarding account port: that one provisions
///          *users* and belongs to intake, so borrowing it would point this module at the onboarding seam.
public interface ParticipantOrganizations {

    /// Creates an organization carrying the participant's recognizable name and the given stable alias.
    ///
    /// @implSpec Create it bare — no e-mail domains, no groups. The domain would silently claim every account with a
    ///           matching address, and organization groups carry no role assignment in Keycloak 26 (ADR-00003 §108), so
    ///           both would promise more than they deliver.
    /// @param name              the organization's display name (human-recognizable legal name)
    /// @param organizationAlias the durable technical handle (typically `participant-{uuid}`)
    /// @param description       administrative context (e.g., onboarding request summary)
    /// @param identifiers       the participant's legal identifiers to copy to the organization
    /// @return the created organization's id, which the Participant records
    /// @throws RuntimeException when the identity provider refuses or is unreachable, failing the admission with it
    UUID createOrganization(String name, String organizationAlias, String description, List<IdentifierUri> identifiers);

    /// Adds the account to the organization as an unmanaged member: an account that exists in its own right and
    /// outlives the organization, as opposed to one the organization owns.
    void addUnmanagedMember(UUID organizationId, UUID memberUserId);

    /// Deletes the organization, best-effort.
    ///
    /// @apiNote This is admission's compensation: an organization minted inside a transaction that then rolls back would
    ///          otherwise outlive the Participant it was created for. The caller logs a failed delete at WARN and
    ///          swallows it, so an undeletable organization cannot mask the failure that triggered the rollback.
    void deleteOrganization(UUID organizationId);

    /// Rewrites every value of the organization's `legal_identifiers` attribute that starts with `fromPrefix` to start
    /// with `toPrefix` instead, leaving every other value as it is and dropping a value the rewrite repeats. An
    /// attribute with no value under `fromPrefix` is left exactly as it is. Running it again changes nothing, and an
    /// organization that no longer exists has nothing to change.
    ///
    /// @apiNote The attribute is a snapshot taken at admission and travels in the token's `organization` claim, so a
    ///          scheme the register retires has to be retired in the snapshot too, or tokens name two schemes for one
    ///          identifier.
    /// @return whether the attribute changed
    /// @throws Unreachable      when the identity provider cannot be reached at all, so no other organization can be
    ///                          either
    /// @throws RuntimeException when the identity provider refuses this organization's update
    boolean rewriteLegalIdentifierPrefix(UUID organizationId, String fromPrefix, String toPrefix);

    /// The identity provider could not be reached: a transport failure, not a refusal of one request.
    final class Unreachable extends RuntimeException {

        public Unreachable(String message, @Nullable Throwable cause) {
            super(message, cause);
        }
    }
}
