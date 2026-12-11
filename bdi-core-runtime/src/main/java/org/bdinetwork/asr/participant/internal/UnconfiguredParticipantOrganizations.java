package org.bdinetwork.asr.participant.internal;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.participant.ParticipantOrganizations;

import io.quarkus.arc.DefaultBean;

/// A fallback [ParticipantOrganizations] that lets the application boot without a live Keycloak adapter. As a
/// [DefaultBean] it yields to any other implementation, including the Keycloak Admin API adapter and the test fake.
///
/// @implNote Every call fails fast instead of pretending, mirroring the unconfigured applicant account provisioner. A
///           fabricated organization id would be recorded on a Participant that no organization backs, and nothing
///           downstream could tell the difference, so admission errors loudly until the live adapter is wired in.
@DefaultBean
@ApplicationScoped
public class UnconfiguredParticipantOrganizations implements ParticipantOrganizations {

    private static final String NOT_CONFIGURED = "Participant organizations are not configured: no Keycloak "
            + "ParticipantOrganizations adapter is wired in";

    @Override
    public UUID createOrganization(
            String name,
            String organizationAlias,
            String description,
            List<IdentifierUri> identifiers) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }

    @Override
    public void addUnmanagedMember(UUID organizationId, UUID memberUserId) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }

    @Override
    public void deleteOrganization(UUID organizationId) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }

    @Override
    public boolean rewriteLegalIdentifierPrefix(UUID organizationId, String fromPrefix, String toPrefix) {
        throw new IllegalStateException(NOT_CONFIGURED);
    }
}
