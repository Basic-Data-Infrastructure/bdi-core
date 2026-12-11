package org.bdinetwork.asr.document;

import java.sql.SQLException;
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

/// Core's own changelog creates the document storage tables: this app migrates `bdi-core-master.yaml` and nothing
/// else, so a table found here can only come from Core.
@QuarkusTest
@Tag("requires-database")
class CoreDocumentSchemaTest {

    /// Looked up per test, not injected directly: a direct injection point makes Quarkus start the datasource at boot,
    /// which fails every test of a Docker-less build that shares this application.
    @Inject
    Instance<DataSource> dataSource;

    @Test
    @DisplayName("Core's changelog creates document_blob and document_evidence")
    void coreChangelog_createsTheDocumentStorageTables() throws SQLException {
        List<String> tables = new ArrayList<>();
        try (var connection = dataSource.get().getConnection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("select table_name from information_schema.tables "
                        + "where table_schema = current_schema() and table_name in ('document_blob', 'document_evidence')")) {
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
        }

        assertThat(tables).containsExactlyInAnyOrder("document_blob", "document_evidence");
    }
}
