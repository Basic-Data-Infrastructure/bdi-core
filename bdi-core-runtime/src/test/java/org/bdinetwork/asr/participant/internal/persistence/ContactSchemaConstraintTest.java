package org.bdinetwork.asr.participant.internal.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import org.bdinetwork.asr.testsupport.RolledBackTransaction;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;

/// The `contact` table holds two kinds of contact (TDR-CORE-0084): an account-backed one refers to a Keycloak user and
/// stores no name or e-mail of its own; a free one stores them and must be reachable by e-mail or phone. The database
/// itself refuses a row of neither shape, so no writer can store a stale copy of Keycloak's identity data.
@QuarkusTest
@Tag("requires-database")
class ContactSchemaConstraintTest {

    /// `Instance<DataSource>` because the no-docker profile deactivates the datasource bean.
    @Inject
    Instance<DataSource> dataSource;

    private RolledBackTransaction transaction;

    private Connection connection;

    private UUID legalEntityId;

    @BeforeEach
    void openTransaction() throws SQLException {
        transaction = RolledBackTransaction.open(dataSource.get());
        connection = transaction.connection();
        legalEntityId = insertLegalEntity();
    }

    @AfterEach
    void rollBack() throws SQLException {
        transaction.close();
    }

    @Test
    void accountBackedContact_withOnlyAPhone_isAccepted() throws SQLException {
        insertContact(UUID.randomUUID(), null, null, "+31 10 1234567");

        assertThat(contactCount()).isEqualTo(1);
    }

    @Test
    void accountBackedContact_withNoPhoneEither_isAccepted() throws SQLException {
        insertContact(UUID.randomUUID(), null, null, null);

        assertThat(contactCount()).isEqualTo(1);
    }

    @Test
    void accountBackedContact_withAStoredName_isRefused() {
        assertRefused(() -> insertContact(UUID.randomUUID(), "Copied Name", null, null));
    }

    @Test
    void accountBackedContact_withAStoredEmail_isRefused() {
        assertRefused(() -> insertContact(UUID.randomUUID(), null, "copied@example.test", null));
    }

    @Test
    void freeContact_withOnlyAnEmail_isAccepted() throws SQLException {
        insertContact(null, null, "info@company.example", null);

        assertThat(contactCount()).isEqualTo(1);
    }

    @Test
    void freeContact_withOnlyAPhone_isAccepted() throws SQLException {
        insertContact(null, "Reception", null, "+31 10 7654321");

        assertThat(contactCount()).isEqualTo(1);
    }

    @Test
    void freeContact_withNeitherEmailNorPhone_isRefused() {
        assertRefused(() -> insertContact(null, "Nameless Desk", null, null));
    }

    private void assertRefused(SqlAction insert) {
        assertThatThrownBy(() -> {
            Savepoint savepoint = connection.setSavepoint();
            try {
                insert.run();
            } finally {
                connection.rollback(savepoint);
            }
        }).isInstanceOf(SQLException.class).hasMessageContaining("check constraint");
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private UUID insertLegalEntity() throws SQLException {
        var participantId = UUID.randomUUID();
        try (var statement = connection.prepareStatement("""
                insert into participant (participant_id, status, created_at, is_deleted)
                values (?, 'Active', now(), false)
                """)) {
            statement.setObject(1, participantId);
            statement.execute();
        }
        var id = UUID.randomUUID();
        try (var statement = connection.prepareStatement("""
                insert into legal_entity (legal_entity_id, participant_id, verified, created_at, is_deleted)
                values (?, ?, false, now(), false)
                """)) {
            statement.setObject(1, id);
            statement.setObject(2, participantId);
            statement.execute();
        }
        return id;
    }

    private void insertContact(
            @Nullable UUID keycloakUserId,
            @Nullable String fullName,
            @Nullable String email,
            @Nullable String phone) throws SQLException {
        try (var statement = connection.prepareStatement("""
                insert into contact (contact_id, legal_entity_id, contact_type, keycloak_user_id, full_name, email,
                                     phone, created_at, is_deleted)
                values (gen_random_uuid(), ?, 'Primary', ?, ?, ?, ?, now(), false)
                """)) {
            statement.setObject(1, legalEntityId);
            statement.setObject(2, keycloakUserId);
            statement.setString(3, fullName);
            statement.setString(4, email);
            statement.setString(5, phone);
            statement.execute();
        }
    }

    private int contactCount() throws SQLException {
        try (var statement = connection.prepareStatement("select count(*) from contact where legal_entity_id = ?")) {
            statement.setObject(1, legalEntityId);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }
}
