package org.bdinetwork.asr.onboarding;

import java.util.Map;

import org.bdinetwork.asr.config.Roles;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.when;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;

/// Verifies `GET /v1/onboarding/settings` reflects overridden `onboarding.lifecycle` config,
/// proving the values are genuinely read from config rather than hardcoded in the resource. Overrides the scalar
/// fallback and ONE status's key only (`NeedsReview`), so the other three statuses staying at their own default of 7 is
/// the proof that each status reads its own key rather than a shared value.
@QuarkusTest
@TestProfile(OnboardingSettingsOverrideResourceTest.OverrideProfile.class)
class OnboardingSettingsOverrideResourceTest {

    private static final String SETTINGS_PATH = "/v1/onboarding/settings";

    @Test
    @TestSecurity(user = "anneke", roles = Roles.ASSOCIATION_ADMIN)
    void settings_withOverriddenThresholds_returnsOverriddenValuesOnlyWhereConfigured() {
        when().get(SETTINGS_PATH).then().statusCode(200)
                .body("overdueThresholdDays", is(3))
                .body("overdueThresholdDaysByStatus.NeedsReview", is(5))
                .body("overdueThresholdDaysByStatus.Created", is(7))
                .body("overdueThresholdDaysByStatus.InProgress", is(7))
                .body("overdueThresholdDaysByStatus.SentBack", is(7));
    }

    public static class OverrideProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "onboarding.lifecycle.overdue-threshold-days", "3",
                    "onboarding.lifecycle.overdue-threshold-days-by-status.needs-review", "5");
        }
    }
}
