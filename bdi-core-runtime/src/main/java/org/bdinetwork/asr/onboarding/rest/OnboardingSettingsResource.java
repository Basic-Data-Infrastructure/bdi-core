package org.bdinetwork.asr.onboarding.rest;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.OnboardingLifecycleConfig;
import org.bdinetwork.asr.onboarding.dto.OnboardingSettingsResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import io.smallrye.common.annotation.RunOnVirtualThread;

/// Read-only surface for the onboarding lifecycle's backend-owned global settings (COMP-580). The admin queue GUI reads
/// the Overdue threshold from here instead of hardcoding it, so it always agrees with whatever the (future, COMP-415)
/// reminder-mail trigger uses.
@Path("/v1/onboarding/settings")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Onboarding", description = "Backend-owned onboarding lifecycle settings.")
public class OnboardingSettingsResource {

    private final OnboardingLifecycleConfig config;

    OnboardingSettingsResource(OnboardingLifecycleConfig config) {
        this.config = config;
    }

    /// Returns the current onboarding lifecycle settings.
    ///
    /// @return the lifecycle settings, e.g. the Overdue threshold in days
    @GET
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Read the onboarding lifecycle's global settings (admin)", description = """
            The single backend-owned source of truth for onboarding lifecycle policy thresholds. The admin
            queue GUI's Overdue marker reads this value instead of hardcoding it, keeping it in agreement
            with the reminder-mail trigger that reads the same configuration.""")
    @APIResponse(responseCode = "200", description = "Current onboarding lifecycle settings.", content = @Content(schema = @Schema(implementation = OnboardingSettingsResp.class), examples = @ExampleObject(value = """
            {
              "overdueThresholdDays": 7,
              "overdueThresholdDaysByStatus": {
                "Created": 7,
                "InProgress": 7,
                "SentBack": 7,
                "NeedsReview": 7
              }
            }""")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    public OnboardingSettingsResp settings() {
        return new OnboardingSettingsResp(config.overdueThresholdDays(), overdueThresholdDaysByStatus());
    }

    private Map<String, Integer> overdueThresholdDaysByStatus() {
        var byStatus = config.overdueThresholdDaysByStatus();
        var result = new LinkedHashMap<String, Integer>();
        result.put(Status.Created.name(), byStatus.created());
        result.put(Status.InProgress.name(), byStatus.inProgress());
        result.put(Status.SentBack.name(), byStatus.sentBack());
        result.put(Status.NeedsReview.name(), byStatus.needsReview());
        return result;
    }
}
