package org.bdinetwork.asr.onboarding.entity;

import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// Joins an [OnboardingRequest] to one [OnboardingDecisionAttribute] row it holds — a per-decision answer, an admin
/// judgement, or the signed Terms and Conditions. Neither aggregate owns the attribute row itself: it survives
/// independently of this join, so removing a join row never cascades a delete onto the attribute it points at.
///
/// @apiNote [#type] duplicates state that otherwise lives only on [OnboardingDecisionAttribute#type]. The duplication
///          exists solely so the request-scoped uniqueness invariant (one live row per request and type) can be
///          expressed as a same-table partial index: `onboarding_request_id` lives here while the attribute's own state
///          stays on the attribute, and a Postgres partial index cannot span two tables. [#of] is the compiler-enforced
///          single construction point: the package-private no-arg constructor Hibernate needs for proxying is not
///          visible outside `org.bdinetwork.asr.onboarding.entity`, so no caller elsewhere can build a join carrying a
///          mismatched `type`.
/// @implNote The inherited `MetaEntity#deleted` (`is_deleted`) is a second, independent soft-delete flag on this join
///           row itself, distinct from `#live` and from the attribute's own `deleted`: unsigning sets both `#live` and
///           this join's own `deleted` to `true`, so it stays in step with those ASR reads that filter `is_deleted =
///           false` at all — filtering here is per-query by hand, there is no `@SQLRestriction`, and no read on this
///           join currently filters it.
@Entity
@Table(name = "onboarding_request_decision_attribute")
public class OnboardingRequestDecisionAttribute extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "onboarding_request_decision_attribute_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "onboarding_request_id", nullable = false)
    public OnboardingRequest onboardingRequest;

    /// `PERSIST`/`MERGE` only, deliberately no `REMOVE`: creating this join with a not-yet-persisted attribute cascades
    /// that attribute's own insert, but removing this join — including through
    /// [OnboardingRequest#decisionAttributes]'s own `orphanRemoval` — never cascades a delete onto the attribute row.
    ///
    /// @implNote `EAGER`, not `LAZY`: a caller that has loaded [OnboardingRequest#decisionAttributes] reads straight
    ///           through [OnboardingRequest#termsAndConditionsSigned] to plain fields on this attribute — `type`,
    ///           `validationStatus` — often outside the loading transaction. `LAZY` here would turn that into a proxy
    ///           needing a second session, silently breaking every such caller. This costs no extra query per row: when
    ///           `decisionAttributes` initializes (whether for one request or, batched, for a whole
    ///           [org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository#listActiveOldestFirst] page),
    ///           Hibernate resolves this EAGER association with a `LEFT JOIN` in that same statement rather than a
    ///           secondary select — measured directly by
    ///           `org.bdinetwork.asr.onboarding.OnboardingRequestDecisionAttributeFetchTest`, which pins the statement
    ///           count so a future ORM upgrade that regresses this back to a per-row select is caught.
    @ManyToOne(fetch = FetchType.EAGER, optional = false, cascade = { CascadeType.PERSIST, CascadeType.MERGE })
    @JoinColumn(name = "onboarding_decision_attribute_id", nullable = false)
    public OnboardingDecisionAttribute onboardingDecisionAttribute;

    /// A copy of [OnboardingDecisionAttribute#type], set once when this join is created and never revised afterwards —
    /// an attribute's type does not change after it exists.
    @Column(name = "type", nullable = false)
    public String type;

    /// Whether this is the request's current live pointer for [#type]: true for a decision row, a judgement or the
    /// signed Terms and Conditions, and flipped false the moment the pointed-at attribute is superseded or soft-deleted.
    /// Backs the partial unique index `uq_onboarding_decision_attribute_live`.
    @Column(name = "live", nullable = false)
    public boolean live;

    /// A copy of [OnboardingDecisionAttribute#judgement], set once like [#type]. Splits the live-pointer index: a
    /// judgement's `type` is an open-ended check id that may equal a declared decision id, so
    /// `uq_onboarding_decision_attribute_live` covers the false half and
    /// `uq_onboarding_decision_attribute_live_judgement` the true half.
    @Column(name = "is_judgement", nullable = false)
    public boolean judgement;

    /// The Hibernate proxying constructor. Package-private, not public: the only caller inside this package is
    /// [#of], and no caller outside it can reach this constructor at all, which is the enforcement [#of] promises.
    OnboardingRequestDecisionAttribute() {
    }

    /// Constructs the join that gives `request` `attribute`, copying `attribute`'s
    /// [OnboardingDecisionAttribute#type] so this join can never carry a mismatched one. `live` marks whether this is
    /// the request's current live pointer for that type.
    public static OnboardingRequestDecisionAttribute of(
            OnboardingRequest request,
            OnboardingDecisionAttribute attribute,
            boolean live,
            @Nullable UUID createdBy) {
        var join = new OnboardingRequestDecisionAttribute();
        join.onboardingRequest = request;
        join.onboardingDecisionAttribute = attribute;
        join.type = attribute.type;
        join.judgement = attribute.judgement;
        join.live = live;
        join.createdBy = createdBy;
        return join;
    }
}
