package org.bdinetwork.portal.bff;

import java.util.List;

import jakarta.ws.rs.core.NewCookie;

/// Cookies a portal keeps beside its main session that [LogoutResource] must expire as well.
///
/// A cookie scoped to a narrower path than `/` is never sent to `/logout`, so logout cannot mirror it from the request
/// and has to expire it blind; only the portal that sets such a cookie knows its name and path. Each portal contributes
/// its own as a CDI bean. The participant portal's eHerkenning step-up is one; the admin portal has none.
public interface LogoutCookies {

    /// The cookies to expire, each already carrying the name and path it was set with.
    List<NewCookie> expired();

    /// An expiring cookie for `name` at `path`: empty value, `Max-Age=0`.
    static NewCookie expire(String name, String path) {
        return new NewCookie.Builder(name).value("").path(path).maxAge(0).build();
    }
}
