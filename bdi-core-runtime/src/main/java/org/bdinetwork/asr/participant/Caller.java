package org.bdinetwork.asr.participant;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.json.JsonArray;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import org.bdinetwork.asr.common.Actor;
import org.jspecify.annotations.Nullable;

/// The identity behind a participant-scoped request: the authenticated [Actor] plus the Keycloak organizations the
/// `organization` claim names them a member of.
///
/// @apiNote Composes `Actor` rather than widening it: `Actor` answers "whose identity performs this verb" for audit
///          stamping, while organization membership is authorization context specific to participant reads (COMP-385
///          Q6).
/// @param organizationIds the ids of the organizations the claim names, empty when the claim was absent, empty, or a
///                        recognised shape carrying no id
/// @param unparseable     whether the claim was present but in a shape [#parse] does not recognise
public record Caller(Actor actor, Set<UUID> organizationIds, boolean unparseable) {

    public Caller {
        organizationIds = Set.copyOf(organizationIds);
    }

    /// Whether the caller is a member of `organizationId`, and so may act as it.
    public boolean administers(UUID organizationId) {
        return organizationIds.contains(organizationId);
    }

    /// Builds a `Caller` from the acting `actor` and the raw `organization` claim value, which arrives in one of three
    /// shapes depending on the realm's `addOrganizationId` and `multivalued` mapper settings: a scalar alias `String`, a
    /// `JsonArray`/`List` of alias strings (neither carries an id), or a `JsonObject`/`Map` keyed by alias whose values
    /// are objects carrying an `"id"`.
    ///
    /// @implSpec Never throws on a malformed claim: an absent, empty, or unrecognised shape yields an empty id set
    ///           rather than silently succeeding, so the caller (typically an ownership guard) decides how to fail
    ///           closed.
    /// @param rawClaim the claim value as `JsonWebToken#getClaim` returns it, or `null` when absent
    public static Caller parse(Actor actor, @Nullable Object rawClaim) {
        var value = normalize(rawClaim);
        if (value == null) {
            return new Caller(actor, Set.of(), false);
        }
        if (value instanceof String) {
            // Scalar alias: a recognised shape, but it carries no organization id.
            return new Caller(actor, Set.of(), false);
        }
        if (value instanceof List<?> aliases) {
            return parseAliasArray(actor, aliases);
        }
        if (value instanceof Map<?, ?> byAlias) {
            return parseAliasObject(actor, byAlias);
        }
        return new Caller(actor, Set.of(), true);
    }

    private static Caller parseAliasArray(Actor actor, List<?> aliases) {
        for (var alias : aliases) {
            if (!(alias instanceof String)) {
                return new Caller(actor, Set.of(), true);
            }
        }
        // Multivalued alias array: recognised, but this shape never carries an id.
        return new Caller(actor, Set.of(), false);
    }

    private static Caller parseAliasObject(Actor actor, Map<?, ?> byAlias) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (var entry : byAlias.entrySet()) {
            if (!(entry.getValue() instanceof Map<?, ?> membership)) {
                return new Caller(actor, Set.of(), true);
            }
            var id = membership.get("id");
            if (!(id instanceof String idString)) {
                return new Caller(actor, Set.of(), true);
            }
            try {
                ids.add(UUID.fromString(idString));
            } catch (IllegalArgumentException notAUuid) {
                return new Caller(actor, Set.of(), true);
            }
        }
        return new Caller(actor, ids, false);
    }

    /// Normalises a `JsonWebToken#getClaim` value into plain `String`/`List`/`Map`, so the shape dispatch above never
    /// has to branch on `jakarta.json` vs. plain-Java representations.
    private static @Nullable Object normalize(@Nullable Object raw) {
        if (raw == null || raw == JsonValue.NULL) {
            return null;
        }
        if (raw instanceof JsonString js) {
            return js.getString();
        }
        if (raw instanceof JsonArray ja) {
            return ja.stream().map(Caller::normalize).toList();
        }
        if (raw instanceof JsonObject jo) {
            Map<String, Object> normalized = new LinkedHashMap<>();
            jo.forEach((key, val) -> normalized.put(key, normalize(val)));
            return normalized;
        }
        if (raw instanceof JsonNumber jn) {
            return jn.numberValue();
        }
        return raw;
    }
}
