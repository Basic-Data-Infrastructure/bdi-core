package org.bdinetwork.portal.bff;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.annotation.security.PermitAll;
import jakarta.json.JsonObject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import io.quarkus.security.identity.SecurityIdentity;

/**
 * Who is logged in, for the SPA's account footer and router guard. The browser receives
 * a display name, an email, the realm roles and the realm's token endpoint (ADR-00027).
 *
 * <p>Serves as a graceful probe: returns 204 No Content when called anonymously,
 * and 200 with the CurrentUser when authenticated (ADR-00027 Amendment 2, COMP-595).
 *
 * @implNote the token endpoint is read off {@code quarkus.oidc.auth-server-url}, the realm the
 *           portal authenticates against. System credentials are issued in the realm named by
 *           {@code asr.system.keycloak.realm}, which defaults to the portal's own realm,
 *           {@code asr-participant}. Setting that property to anything else hands a participant
 *           a token endpoint their client does not live in.
 */
@Path("/api/me")
@PermitAll
public class MeResource {

    private static final String TOKEN_ENDPOINT_PATH = "/protocol/openid-connect/token";

    private final SecurityIdentity identity;

    private final String tokenEndpoint;

    MeResource(
            SecurityIdentity identity,
            // Absent when the BFF has no OIDC tenant configured.
            @ConfigProperty(name = "quarkus.oidc.auth-server-url") //
            Optional<String> authServerUrl) {
        this.identity = identity;
        this.tokenEndpoint = authServerUrl
                .flatMap(url -> RealmEndpoints.append(url, TOKEN_ENDPOINT_PATH))
                .orElse(null);
    }

    @GET
    @PermitAll
    @Produces(MediaType.APPLICATION_JSON)
    public Response me() {
        if (identity.isAnonymous()) {
            return Response.noContent().build();
        }
        return Response.ok(new CurrentUser(
                displayName(), email(), locale(), identity.getRoles(), organizations(), tokenEndpoint))
                .build();
    }

    /**
     * Prefers the OIDC full-name claim, then composes given+family name (the
     * dev realm's profile scope maps only those two), then falls back to the
     * bare principal name, which always exists.
     */
    private String displayName() {
        if (identity.getPrincipal() instanceof JsonWebToken jwt) {
            String name = jwt.getClaim("name");
            if (name != null && !name.isBlank()) {
                return name;
            }
            String givenName = jwt.getClaim("given_name");
            String familyName = jwt.getClaim("family_name");
            if (givenName != null || familyName != null) {
                return Stream.of(givenName, familyName)
                        .filter(part -> part != null && !part.isBlank())
                        .collect(Collectors.joining(" "));
            }
        }
        return identity.getPrincipal().getName();
    }

    private String email() {
        return identity.getPrincipal() instanceof JsonWebToken jwt ? jwt.getClaim("email") : null;
    }

    private String locale() {
        return identity.getPrincipal() instanceof JsonWebToken jwt ? jwt.getClaim("locale") : null;
    }

    /**
     * The Keycloak organization(s) the token's {@code organization} claim names (COMP-673): the alias keys of the
     * KC26 claim shape, never the ids or the raw claim itself (ADR-00027 -- only a display-level fact crosses to the
     * browser). Empty when the claim is absent or not the expected alias-keyed object.
     */
    private Set<String> organizations() {
        if (identity.getPrincipal() instanceof JsonWebToken jwt
                && jwt.getClaim("organization") instanceof JsonObject byAlias) {
            return byAlias.keySet();
        }
        return Set.of();
    }

    public record CurrentUser(
            String name,
            String email,
            String locale,
            Set<String> roles,
            Set<String> organizations,
            String tokenEndpoint) {
    }
}
