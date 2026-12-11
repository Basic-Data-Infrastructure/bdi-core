package org.bdinetwork.asr.onboarding.rest;

import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.OnboardingRoutes;
import org.bdinetwork.asr.onboarding.dto.OnboardingEditResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingIntakeResp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import io.smallrye.common.annotation.RunOnVirtualThread;

/// A resource that looks up an onboarding provider's frontend routes by country. The anonymous `GET
/// /v1/onboarding/intake` returns the intake entry route and the requestor-guarded `GET /v1/onboarding/edit` returns the
/// applicant edit route, each taken from the first [org.bdinetwork.asr.onboarding.OnboardingProvider] supporting the
/// country.
///
/// @apiNote A route is returned as data. The pages live on a frontend whose origin this service does not know, so the
///          frontend resolves the route against its own base URL and treats the href as opaque.
@Path("/v1/onboarding")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Onboarding", description = "Country-dispatching lookup of the onboarding providers' frontend routes.")
public class OnboardingUrlResource {

    private final OnboardingRoutes routes;

    OnboardingUrlResource(OnboardingRoutes routes) {
        this.routes = routes;
    }

    /// Returns the intake entry route for the applicant's country. The endpoint is open, since the applicant has no
    /// account at intake.
    ///
    /// @param country ISO 3166-1 alpha-2 country code, defaulting to NL
    /// @return the intake entry route, relative to the frontend's base URL, plus that provider's intake field options;
    ///         404 when no provider supports the country
    @GET
    @Path("intake")
    @PermitAll
    @RunOnVirtualThread
    @Operation(summary = "Look up the intake entry route for a country (anonymous)", description = """
            Selects the onboarding provider for the given country and returns the route of that
            provider's intake entry page, relative to the frontend's own base URL, together with the
            fixed option sets of that provider's intake fields. An option set is keyed by the name of
            the intake field it fills, and each option carries the value that provider's intake body
            accepts back plus the label the applicant reads — a decorated label, for some providers,
            so never post the label back. An option that is written into a minted identifier also
            carries the code it appears as there; the code is null otherwise. The map is empty for a
            country whose intake picks from no fixed set, and which fields a country offers is
            documented on that country's own intake endpoint. Countries with an installed onboarding provider
            are supported; any other country yields a 404 problem detail.""")
    @APIResponse(responseCode = "200", description = "Intake entry route of the country's onboarding provider, relative to the frontend, plus its intake fields' fixed option sets.", content = @Content(schema = @Schema(implementation = OnboardingIntakeResp.class), examples = @ExampleObject(value = """
            {
              "entryUrl": "/register/<country>",
              "fieldOptions": {
                "<intake field name>": [
                  { "value": "<value the intake body accepts>", "label": "<label the applicant reads>", "code": "<its code in a minted identifier, or null>" }
                ]
              }
            }""")))
    @APIResponse(responseCode = "404", description = "No onboarding provider for that country (RFC 9457 problem detail).")
    public OnboardingIntakeResp intake(
            @Parameter(description = "ISO 3166-1 alpha-2 country code of the applicant's organisation.", example = "NL") @QueryParam("country") @DefaultValue("NL") String country) {
        return routes.intake(country);
    }

    /// Returns the applicant edit route for a country. The endpoint requires the requestor role, which the applicant
    /// holds by the time they edit their request.
    ///
    /// @param country ISO 3166-1 alpha-2 country code, defaulting to NL
    /// @return the edit-page route, relative to the frontend's base URL; 404 when no provider supports the country
    @GET
    @Path("edit")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "Look up the applicant edit route for a country (requestor)", description = """
            Selects the onboarding provider for the given country and returns the route of that
            provider's authenticated applicant edit page, relative to the frontend's own base URL.
            Symmetric to the anonymous intake lookup but behind the requestor role.""")
    @APIResponse(responseCode = "200", description = "Edit-page route of the country's onboarding provider, relative to the frontend.", content = @Content(schema = @Schema(implementation = OnboardingEditResp.class), examples = @ExampleObject(value = """
            {
              "editUrl": "/my-requests/apply"
            }""")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor role.")
    @APIResponse(responseCode = "404", description = "No onboarding provider for that country (RFC 9457 problem detail).")
    public OnboardingEditResp edit(
            @Parameter(description = "ISO 3166-1 alpha-2 country code of the applicant's organisation.", example = "NL") @QueryParam("country") @DefaultValue("NL") String country) {
        return new OnboardingEditResp(routes.editUrl(country));
    }
}
