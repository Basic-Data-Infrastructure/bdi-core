package org.bdinetwork.asr.participant;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jspecify.annotations.Nullable;

import io.quarkus.security.identity.SecurityIdentity;

/// The production [CallerOrganizationClaim]: reads `organization` off the identity's principal when it is a
/// [JsonWebToken] (a bearer OIDC token in JWT format, as Keycloak issues), and returns `null` otherwise.
@ApplicationScoped
public class TokenCallerOrganizationClaim implements CallerOrganizationClaim {

    @Override
    public @Nullable Object read(SecurityIdentity identity) {
        if (identity.getPrincipal() instanceof JsonWebToken jwt) {
            return jwt.getClaim("organization");
        }
        return null;
    }
}
