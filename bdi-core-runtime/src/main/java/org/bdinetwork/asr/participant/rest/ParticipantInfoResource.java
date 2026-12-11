package org.bdinetwork.asr.participant.rest;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.participant.dto.ParticipantInfoResp;
import org.bdinetwork.asr.participant.internal.ParticipantInfoService;
import org.bdinetwork.asr.system.SystemClientId;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

import io.smallrye.common.annotation.RunOnVirtualThread;

@Path("/v1/participantinfo")
@RunOnVirtualThread
@Tag(name = "Participant Info", description = "Participant profile info.")
public class ParticipantInfoResource {

    private static final String LEGAL_IDENTIFIERS = "legal_identifiers";
    private static final Logger log = Logger.getLogger(ParticipantInfoResource.class);

    private final String accountIdHeader;
    private final String scopesHeader;
    private final String clientIdHeader;
    private final HttpHeaders headers;
    private final ParticipantInfoService participantService;

    public ParticipantInfoResource(
            @ConfigProperty(name = "userinfo.headers.account-id.name", defaultValue = "X-Account-Id") String accountIdHeader,
            @ConfigProperty(name = "userinfo.headers.scopes.name", defaultValue = "X-Scopes") String scopesHeader,
            @ConfigProperty(name = "userinfo.headers.client-id.name", defaultValue = "X-Client-Id") String clientIdHeader,
            @Context HttpHeaders headers,
            ParticipantInfoService participantService) {
        this.accountIdHeader = accountIdHeader;
        this.scopesHeader = scopesHeader;
        this.clientIdHeader = clientIdHeader;
        this.headers = headers;
        this.participantService = participantService;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.READ_CLAIMS)
    @Operation(hidden = true, summary = "Resolve legal-identifier claim", description = """
            Internal callback for Keycloak's `external-claims-mapper` protocol mapper (COMP-470); not part of the
            public API contract. Both the `X-Account-Id` and `X-Client-Id` headers are required; `X-Client-Id` takes
            precedence when resolving the caller to their verified legal-identifier URIs, returned under the
            `legal_identifiers` claim only when the caller was granted that scope.
            """)
    @APIResponse(responseCode = "200", description = "The legal_identifiers claim (verified identifier URIs), present only when the caller has the legal_identifiers scope; an empty object otherwise.")
    @APIResponse(responseCode = "400", description = "The X-Account-Id or X-Client-Id header was missing, blank, or malformed.")
    public ParticipantInfoResp getParticipantInfo() {
        var accountId = getValidHeaderValue(accountIdHeader);
        var clientId = getValidHeaderValue(clientIdHeader, SystemClientId.PREFIX);
        var scopes = asSet(headers.getHeaderString(scopesHeader));
        var scopeHasLegalIdentifiers = scopes.contains(LEGAL_IDENTIFIERS);
        log.debugf("external-claims-mapper called back for client %s (account %s) with scopes %s%s", clientId,
                accountId,
                scopes, scopeHasLegalIdentifiers ? "" : " (Missing legal_identifiers)");

        if (!scopeHasLegalIdentifiers) {
            return ParticipantInfoResp.EMPTY;
        }

        var identifierUris = participantService.resolveVerifiedIdentifierUris(accountId, clientId);
        log.debugf("Resolved %d verified legal identifier(s) for client %s: %s", identifierUris.size(), clientId,
                identifierUris);
        return new ParticipantInfoResp(identifierUris);
    }

    /// Validates a present `headerName` header value is a well-formed UUID with `prefix` followed by a well-formed
    /// UUID, rejecting a blank or otherwise malformed value as a 400 (via [BadRequestException]) rather than letting it
    /// surface as an opaque 500 further down the call chain, or reach
    /// [ParticipantInfoService#resolveVerifiedIdentifierUris] as an empty string. Header absence is handled by the
    /// caller before this is invoked.
    private String getValidHeaderValue(String headerName, @Nullable String prefix) {
        var headerValue = headers.getHeaderString(headerName);

        if (headerValue == null) {
            throw new BadRequestException("Missing %s header".formatted(headerName));
        }
        if (isBlank(headerValue)) {
            throw new BadRequestException("Malformed %s header: must not be blank".formatted(headerName));
        }
        if (isNotBlank(prefix) && !headerValue.startsWith(prefix)) {
            throw new BadRequestException(
                    "Malformed %s header: missing '%s' prefix".formatted(headerName, prefix));
        }
        try {
            UUID.fromString(isBlank(prefix) ? headerValue : headerValue.substring(prefix.length()));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(
                    isBlank(prefix)
                            ? "Malformed %s header: not a UUID".formatted(headerName)
                            : "Malformed %s header: not a UUID after '%s' prefix".formatted(headerName, prefix));
        }
        return headerValue;
    }

    private String getValidHeaderValue(String headerName) {
        return getValidHeaderValue(headerName, null);
    }

    private Set<String> asSet(@Nullable String scopes) {
        return isBlank(scopes)
                ? Collections.emptySet()
                : Arrays.stream(scopes.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                        .collect(Collectors.toSet());
    }
}
