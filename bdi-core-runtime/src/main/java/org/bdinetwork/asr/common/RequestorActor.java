package org.bdinetwork.asr.common;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.jboss.logging.Logger;

import io.quarkus.security.identity.SecurityIdentity;

/// Derives the acting [Actor] from a Quarkus [SecurityIdentity], whose principal name carries the Keycloak `sub`.
///
/// @apiNote The requestor-facing REST resource and the country onboarding providers both derive the actor through this
///          class, so every recorded actor follows the same rule.
/// @implNote A principal name that is a UUID becomes the actor sub directly. Any other name is hashed into a stable UUID
///           and the synthesis is logged, which keeps the recorded actor deterministic for identities that hold a
///           non-UUID sub, such as test identities.
public final class RequestorActor {

    private static final Logger log = Logger.getLogger(RequestorActor.class);

    private RequestorActor() {
    }

    /// Returns the acting [Actor] for a security identity.
    ///
    /// @return the actor, its sub the principal's own UUID or a UUID synthesised from the principal name
    public static Actor of(SecurityIdentity identity) {
        var name = identity.getPrincipal().getName();
        try {
            return new Actor(UUID.fromString(name));
        } catch (IllegalArgumentException notAUuid) {
            var synthetic = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
            log.debugf("Non-UUID principal '%s' synthesised to actor sub %s; real KC-account "
                    + "provisioning is deferred (ADR-00012 Dependencies / ADR-00003)", name, synthetic);
            return new Actor(synthetic);
        }
    }
}
