package com.shopverse.notificationservice.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "SHOPVERSE_SQLSERVER_MIGRATION_TESTS", matches = "true")
class SqlServerFlywayMigrationSafetyIntegrationTest {

    private String sqlServerHost() {
        String env = System.getenv("SHOPVERSE_SQLSERVER_HOST");
        return (env != null && !env.isBlank()) ? env : "localhost:52079";
    }

    private String dbUser() {
        return System.getenv("SHOPVERSE_DB_USERNAME");
    }

    private String dbPassword() {
        return System.getenv("SHOPVERSE_DB_PASSWORD");
    }

    private String jdbcUrl(String dbName) {
        return "jdbc:sqlserver://" + sqlServerHost()
                + ";databaseName=" + dbName
                + ";encrypt=true;trustServerCertificate=true;";
    }

    private Connection openConnection(String dbName) throws Exception {
        return DriverManager.getConnection(jdbcUrl(dbName), dbUser(), dbPassword());
    }

    private String createTempDatabase() throws Exception {
        String dbName = "ShopVerseNotifMig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection master = openConnection("master");
             Statement stmt = master.createStatement()) {
            stmt.execute("CREATE DATABASE [" + dbName + "]");
        }
        return dbName;
    }

    private void dropTempDatabase(String dbName) {
        if (dbName == null) {
            return;
        }
        try (Connection master = openConnection("master");
             Statement stmt = master.createStatement()) {
            stmt.execute("IF DB_ID(N'" + dbName + "') IS NOT NULL BEGIN "
                    + "ALTER DATABASE [" + dbName + "] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; "
                    + "DROP DATABASE [" + dbName + "]; END");
        } catch (Exception ignored) {
        }
    }

    private Flyway flywayFor(String dbName, boolean baselineOnMigrate) {
        var config = Flyway.configure()
                .dataSource(jdbcUrl(dbName), dbUser(), dbPassword())
                .locations("classpath:db/migration");
        if (baselineOnMigrate) {
            config.baselineVersion("0").baselineOnMigrate(true);
        }
        return config.load();
    }

    private List<String> appliedVersions(Connection conn) throws Exception {
        List<String> versions = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT version FROM dbo.flyway_schema_history WHERE success = 1 ORDER BY installed_rank");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                versions.add(rs.getString("version"));
            }
        }
        return versions;
    }

    @Test
    void freshDatabaseAndRepeatedStartup() throws Exception {
        String db = createTempDatabase();
        try {
            MigrateResult first = flywayFor(db, false).migrate();
            assertThat(first.migrationsExecuted).isEqualTo(1);
            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1");
            }
            assertThat(flywayFor(db, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void preExistingAndPartialTablePreservesDataAndAddsMissingObjects() throws Exception {
        String db = createTempDatabase();
        try {
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.notification_processed_events (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            event_id NVARCHAR(64) NOT NULL,
                            event_type NVARCHAR(50) NOT NULL,
                            status NVARCHAR(32) NOT NULL DEFAULT 'PROCESSING'
                        );
                        INSERT INTO dbo.notification_processed_events (event_id, event_type)
                        VALUES (N'evt-notif-1', N'ORDER_CONFIRMED');
                        """);
            }

            MigrateResult upgrade = flywayFor(db, true).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(1);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT COL_LENGTH(N'dbo.notification_processed_events', N'processed_at'),
                                (SELECT COUNT(*) FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.notification_processed_events') AND name = N'uq_notif_events_event_id'),
                                (SELECT COUNT(*) FROM dbo.notification_processed_events WHERE event_id = N'evt-notif-1')
                         """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getInt(2)).isEqualTo(1);
                assertThat(rs.getInt(3)).isEqualTo(1);
            }
            assertThat(flywayFor(db, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void incompatibleColumnAndDefaultFailLoudly() throws Exception {
        String db = createTempDatabase();
        try {
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.notification_processed_events (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            event_id INT NOT NULL,
                            event_type NVARCHAR(50) NOT NULL,
                            processed_at DATETIME2 NULL,
                            created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            status NVARCHAR(32) NOT NULL DEFAULT 'PROCESSING'
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(db, true).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible column dbo.notification_processed_events.event_id");
        } finally {
            dropTempDatabase(db);
        }

        String dbDef = createTempDatabase();
        try {
            try (Connection conn = openConnection(dbDef); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.notification_processed_events (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            event_id NVARCHAR(64) NOT NULL,
                            event_type NVARCHAR(50) NOT NULL,
                            processed_at DATETIME2 NULL,
                            created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            status NVARCHAR(32) NOT NULL DEFAULT 'BOGUS'
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(dbDef, true).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible default constraint on dbo.notification_processed_events.status");
        } finally {
            dropTempDatabase(dbDef);
        }
    }
}
