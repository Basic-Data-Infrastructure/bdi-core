package org.bdinetwork.asr.common;

import java.util.UUID;

/// Resolves an actor's unique identifier (Keycloak `sub`) to a human-readable display name.
///
/// @apiNote The implementation may be backed by an identity provider (Keycloak), a local cache, or a hardcoded list of
///          system actors.
public interface IdentityResolver {

    /// Resolves the given actor ID, telling a removed account apart from an identity provider that could not be asked.
    ///
    /// @param sub the actor's Keycloak `sub`
    /// @return the display name, or why there is none
    ResolvedName resolve(UUID sub);
}
