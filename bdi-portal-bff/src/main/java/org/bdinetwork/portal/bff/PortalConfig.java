package org.bdinetwork.portal.bff;

import java.util.List;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Every {@code portal.*} setting the BFF reads, in one place so a key is spelled once and an unknown
 * one under the prefix fails the boot instead of being silently ignored.
 */
@ConfigMapping(prefix = "portal")
public interface PortalConfig {

    /** The portal's public origin(s), e.g. https://asr.preview.example.org — per environment. */
    Optional<List<String>> allowedOrigins();

    Logout logout();

    Keycloak keycloak();

    interface Logout {

        @WithDefault("true")
        boolean clearKeycloakCookies();

        @WithDefault("false")
        boolean rpInitiated();
    }

    interface Keycloak {

        /** The realm this portal signs in against; Keycloak scopes its browser cookies to its path. */
        String realm();
    }
}
