package org.bdinetwork.portal.bff;

import jakarta.enterprise.event.Observes;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.RoutingContext;

/**
 * Keeps the routed SPA document out of every cache.
 *
 * @apiNote Quinoa serves it through Vert.x' static handler, which marks it
 *          `public, immutable, max-age=86400`. A route answered from that cache
 *          never reaches this BFF, so the `quarkus.http.auth.permission` block
 *          that turns a full-page navigation into a login redirect is never
 *          consulted.
 * @implNote Matching on the content type leaves hashed Vite assets cacheable and
 *           needs no upkeep when a route is added.
 */
public class SpaDocumentCacheFilter {

    /** Cache-Control applied to every HTML document this app serves. */
    private static final String NO_STORE = "no-store";

    /** Where Quinoa's SPA routing lands, and so the path every routed document presents. */
    private static final String SPA_FALLBACK_PATH = "/";

    /**
     * Runs after the static handler, whose Cache-Control exists only once the
     * response headers are assembled.
     */
    public void registerNoStoreForDocuments(@Observes Filters filters) {
        filters.register(context -> {
            context.addHeadersEndHandler(ignored -> applyNoStoreIfDocument(context));
            context.next();
        }, 100);
    }

    private static void applyNoStoreIfDocument(RoutingContext context) {
        if (servesDocument(context)) {
            context.response().headers().set(HttpHeaders.CACHE_CONTROL, NO_STORE);
        }
    }

    /**
     * Tells whether this response carries an HTML document.
     *
     * @implNote Vert.x' static handler ends a HEAD before it guesses the content
     *           type, so that response carries none and the content-type match
     *           alone would leave the handler's long-lived caching in place. A
     *           HEAD must report the headers its GET would, so it falls back to
     *           the served path, and only where the handler stamped its own
     *           caching — which a redirect, a 304 and an error page do not carry,
     *           and where a bare path match would make the two verbs disagree
     *           the other way round.
     */
    private static boolean servesDocument(RoutingContext context) {
        var headers = context.response().headers();
        var contentType = headers.get(HttpHeaders.CONTENT_TYPE);
        if (contentType != null) {
            return contentType.startsWith("text/html");
        }
        return context.request().method() == HttpMethod.HEAD
                && headers.contains(HttpHeaders.CACHE_CONTROL)
                && isDocumentPath(context.normalizedPath());
    }

    /**
     * Tells whether a static file path is the SPA document rather than an asset.
     *
     * @implNote Quinoa reroutes every SPA route onto {@value #SPA_FALLBACK_PATH}
     *           before the static handler runs, so a routed document arrives here
     *           under that path however deep the route was — no upkeep when a
     *           route is added, and a dot in a path parameter cannot read as a
     *           file extension. An `.html` file asked for by name is the document
     *           too; hashed Vite assets are neither.
     */
    private static boolean isDocumentPath(String path) {
        return SPA_FALLBACK_PATH.equals(path) || path.endsWith(".html");
    }
}
