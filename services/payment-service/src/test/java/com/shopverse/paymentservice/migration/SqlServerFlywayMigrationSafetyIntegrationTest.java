package com.shopverse.paymentservice.migration;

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
        String dbName = "ShopVersePayMig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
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

    private Flyway flywayFor(String dbName, String targetVersion, boolean baselineOnMigrate) {
        var config = Flyway.configure()
                .dataSource(jdbcUrl(dbName), dbUser(), dbPassword())
                .locations("classpath:db/migration");
        if (targetVersion != null) {
            config.target(targetVersion);
        }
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
            MigrateResult first = flywayFor(db, null, false).migrate();
            assertThat(first.migrationsExecuted).isEqualTo(6);
            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1", "2", "3", "4", "5", "6");
            }
            assertThat(flywayFor(db, null, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void preExistingAndPartialTablesPreservesDataAndAddsMissingObjects() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "1", false).migrate();
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        INSERT INTO dbo.payments (payment_id, order_number, user_id, amount, idempotency_key)
                        VALUES ('PAY-PRE-1', 'ORD-PRE-1', 10, 99.50, 'idem-pay-1');
                        """);
                // Pre-create partial V2 webhook table (missing created_at) and partial V2 outbox + V3 column
                st.execute("""
                        CREATE TABLE dbo.payment_webhook_events (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            event_id VARCHAR(100) NOT NULL,
                            event_type VARCHAR(100) NOT NULL,
                            order_number VARCHAR(36) NULL,
                            payload NVARCHAR(MAX) NULL,
                            processed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        ALTER TABLE dbo.payments ADD gateway_order_id VARCHAR(64) NULL;
                        CREATE INDEX idx_payments_gateway_order_id ON dbo.payments(gateway_order_id);
                        """);
            }

            MigrateResult upgrade = flywayFor(db, null, false).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(5);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT COL_LENGTH(N'dbo.payment_webhook_events', N'created_at'),
                                OBJECT_ID(N'dbo.payment_outbox', N'U'),
                                OBJECT_ID(N'dbo.admin_audit_logs', N'U'),
                                COL_LENGTH(N'dbo.payments', N'version'),
                                (SELECT COUNT(*) FROM dbo.payments WHERE payment_id = 'PAY-PRE-1')
                         """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getObject(2)).isNotNull();
                assertThat(rs.getObject(3)).isNotNull();
                assertThat(rs.getObject(4)).isNotNull();
                assertThat(rs.getInt(5)).isEqualTo(1);
            }
            assertThat(flywayFor(db, null, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void incompatibleSchemasFailLoudlyAcrossTypeNullabilityDefaultCheckAndIndex() throws Exception {
        String db = createTempDatabase();
        try {
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.payments (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            payment_id VARCHAR(64) NOT NULL,
                            order_number VARCHAR(36) NOT NULL,
                            user_id BIGINT NOT NULL,
                            amount INT NOT NULL,
                            currency VARCHAR(3) NOT NULL DEFAULT 'USD',
                            status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
                            payment_method VARCHAR(50) NOT NULL DEFAULT 'MOCK_CARD',
                            idempotency_key VARCHAR(64) NOT NULL,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(db, "1", true).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible column dbo.payments.amount");
        } finally {
            dropTempDatabase(db);
        }

        String dbOutbox = createTempDatabase();
        try {
            flywayFor(dbOutbox, "1", false).migrate();
            try (Connection conn = openConnection(dbOutbox); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.payment_outbox (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            aggregate_id VARCHAR(64) NOT NULL,
                            event_type VARCHAR(50) NOT NULL,
                            payload NVARCHAR(MAX) NOT NULL,
                            status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                            retry_count INT NOT NULL DEFAULT 0,
                            next_retry_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            last_error NVARCHAR(1000) NULL,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            published_at DATETIME NULL,
                            CONSTRAINT ck_payment_outbox_status CHECK (status IN ('PENDING'))
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(dbOutbox, null, false).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible check constraint ck_payment_outbox_status");
        } finally {
            dropTempDatabase(dbOutbox);
        }

        String dbIdx = createTempDatabase();
        try {
            flywayFor(dbIdx, "5", false).migrate();
            try (Connection conn = openConnection(dbIdx); Statement st = conn.createStatement()) {
                st.execute("CREATE INDEX idx_payments_admin_status_created ON dbo.payments(status);");
            }
            assertThatThrownBy(() -> flywayFor(dbIdx, null, false).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible existing index idx_payments_admin_status_created");
        } finally {
            dropTempDatabase(dbIdx);
        }
    }
}
