package org.bdinetwork.asr.common;

import java.util.UUID;

/// The authenticated identity performing a lifecycle verb, as a Keycloak `sub`. Admins and requestors carry their own
/// sub, and scheduled sweeps carry a service-account sub. Intake is the one verb that takes no actor.
///
/// @apiNote A value object rather than a bare `UUID`, so a verb signature states whose identity it needs and the audit
///          and ownership intent is visible at the call site.
public record Actor(UUID sub) {

    public Actor {
        if (sub == null) {
            throw new IllegalArgumentException("Actor sub must not be null");
        }
    }
}
