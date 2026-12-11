package org.bdinetwork.asr.me.rest;

import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.common.SupportedLocale;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.me.internal.CallerAccounts;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.keycloak.representations.idm.UserRepresentation;

import static org.bdinetwork.asr.error.ViolationMessages.LOCALE_SUPPORTED;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/**
 * User-profile operations for the logged-in user. ADR-00027: asr-service is the
 * only component allowed to call Keycloak directly (BFF only relays).
 *
 * <p>The account it patches is the caller's own, in the realm they signed in to
 * ({@link CallerAccounts}, ADR-00033).
 */
@Path("/v1/me")
@RunOnVirtualThread
@Tag(name = "Me", description = "Current user operations.")
public class MeResource {

    private final SecurityIdentity identity;
    private final CallerAccounts accounts;

    MeResource(SecurityIdentity identity, CallerAccounts accounts) {
        this.identity = identity;
        this.accounts = accounts;
    }

    @PUT
    @Path("/locale")
    @Consumes(MediaType.TEXT_PLAIN)
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Update the current user's locale in Keycloak", description = "Updates the 'locale' attribute of the currently logged-in user's Keycloak account, in the realm they signed in to.")
    @APIResponse(responseCode = "204", description = "Locale updated successfully.")
    @APIResponse(responseCode = "400", description = "The body is not a locale the portals support; the account is left untouched.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role.")
    public void updateLocale(@NotNull(message = LOCALE_SUPPORTED) @SupportedLocale String locale) {
        // Keycloak's declarative user profile reads an update as the whole profile: a representation carrying only the
        // locale clears the name, and the next login then stops at "Account is not fully set up". So send it all back.
        var account = accounts.of(identity);
        UserRepresentation user = account.toRepresentation();
        user.singleAttribute("locale", locale);
        account.update(user);
    }
}
