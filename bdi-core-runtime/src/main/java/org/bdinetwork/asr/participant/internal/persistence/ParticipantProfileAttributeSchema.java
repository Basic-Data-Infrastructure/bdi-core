package org.bdinetwork.asr.participant.internal.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// Describes one consortium-defined attribute a [Participant] profile may carry, per TDR-CORE-0050: the mechanism for
/// consortium-chosen, potentially-evolving profile metadata, so that a consortium adding or changing a field it wants to
/// collect is not, by default, a Java-entity-plus-Liquibase-migration event. Seeded via Liquibase today; admin-editable
/// authoring of this table is future work (TDR-CORE-0050 Phase 3).
///
/// @apiNote [#id] is the surrogate key (TDR-CORE-0034); [#key] is the attribute's business identity, the lookup key into
///          [Participant#profileAttributes].
@Entity
@Table(name = "participant_profile_attribute_schema")
public class ParticipantProfileAttributeSchema extends MetaEntity {

    /// The primitive shape a value under this attribute's key must take. `Enum`/`EnumArray` values are further
    /// constrained by [#allowedValues] and [#closed].
    public enum ValueType {
        String, StringArray, Enum, EnumArray, Number, Date
    }

    @Id
    @GeneratedValue
    @Column(name = "participant_profile_attribute_schema_id")
    public UUID id;

    /// The attribute's key in [Participant#profileAttributes].
    @Column(name = "attribute_key", columnDefinition = "text", nullable = false, unique = true)
    public String key;

    @Column(name = "label", columnDefinition = "text", nullable = false)
    public String label;

    @Enumerated(EnumType.STRING)
    @Column(name = "value_type", nullable = false, columnDefinition = "text")
    public ValueType valueType;

    /// The allowed values for an `Enum`/`EnumArray` attribute, or null for every other [#valueType]. A JSON array
    /// of strings.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "allowed_values")
    public @Nullable JsonNode allowedValues;

    /// For `Enum`/`EnumArray` attributes only: whether [#allowedValues] is the exhaustive legal set (`true`) or a set
    /// of suggestions with free text still accepted (`false`). Meaningless for other [#valueType]s.
    @Column(name = "closed", nullable = false)
    public boolean closed = false;
}
