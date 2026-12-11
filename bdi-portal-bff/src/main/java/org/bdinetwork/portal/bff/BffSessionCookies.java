package org.bdinetwork.portal.bff;

import java.util.Optional;

/// The name Quarkus gives this portal's encrypted OIDC session cookie, and which request cookies belong to it.
///
/// Quarkus writes the default tenant's session as `q_session`, chunked as `<name>_chunk_N` when large. Once
/// `quarkus.oidc.authentication.cookie-suffix` is set it inserts the tenant id too, even the default one's:
/// `q_session_Default_<suffix>`. Where two portals share a cookie host (dev on `localhost`) the suffix is what tells
/// them apart, so only this portal's cookies may ever be expired.
final class BffSessionCookies {

    private static final String BASE = "q_session";

    private static final String DEFAULT_TENANT_ID = "Default";

    private BffSessionCookies() {
    }

    /// The session cookie's name for the configured suffix.
    static String name(Optional<String> cookieSuffix) {
        return BASE + cookieSuffix.map(suffix -> "_" + DEFAULT_TENANT_ID + "_" + suffix).orElse("");
    }

    /// Whether a request cookie is the session cookie `sessionCookie` or one of its chunks.
    static boolean isSessionCookie(String cookieName, String sessionCookie) {
        return cookieName.equals(sessionCookie) || cookieName.startsWith(sessionCookie + "_chunk_");
    }
}
