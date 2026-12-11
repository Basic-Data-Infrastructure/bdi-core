package org.bdinetwork.asr.config;

import java.util.HashSet;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;

/// Binds administrator authority to the Admin Realm (ADR-00033): [Roles#ASSOCIATION_ADMIN] counts only on an identity
/// the [AdminRealm] tenant authenticated, and is removed from any other.
///
/// Done here, once, rather than beside each check: `association-admin` is tested both by `@RolesAllowed` and by
/// `identity.hasRole(...)` in services, and every one of those inherits the binding without knowing it exists. A
/// Participant Realm token therefore never acts as an administrator — not even one whose realm was misconfigured to
/// grant the role.
///
/// @implNote `@TestSecurity` identities skip augmentors unless a test names this class in `augmentors`, so the
///           role-based `@QuarkusTest`s are unaffected; `AdminRealmRoleBindingTest` exercises it on purpose.
@ApplicationScoped
public class AdminRealmRoleBinding implements SecurityIdentityAugmentor {

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context) {
        if (!identity.hasRole(Roles.ASSOCIATION_ADMIN) || AdminRealm.authenticated(identity)) {
            return Uni.createFrom().item(identity);
        }
        return Uni.createFrom().item(withoutAdminRole(identity));
    }

    private static SecurityIdentity withoutAdminRole(SecurityIdentity identity) {
        var roles = new HashSet<>(identity.getRoles());
        roles.remove(Roles.ASSOCIATION_ADMIN);
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(identity.getPrincipal())
                .setAnonymous(identity.isAnonymous())
                .addAttributes(identity.getAttributes())
                .addCredentials(identity.getCredentials())
                .addRoles(roles)
                .addPermissionChecker(identity::checkPermission)
                .build();
    }
}
