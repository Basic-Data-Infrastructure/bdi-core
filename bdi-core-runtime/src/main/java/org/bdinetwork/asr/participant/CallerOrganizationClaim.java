package org.bdinetwork.asr.participant;

import org.jspecify.annotations.Nullable;

import io.quarkus.security.identity.SecurityIdentity;

/// Reads the raw `organization` claim off a [SecurityIdentity]. An injectable seam so tests substitute a fake claim
/// value via `QuarkusMock` instead of minting a JWT: under `%test.quarkus.oidc.tenant-enabled=false` the identity's
/// principal is a plain `QuarkusPrincipal`, not a token carrying claims.
public interface CallerOrganizationClaim {

    /// @return the claim value as `JsonWebToken#getClaim` returns it, or `null` when the identity carries no such claim
    @Nullable
    Object read(SecurityIdentity identity);
}
