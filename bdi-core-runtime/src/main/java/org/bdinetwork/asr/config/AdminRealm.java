package org.bdinetwork.asr.config;

import io.quarkus.security.identity.SecurityIdentity;

/// The Admin Realm (ADR-00033): the Keycloak realm that holds association staff, apart from the Participant Realm
/// (`asr-participant`) that holds applicants and participant representatives.
///
/// asr-service verifies both realms' bearer tokens through two OIDC tenants, picked by the token's issuer
/// (`quarkus.oidc.resolve-tenants-with-issuer`). The tenant that authenticated a caller is the only trustworthy answer
/// to "which realm is this person from" — a role name is not, because either realm could define it.
public final class AdminRealm {

    /// The OIDC tenant id (`quarkus.oidc.admin.*`) that verifies Admin Realm tokens.
    public static final String TENANT_ID = "admin";

    /// The [SecurityIdentity] attribute quarkus-oidc records the authenticating tenant under
    /// (`io.quarkus.oidc.runtime.OidcUtils.TENANT_ID_ATTRIBUTE`, not public API).
    public static final String TENANT_ID_ATTRIBUTE = "tenant-id";

    private AdminRealm() {
    }

    /// True when the Admin Realm's tenant authenticated this caller.
    ///
    /// @apiNote False for an anonymous caller and for any identity no OIDC tenant produced — fail closed.
    public static boolean authenticated(SecurityIdentity identity) {
        return TENANT_ID.equals(identity.getAttribute(TENANT_ID_ATTRIBUTE));
    }
}
