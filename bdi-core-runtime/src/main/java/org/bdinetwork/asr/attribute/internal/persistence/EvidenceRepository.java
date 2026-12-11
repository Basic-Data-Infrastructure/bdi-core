package org.bdinetwork.asr.attribute.internal.persistence;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.ReachedAttributes;
import org.bdinetwork.asr.attribute.entity.Attestation;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [Evidence] rows, keyed by UUID.
///
/// @apiNote Evidence rows are append-only and soft-deleted, so the reads here ask for the newest row rather than the
///          only row.
@ApplicationScoped
public class EvidenceRepository implements PanacheRepositoryBase<Evidence, UUID> {

    /// Returns a JPQL condition matching evidence that attests to an identifier in positional parameter `parameter`.
    public static String attestedByAnyIdentifier(int parameter) {
        return "id in (select a.evidence.id from Attestation a where a.legalEntityIdentifier in ?" + parameter + ")";
    }

    /// Returns a JPQL condition matching evidence that attests to a decision attribute in positional
    /// parameter `parameter`.
    private static String attestedByAnyDecisionAttribute(int parameter) {
        return "id in (select a.evidence.id from Attestation a where a.onboardingDecisionAttribute in ?" + parameter
                + ")";
    }

    /// Returns the newest non-deleted evidence of any of `types` recorded against any of `identifiers`.
    ///
    /// @apiNote The caller resolves which identifiers it means — a request's held identifiers, say — this repository
    ///          never resolves that itself, so it names no entity outside the attribute module.
    /// @return the latest matching evidence, empty when `identifiers` or `types` is empty or nothing matches
    public Optional<Evidence> latestByIdentifiersAndTypes(
            Collection<LegalEntityIdentifier> identifiers,
            List<String> types) {
        if (identifiers.isEmpty() || types.isEmpty()) {
            return Optional.empty();
        }
        return find(attestedByAnyIdentifier(1) + " and type in ?2 and deleted = false order by createdAt desc",
                identifiers, types)
                .firstResultOptional();
    }

    /// Returns, per identifier in `identifiers`, the newest non-deleted evidence of any of `types` recorded against it.
    ///
    /// @apiNote Grouping evidence back to whatever a caller keys its identifiers by (an onboarding request, say) is the
    ///          caller's own job: this repository knows only identifiers, never a request.
    /// @return one entry per identifier that has matching evidence; an identifier without any is simply absent
    public Map<LegalEntityIdentifier, Evidence> latestByIdentifiersAndTypesGrouped(
            Collection<LegalEntityIdentifier> identifiers,
            List<String> types) {
        if (identifiers.isEmpty() || types.isEmpty()) {
            return Map.of();
        }
        List<Attestation> rows = getEntityManager().createQuery("""
                select a from Attestation a join fetch a.evidence e
                where a.legalEntityIdentifier in ?1 and e.type in ?2 and e.deleted = false order by e.createdAt desc
                """, Attestation.class).setParameter(1, identifiers).setParameter(2, types).getResultList();
        Map<LegalEntityIdentifier, Evidence> result = new LinkedHashMap<>();
        for (Attestation attestation : rows) {
            result.putIfAbsent(attestation.legalEntityIdentifier, attestation.evidence);
        }
        return result;
    }

    /// Returns the evidence with `evidenceId` when it attests to one of `identifiers`.
    ///
    /// @apiNote The caller (onboarding, or a marketplace satellite) resolves which identifiers a request holds and
    ///          passes them in; this repository never reaches for that association itself. To ask only whether a row is
    ///          part of a request, use [#belongsToAny], which hands back no entity to act on.
    public Optional<Evidence> findAmongIdentifiers(Collection<LegalEntityIdentifier> identifiers, UUID evidenceId) {
        if (identifiers.isEmpty()) {
            return Optional.empty();
        }
        return find("id = ?1 and " + attestedByAnyIdentifier(2), evidenceId, identifiers)
                .firstResultOptional();
    }

    /// Returns the evidence with `evidenceId` when it attests to one of the `reached` attributes.
    ///
    /// @apiNote This is the lookup [org.bdinetwork.asr.attribute.EvidenceService#transition] uses to decide which rows
    ///          the generic approve/reject/expire endpoints may act on: whatever attributes the caller passes in, those
    ///          endpoints reach the evidence of. An empty collection skips its query, since `in ()` is not valid JPQL.
    public Optional<Evidence> findAmongAttributes(ReachedAttributes reached, UUID evidenceId) {
        var found = findAmongIdentifiers(reached.identifiers(), evidenceId);
        if (found.isPresent() || reached.decisionAttributes().isEmpty()) {
            return found;
        }
        return find("id = ?1 and " + attestedByAnyDecisionAttribute(2), evidenceId, reached.decisionAttributes())
                .firstResultOptional();
    }

    /// Returns whether `evidenceId` is evidence attesting to any of `identifiers` or `decisionAttributes`.
    ///
    /// @apiNote Answers membership without handing back the row, so a caller that only needs to validate a reference
    ///          cannot use the answer to act on the evidence. An empty collection skips its query, since `in ()` is not
    ///          valid JPQL.
    public boolean belongsToAny(
            Collection<LegalEntityIdentifier> identifiers,
            Collection<OnboardingDecisionAttribute> decisionAttributes,
            UUID evidenceId) {
        return (!identifiers.isEmpty()
                && count("id = ?1 and " + attestedByAnyIdentifier(2), evidenceId, identifiers) > 0)
                || (!decisionAttributes.isEmpty()
                        && count("id = ?1 and " + attestedByAnyDecisionAttribute(2), evidenceId,
                                decisionAttributes) > 0);
    }

    /// Returns the newest non-deleted, not-yet-superseded evidence of `type` in `statuses` recorded
    /// against `identifier`.
    public Optional<Evidence> latestByIdentifierTypeAndStatuses(
            LegalEntityIdentifier identifier,
            String type,
            Collection<Evidence.Status> statuses) {
        return find(
                attestedByAnyIdentifier(1) + " and type = ?2 and validationStatus in ?3 and deleted = false "
                        + "and supersededAt is null order by createdAt desc",
                List.of(identifier), type, statuses).firstResultOptional();
    }
}
