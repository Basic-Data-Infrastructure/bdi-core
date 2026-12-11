package org.bdinetwork.asr.system.internal;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ServiceUnavailableException;

import org.bdinetwork.asr.system.SystemProvisioner;

import io.quarkus.arc.properties.UnlessBuildProperty;

/// A [SystemProvisioner] that fails fast when no Keycloak admin-client is configured.
@ApplicationScoped
@UnlessBuildProperty(name = "quarkus.keycloak.admin-client.enabled", stringValue = "true")
public class UnconfiguredSystemProvisioner implements SystemProvisioner {

    @Override
    public UUID createClient(UUID systemId, String name) {
        throw new ServiceUnavailableException("Keycloak admin-client is disabled");
    }

    @Override
    public void deleteClient(UUID keycloakClientId) {
        throw new ServiceUnavailableException("Keycloak admin-client is disabled");
    }

    @Override
    public String getClientSecret(UUID keycloakClientId) {
        throw new ServiceUnavailableException("Keycloak admin-client is disabled");
    }

    @Override
    public boolean clientExists(UUID keycloakClientId) {
        return false;
    }

    @Override
    public boolean isSuspended(UUID keycloakClientId) {
        return false;
    }

    @Override
    public Map<UUID, Boolean> enabledFlags(Collection<UUID> keycloakClientIds) {
        return Map.of();
    }

    @Override
    public void suspend(UUID keycloakClientId) {
        throw new ServiceUnavailableException("Keycloak admin-client is disabled");
    }

    @Override
    public void unsuspend(UUID keycloakClientId) {
        throw new ServiceUnavailableException("Keycloak admin-client is disabled");
    }
}
