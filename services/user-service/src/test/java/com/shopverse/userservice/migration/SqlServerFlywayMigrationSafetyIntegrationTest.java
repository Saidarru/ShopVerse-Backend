package com.shopverse.userservice.migration;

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
        String dbName = "ShopVerseUserMig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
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
            assertThat(first.migrationsExecuted).isEqualTo(9);
            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9");
            }
            assertThat(flywayFor(db, null, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void preExistingUsersWithInlineUniqueAndPartialV9PreservesDataWithoutDuplicateUniqueConstraints() throws Exception {
        String db = createTempDatabase();
        try {
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.users (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            email VARCHAR(255) NOT NULL UNIQUE,
                            password_hash VARCHAR(255) NOT NULL,
                            full_name VARCHAR(255) NOT NULL,
                            role VARCHAR(50) NOT NULL DEFAULT 'CUSTOMER',
                            created_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        INSERT INTO dbo.users (email, password_hash, full_name)
                        VALUES ('mig@shopverse.com', 'hash', 'Mig User');
                        """);
            }

            MigrateResult upgrade = flywayFor(db, null, true).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(9);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT COUNT(*) FROM sys.key_constraints
                         WHERE parent_object_id = OBJECT_ID(N'dbo.users') AND type = N'UQ';
                         """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
            assertThat(flywayFor(db, null, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void incompatibleColumnAndIndexFailLoudly() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "1", false).migrate();
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("ALTER TABLE dbo.users ADD phone_number INT NULL;");
            }
            assertThatThrownBy(() -> flywayFor(db, "2", false).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible column dbo.users.phone_number");
        } finally {
            dropTempDatabase(db);
        }

        String dbIdx = createTempDatabase();
        try {
            flywayFor(dbIdx, "8", false).migrate();
            try (Connection conn = openConnection(dbIdx); Statement st = conn.createStatement()) {
                st.execute("CREATE INDEX idx_users_created_at ON dbo.users(email);");
            }
            assertThatThrownBy(() -> flywayFor(dbIdx, "9", false).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible existing index idx_users_created_at");
        } finally {
            dropTempDatabase(dbIdx);
        }
    }
}
