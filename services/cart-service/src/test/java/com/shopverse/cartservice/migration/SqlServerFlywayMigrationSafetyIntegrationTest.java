package com.shopverse.cartservice.migration;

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
        String dbName = "ShopVerseCartMig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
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
    void partialExistingTablesPreservesDataAndAddsMissingObjects() throws Exception {
        String db = createTempDatabase();
        try {
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                // Partial dbo.carts missing updated_at default/column, missing idx_carts_user_id, and missing dbo.cart_items
                st.execute("""
                        CREATE TABLE dbo.carts (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            user_id BIGINT NOT NULL,
                            status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        INSERT INTO dbo.carts (user_id, status) VALUES (101, 'ACTIVE');
                        """);
            }

            MigrateResult upgrade = flywayFor(db, true).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(1);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT COL_LENGTH(N'dbo.carts', N'updated_at'),
                                OBJECT_ID(N'dbo.cart_items', N'U'),
                                (SELECT COUNT(*) FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.carts') AND name = N'idx_carts_user_id'),
                                (SELECT COUNT(*) FROM sys.key_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.carts') AND name = N'uq_carts_user_status'),
                                (SELECT COUNT(*) FROM dbo.carts WHERE user_id = 101)
                         """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getObject(2)).isNotNull();
                assertThat(rs.getInt(3)).isEqualTo(1);
                assertThat(rs.getInt(4)).isEqualTo(1);
                assertThat(rs.getInt(5)).isEqualTo(1);
            }
            assertThat(flywayFor(db, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void incompatibleDefaultAndForeignKeyFailLoudly() throws Exception {
        String dbDef = createTempDatabase();
        try {
            try (Connection conn = openConnection(dbDef); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.carts (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            user_id BIGINT NOT NULL,
                            status VARCHAR(30) NOT NULL DEFAULT 'ABANDONED',
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(dbDef, true).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible default constraint on dbo.carts.status");
        } finally {
            dropTempDatabase(dbDef);
        }

        String dbFk = createTempDatabase();
        try {
            try (Connection conn = openConnection(dbFk); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.carts (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            user_id BIGINT NOT NULL,
                            status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            CONSTRAINT uq_carts_user_status UNIQUE (user_id, status),
                            CONSTRAINT ck_carts_status CHECK (status IN ('ACTIVE', 'CHECKED_OUT'))
                        );
                        CREATE TABLE dbo.cart_items (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            cart_id BIGINT NOT NULL,
                            product_id BIGINT NOT NULL,
                            quantity INT NOT NULL,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES dbo.carts(id)
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(dbFk, true).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible foreign key fk_cart_items_cart");
        } finally {
            dropTempDatabase(dbFk);
        }
    }
}
