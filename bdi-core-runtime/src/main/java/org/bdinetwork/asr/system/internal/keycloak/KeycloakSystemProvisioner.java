package org.bdinetwork.asr.system.internal.keycloak;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.system.SystemClientId;
import org.bdinetwork.asr.system.SystemProvisioner;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.ClientsResource;
import org.keycloak.representations.idm.ClientRepresentation;

import io.quarkus.arc.properties.IfBuildProperty;

/// A [SystemProvisioner] backed by the Quarkus Keycloak admin-client.
@ApplicationScoped
@IfBuildProperty(name = "quarkus.keycloak.admin-client.enabled", stringValue = "true")
public class KeycloakSystemProvisioner implements SystemProvisioner {

    /// How many clients one search page of [#enabledFlags] asks Keycloak for.
    private static final int SEARCH_PAGE_SIZE = 100;

    /// The most clients [#enabledFlags] reads one by one before it searches instead.
    private static final int DIRECT_READ_LIMIT = 10;

    private final Keycloak keycloak;
    private final String realm;

    KeycloakSystemProvisioner(
            Keycloak keycloak,
            @org.eclipse.microprofile.config.inject.ConfigProperty(name = "asr.system.keycloak.realm", defaultValue = "asr-participant") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    @Override
    public UUID createClient(UUID systemId, String name) {
        var clients = clients();
        var client = new ClientRepresentation();
        client.setClientId(SystemClientId.of(systemId).toString());
        client.setName(name);
        client.setProtocol("openid-connect");
        client.setBearerOnly(false);
        client.setPublicClient(false);
        client.setServiceAccountsEnabled(true);
        // Keycloak offers the password grant on a new client unless told otherwise; a system only ever authenticates as
        // itself with client_credentials, and a password grant would mint a user's token outside the login flow's MFA.
        client.setDirectAccessGrantsEnabled(false);
        client.setEnabled(true);

        // The legal_identifiers scope's external-claims-mapper (COMP-470) resolves the claim from asr-service's own
        // data at token-mint time; it is never copied into Keycloak.
        client.setOptionalClientScopes(List.of("legal_identifiers"));

        try (var response = clients.create(client)) {
            if (response.getStatus() != Response.Status.CREATED.getStatusCode()) {
                throw new RuntimeException("Failed to create Keycloak client: " + response.getStatus());
            }
            var location = response.getLocation();
            var path = location.getPath();
            var idStr = path.substring(path.lastIndexOf('/') + 1);
            return UUID.fromString(idStr);
        }
    }

    @Override
    public void deleteClient(UUID keycloakClientId) {
        clients().get(keycloakClientId.toString()).remove();
    }

    @Override
    public String getClientSecret(UUID keycloakClientId) {
        return clients().get(keycloakClientId.toString()).getSecret().getValue();
    }

    @Override
    public boolean clientExists(UUID keycloakClientId) {
        try {
            clients().get(keycloakClientId.toString()).toRepresentation();
            return true;
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                return false;
            }
            throw e;
        }
    }

    @Override
    public boolean isSuspended(UUID keycloakClientId) {
        var client = clients().get(keycloakClientId.toString()).toRepresentation();
        return client.isEnabled() != null && !client.isEnabled();
    }

    /// @implNote Up to [#DIRECT_READ_LIMIT] clients are read one by one. More are read by paging through one search by
    ///           the [SystemClientId#PREFIX] every system client carries, until every wanted client is found or a page
    ///           shorter than [#SEARCH_PAGE_SIZE] ends it. A requested client the search did not return is read directly
    ///           before it counts as missing, since a create or delete between pages shifts the offsets and can skip a
    ///           live client.
    @Override
    public Map<UUID, Boolean> enabledFlags(Collection<UUID> keycloakClientIds) {
        var wanted = new HashSet<>(keycloakClientIds);
        var flags = wanted.size() > DIRECT_READ_LIMIT ? searchEnabledFlags(wanted) : new HashMap<UUID, Boolean>();
        for (UUID id : wanted) {
            if (!flags.containsKey(id)) {
                readEnabledFlag(id).ifPresent(enabled -> flags.put(id, enabled));
            }
        }
        return flags;
    }

    private HashMap<UUID, Boolean> searchEnabledFlags(Set<UUID> wanted) {
        var flags = new HashMap<UUID, Boolean>();
        int first = 0;
        List<ClientRepresentation> page = searchSystemClients(first);
        while (!page.isEmpty() && flags.size() < wanted.size()) {
            for (ClientRepresentation client : page) {
                var id = UUID.fromString(client.getId());
                if (wanted.contains(id)) {
                    flags.put(id, isEnabled(client));
                }
            }
            first += page.size();
            page = page.size() < SEARCH_PAGE_SIZE ? List.of() : searchSystemClients(first);
        }
        return flags;
    }

    /// Reads one client's enabled flag; empty when Keycloak has no such client.
    private Optional<Boolean> readEnabledFlag(UUID keycloakClientId) {
        try {
            return Optional.of(isEnabled(clients().get(keycloakClientId.toString()).toRepresentation()));
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private static boolean isEnabled(ClientRepresentation client) {
        return !Boolean.FALSE.equals(client.isEnabled());
    }

    private List<ClientRepresentation> searchSystemClients(int first) {
        return clients().findAll(SystemClientId.PREFIX, true, true, first, SEARCH_PAGE_SIZE);
    }

    @Override
    public void suspend(UUID keycloakClientId) {
        var clientResource = clients().get(keycloakClientId.toString());
        var client = clientResource.toRepresentation();
        client.setEnabled(false);
        clientResource.update(client);
    }

    @Override
    public void unsuspend(UUID keycloakClientId) {
        var clientResource = clients().get(keycloakClientId.toString());
        var client = clientResource.toRepresentation();
        client.setEnabled(true);
        clientResource.update(client);
    }

    private ClientsResource clients() {
        return keycloak.realm(realm).clients();
    }
}
