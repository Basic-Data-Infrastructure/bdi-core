package org.bdinetwork.asr.attribute;

import java.util.Map;
import java.util.Set;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.jspecify.annotations.Nullable;

/// A provider of the specialised details behind one or more evidence types, so that the core [Evidence] entity holds
/// only the columns every type shares. Implementations are CDI beans in the marketplace or country layer.
///
/// @apiNote Details come from the first discovered provider whose [#supports(String)] accepts the type, so two providers
///          claiming one type make the winner arbitrary. The evidence type is a free-form String, not a closed enum, so
///          a provider judges only the types it names — there is no enumerable universe of "every type" to
///          check against.
public interface EvidenceDetailsSPI {

    /// Returns whether this provider holds the details of the given evidence type.
    boolean supports(String type);

    /// Returns the type(s) this provider treats as control evidence, the guard against fraud and mistakes. Empty
    /// by default.
    default Set<String> controlEvidenceTypes() {
        return Set.of();
    }

    /// Returns whether this evidence counts as control evidence, false when it carries no type.
    default boolean isControlEvidence(Evidence evidence) {
        return evidence.type != null && controlEvidenceTypes().contains(evidence.type);
    }

    /// Returns this provider's details for the evidence, keyed by detail name.
    Map<String, Object> getDetails(Evidence evidence);

    /// Returns this provider's details for the evidence as `audience` may see them: every key of
    /// [#hiddenDetails(EvidenceAudience)] is left out.
    ///
    /// @apiNote A provider whose person details cost a lookup overrides this to skip that lookup for an audience that
    ///          may not see them.
    default Map<String, Object> getDetails(Evidence evidence, EvidenceAudience audience) {
        var hidden = hiddenDetails(audience);
        var details = getDetails(evidence);
        return hidden.isEmpty() ? details : withoutKeys(details, hidden);
    }

    /// Returns the keys of [#getDetails(Evidence)] that `audience` may not see: the [#associationAdminDetails()] unless
    /// it names association admins, plus the [#accountHolderDetails()] unless it names account holders.
    default Set<String> hiddenDetails(EvidenceAudience audience) {
        var hidden = new java.util.HashSet<String>();
        if (!audience.namesAssociationAdmins()) {
            hidden.addAll(associationAdminDetails());
        }
        if (!audience.namesAccountHolders()) {
            hidden.addAll(accountHolderDetails());
        }
        return hidden;
    }

    /// Returns a copy of `details` without `hidden`: the one place the requestor strip rule lives, shared by the
    /// default view and any provider that overrides it to skip work.
    static Map<String, Object> withoutKeys(Map<String, Object> details, Set<String> hidden) {
        var visible = new java.util.HashMap<>(details);
        visible.keySet().removeAll(hidden);
        return visible;
    }

    /// Returns the keys of [#getDetails(Evidence)] that name an association admin, which a view for an audience that
    /// may not see association admins leaves out (see [EvidenceAudience#namesAssociationAdmins()]). Empty by default.
    default Set<String> associationAdminDetails() {
        return Set.of();
    }

    /// Returns the keys of [#getDetails(Evidence)] that name or identify a user of the participant or applicant (not an
    /// association admin), such as who signed, which a view for an audience that may not see account holders leaves out
    /// (see [EvidenceAudience#namesAccountHolders()]). Empty by default.
    default Set<String> accountHolderDetails() {
        return Set.of();
    }

    /// Returns the assurance level held under `assuranceLevel` in [#getDetails(Evidence)].
    ///
    /// @return the assurance level, or null when the details carry no `assuranceLevel` string
    default @Nullable String getAssuranceLevel(Evidence evidence) {
        Object value = getDetails(evidence).get("assuranceLevel");
        return value instanceof String s ? s : null;
    }
}
