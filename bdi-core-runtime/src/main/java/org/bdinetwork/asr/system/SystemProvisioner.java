package org.bdinetwork.asr.system;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/// A port that provisions a system's authenticated identity in Keycloak.
public interface SystemProvisioner {

    /// Creates a new Keycloak client for the given system.
    ///
    /// @param systemId the System entity ID, used to generate the stable `clientId`
    /// @param name     the System name
    /// @return the Keycloak internal UUID for the created client
    UUID createClient(UUID systemId, String name);

    /// Deletes the Keycloak client with the given internal ID.
    ///
    /// @param keycloakClientId the Keycloak internal UUID
    void deleteClient(UUID keycloakClientId);

    /// Fetches the client secret for the given Keycloak internal ID.
    ///
    /// @param keycloakClientId the Keycloak internal UUID
    /// @return the client secret
    String getClientSecret(UUID keycloakClientId);

    /// Checks if the client exists in Keycloak.
    ///
    /// @param keycloakClientId the Keycloak internal UUID
    /// @return true if it exists
    boolean clientExists(UUID keycloakClientId);

    /// Checks if the client is suspended (disabled) in Keycloak.
    ///
    /// @param keycloakClientId the Keycloak internal UUID
    /// @return true if suspended
    boolean isSuspended(UUID keycloakClientId);

    /// Reads whether each of the given clients is enabled, with one read for the whole collection rather than one per
    /// client.
    ///
    /// @param keycloakClientIds the Keycloak internal UUIDs to look up
    /// @return each given client that exists, mapped to `true` when enabled; a client missing from Keycloak has no entry
    Map<UUID, Boolean> enabledFlags(Collection<UUID> keycloakClientIds);

    /// Suspends (disables) the Keycloak client.
    ///
    /// @param keycloakClientId the Keycloak internal UUID
    void suspend(UUID keycloakClientId);

    /// Unsuspends (enables) the Keycloak client.
    ///
    /// @param keycloakClientId the Keycloak internal UUID
    void unsuspend(UUID keycloakClientId);
}
