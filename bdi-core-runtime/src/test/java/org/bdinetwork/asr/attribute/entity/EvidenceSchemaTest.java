package org.bdinetwork.asr.attribute.entity;

import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;

/// DB-level pin of ADR-00032 §3: `evidence` references no attribute table, and an attribute reaches its evidence only
/// through the `attestation` link table, unique per (evidence, attribute, Attestation Type).
///
/// @implNote `dataSource` is an `Instance<...>`, not the bean directly: it is deactivated whenever the datasource itself
///           is off (a tier that runs no `requires-database` test), and a strict injection point anywhere on the test
///           classpath fails Arc's build-time validation for every `@QuarkusTest` boot sharing this class's
///           default profile.
@QuarkusTest
@Tag("requires-database")
class EvidenceSchemaTest {

    private static final String FOREIGN_KEYS_FROM = """
            select a.attname, c.confrelid::regclass::text
            from pg_constraint c
            join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
            where c.contype = 'f' and c.conrelid = ?::regclass
            """;

    private static final String UNIQUE_KEYS_ON = """
            select pg_get_constraintdef(c.oid)
            from pg_constraint c
            where c.contype = 'u' and c.conrelid = ?::regclass
            """;

    private static final String COLUMNS_OF = """
            select column_name from information_schema.columns where table_name = ?
            """;

    @Inject
    Instance<DataSource> dataSource;

    @Test
    @DisplayName("evidence has no foreign key to an attribute table")
    void evidence_referencesNoAttributeTable() throws Exception {
        assertThat(rows(FOREIGN_KEYS_FROM, "evidence")).as("foreign keys on evidence, as column -> table")
                .noneMatch(row -> row.endsWith("-> legal_entity_identifier"))
                .noneMatch(row -> row.endsWith("-> onboarding_decision_attribute"));
    }

    @Test
    @DisplayName("evidence has no column named after an attribute table")
    void evidence_carriesNoAttributeColumn() throws Exception {
        assertThat(rows(COLUMNS_OF, "evidence")).doesNotContain("legal_entity_identifier_id",
                "terms_and_conditions_signed_id", "onboarding_decision_attribute_id");
    }

    @Test
    @DisplayName("attestation links evidence to either attribute kind")
    void attestation_referencesEvidenceAndBothAttributeKinds() throws Exception {
        assertThat(rows(FOREIGN_KEYS_FROM, "attestation")).containsExactlyInAnyOrder("evidence_id -> evidence",
                "legal_entity_identifier_id -> legal_entity_identifier",
                "onboarding_decision_attribute_id -> onboarding_decision_attribute");
    }

    @Test
    @DisplayName("attestation is unique per evidence, attribute and type")
    void attestation_isUniquePerEvidenceAttributeAndType() throws Exception {
        assertThat(rows(UNIQUE_KEYS_ON, "attestation")).containsExactlyInAnyOrder(
                "UNIQUE (evidence_id, legal_entity_identifier_id, attestation_type)",
                "UNIQUE (evidence_id, onboarding_decision_attribute_id, attestation_type)");
    }

    /// Runs `sql` with `table` bound to its one parameter, joining each row's columns with ` -> `.
    private List<String> rows(String sql, String table) throws Exception {
        try (Connection connection = dataSource.get().getConnection();
                var statement = connection.prepareStatement(sql)) {
            statement.setString(1, table);
            try (ResultSet resultSet = statement.executeQuery()) {
                var columns = resultSet.getMetaData().getColumnCount();
                var result = new ArrayList<String>();
                while (resultSet.next()) {
                    var row = new StringBuilder(resultSet.getString(1));
                    for (int column = 2; column <= columns; column++) {
                        row.append(" -> ").append(resultSet.getString(column));
                    }
                    result.add(row.toString());
                }
                return result;
            }
        }
    }
}
