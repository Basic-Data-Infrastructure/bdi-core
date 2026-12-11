package org.bdinetwork.asr.config;

import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.when;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.SecurityAttribute;
import io.quarkus.test.security.TestSecurity;

/// Proves [AdminRealmRoleBinding] is wired into authorization (ADR-00033): an association-admin endpoint admits the
/// role only from the Admin Realm's tenant. `GET /v1/onboarding/settings` stands in for every such endpoint, since the
/// binding acts on the identity before any of them is consulted.
///
/// @implNote The identities carry the `tenant-id` attribute quarkus-oidc sets, and name the augmentor explicitly —
///           `@TestSecurity` runs none by default.
@QuarkusTest
class AdminRealmAuthorizationTest {

    private static final String ADMIN_ENDPOINT = "/v1/onboarding/settings";

    @Test
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN, augmentors = AdminRealmRoleBinding.class, attributes = @SecurityAttribute(key = AdminRealm.TENANT_ID_ATTRIBUTE, value = AdminRealm.TENANT_ID))
    void adminRole_fromTheAdminRealm_returns200() {
        when().get(ADMIN_ENDPOINT).then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN, augmentors = AdminRealmRoleBinding.class, attributes = @SecurityAttribute(key = AdminRealm.TENANT_ID_ATTRIBUTE, value = "Default"))
    void adminRole_fromTheParticipantRealm_returns403_forbidden() {
        when().get(ADMIN_ENDPOINT).then().statusCode(403);
    }
}
