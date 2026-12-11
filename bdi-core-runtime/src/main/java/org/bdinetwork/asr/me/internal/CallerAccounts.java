package org.bdinetwork.asr.me.internal;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.AdminRealm;
import org.bdinetwork.asr.config.AdminRealmUsers;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UserResource;

import io.quarkus.security.identity.SecurityIdentity;

/// The calling user's own Keycloak account, in whichever realm holds it (ADR-00033).
///
/// A Participant Realm caller's account is reached through the configured admin client
/// (`quarkus.keycloak.admin-client.*`, the `asr-service-admin` service account of that realm), in the application realm
/// the other Keycloak adapters name (`asr.onboarding.keycloak.realm`) — not the admin client's own login realm, which
/// may be `master`. An Admin Realm caller's account lives in a realm that service account has no rights in, so it is
/// reached through [AdminRealmUsers].
@ApplicationScoped
public class CallerAccounts {

    private final Keycloak participantRealm;
    private final String participantRealmName;
    private final AdminRealmUsers adminRealm;

    CallerAccounts(
            Keycloak participantRealm,
            @ConfigProperty(name = "asr.onboarding.keycloak.realm", defaultValue = "asr-participant") String participantRealmName,
            AdminRealmUsers adminRealm) {
        this.participantRealm = participantRealm;
        this.participantRealmName = participantRealmName;
        this.adminRealm = adminRealm;
    }

    /// The account the caller signed in with.
    public UserResource of(SecurityIdentity caller) {
        var sub = RequestorActor.of(caller).sub().toString();
        return AdminRealm.authenticated(caller)
                ? adminRealm.users().get(sub)
                : participantRealm.realm(participantRealmName).users().get(sub);
    }
}
