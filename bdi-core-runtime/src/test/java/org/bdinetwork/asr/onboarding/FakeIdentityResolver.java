package org.bdinetwork.asr.onboarding;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.common.ResolvedName;

import io.quarkus.test.Mock;

/**
 * A test-only [IdentityResolver] that allows manual mapping of actor IDs to names. An actor with no name set is a
 * [NameResolution#FormerUser].
 */
@Mock
@ApplicationScoped
public class FakeIdentityResolver implements IdentityResolver {

    private final Map<UUID, String> names = new HashMap<>();
    private final Set<UUID> unavailable = new HashSet<>();
    private final Set<UUID> throwing = new HashSet<>();
    private final Map<UUID, Integer> resolveCounts = new HashMap<>();

    public void set(UUID sub, String name) {
        names.put(sub, name);
    }

    /// Answers for `sub` as if the identity provider failed to answer.
    public void setUnavailable(UUID sub) {
        unavailable.add(sub);
    }

    /// Makes [#resolve] throw for `sub`, as the real resolver does when its own fallback lookup fails.
    public void setThrowing(UUID sub) {
        throwing.add(sub);
    }

    /// How often [#resolve] was asked about `sub` since the last [#clear].
    public int resolveCount(UUID sub) {
        return resolveCounts.getOrDefault(sub, 0);
    }

    public void clear() {
        names.clear();
        unavailable.clear();
        throwing.clear();
        resolveCounts.clear();
    }

    @Override
    public ResolvedName resolve(UUID sub) {
        resolveCounts.merge(sub, 1, Integer::sum);
        if (throwing.contains(sub)) {
            throw new IllegalStateException("fake resolver failure for " + sub);
        }
        if (unavailable.contains(sub)) {
            return ResolvedName.unavailable();
        }
        var name = names.get(sub);
        return name == null ? ResolvedName.formerUser() : ResolvedName.known(name);
    }
}
