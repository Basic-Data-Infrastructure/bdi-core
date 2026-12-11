package org.bdinetwork.asr.config;

/// Security role names as they appear in Keycloak realm-role claims and `@RolesAllowed` annotations. One authoritative
/// spelling per role.
public final class Roles {

    /// Association Administrator: back-office staff reviewing onboarding requests and administering participants.
    public static final String ASSOCIATION_ADMIN = "association-admin";

    /// Authenticated requestor: a prospective participant acting on their own onboarding request.
    ///
    /// @apiNote This role grants the verb, not the row. The ownership guard that limits a requestor to their own request
    ///          lives in the transition shell.
    public static final String REQUESTOR = "requestor";

    /// Held only by the `external-claims-mapper` Keycloak client's own service account (COMP-470): a *client* role, not
    /// a realm role, so it resolves only because `quarkus.oidc.roles.role-claim-path` explicitly adds
    /// `resource_access/external-claims-mapper/roles` alongside the realm-role default. Gates
    /// [org.bdinetwork.asr.participant.rest.ParticipantInfoResource] so that internal callback is reachable only from
    /// Keycloak's own protocol mapper, never from an ordinary authenticated caller.
    public static final String READ_CLAIMS = "read-claims";

    private Roles() {
    }
}
