package org.bdinetwork.portal.bff;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A join rule for realm-relative OIDC paths onto {@code quarkus.oidc.auth-server-url}.
 *
 * @apiNote both the token endpoint the SPA hands to participants and the {@code end_session} URL
 *          the browser is redirected to are built here.
 */
public final class RealmEndpoints {

    private static final Pattern TRAILING_SLASHES = Pattern.compile("/+$");

    private RealmEndpoints() {
    }

    /**
     * Joins a realm-relative OIDC path onto the configured auth-server URL.
     *
     * @param authServerUrl {@code quarkus.oidc.auth-server-url}, already ending in
     *                      {@code /realms/<realm>}
     * @param path a realm-relative path starting with {@code /}
     * @return the endpoint URL with exactly one separating slash, empty when
     *         {@code authServerUrl} strips to nothing and there is no host to build on
     * @throws IllegalArgumentException when {@code path} does not start with {@code /}, which
     *                                  would otherwise splice onto the realm name unnoticed
     */
    public static Optional<String> append(String authServerUrl, String path) {
        if (!path.startsWith("/")) {
            throw new IllegalArgumentException("path must start with '/', got: " + path);
        }
        return Optional.of(authServerUrl)
                .map(String::strip)
                .map(url -> TRAILING_SLASHES.matcher(url).replaceAll(""))
                .filter(url -> !url.isEmpty())
                .map(url -> url + path);
    }
}
