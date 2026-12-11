package org.bdinetwork.portal.bff;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.arc.All;

/**
 * The portal's logout — where every "Sign out" control links.
 * <p>
 * Always expires this portal's BFF session cookie(s) — Quarkus writes the encrypted
 * OIDC session as {@code q_session} (plus the tenant's cookie suffix), split into
 * {@code <name>_chunk_N} when large — so the SPA is logged out of the BFF. Only this
 * portal's: where two portals share a cookie host (dev on {@code localhost}), the
 * browser sends both portals' sessions here, and signing out of one must not sign
 * out of the other (ADR-00033). Cookies a portal keeps on narrower paths, which the
 * browser never sends to {@code /logout}, are expired blind through
 * {@link LogoutCookies}.
 * <p>
 * Forgetting the BFF session alone does not make the next login prompt: Keycloak
 * still holds its own SSO cookie, so the next authorize silently re-authenticates
 * the same user. Which lever ends that SSO session depends on whether the BFF and
 * Keycloak share a cookie host, so it is configured per environment:
 * <ul>
 * <li>{@code portal.logout.clear-keycloak-cookies} (default on) expires
 * Keycloak's browser cookies at the realm path directly. Only possible where the
 * BFF and Keycloak share the cookie host, as in dev on {@code localhost} —
 * cookies are not port-scoped. Keeps the SSO session alive server-side, so other
 * actors and apps on this browser stay signed in;</li>
 * <li>{@code portal.logout.rp-initiated} (default off) instead redirects to
 * Keycloak's {@code end_session} endpoint, which ends the SSO session server-side
 * and returns the browser to the landing page. Required in any deployed
 * environment, where Keycloak is a different host and its cookies are
 * untouchable. The cost is the reason it is not the default: ending the shared
 * SSO session signs this browser out of every other actor and app using it.</li>
 * </ul>
 * The two are independent; a deployed environment turns the first off and the
 * second on (see the {@code %prod} profile).
 * <p>
 * A JAX-RS resource at {@code /logout} also takes precedence over Quinoa's SPA
 * routing, which previously served {@code /logout} as a (routeless, blank) SPA
 * page — the reason logout silently did nothing.
 */
@Path("/logout")
public class LogoutResource {

    /** Keycloak's browser cookies (base names + their {@code _LEGACY} twins), all scoped to the realm path. */
    private static final List<String> KEYCLOAK_COOKIES = List.of(
            "AUTH_SESSION_ID",
            "AUTH_SESSION_ID_LEGACY",
            "KEYCLOAK_IDENTITY",
            "KEYCLOAK_IDENTITY_LEGACY",
            "KEYCLOAK_SESSION",
            "KEYCLOAK_SESSION_LEGACY",
            "KEYCLOAK_REMEMBER_ME");

    /** Keycloak's RP-initiated logout endpoint, relative to the realm's {@code auth-server-url}. */
    private static final String END_SESSION_PATH = "/protocol/openid-connect/logout";

    private final boolean clearKeycloakCookies;
    private final String sessionCookie;
    private final String keycloakCookiePath;
    private final List<LogoutCookies> portalCookies;

    /** Set exactly when RP-initiated logout is on, so its presence is the switch. */
    private final String endSessionUrl;

    private final String clientId;

    LogoutResource(
            PortalConfig config,
            // Absent when the BFF has no OIDC tenant configured.
            @ConfigProperty(name = "quarkus.oidc.auth-server-url") //
            Optional<String> authServerUrl,
            @ConfigProperty(name = "quarkus.oidc.client-id") //
            String clientId,
            // Tells this portal's session apart from another portal's on a shared cookie host (dev on localhost).
            @ConfigProperty(name = "quarkus.oidc.authentication.cookie-suffix") //
            Optional<String> sessionCookieSuffix,
            @All List<LogoutCookies> portalCookies) {
        // Fail at startup rather than 500 on the first sign-out: end_session cannot be
        // addressed without a realm URL.
        this.endSessionUrl = config.logout().rpInitiated()
                ? authServerUrl
                        .flatMap(url -> RealmEndpoints.append(url, END_SESSION_PATH))
                        .orElseThrow(() -> new IllegalStateException(
                                "portal.logout.rp-initiated is enabled but quarkus.oidc.auth-server-url "
                                        + "is not set, so Keycloak's end_session endpoint cannot be addressed"))
                : null;
        this.clearKeycloakCookies = config.logout().clearKeycloakCookies();
        this.sessionCookie = BffSessionCookies.name(sessionCookieSuffix);
        this.keycloakCookiePath = "/realms/" + config.keycloak().realm() + "/";
        this.portalCookies = List.copyOf(portalCookies);
        this.clientId = clientId;
    }

    /**
     * Expires the BFF session cookie(s) the browser sent and — unless disabled
     * for a deployed env — Keycloak's browser cookies, then 303s either to the
     * public landing or, under RP-initiated logout, to Keycloak's
     * {@code end_session} endpoint which returns the browser there itself.
     * {@code @PermitAll}: an already-anonymous caller must still be able to hit it
     * and just be redirected home.
     */
    @GET
    @PermitAll
    public Response logout(@Context HttpHeaders headers, @Context UriInfo uriInfo) {
        var expired = new ArrayList<NewCookie>();

        // 1. Expire this portal's session cookie(s) the browser sent (covers the chunked variant). Only this
        //    portal's: on a shared cookie host the browser also sends another portal's session, which is not ours
        //    to end.
        headers.getCookies().keySet().stream()
                .filter(this::isOwnSessionCookie)
                .map(name -> LogoutCookies.expire(name, "/"))
                .forEach(expired::add);

        // 1b. Whatever this portal keeps outside its main session, on paths /logout never sees (LogoutCookies).
        portalCookies.forEach(cookies -> expired.addAll(cookies.expired()));

        // 2. Expire Keycloak's browser cookies at the realm path (dev/same-host only; see class javadoc).
        if (clearKeycloakCookies) {
            KEYCLOAK_COOKIES.stream()
                    .map(name -> LogoutCookies.expire(name, keycloakCookiePath))
                    .forEach(expired::add);
        }

        return Response.seeOther(logoutDestination(uriInfo))
                .cookie(expired.toArray(NewCookie[]::new))
                .build();
    }

    private boolean isOwnSessionCookie(String name) {
        return BffSessionCookies.isSessionCookie(name, sessionCookie);
    }

    /**
     * The public landing directly, or Keycloak's {@code end_session} endpoint when
     * RP-initiated logout is on. Keycloak accepts {@code client_id} in place of an
     * {@code id_token_hint}, so this needs nothing out of the session — which also
     * keeps it working for an already-anonymous caller. The
     * {@code post_logout_redirect_uri} must be registered on the client.
     */
    private URI logoutDestination(UriInfo uriInfo) {
        if (endSessionUrl == null) {
            return URI.create("/");
        }
        return UriBuilder.fromUri(endSessionUrl)
                .queryParam("client_id", clientId)
                .queryParam("post_logout_redirect_uri", uriInfo.getBaseUri())
                .build();
    }
}
