package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.config.Roles;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static io.restassured.RestAssured.when;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

/// Tests the read-only `GET /v1/onboarding/settings` surface of
/// [org.bdinetwork.asr.onboarding.rest.OnboardingSettingsResource]: the backend-owned single source of truth
/// the admin queue GUI's Overdue marker reads instead of hardcoding the threshold. Admin-only, symmetric to the other
/// association-admin-guarded onboarding endpoints.
@QuarkusTest
class OnboardingSettingsResourceTest {

    private static final String SETTINGS_PATH = "/v1/onboarding/settings";

    @Test
    void settings_withoutToken_returns401_unauthorized() {
        when().get(SETTINGS_PATH).then().statusCode(401);
    }

    @Test
    @TestSecurity(user = "req", roles = Roles.REQUESTOR)
    void settings_asRequestor_returns403_forbidden() {
        when().get(SETTINGS_PATH).then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void settings_asAdmin_returnsDefaultOverdueThresholdOf7Days() {
        given().when().get(SETTINGS_PATH).then().statusCode(200).body("overdueThresholdDays", is(7));
    }

    /// every live status ages against its own configured threshold. The agreed decision keeps all four at 7
    /// days by default, so this test pins the shape of the response — the four status keys are present and default to 7
    /// — but it cannot distinguish a per-status implementation from a single shared constant, because both return 7
    /// everywhere. `OnboardingSettingsOverrideResourceTest` is what proves each status reads its own key: do not drop it
    /// in favour of this one.
    @Test
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void settings_asAdmin_returnsDefaultOverdueThresholdOf7DaysForEveryLiveStatus() {
        given().when().get(SETTINGS_PATH).then().statusCode(200)
                .body("overdueThresholdDaysByStatus.Created", is(7))
                .body("overdueThresholdDaysByStatus.InProgress", is(7))
                .body("overdueThresholdDaysByStatus.SentBack", is(7))
                .body("overdueThresholdDaysByStatus.NeedsReview", is(7));
    }
}
