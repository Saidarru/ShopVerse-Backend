package com.shopverse.productservice.migration;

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
        String dbName = "ShopVerseProdMig_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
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
            assertThat(first.migrationsExecuted).isEqualTo(3);
            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1", "2", "3");
            }
            assertThat(flywayFor(db, null, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void partialExistingTablesPreservesDataAndAddsMissingObjects() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "1", false).migrate();
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        INSERT INTO dbo.products (name, description, price, stock_quantity, category, sku)
                        VALUES ('Test Phone', 'Flagship', 599.00, 12, 'Electronics', 'SKU-MIG-1');
                        CREATE TABLE dbo.product_reservations (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            reservation_id VARCHAR(64) NOT NULL,
                            order_number VARCHAR(64) NOT NULL,
                            product_id BIGINT NOT NULL,
                            quantity INT NOT NULL,
                            status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
                            unit_price DECIMAL(12,2) NOT NULL,
                            product_name VARCHAR(150) NOT NULL,
                            sku VARCHAR(100) NOT NULL,
                            expires_at DATETIME NOT NULL
                        );
                        """);
            }

            MigrateResult upgrade = flywayFor(db, null, false).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(2);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT COL_LENGTH(N'dbo.product_reservations', N'release_reason'),
                                (SELECT COUNT(*) FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(N'dbo.product_reservations') AND name = N'fk_product_reservations_product'),
                                (SELECT COUNT(*) FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.products') AND name = N'idx_products_status_stock'),
                                OBJECT_ID(N'dbo.admin_audit_logs', N'U'),
                                (SELECT COUNT(*) FROM dbo.products WHERE sku = 'SKU-MIG-1')
                         """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getInt(2)).isEqualTo(1);
                assertThat(rs.getInt(3)).isEqualTo(1);
                assertThat(rs.getObject(4)).isNotNull();
                assertThat(rs.getInt(5)).isEqualTo(1);
            }
            assertThat(flywayFor(db, null, false).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void incompatibleColumnForeignKeyCheckAndIndexFailLoudly() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "1", false).migrate();
            try (Connection conn = openConnection(db); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.product_reservations (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            reservation_id VARCHAR(64) NOT NULL,
                            order_number VARCHAR(64) NOT NULL,
                            product_id BIGINT NOT NULL,
                            quantity INT NOT NULL,
                            status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
                            unit_price INT NOT NULL,
                            product_name VARCHAR(150) NOT NULL,
                            sku VARCHAR(100) NOT NULL,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            expires_at DATETIME NOT NULL,
                            confirmed_at DATETIME NULL,
                            released_at DATETIME NULL,
                            release_reason VARCHAR(255) NULL
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(db, null, false).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible column dbo.product_reservations.unit_price");
        } finally {
            dropTempDatabase(db);
        }

        String dbFk = createTempDatabase();
        try {
            flywayFor(dbFk, "1", false).migrate();
            try (Connection conn = openConnection(dbFk); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.product_reservations (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            reservation_id VARCHAR(64) NOT NULL,
                            order_number VARCHAR(64) NOT NULL,
                            product_id BIGINT NOT NULL,
                            quantity INT NOT NULL,
                            status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
                            unit_price DECIMAL(12,2) NOT NULL,
                            product_name VARCHAR(150) NOT NULL,
                            sku VARCHAR(100) NOT NULL,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            expires_at DATETIME NOT NULL,
                            confirmed_at DATETIME NULL,
                            released_at DATETIME NULL,
                            release_reason VARCHAR(255) NULL,
                            CONSTRAINT fk_product_reservations_product FOREIGN KEY (product_id) REFERENCES dbo.products(id) ON DELETE CASCADE
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(dbFk, null, false).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible foreign key fk_product_reservations_product");
        } finally {
            dropTempDatabase(dbFk);
        }
    }
}
