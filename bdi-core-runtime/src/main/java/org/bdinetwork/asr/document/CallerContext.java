package org.bdinetwork.asr.document;

import java.util.Set;
import java.util.UUID;

/// The acting principal at the [DocumentService] boundary. Every call carries one explicitly, so an in-process caller
/// constructs it directly and an HTTP resource builds it from the request identity.
///
/// @param sub   the caller's Keycloak `sub`; recorded as the uploader and matched by the ownership check
/// @param roles the realm roles the caller holds; copied defensively
public record CallerContext(UUID sub, Set<String> roles) {

    public CallerContext {
        roles = Set.copyOf(roles);
    }

    /// Returns true when this caller holds the given realm role.
    ///
    /// @param role the role name, as named in [org.bdinetwork.asr.config.Roles]
    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
