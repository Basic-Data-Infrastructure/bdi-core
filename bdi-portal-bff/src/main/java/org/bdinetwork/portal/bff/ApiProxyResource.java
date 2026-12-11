package org.bdinetwork.portal.bff;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.annotation.PreDestroy;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.quarkus.oidc.AccessTokenCredential;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;

/**
 * The BFF's reverse proxy (ADR-00027, hosted here per ADR-00028): relays
 * `/api/v1/*` to asr-service, re-attaching the session's access token as a
 * bearer — the browser only ever holds the encrypted session cookie, and this
 * hop is where a token re-enters HTTP. Deliberately dumb: bodies pass through
 * as bytes (JSON, XLSX upload, document download alike), only the `/api`
 * prefix is stripped, and authorization decisions stay in asr-service, which
 * validates the propagated token itself.
 */
@Path("/api/v1")
@Authenticated
public class ApiProxyResource {

    private static final Logger LOG = Logger.getLogger(ApiProxyResource.class);

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** Content negotiation travels with the request; everything else (cookies!) stays behind. */
    private static final Set<String> FORWARDED_REQUEST_HEADERS = Set.of("Content-Type", "Accept", "Accept-Language");
    /** Body metadata travels back; connection/cookie headers of asr-service do not. */
    private static final Set<String> RELAYED_RESPONSE_HEADERS = Set.of("Content-Type", "Content-Disposition",
            "Cache-Control", "ETag");

    private final SecurityIdentity identity;
    private final URI serviceBaseUri;
    private final Duration requestTimeout;
    private final HttpClient client;
    private final String sessionCookie;
    private final SessionTokenRefresher sessionRefresher;

    ApiProxyResource(
            SecurityIdentity identity,
            @ConfigProperty(name = "asr-service.api.url") URI serviceBaseUri,
            @ConfigProperty(name = "asr-service.api.request-timeout") Duration requestTimeout,
            // Tells this portal's session apart from another portal's on a shared cookie host (dev on localhost).
            @ConfigProperty(name = "quarkus.oidc.authentication.cookie-suffix") Optional<String> sessionCookieSuffix,
            SessionTokenRefresher sessionRefresher) {
        this.identity = identity;
        this.sessionCookie = BffSessionCookies.name(sessionCookieSuffix);
        this.serviceBaseUri = serviceBaseUri;
        this.requestTimeout = requestTimeout;
        this.sessionRefresher = sessionRefresher;
        this.client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    @PreDestroy
    void close() {
        client.close();
    }

    @GET
    @Authenticated
    @Path("{path:.*}")
    public Response get(@Context UriInfo uriInfo, @Context HttpHeaders headers) {
        return relay("GET", uriInfo, headers);
    }

    @POST
    @Authenticated
    @Path("{path:.*}")
    public Response post(@Context UriInfo uriInfo, @Context HttpHeaders headers, byte[] body) {
        return relay("POST", uriInfo, headers, body);
    }

    @PUT
    @Authenticated
    @Path("{path:.*}")
    public Response put(@Context UriInfo uriInfo, @Context HttpHeaders headers, byte[] body) {
        return relay("PUT", uriInfo, headers, body);
    }

    @PUT
    @Authenticated
    @Path("me/locale")
    public Response putLocale(
            @Context UriInfo uriInfo,
            @Context HttpHeaders headers,
            @Context RoutingContext routingContext,
            byte[] body) {
        Response response = relay("PUT", uriInfo, headers, body);
        if (response.getStatus() == Response.Status.NO_CONTENT.getStatusCode()) {
            sessionRefresher.refreshSession(identity, routingContext);
        }
        return response;
    }

    @DELETE
    @Authenticated
    @Path("{path:.*}")
    public Response delete(@Context UriInfo uriInfo, @Context HttpHeaders headers, byte[] body) {
        return relay("DELETE", uriInfo, headers, body);
    }

    private Response relay(String method, UriInfo uriInfo, HttpHeaders headers) {
        return relay(method, uriInfo, headers, null);
    }

    private Response relay(
            String method,
            UriInfo uriInfo,
            HttpHeaders headers,
            byte[] body) {
        AccessTokenCredential accessToken = identity.getCredential(AccessTokenCredential.class);
        if (accessToken == null || accessToken.getToken() == null) {
            // The web-app flow always carries one; only a synthetic (test) identity may not.
            return problem(Response.Status.UNAUTHORIZED, "No access token in the session");
        }

        URI target = targetUri(serviceBaseUri,
                uriInfo.getRequestUri().getRawPath(), uriInfo.getRequestUri().getRawQuery());
        HttpRequest.Builder request = HttpRequest.newBuilder(target)
                .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofByteArray(body))
                .timeout(requestTimeout)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.getToken());
        for (String name : FORWARDED_REQUEST_HEADERS) {
            String value = headers.getHeaderString(name);
            if (value != null) {
                request.header(name, value);
            }
        }

        try {
            HttpResponse<byte[]> upstream = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            Response.ResponseBuilder response = Response.status(upstream.statusCode()).entity(upstream.body());
            for (String name : RELAYED_RESPONSE_HEADERS) {
                upstream.headers().firstValue(name).ifPresent(value -> response.header(name, value));
            }
            if (upstream.statusCode() == Response.Status.UNAUTHORIZED.getStatusCode()) {
                // asr-service refused the session's token: the session is dead for good. Ending it here sends the
                // next full-page request through Keycloak instead of replaying the same refused token forever.
                response.cookie(expiredSessionCookies(headers));
            }
            return response.build();
        } catch (IOException e) {
            UpstreamFailure.log(LOG, e, target, requestTimeout);
            return UpstreamFailure.of(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return UpstreamFailure.unreachable();
        }
    }

    /** Expires this portal's session cookie(s) the browser sent, chunks included, and no other portal's. */
    private NewCookie[] expiredSessionCookies(HttpHeaders headers) {
        var expired = new ArrayList<NewCookie>();
        for (String name : headers.getCookies().keySet()) {
            if (BffSessionCookies.isSessionCookie(name, sessionCookie)) {
                expired.add(LogoutCookies.expire(name, "/"));
            }
        }
        return expired.toArray(NewCookie[]::new);
    }

    /**
     * Maps the incoming raw request path onto asr-service: `/api` is stripped
     * (`/api/v1/x` → `{base}/v1/x`), the query string passes through untouched.
     * Works on the RAW path/query so percent-encoding survives the hop.
     */
    public static URI targetUri(URI serviceBase, String rawRequestPath, String rawQuery) {
        String base = serviceBase.toString();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String servicePath = rawRequestPath.substring("/api".length());
        return URI.create(base + servicePath + (rawQuery == null || rawQuery.isEmpty() ? "" : "?" + rawQuery));
    }

    /** Minimal RFC 9457 problem body — the BFF has no error vocabulary of its own. */
    private static Response problem(Response.Status status, String detail) {
        return Response.status(status)
                .type("application/problem+json")
                .entity(Map.of(
                        "type", "about:blank",
                        "title", status.getReasonPhrase(),
                        "status", status.getStatusCode(),
                        "detail", detail))
                .build();
    }
}
