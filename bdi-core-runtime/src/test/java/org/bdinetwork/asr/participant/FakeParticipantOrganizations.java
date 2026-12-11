package org.bdinetwork.asr.participant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.IdentifierUri;

import io.quarkus.test.Mock;

/// In-memory [ParticipantOrganizations] for tests without a live Keycloak.
///
/// The `@Mock` makes it the auto-selected CDI alternative for every `@QuarkusTest`, standing in for the live Keycloak
/// adapter. A profile that needs REAL admission drops this bean with `quarkus.arc.exclude-types` — see
/// `EHerkenningBrowserE2EProfile`, which does exactly that so all ten browser-e2e classes mint real Keycloak
/// organizations. That is the same lever `SelfServiceIntakeEmailOtpBrowserE2EProfile` already used for
/// [FakeApplicantAccountProvisioner]; a second, bespoke mechanism was collapsed onto it.
///
/// Why it matters that this fake CAN be switched off: a `@Mock` applies to every `@QuarkusTest` in the module, including
/// the browser e2e whose whole purpose is to prove real admission. While it could not be, it silently faked
/// `ParticipantAdmissionImpl.grantOrganization` — admission recorded a `UUID.randomUUID()` as
/// `Participant.keycloakOrganizationId`, no Keycloak organization backed it, and the applicant's real login matched
/// nothing in `OwnParticipantGuard`, surfacing only as a Playwright timeout on a not-found page. A fake that
/// cannot be switched off is indistinguishable from a broken system.
///
/// It records what admission did — the creations with their name and alias, the unmanaged members, and the compensating
/// deletes — and can be made to fail on demand. The forcing sentinel is the organization *name*, which a test controls
/// directly through the request's legal name:
///
/// - [#CREATE_FAILS_NAME] makes [#createOrganization] throw, so the failure-before-anything path can be driven;
/// - [#MEMBER_ADD_FAILS_NAME] lets the create succeed and fails the member add, which is how a failure *after* the
///   organization exists — and therefore the compensating delete — is reached;
/// - [#DELETE_FAILS_NAME] fails both the member add and the compensating delete, proving a failing compensation is
///   swallowed rather than masking the original failure.
///
/// @implNote The switch is a property of our own, not `quarkus.keycloak.admin-client.enabled`: that one defaults to
///           `true` from the extension, so it is `true` even under the plain `%test` profile and discriminates nothing.
///           Conditioning on it vetoed this bean everywhere and broke augmentation for the tests that inject it.
@Mock
@ApplicationScoped
public class FakeParticipantOrganizations implements ParticipantOrganizations {

    /// Legal name whose organization creation always fails.
    public static final String CREATE_FAILS_NAME = "Organization Create Fails B.V.";

    /// Legal name whose organization is created but whose member add always fails.
    public static final String MEMBER_ADD_FAILS_NAME = "Organization Member Add Fails B.V.";

    /// Legal name whose member add fails and whose compensating delete fails too.
    public static final String DELETE_FAILS_NAME = "Organization Delete Fails B.V.";

    /// One organization the fake was asked to create.
    public record CreatedOrganization(
            UUID id,
            String name,
            String organizationAlias,
            String description,
            List<IdentifierUri> identifiers) {
    }

    private final List<CreatedOrganization> created = new ArrayList<>();
    private final List<UUID> deleted = new ArrayList<>();
    private final Map<UUID, List<UUID>> unmanagedMembers = new LinkedHashMap<>();
    private final Map<UUID, List<String>> legalIdentifiers = new LinkedHashMap<>();

    @Override
    public synchronized UUID createOrganization(
            String name,
            String organizationAlias,
            String description,
            List<IdentifierUri> identifiers) {
        if (name.startsWith(CREATE_FAILS_NAME)) {
            throw new IllegalStateException("Simulated Keycloak organization creation failure for " + name);
        }
        var organization = new CreatedOrganization(UUID.randomUUID(), name, organizationAlias, description,
                List.copyOf(identifiers));
        created.add(organization);
        legalIdentifiers.put(organization.id(), identifiers.stream().map(IdentifierUri::toString).toList());
        return organization.id();
    }

    @Override
    public synchronized void addUnmanagedMember(UUID organizationId, UUID memberUserId) {
        if (failsAfterCreate(organizationId)) {
            throw new IllegalStateException("Simulated Keycloak organization member add failure for " + organizationId);
        }
        unmanagedMembers.computeIfAbsent(organizationId, ignored -> new ArrayList<>()).add(memberUserId);
    }

    @Override
    public synchronized void deleteOrganization(UUID organizationId) {
        deleted.add(organizationId);
        if (nameOf(organizationId).filter(name -> name.startsWith(DELETE_FAILS_NAME)).isPresent()) {
            throw new IllegalStateException("Simulated Keycloak organization delete failure for " + organizationId);
        }
        unmanagedMembers.remove(organizationId);
    }

    @Override
    public synchronized boolean rewriteLegalIdentifierPrefix(UUID organizationId, String fromPrefix, String toPrefix) {
        var current = legalIdentifiers.getOrDefault(organizationId, List.of());
        if (current.stream().noneMatch(value -> value.startsWith(fromPrefix))) {
            return false;
        }
        var rewritten = current.stream()
                .map(value -> value.startsWith(fromPrefix) ? toPrefix + value.substring(fromPrefix.length()) : value)
                .distinct()
                .toList();
        legalIdentifiers.put(organizationId, rewritten);
        return !rewritten.equals(current);
    }

    /// Gives `organizationId` this `legal_identifiers` attribute, as an organization minted before a scheme change
    /// would still carry it.
    public synchronized void putLegalIdentifiers(UUID organizationId, List<String> values) {
        legalIdentifiers.put(organizationId, List.copyOf(values));
    }

    /// The organization's `legal_identifiers` attribute as the fake holds it; empty for an unknown organization.
    public synchronized List<String> legalIdentifiersOf(UUID organizationId) {
        return legalIdentifiers.getOrDefault(organizationId, List.of());
    }

    /// The organizations the fake was asked to create, in call order. A deleted organization stays on this log: it is
    /// the record of what admission did, which a compensation test still has to read after the delete.
    public synchronized List<CreatedOrganization> created() {
        return List.copyOf(created);
    }

    /// The organization ids [#deleteOrganization] was called with, in call order — admission's compensation trail.
    public synchronized List<UUID> deleted() {
        return List.copyOf(deleted);
    }

    /// The accounts added to `organizationId` as unmanaged members, in call order.
    public synchronized List<UUID> unmanagedMembersOf(UUID organizationId) {
        return List.copyOf(unmanagedMembers.getOrDefault(organizationId, List.of()));
    }

    /// Forgets every recorded creation, member and delete, so one test's trail cannot be read by the next.
    public synchronized void reset() {
        created.clear();
        deleted.clear();
        unmanagedMembers.clear();
        legalIdentifiers.clear();
    }

    private boolean failsAfterCreate(UUID organizationId) {
        return nameOf(organizationId)
                .filter(name -> name.startsWith(MEMBER_ADD_FAILS_NAME) || name.startsWith(DELETE_FAILS_NAME))
                .isPresent();
    }

    private Optional<String> nameOf(UUID organizationId) {
        return created.stream().filter(organization -> organization.id().equals(organizationId))
                .map(CreatedOrganization::name).findFirst();
    }
}
