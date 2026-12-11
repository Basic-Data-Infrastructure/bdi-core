package org.bdinetwork.asr.config;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.keycloak.OAuth2Constants;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.admin.client.resource.UsersResource;

/// The user accounts of the [AdminRealm] (ADR-00033), reached through that realm's own `asr-service-admin` service
/// account (`asr.admin-realm.admin-client.*`), which holds user management only.
///
/// @apiNote The configured admin client (`quarkus.keycloak.admin-client.*`) is bound to the Participant Realm and has no
///          rights in the Admin Realm, so every lookup of an administrator's account goes through this bean instead.
@ApplicationScoped
public class AdminRealmUsers {

    private final Keycloak keycloak;
    private final String realmName;

    AdminRealmUsers(
            @ConfigProperty(name = "asr.admin-realm.name", defaultValue = "asr-admin") String realmName,
            @ConfigProperty(name = "asr.admin-realm.admin-client.server-url") String serverUrl,
            @ConfigProperty(name = "asr.admin-realm.admin-client.client-id", defaultValue = "asr-service-admin") String clientId,
            @ConfigProperty(name = "asr.admin-realm.admin-client.client-secret") String clientSecret) {
        this.realmName = realmName;
        this.keycloak = KeycloakBuilder.builder()
                .serverUrl(serverUrl)
                .realm(realmName)
                .clientId(clientId)
                .clientSecret(clientSecret)
                .grantType(OAuth2Constants.CLIENT_CREDENTIALS)
                .build();
    }

    /// The Admin Realm's users.
    public UsersResource users() {
        return keycloak.realm(realmName).users();
    }

    @PreDestroy
    void close() {
        keycloak.close();
    }
}
