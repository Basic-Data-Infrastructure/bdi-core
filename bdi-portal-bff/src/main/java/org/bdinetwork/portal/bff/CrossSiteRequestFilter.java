package org.bdinetwork.portal.bff;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import io.netty.handler.codec.http.HttpResponseStatus;
import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

/**
 * Refuses, with 403, a state-changing request that this portal's own pages did
 * not demonstrably send.
 *
 * @apiNote The session cookie's {@code SameSite} attribute ({@code lax} on the
 *          participant portal per TDR-CORE-0095, {@code strict} on the admin portal)
 *          compares sites, and every
 *          {@code *.example.org} host is the same site as the portal: a page
 *          on any of them can submit a form POST here and the browser attaches
 *          the victim's session. A POST, PUT, PATCH or DELETE is therefore let
 *          through only when its {@code Origin} — or, when that is absent, its
 *          {@code Referer} — is one of {@code portal.allowed-origins}, or when it
 *          carries the SPA's {@code X-Requested-With} marker. A cross-site HTML
 *          form can set neither; a cross-origin script that sets the marker
 *          needs a CORS preflight this BFF never grants.
 *          <p>
 *          No path is exempt. The portals make no full-page form POST of their
 *          own, the OIDC code-flow callbacks ({@code /} and {@code /link/callback})
 *          arrive as GETs under the default query response mode, and logout is a
 *          GET. Keycloak's own login forms post to Keycloak, not here.
 * @implNote Without {@code portal.allowed-origins} no origin matches, so only the
 *           marker admits a request: failing closed keeps the SPA working, which
 *           marks every call it makes, while a misconfigured environment cannot
 *           open the hole this filter closes.
 */
@Singleton
public class CrossSiteRequestFilter {

    /** The header the SPA sets on every call it makes. */
    static final String SPA_MARKER = "X-Requested-With";

    /** The RFC 9457 problem type of a refusal, so a misconfigured client can tell it from any other 403. */
    static final String PROBLEM_TYPE = "urn:asr:problem:cross-site-request";

    /** Runs ahead of the routes it guards; the value only has to beat theirs. */
    private static final int PRIORITY = 200;

    private static final Set<HttpMethod> SAFE_METHODS = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);

    /** The schemes an origin may name, each with the port its {@code Origin} header leaves out. */
    private static final Map<String, Integer> DEFAULT_PORTS = Map.of("http", 80, "https", 443);

    private final Set<String> allowedOrigins;

    CrossSiteRequestFilter(
            PortalConfig config) {
        this.allowedOrigins = config.allowedOrigins().orElse(List.of()).stream()
                .map(CrossSiteRequestFilter::configuredOrigin)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Registers the check for every route this app serves. */
    public void registerCrossSiteCheck(@Observes Filters filters) {
        filters.register(this::check, PRIORITY);
    }

    private void check(RoutingContext context) {
        var request = context.request();
        if (admits(request.method(), request.getHeader(HttpHeaders.ORIGIN), request.getHeader(HttpHeaders.REFERER),
                request.getHeader(SPA_MARKER))) {
            context.next();
        } else {
            refuse(context);
        }
    }

    private static void refuse(RoutingContext context) {
        var status = HttpResponseStatus.FORBIDDEN;
        var problem = new JsonObject()
                .put("type", PROBLEM_TYPE)
                .put("title", status.reasonPhrase())
                .put("status", status.code())
                .put("detail", "A state-changing request needs the portal's own origin or the "
                        + SPA_MARKER + " header");
        context.response()
                .setStatusCode(status.code())
                .putHeader(HttpHeaders.CONTENT_TYPE, "application/problem+json")
                .end(problem.encode());
    }

    /**
     * Tells whether a request with these headers may reach the BFF.
     *
     * @param origin the {@code Origin} header, or null
     * @param referer the {@code Referer} header, or null; consulted only without an {@code Origin}
     * @param marker the {@code X-Requested-With} header, or null
     */
    boolean admits(HttpMethod method, String origin, String referer, String marker) {
        if (SAFE_METHODS.contains(method) || (marker != null && !marker.isBlank())) {
            return true;
        }
        var claimed = origin != null ? origin : referer;
        return claimed != null && originOf(claimed).filter(allowedOrigins::contains).isPresent();
    }

    private static String configuredOrigin(String value) {
        return originOf(value.strip()).orElseThrow(() -> new IllegalArgumentException(
                "portal.allowed-origins entry '" + value + "' is not an absolute http(s) origin"));
    }

    /**
     * The {@code scheme://host[:port]} a header value names, lower-cased and
     * without a default port, so an {@code Origin} and a full {@code Referer} URL
     * compare equal. Empty for anything else — the opaque {@code Origin: null}
     * included.
     */
    private static Optional<String> originOf(String value) {
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        var scheme = uri.getScheme();
        var host = uri.getHost();
        if (scheme == null || host == null) {
            return Optional.empty();
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        var defaultPort = DEFAULT_PORTS.get(scheme);
        if (defaultPort == null) {
            return Optional.empty();
        }
        var port = uri.getPort() == -1 || uri.getPort() == defaultPort ? "" : ":" + uri.getPort();
        return Optional.of(scheme + "://" + host.toLowerCase(Locale.ROOT) + port);
    }
}
