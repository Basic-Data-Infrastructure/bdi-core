package org.bdinetwork.asr.participant.internal;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import org.bdinetwork.asr.participant.ParticipantOrganizations;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;

import io.quarkus.arc.properties.IfBuildProperty;
import io.quarkus.runtime.StartupEvent;

/// Retires the BDI-private LEI scheme from the `legal_identifiers` attribute of each Participant's Keycloak
/// organization, the identity-provider half of Liquibase changeset `024-lei-scheme-iso6523-0199`.
///
/// Admission copies a Participant's identifiers into that attribute once, and Keycloak's organization mapper puts it in
/// every token's `organization` claim. The changeset moves the register's LEIs to `urn:iso6523:0199`, but cannot reach
/// Keycloak, so an organization minted before it would keep naming the LEI under `urn:bdi:legal-id:lei` while the
/// `legal_identifiers` claim, read from the register, names it under the new scheme.
///
/// @implNote Works through the list the changeset leaves in `lei_scheme_keycloak_pending`, which names every
///           Participant's organization that ever linked an old-form LEI, a since-retired one included. Each
///           organization rewritten (or found already right, or gone) is taken off the list, so once it is empty no
///           start reaches Keycloak for it again. It runs off the startup thread, so a slow or absent Keycloak never
///           delays or fails a boot; an organization it cannot reach stays listed and is retried on the next start, with
///           one warning per start for all of them. Once the list is empty in every environment, it can be removed.
///           Present only in a build with the Keycloak admin client, on the same build property as the live adapter:
///           without it there is no organization to rewrite, only a placeholder whose every call fails.
@ApplicationScoped
@IfBuildProperty(name = "quarkus.keycloak.admin-client.enabled", stringValue = "true")
public class LeiSchemeOrganizationSync {

    static final String OLD_PREFIX = "urn:bdi:legal-id:lei:";
    static final String NEW_PREFIX = "urn:iso6523:0199:";

    private static final Logger LOG = Logger.getLogger(LeiSchemeOrganizationSync.class);

    private final ParticipantRepository participants;
    private final ParticipantOrganizations organizations;
    private final boolean enabled;

    LeiSchemeOrganizationSync(
            ParticipantRepository participants,
            ParticipantOrganizations organizations,
            @ConfigProperty(name = "asr.participant.lei-scheme-organization-sync.enabled", defaultValue = "true") boolean enabled) {
        this.participants = participants;
        this.organizations = organizations;
        this.enabled = enabled;
    }

    /// The executor is injected here rather than held: only the start hands work off the startup thread.
    void onStart(@Observes StartupEvent event, ManagedExecutor executor) {
        if (enabled) {
            executor.runAsync(this::syncAll);
        }
    }

    /// Rewrites every listed organization it can reach, and takes each one it has dealt with off the list. Stops at the
    /// first sign that the provider is unreachable, rather than waiting out a timeout per organization; the rest stay
    /// listed for the next start. A refusal of one organization stays listed too, and is warned about each start until
    /// someone looks at it: unlike a gone organization, it is a real disagreement with Keycloak.
    ///
    /// @return how many organizations changed
    public int syncAll() {
        try {
            var changed = 0;
            var failed = 0;
            RuntimeException firstFailure = null;
            for (var organizationId : participants.leiSchemeKeycloakPending()) {
                try {
                    if (organizations.rewriteLegalIdentifierPrefix(organizationId, OLD_PREFIX, NEW_PREFIX)) {
                        changed++;
                    }
                    participants.leiSchemeKeycloakDone(organizationId);
                } catch (RuntimeException failure) {
                    failed++;
                    if (firstFailure == null) {
                        firstFailure = failure;
                    }
                    if (failure instanceof ParticipantOrganizations.Unreachable) {
                        break;
                    }
                }
            }
            if (changed > 0) {
                LOG.infof("Moved the LEI to %s on %d Keycloak organization(s)", NEW_PREFIX, changed);
            }
            if (firstFailure != null) {
                LOG.warnf(firstFailure, "Could not move the LEI to %s on %d Keycloak organization(s); they and any not"
                        + " yet tried stay listed and are retried on the next start. First failure follows",
                        NEW_PREFIX, failed);
            }
            return changed;
        } catch (RuntimeException failure) {
            LOG.warn("Could not read the Keycloak organizations still naming the old LEI scheme; retried on the next"
                    + " start", failure);
            return 0;
        }
    }
}
