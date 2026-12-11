package org.bdinetwork.asr.onboarding;

import java.sql.Connection;
import java.sql.ResultSet;

import javax.sql.DataSource;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;

/// DB-level pin that `legal_entity_identifier` carries neither `onboarding_request_id` nor `participant_id`: the two
/// join tables are the only path from a [org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier] to an owner.
///
/// @implNote `dataSource` is an `Instance<...>`, not the bean directly: it is deactivated whenever the datasource itself
///           is off (a tier that runs no `requires-database` test), and a strict injection point anywhere on the test
///           classpath fails Arc's build-time validation for every `@QuarkusTest` boot sharing this class's default
///           profile, not just this one's own (skipped) test methods.
@QuarkusTest
@Tag("requires-database")
class LegalEntityIdentifierOnboardingRequestFkTest {

    @Inject
    Instance<DataSource> dataSource;

    @Test
    void neitherOwnerColumnExistsOnLegalEntityIdentifier() throws Exception {
        try (Connection connection = dataSource.get().getConnection();
                var statement = connection.prepareStatement(
                        "select column_name from information_schema.columns where table_name = 'legal_entity_identifier'"
                                + " and column_name in ('onboarding_request_id', 'participant_id')")) {
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).as("legal_entity_identifier must carry neither owner column").isFalse();
            }
        }
    }
}
