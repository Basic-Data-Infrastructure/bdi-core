package org.bdinetwork.asr.common;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

/// What an [IdentityResolver] learned about an actor's display name: the name itself, or why there is none.
///
/// @apiNote [NameResolution#FormerUser] and [NameResolution#Unavailable] are kept apart because they mean different
///          things to a reader: the first is lasting (the account is gone), the second passes once the identity provider
///          answers again.
///
/// @param resolution how far the actor could be named
/// @param name       the actor's display name; present exactly when `resolution` is [NameResolution#Known]
public record ResolvedName(NameResolution resolution, @Nullable String name) {

    public ResolvedName {
        Objects.requireNonNull(resolution, "resolution");
        if ((resolution == NameResolution.Known) != (name != null)) {
            throw new IllegalArgumentException("a name is present exactly when it is Known, got " + resolution);
        }
    }

    public static ResolvedName known(String name) {
        return new ResolvedName(NameResolution.Known, Objects.requireNonNull(name, "name"));
    }

    public static ResolvedName formerUser() {
        return new ResolvedName(NameResolution.FormerUser, null);
    }

    public static ResolvedName unavailable() {
        return new ResolvedName(NameResolution.Unavailable, null);
    }
}
