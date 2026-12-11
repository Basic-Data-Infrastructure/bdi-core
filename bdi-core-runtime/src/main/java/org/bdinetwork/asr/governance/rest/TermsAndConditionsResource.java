package org.bdinetwork.asr.governance.rest;

import java.util.List;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.governance.TermsAndConditionsService;
import org.bdinetwork.asr.governance.dto.TermsAndConditionsResp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/// The HTTP boundary of the governance module: reads, creates and updates Terms and Conditions versions, and marks one
/// version current. Every operation is association-admin only, except the read of the current version, which a requestor
/// also needs.
@Path("/v1/terms-and-conditions")
@Produces(MediaType.APPLICATION_JSON)
@RunOnVirtualThread
@Tag(name = "Governance", description = "Management of Terms and Conditions.")
public class TermsAndConditionsResource {

    private final TermsAndConditionsService service;
    private final SecurityIdentity identity;

    TermsAndConditionsResource(TermsAndConditionsService service, SecurityIdentity identity) {
        this.service = service;
        this.identity = identity;
    }

    @GET
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "List all Terms and Conditions versions (admin)")
    public List<TermsAndConditionsResp> list() {
        return service.findAll();
    }

    @GET
    @Path("current")
    @RolesAllowed({ Roles.ASSOCIATION_ADMIN, Roles.REQUESTOR })
    @Operation(summary = "Get the current active Terms and Conditions version")
    public TermsAndConditionsResp getCurrent(@QueryParam("lang") String lang) {
        return service.findCurrent(lang);
    }

    @POST
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @RunOnVirtualThread
    @Operation(summary = "Create a new Terms and Conditions version (admin)")
    public TermsAndConditionsResp create(
            @RestForm("version") String version,
            @RestForm("locale") String locale,
            @RestForm("file") FileUpload file) {
        return service.create(RequestorActor.of(identity), version, locale, file);
    }

    @PUT
    @Path("{id}")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "Update Terms and Conditions metadata (admin)")
    public TermsAndConditionsResp update(@PathParam("id") UUID id, @RestForm("version") String version) {
        return service.update(id, version);
    }

    @POST
    @Path("{id}/current")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "Mark a Terms and Conditions version as current (admin)")
    public void setCurrent(@PathParam("id") UUID id) {
        service.setCurrent(id);
    }

}
