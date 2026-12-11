package org.bdinetwork.asr.participant;

import org.jspecify.annotations.Nullable;

import io.quarkus.security.identity.SecurityIdentity;

/// A `QuarkusMock`-installable test double: hands back whatever raw claim value the test constructed it with, in place
/// of a real bearer token's claim. Extends the production bean so `QuarkusMock.installMockForType` can replace it
/// (Quarkus requires the mock to be assignable to the resolved bean's own class, not merely its interface).
public class FakeCallerOrganizationClaim extends TokenCallerOrganizationClaim {

    private final @Nullable Object rawClaim;

    public FakeCallerOrganizationClaim(@Nullable Object rawClaim) {
        this.rawClaim = rawClaim;
    }

    @Override
    public @Nullable Object read(SecurityIdentity identity) {
        return rawClaim;
    }
}
