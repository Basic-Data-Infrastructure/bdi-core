package org.bdinetwork.asr.onboarding.internal.keycloak;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response.Status;

import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.common.ResolvedName;
import org.bdinetwork.asr.config.AdminRealmUsers;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.UserRepresentation;

/**
 * An [IdentityResolver] backed by Keycloak's admin client and falling back to onboarding requests.
 *
 * An actor is either a Participant Realm user (applicants, participant representatives) or an Admin Realm user
 * (association staff, ADR-00033); ids are unique across both, so a sub the Participant Realm does not know is looked up
 * in the Admin Realm. When neither realm knows the id, the resolver names the applicant of the onboarding request that
 * id applied with, by its applicant name or email; failing that, the actor is a [NameResolution#FormerUser]. When
 * Keycloak fails to answer, the actor is [NameResolution#Unavailable] unless that request names them.
 *
 * @apiNote An answer Keycloak gave is cached for `asr.identity-resolver.cache-ttl`, so a renamed or removed account
 *          shows within that time. An answer given while Keycloak failed is cached for the shorter
 *          `asr.identity-resolver.negative-cache-ttl`. During an outage, each actor costs one Keycloak timeout per such
 *          window. A living user is named again within that window after Keycloak recovers. The cache holds one entry
 *          per actor ever resolved, a few hundred admins and applicants, so it is unbounded.
 */
@ApplicationScoped
public class KeycloakIdentityResolver implements IdentityResolver {

    private static final Logger log = Logger.getLogger(KeycloakIdentityResolver.class);
    private static final UUID SYSTEM_ACTOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final Keycloak keycloak;
    private final String realm;
    private final AdminRealmUsers adminRealm;
    private final OnboardingRequestRepository requests;
    private final Duration cacheTtl;
    private final Duration negativeCacheTtl;
    private final Clock clock;
    private final Map<UUID, CachedName> cache = new ConcurrentHashMap<>();

    @Inject
    public KeycloakIdentityResolver(
            Keycloak keycloak,
            @ConfigProperty(name = "asr.onboarding.keycloak.realm", defaultValue = "asr-participant") String realm,
            AdminRealmUsers adminRealm,
            OnboardingRequestRepository requests,
            @ConfigProperty(name = "asr.identity-resolver.cache-ttl", defaultValue = "PT10M") Duration cacheTtl,
            @ConfigProperty(name = "asr.identity-resolver.negative-cache-ttl", defaultValue = "PT30S") Duration negativeCacheTtl) {
        this(keycloak, realm, adminRealm, requests, cacheTtl, negativeCacheTtl, Clock.systemUTC());
    }

    public KeycloakIdentityResolver(
            Keycloak keycloak,
            String realm,
            AdminRealmUsers adminRealm,
            OnboardingRequestRepository requests,
            Duration cacheTtl,
            Duration negativeCacheTtl,
            Clock clock) {
        this.keycloak = keycloak;
        this.realm = realm;
        this.adminRealm = adminRealm;
        this.requests = requests;
        this.cacheTtl = cacheTtl;
        this.negativeCacheTtl = negativeCacheTtl;
        this.clock = clock;
    }

    @Override
    public ResolvedName resolve(UUID sub) {
        if (SYSTEM_ACTOR_ID.equals(sub)) {
            return ResolvedName.known("System");
        }
        var now = clock.instant();
        var cached = cache.get(sub);
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.name();
        }
        var lookup = lookUp(sub);
        cache.put(sub,
                new CachedName(lookup.name(), now.plus(lookup.keycloakAnswered() ? cacheTtl : negativeCacheTtl)));
        return lookup.name();
    }

    private Lookup lookUp(UUID sub) {
        Optional<UserRepresentation> user;
        try {
            user = findUser(sub.toString());
        } catch (RuntimeException e) {
            log.warnf(
                    "Keycloak failed to resolve actor %s: %s; showing the applicant name or \"name unavailable\" instead, retried after the negative cache window",
                    sub, e.getMessage());
            return new Lookup(applicantName(sub).map(ResolvedName::known)
                    .orElseGet(ResolvedName::unavailable), false);
        }
        var name = user.flatMap(KeycloakIdentityResolver::displayName).or(() -> applicantName(sub));
        return new Lookup(name.map(ResolvedName::known).orElseGet(ResolvedName::formerUser),
                true);
    }

    /// The user's full name, else the one name part they have, else their email, else their username.
    private static Optional<String> displayName(UserRepresentation user) {
        String firstName = user.getFirstName();
        String lastName = user.getLastName();
        if (present(firstName)) {
            return Optional.of(present(lastName) ? firstName + " " + lastName : firstName);
        }
        if (present(lastName)) {
            return Optional.of(lastName);
        }
        if (present(user.getEmail())) {
            return Optional.of(user.getEmail());
        }
        return Optional.ofNullable(user.getUsername()).filter(KeycloakIdentityResolver::present);
    }

    /// The applicant name, else email, of the onboarding request `sub` applied with.
    private Optional<String> applicantName(UUID sub) {
        return requests.find("applicantUserId = ?1 and deleted = false", sub).firstResultOptional()
                .flatMap(req -> Optional.ofNullable(req.applicantName).filter(KeycloakIdentityResolver::present)
                        .or(() -> Optional.ofNullable(req.applicantEmail).filter(KeycloakIdentityResolver::present)));
    }

    private static boolean present(@Nullable String value) {
        return value != null && !value.isBlank();
    }

    /// The user `sub` names in the Participant Realm, else in the Admin Realm, or empty when neither knows them.
    private Optional<UserRepresentation> findUser(String sub) {
        return findIn(keycloak.realm(realm).users(), sub).or(() -> findIn(adminRealm.users(), sub));
    }

    /// @implNote The admin client reports an unknown user as a bare [WebApplicationException] carrying 404, not as a
    ///           `NotFoundException`, so the status is what tells "not in this realm" apart from a real failure.
    private static Optional<UserRepresentation> findIn(UsersResource users, String sub) {
        try {
            return Optional.of(users.get(sub).toRepresentation());
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() != Status.NOT_FOUND.getStatusCode()) {
                throw e;
            }
            return Optional.empty();
        }
    }

    /// What one lookup found, and whether Keycloak answered it — which decides how long the answer is cached.
    private record Lookup(ResolvedName name, boolean keycloakAnswered) {
    }

    private record CachedName(ResolvedName name, Instant expiresAt) {
    }
}
