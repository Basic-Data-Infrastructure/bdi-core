package org.bdinetwork.asr.document.rest;

import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.common.ContentDispositions;
import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentService;
import org.bdinetwork.asr.error.OwnershipDeniedException;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/// The REST endpoint for generic document access.
@Path("/v1/documents")
@RunOnVirtualThread
@Tag(name = "Documents", description = "Generic document access.")
public class DocumentResource {

    private final DocumentService documentService;
    private final SecurityIdentity identity;

    @Inject
    public DocumentResource(DocumentService documentService, SecurityIdentity identity) {
        this.documentService = documentService;
        this.identity = identity;
    }

    /// Downloads one document by id.
    ///
    /// @implNote [DocumentService] enforces authorization from the document type and ownership, so this method applies
    ///           no access check of its own.
    @GET
    @Path("{id}")
    @RolesAllowed({ Roles.ASSOCIATION_ADMIN, Roles.REQUESTOR })
    @Operation(summary = "Download document", description = """
            Downloads the document with the given ID.
            Authorization depends on the document type: TermsAndConditions are public for all authenticated users,
            while others require ownership or admin privileges.
            """)
    @APIResponse(responseCode = "200", description = "Document downloaded successfully.", content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM))
    @APIResponse(responseCode = "403", description = "Access denied.")
    @APIResponse(responseCode = "404", description = "No document with that ID.")
    @Produces({ "application/pdf", "application/json", "application/octet-stream" })
    public Response download(@PathParam("id") UUID id) {
        var context = callerContext();
        var retrieved = documentService.read(context, id);

        try (var content = retrieved.content()) {
            return Response.ok(content.readAllBytes()).type(retrieved.document().contentType())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDispositions.inline(retrieved.document().fileName()))
                    .build();
        } catch (java.io.IOException e) {
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).build();
        }
    }

    private CallerContext callerContext() {
        var principal = identity.getPrincipal();
        if (principal == null) {
            throw new OwnershipDeniedException("No authenticated principal");
        }
        return new CallerContext(RequestorActor.of(identity).sub(), identity.getRoles());
    }
}
