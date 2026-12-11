package org.bdinetwork.asr.participant.internal.keycloak;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.common.Failures;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.ParticipantOrganizations;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.OrganizationsResource;
import org.keycloak.representations.idm.OrganizationRepresentation;

import io.quarkus.arc.properties.IfBuildProperty;

/// A [ParticipantOrganizations] backed by the Quarkus Keycloak admin-client, minting an admitted participant's own
/// organization. Keycloak and JAX-RS admin types appear here; the rest of the codebase depends on the port.
///
/// @implNote Active when `quarkus.keycloak.admin-client.enabled=true`, which the `%dev` and integration-test profiles
///           set against the dev-services Keycloak. A build without that property gets the fail-fast unconfigured
///           implementation instead. Every Organizations Admin API endpoint requires the realm-management `manage-realm`
///           right, which the realm exports grant the service account (TDR-CORE-0107).
@ApplicationScoped
@IfBuildProperty(name = "quarkus.keycloak.admin-client.enabled", stringValue = "true")
public class KeycloakParticipantOrganizations implements ParticipantOrganizations {

    private static final String LEGAL_IDENTIFIERS = "legal_identifiers";

    private final Keycloak keycloak;
    private final String realm;

    KeycloakParticipantOrganizations(
            Keycloak keycloak,
            @ConfigProperty(name = "asr.onboarding.keycloak.realm", defaultValue = "asr-participant") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    @Override
    public UUID createOrganization(
            String name,
            String organizationAlias,
            String description,
            List<IdentifierUri> identifiers) {
        try (Response response = organizations()
                .create(bareOrganization(name, organizationAlias, description, identifiers))) {
            if (response.getStatus() != Response.Status.CREATED.getStatusCode()) {
                throw new IllegalStateException("Keycloak rejected organization creation for '" + name + "' (alias "
                        + organizationAlias + "): HTTP " + response.getStatus());
            }
            return UUID.fromString(createdIdOf(response));
        }
    }

    /// Builds the representation posted to Keycloak: name, alias, description, enabled, and identifiers
    /// (TDR-CORE-0039).
    ///
    /// @apiNote No e-mail domain, because a domain silently claims every account whose address matches it, and no
    ///          groups, because organization groups carry no role assignment in Keycloak 26 (ADR-00003 §108).
    static OrganizationRepresentation bareOrganization(
            String name,
            String organizationAlias,
            String description,
            List<IdentifierUri> identifiers) {
        var organization = new OrganizationRepresentation();
        organization.setName(name);
        organization.setAlias(organizationAlias);
        organization.setDescription(description);
        organization.setEnabled(true);

        // Multi-valued attribute, carried in the token's organization claim (TDR-CORE-0039). The legal_identifiers claim
        // itself comes from the register through the external-claims-mapper, not from this snapshot.
        var idStrings = identifiers.stream().map(IdentifierUri::toString).toList();
        organization.setAttributes(new HashMap<>(Map.of(LEGAL_IDENTIFIERS, idStrings)));

        return organization;
    }

    /// @implNote Keycloak's organization update replaces the whole representation and offers no version check, so an
    ///           edit to the same organization landing between this read and write is overwritten. Accepted: it runs
    ///           once per organization, off the startup thread, and nothing else in the service edits organizations
    ///           after admission.
    @Override
    public boolean rewriteLegalIdentifierPrefix(UUID organizationId, String fromPrefix, String toPrefix) {
        try {
            var resource = organizations().get(organizationId.toString());
            OrganizationRepresentation organization;
            try {
                organization = resource.toRepresentation();
            } catch (NotFoundException gone) {
                return false;
            }
            var attributes = organization.getAttributes() == null ? new HashMap<String, List<String>>()
                    : new HashMap<>(organization.getAttributes());
            var current = attributes.getOrDefault(LEGAL_IDENTIFIERS, List.of());
            var rewritten = rewritePrefix(current, fromPrefix, toPrefix);
            if (rewritten.equals(current)) {
                return false;
            }
            attributes.put(LEGAL_IDENTIFIERS, rewritten);
            organization.setAttributes(attributes);
            try (Response response = resource.update(organization)) {
                if (response.getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                    // Deleted between the read and this write: as gone as one never found, nothing to change.
                    return false;
                }
                if (response.getStatusInfo().getFamily() != Response.Status.Family.SUCCESSFUL) {
                    throw new IllegalStateException("Keycloak refused to update organization " + organizationId
                            + ": HTTP " + response.getStatus());
                }
            }
            return true;
        } catch (ProcessingException transportFailure) {
            throw new Unreachable("Keycloak could not be reached for organization " + organizationId + ": "
                    + Failures.reasonOf(transportFailure), transportFailure);
        }
    }

    /// `values` with `fromPrefix` replaced by `toPrefix` at the start of each value that has it, in the same order, and
    /// without repeats: an attribute already holding both forms of one identifier ends with it once. An attribute with
    /// no value under `fromPrefix` is returned as it is, repeats and all, since there is nothing to rewrite.
    static List<String> rewritePrefix(List<String> values, String fromPrefix, String toPrefix) {
        if (values.stream().noneMatch(value -> value.startsWith(fromPrefix))) {
            return values;
        }
        return values.stream()
                .map(value -> value.startsWith(fromPrefix) ? toPrefix + value.substring(fromPrefix.length()) : value)
                .distinct()
                .toList();
    }

    /// Adds the account as an unmanaged member: posting an existing user id is exactly what Keycloak records as
    /// `UNMANAGED`, the membership of an account that exists in its own right.
    @Override
    public void addUnmanagedMember(UUID organizationId, UUID memberUserId) {
        try (Response response = organizations().get(organizationId.toString()).members()
                .addMember(memberUserId.toString())) {
            if (response.getStatusInfo().getFamily() != Response.Status.Family.SUCCESSFUL) {
                throw new IllegalStateException("Keycloak rejected organization membership of user " + memberUserId
                        + " in organization " + organizationId + ": HTTP " + response.getStatus());
            }
        }
    }

    @Override
    public void deleteOrganization(UUID organizationId) {
        try (Response response = organizations().get(organizationId.toString()).delete()) {
            if (response.getStatusInfo().getFamily() != Response.Status.Family.SUCCESSFUL) {
                throw new IllegalStateException(
                        "Keycloak refused to delete organization " + organizationId + ": HTTP " + response.getStatus());
            }
        } catch (RuntimeException transportFailure) {
            throw new IllegalStateException("Keycloak could not delete organization " + organizationId + ": "
                    + Failures.reasonOf(transportFailure), transportFailure);
        }
    }

    /// Returns the created organization's id, parsed from the `Location` header (`.../organizations/{id}`).
    private static String createdIdOf(Response response) {
        var location = response.getLocation();
        if (location == null) {
            throw new IllegalStateException("Keycloak organization create returned no Location header");
        }
        var path = location.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private OrganizationsResource organizations() {
        return keycloak.realm(realm).organizations();
    }
}
