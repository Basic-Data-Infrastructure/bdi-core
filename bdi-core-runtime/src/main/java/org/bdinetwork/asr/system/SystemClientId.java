package org.bdinetwork.asr.system;

import java.util.Objects;
import java.util.UUID;

/// The Keycloak client id of a provisioned [System]: [#PREFIX] followed by the system's own [UUID]. This is the one
/// authoritative representation of that prefix; nothing else in the codebase hardcodes the literal.
public record SystemClientId(UUID systemId) {

    /// The literal prefix every system's Keycloak client id carries.
    public static final String PREFIX = "system-";

    public SystemClientId {
        Objects.requireNonNull(systemId, "systemId");
    }

    /// Builds the client id for `systemId`.
    public static SystemClientId of(UUID systemId) {
        return new SystemClientId(systemId);
    }

    /// Parses a Keycloak client id of the form `"system-<uuid>"`.
    ///
    /// @throws IllegalArgumentException if `clientId` is blank, missing the [#PREFIX], or its remainder is not a
    ///                                  well-formed UUID
    public static SystemClientId parse(String clientId) {
        if (clientId.isBlank()) {
            throw new IllegalArgumentException("clientId must not be blank");
        }
        if (!clientId.startsWith(PREFIX)) {
            throw new IllegalArgumentException("clientId must start with '" + PREFIX + "' prefix");
        }
        return new SystemClientId(UUID.fromString(clientId.substring(PREFIX.length())));
    }

    @Override
    public String toString() {
        return PREFIX + systemId;
    }
}
