package org.bdinetwork.asr.participant;

import jakarta.enterprise.context.RequestScoped;

import org.bdinetwork.asr.common.RequestorActor;

import io.quarkus.security.identity.SecurityIdentity;

/// Resolves the [Caller] of the current request: the requesting [org.bdinetwork.asr.common.Actor] plus the
/// organizations its `organization` claim names.
@RequestScoped
public class CallerResolver {

    private final SecurityIdentity identity;
    private final CallerOrganizationClaim claim;

    public CallerResolver(SecurityIdentity identity, CallerOrganizationClaim claim) {
        this.identity = identity;
        this.claim = claim;
    }

    public Caller resolve() {
        return Caller.parse(RequestorActor.of(identity), claim.read(identity));
    }
}
