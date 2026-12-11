package org.bdinetwork.asr.participant.entity;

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

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.persistence.MetaEntity;

/// Joins a [Participant] to one [LegalEntityIdentifier] row it holds, reached the same way
/// [org.bdinetwork.asr.onboarding.entity.OnboardingRequestLegalEntityIdentifier] reaches one from the onboarding-request
/// side. This is the only path from a [Participant] to a [LegalEntityIdentifier] it holds: the identifier itself carries
/// no association back to its owner.
///
/// @implNote `EAGER`, not `LAZY`, on [#legalEntityIdentifier]: a caller reading
///           [org.bdinetwork.asr.participant.entity.Participant#identifiersViaJoin] needs the identifier's plain fields,
///           often outside the loading transaction, the same reasoning
///           `onboarding.entity.OnboardingRequestDecisionAttribute#onboardingDecisionAttribute` documents for its own
///           EAGER association.
@Entity
@Table(name = "participant_legal_entity_identifier")
public class ParticipantLegalEntityIdentifier extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "participant_legal_entity_identifier_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false, updatable = false)
    public Participant participant;

    /// @implNote `updatable = false`: this join never re-points once minted, and Hibernate's orphan-removal flush
    ///           otherwise tries to null this NOT NULL column before deleting the row it belongs to. `REMOVE` cascade:
    ///           [Participant#removeIdentifier] drops this join through [Participant#legalEntityIdentifierJoins]'s own
    ///           orphan-removal, and nothing else owns the identifier row any more, so that removal must take it too. No
    ///           `PERSIST`/`MERGE`: every writer that mints a join for a brand-new [LegalEntityIdentifier] persists that
    ///           identifier itself before or alongside minting the join (see
    ///           [org.bdinetwork.asr.onboarding.internal.OnboardingTransitionsImpl#replaceIdentifiers]), so this
    ///           association never needs to cascade-persist its target.
    @ManyToOne(fetch = FetchType.EAGER, optional = false, cascade = CascadeType.REMOVE)
    @JoinColumn(name = "legal_entity_identifier_id", nullable = false, updatable = false)
    public LegalEntityIdentifier legalEntityIdentifier;

    /// The Hibernate proxying constructor. Package-private, not public: the only caller inside this package is
    /// [#of], so no caller elsewhere can build a join skipping it.
    ParticipantLegalEntityIdentifier() {
    }

    /// Constructs the join that gives `participant` `identifier`.
    public static ParticipantLegalEntityIdentifier of(Participant participant, LegalEntityIdentifier identifier) {
        var join = new ParticipantLegalEntityIdentifier();
        join.participant = participant;
        join.legalEntityIdentifier = identifier;
        return join;
    }
}
