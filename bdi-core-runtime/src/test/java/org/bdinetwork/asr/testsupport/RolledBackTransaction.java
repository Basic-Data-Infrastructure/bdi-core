package org.bdinetwork.asr.testsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

/// One database transaction that is rolled back on [#close], for tests that re-run a changeset's SQL file against rows
/// they insert themselves.
///
/// @implNote A backfill updates every row it matches, not only the test's own, so committing it would leave its stamp on
///           rows other test classes created; the rollback keeps the database as the test found it.
public final class RolledBackTransaction implements AutoCloseable {

    private final Connection connection;

    private RolledBackTransaction(Connection connection) {
        this.connection = connection;
    }

    /// Opens a connection from `dataSource` with auto-commit off.
    public static RolledBackTransaction open(DataSource dataSource) throws SQLException {
        var connection = dataSource.getConnection();
        try {
            connection.setAutoCommit(false);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return new RolledBackTransaction(connection);
    }

    /// The transaction's connection, for the test's own inserts and reads.
    public Connection connection() {
        return connection;
    }

    /// Executes the SQL file at `classpathResource` inside the transaction.
    ///
    /// @throws IllegalArgumentException if no such resource is on the classpath
    public void runScript(String classpathResource) throws IOException, SQLException {
        String sql;
        try (var in = RolledBackTransaction.class.getResourceAsStream(classpathResource)) {
            if (in == null) {
                throw new IllegalArgumentException("No SQL resource on the classpath at " + classpathResource);
            }
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @Override
    public void close() throws SQLException {
        try {
            connection.rollback();
        } finally {
            connection.close();
        }
    }
}
