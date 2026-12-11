package org.bdinetwork.asr.common;

/// How far an [IdentityResolver] could name an actor.
public enum NameResolution {

    /// The identity provider, or an onboarding request, gave the actor's display name.
    Known,

    /// No identity provider knows the actor, and no onboarding request names them: their account was removed.
    FormerUser,

    /// The identity provider failed to answer, so whether the actor still exists is unknown for now.
    Unavailable
}
