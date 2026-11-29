package com.shopverse.orderservice.migration;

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

/**
 * Live Microsoft SQL Server Flyway migration safety verification across all 9 required scenarios.
 * Run against isolated temporary SQL Server databases and dropped cleanly in finally blocks.
 */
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
        String dbName = "ShopVerseFlywayVerify_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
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

    private Flyway flywayFor(String dbName, String targetVersion) {
        var config = Flyway.configure()
                .dataSource(jdbcUrl(dbName), dbUser(), dbPassword())
                .locations("classpath:db/migration");
        if (targetVersion != null) {
            config.target(targetVersion);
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

    private long seedOrder(Connection conn, String orderNumber) throws Exception {
        String sql = """
                INSERT INTO dbo.orders (order_number, idempotency_key, request_fingerprint, user_id,
                    customer_email, status, total_amount, currency, shipping_address, billing_address)
                VALUES (?, ?, ?, 42, 'customer@shopverse.com', 'CONFIRMED', 199.99, 'USD',
                    '100 Pine St, Seattle WA', '100 Pine St, Seattle WA');
                SELECT CAST(SCOPE_IDENTITY() AS BIGINT);
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, orderNumber);
            ps.setString(2, "idem-" + orderNumber);
            ps.setString(3, "fp-" + orderNumber);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private void createLegacyV7ShipmentsTable(Connection conn) throws Exception {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    CREATE TABLE dbo.shipments (
                        id BIGINT IDENTITY(1,1) PRIMARY KEY,
                        shipment_number VARCHAR(64) NOT NULL,
                        order_id BIGINT NOT NULL,
                        order_number VARCHAR(36) NOT NULL,
                        user_id BIGINT NOT NULL,
                        carrier VARCHAR(50) NOT NULL,
                        tracking_number VARCHAR(100) NOT NULL,
                        status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
                        recipient_name VARCHAR(255) NOT NULL,
                        shipping_address NVARCHAR(500) NOT NULL,
                        dispatched_at DATETIME NULL,
                        estimated_delivery_at DATETIME NULL,
                        delivered_at DATETIME NULL,
                        cancel_reason NVARCHAR(255) NULL,
                        version BIGINT NOT NULL DEFAULT 0,
                        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        CONSTRAINT uq_shipments_shipment_number UNIQUE (shipment_number),
                        CONSTRAINT uq_shipments_order_id UNIQUE (order_id),
                        CONSTRAINT uq_shipments_order_number UNIQUE (order_number),
                        CONSTRAINT uq_shipments_tracking_number UNIQUE (tracking_number),
                        CONSTRAINT fk_shipments_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id) ON DELETE CASCADE,
                        CONSTRAINT ck_shipments_status CHECK (status IN (
                            'PENDING', 'READY_FOR_PICKUP', 'PICKED_UP', 'IN_TRANSIT',
                            'OUT_FOR_DELIVERY', 'DELIVERED', 'DELIVERY_FAILED',
                            'RETURN_INITIATED', 'RETURNED', 'CANCELLED'
                        ))
                    );
                    CREATE INDEX idx_shipments_user_id ON dbo.shipments(user_id);
                    CREATE INDEX idx_shipments_status ON dbo.shipments(status);
                    CREATE INDEX idx_shipments_order_number ON dbo.shipments(order_number);
                    CREATE INDEX idx_shipments_tracking_number ON dbo.shipments(tracking_number);
                    """);
        }
    }

    private void createLegacyV7TrackingEventsTable(Connection conn) throws Exception {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    CREATE TABLE dbo.shipment_tracking_events (
                        id BIGINT IDENTITY(1,1) PRIMARY KEY,
                        shipment_id BIGINT NOT NULL,
                        external_event_id VARCHAR(128) NOT NULL,
                        event_type VARCHAR(50) NOT NULL,
                        status VARCHAR(30) NOT NULL,
                        event_timestamp DATETIME NOT NULL,
                        received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        carrier VARCHAR(50) NOT NULL,
                        location NVARCHAR(255) NULL,
                        description NVARCHAR(500) NULL,
                        processing_status VARCHAR(30) NOT NULL DEFAULT 'PROCESSED',
                        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        CONSTRAINT uq_tracking_events_external_id UNIQUE (external_event_id),
                        CONSTRAINT fk_tracking_events_shipment FOREIGN KEY (shipment_id) REFERENCES dbo.shipments(id) ON DELETE CASCADE,
                        CONSTRAINT ck_tracking_events_processing_status CHECK (processing_status IN (
                            'PROCESSED', 'DUPLICATE', 'IGNORED_OUT_OF_ORDER', 'REJECTED_INVALID'
                        ))
                    );
                    CREATE INDEX idx_tracking_events_shipment_id ON dbo.shipment_tracking_events(shipment_id);
                    CREATE INDEX idx_tracking_events_external_id ON dbo.shipment_tracking_events(external_event_id);
                    CREATE INDEX idx_tracking_events_event_timestamp ON dbo.shipment_tracking_events(event_timestamp);
                    """);
        }
    }

    @Test
    void scenario1And8_freshDatabaseAndRepeatedStartup() throws Exception {
        String db = createTempDatabase();
        try {
            MigrateResult first = flywayFor(db, null).migrate();
            assertThat(first.migrationsExecuted).isEqualTo(9);

            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9");
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("""
                             SELECT OBJECT_ID(N'dbo.shipments', N'U'),
                                    OBJECT_ID(N'dbo.shipment_tracking_events', N'U'),
                                    OBJECT_ID(N'dbo.admin_audit_logs', N'U'),
                                    COL_LENGTH(N'dbo.orders', N'shipping_address_snapshot'),
                                    COL_LENGTH(N'dbo.shipments', N'tracking_number')
                             """)) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getObject(1)).isNotNull();
                    assertThat(rs.getObject(2)).isNotNull();
                    assertThat(rs.getObject(3)).isNotNull();
                    assertThat(rs.getObject(4)).isNotNull();
                    assertThat(rs.getObject(5)).isNotNull();
                }
            }

            // Scenario 8: Repeated startup must be a safe no-op
            MigrateResult repeat = flywayFor(db, null).migrate();
            assertThat(repeat.migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenarios2_3_4_5_9_preExistingShipmentsAndTrackingEventsAndDataPreserved() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "6").migrate();

            long orderId;
            try (Connection conn = openConnection(db)) {
                orderId = seedOrder(conn, "ORD-MIG-01");
                createLegacyV7ShipmentsTable(conn);
                createLegacyV7TrackingEventsTable(conn);
                // Scenario 4 & 5 extras: pre-existing V8 column and V9 index before V7-V9 run
                try (Statement st = conn.createStatement()) {
                    st.execute("ALTER TABLE dbo.orders ADD shipping_address_id BIGINT NULL;");
                    st.execute("CREATE INDEX idx_orders_admin_status_created ON dbo.orders(status, created_at);");
                }
                try (PreparedStatement ps = conn.prepareStatement("""
                        INSERT INTO dbo.shipments (shipment_number, order_id, order_number, user_id, carrier,
                            tracking_number, status, recipient_name, shipping_address)
                        VALUES ('SHP-PRE-01', ?, 'ORD-MIG-01', 42, 'FEDEX', 'TRK-PRE-01', 'IN_TRANSIT', 'Alice', '100 Pine St');
                        SELECT CAST(SCOPE_IDENTITY() AS BIGINT);
                        """)) {
                    ps.setLong(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        long shipmentId = rs.getLong(1);
                        try (PreparedStatement eps = conn.prepareStatement("""
                                INSERT INTO dbo.shipment_tracking_events
                                    (shipment_id, external_event_id, event_type, status, event_timestamp, carrier, location)
                                VALUES (?, 'EVT-PRE-01', 'SCAN', 'IN_TRANSIT', CURRENT_TIMESTAMP, 'FEDEX', 'Seattle Hub');
                                """)) {
                            eps.setLong(1, shipmentId);
                            eps.executeUpdate();
                        }
                    }
                }
            }

            MigrateResult upgrade = flywayFor(db, null).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(3);

            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9");
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery(
                             "SELECT s.tracking_number, e.external_event_id FROM dbo.shipments s "
                                     + "JOIN dbo.shipment_tracking_events e ON e.shipment_id = s.id")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("TRK-PRE-01");
                    assertThat(rs.getString(2)).isEqualTo("EVT-PRE-01");
                    assertThat(rs.next()).isFalse();
                }
            }

            // Repeated startup preserves data
            assertThat(flywayFor(db, null).migrate().migrationsExecuted).isZero();
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario6_existingPartialTableMissingColumnAndIndexCreatedSafely() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "6").migrate();

            try (Connection conn = openConnection(db)) {
                long orderId = seedOrder(conn, "ORD-PARTIAL-01");
                try (Statement st = conn.createStatement()) {
                    // Missing cancel_reason column, idx_shipments_status index, and ck_shipments_status constraint
                    st.execute("""
                            CREATE TABLE dbo.shipments (
                                id BIGINT IDENTITY(1,1) PRIMARY KEY,
                                shipment_number VARCHAR(64) NOT NULL,
                                order_id BIGINT NOT NULL,
                                order_number VARCHAR(36) NOT NULL,
                                user_id BIGINT NOT NULL,
                                carrier VARCHAR(50) NOT NULL,
                                tracking_number VARCHAR(100) NOT NULL,
                                status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
                                recipient_name VARCHAR(255) NOT NULL,
                                shipping_address NVARCHAR(500) NOT NULL,
                                dispatched_at DATETIME NULL,
                                estimated_delivery_at DATETIME NULL,
                                delivered_at DATETIME NULL,
                                version BIGINT NOT NULL DEFAULT 0,
                                created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                CONSTRAINT uq_shipments_shipment_number UNIQUE (shipment_number),
                                CONSTRAINT uq_shipments_order_id UNIQUE (order_id),
                                CONSTRAINT uq_shipments_order_number UNIQUE (order_number),
                                CONSTRAINT uq_shipments_tracking_number UNIQUE (tracking_number),
                                CONSTRAINT fk_shipments_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id) ON DELETE CASCADE
                            );
                            CREATE INDEX idx_shipments_user_id ON dbo.shipments(user_id);
                            CREATE INDEX idx_shipments_order_number ON dbo.shipments(order_number);
                            CREATE INDEX idx_shipments_tracking_number ON dbo.shipments(tracking_number);
                            """);
                }
                try (PreparedStatement ps = conn.prepareStatement("""
                        INSERT INTO dbo.shipments (shipment_number, order_id, order_number, user_id, carrier,
                            tracking_number, status, recipient_name, shipping_address)
                        VALUES ('SHP-PART-01', ?, 'ORD-PARTIAL-01', 42, 'UPS', 'TRK-PART-01', 'PENDING', 'Bob', '200 Elm St');
                        """)) {
                    ps.setLong(1, orderId);
                    ps.executeUpdate();
                }
            }

            MigrateResult upgrade = flywayFor(db, null).migrate();
            assertThat(upgrade.migrationsExecuted).isEqualTo(3);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT COL_LENGTH(N'dbo.shipments', N'cancel_reason'),
                                (SELECT COUNT(*) FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shipments') AND name = N'idx_shipments_status'),
                                (SELECT COUNT(*) FROM sys.check_constraints WHERE parent_object_id = OBJECT_ID(N'dbo.shipments') AND name = N'ck_shipments_status'),
                                (SELECT COUNT(*) FROM dbo.shipments WHERE tracking_number = 'TRK-PART-01')
                         """)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getInt(2)).isEqualTo(1);
                assertThat(rs.getInt(3)).isEqualTo(1);
                assertThat(rs.getInt(4)).isEqualTo(1);
            }
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario7_incompatibleColumnAndIndexDefinitionsFailLoudly() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "6").migrate();

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement()) {
                // Wrong carrier type (INT instead of VARCHAR(50))
                st.execute("""
                        CREATE TABLE dbo.shipments (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            shipment_number VARCHAR(64) NOT NULL,
                            order_id BIGINT NOT NULL,
                            order_number VARCHAR(36) NOT NULL,
                            user_id BIGINT NOT NULL,
                            carrier INT NOT NULL,
                            tracking_number VARCHAR(100) NOT NULL,
                            status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
                            recipient_name VARCHAR(255) NOT NULL,
                            shipping_address NVARCHAR(500) NOT NULL,
                            dispatched_at DATETIME NULL,
                            estimated_delivery_at DATETIME NULL,
                            delivered_at DATETIME NULL,
                            cancel_reason NVARCHAR(255) NULL,
                            version BIGINT NOT NULL DEFAULT 0,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        """);
            }

            assertThatThrownBy(() -> flywayFor(db, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible column dbo.shipments.carrier");

            try (Connection conn = openConnection(db)) {
                assertThat(appliedVersions(conn)).containsExactly("1", "2", "3", "4", "5", "6");
            }
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario7b_incompatibleIndexDefinitionFailsLoudly() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "6").migrate();

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement()) {
                createLegacyV7ShipmentsTable(conn);
                // Replace idx_shipments_status with wrong column list (carrier instead of status)
                st.execute("DROP INDEX idx_shipments_status ON dbo.shipments;");
                st.execute("CREATE INDEX idx_shipments_status ON dbo.shipments(carrier);");
            }

            assertThatThrownBy(() -> flywayFor(db, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible existing index idx_shipments_status");
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario10_partiallyInitializedSchemasRecoverAndPreserveData() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "6").migrate();

            try (Connection conn = openConnection(db)) {
                long orderId = seedOrder(conn, "ORD-PART-V7-01");
                createLegacyV7ShipmentsTable(conn);
                // dbo.shipment_tracking_events intentionally absent (partial V7 init)
                try (PreparedStatement ps = conn.prepareStatement("""
                        INSERT INTO dbo.shipments (shipment_number, order_id, order_number, user_id, carrier,
                            tracking_number, status, recipient_name, shipping_address)
                        VALUES ('SHP-PART-V7-01', ?, 'ORD-PART-V7-01', 7, 'DHL', 'TRK-PART-V7-01', 'PENDING', 'Cara', '300 Pine');
                        """)) {
                    ps.setLong(1, orderId);
                    ps.executeUpdate();
                }
            }

            MigrateResult partialV7Recover = flywayFor(db, null).migrate();
            assertThat(partialV7Recover.migrationsExecuted).isEqualTo(3);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT OBJECT_ID(N'dbo.shipment_tracking_events', N'U'), COUNT(*) FROM dbo.shipments WHERE tracking_number = 'TRK-PART-V7-01'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getInt(2)).isEqualTo(1);
            }
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario10b_baselineOnPartialV1SchemaCreatesMissingTablesAndPreservesData() throws Exception {
        String db = createTempDatabase();
        try {
            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.orders (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            order_number VARCHAR(36) NOT NULL,
                            idempotency_key VARCHAR(64) NOT NULL,
                            request_fingerprint VARCHAR(64) NOT NULL,
                            user_id BIGINT NOT NULL,
                            customer_email VARCHAR(150) NOT NULL,
                            status VARCHAR(30) NOT NULL DEFAULT 'PENDING_PAYMENT',
                            total_amount DECIMAL(12,2) NOT NULL,
                            currency VARCHAR(3) NOT NULL DEFAULT 'USD',
                            shipping_address VARCHAR(500) NOT NULL,
                            billing_address VARCHAR(500) NOT NULL,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            modified_by VARCHAR(100) NOT NULL DEFAULT 'SYSTEM',
                            CONSTRAINT uq_orders_order_number UNIQUE (order_number),
                            CONSTRAINT uq_orders_user_idempotency UNIQUE (user_id, idempotency_key),
                            CONSTRAINT ck_orders_total_amount CHECK (total_amount >= 0),
                            CONSTRAINT ck_orders_status CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLATION_PENDING', 'CANCELLED'))
                        );
                        """);
                seedOrder(conn, "ORD-BASE-01");
            }

            MigrateResult result = Flyway.configure()
                    .dataSource(jdbcUrl(db), dbUser(), dbPassword())
                    .locations("classpath:db/migration")
                    .baselineVersion("0")
                    .baselineOnMigrate(true)
                    .load()
                    .migrate();
            assertThat(result.migrationsExecuted).isEqualTo(9);

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT OBJECT_ID(N'dbo.order_items', N'U'), OBJECT_ID(N'dbo.order_sagas', N'U'), COUNT(*) FROM dbo.orders WHERE order_number = 'ORD-BASE-01'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNotNull();
                assertThat(rs.getObject(2)).isNotNull();
                assertThat(rs.getInt(3)).isEqualTo(1);
            }
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario11_missingNotNullColumnWithoutDefaultOnPopulatedTableFailsLoudly() throws Exception {
        String db = createTempDatabase();
        try {
            flywayFor(db, "6").migrate();

            try (Connection conn = openConnection(db);
                 Statement st = conn.createStatement()) {
                long orderId = seedOrder(conn, "ORD-NONULL-01");
                st.execute("""
                        CREATE TABLE dbo.shipments (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            shipment_number VARCHAR(64) NOT NULL,
                            order_id BIGINT NOT NULL,
                            order_number VARCHAR(36) NOT NULL,
                            user_id BIGINT NOT NULL,
                            tracking_number VARCHAR(100) NOT NULL,
                            status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
                            recipient_name VARCHAR(255) NOT NULL,
                            shipping_address NVARCHAR(500) NOT NULL
                        );
                        """);
                st.execute("INSERT INTO dbo.shipments (shipment_number, order_id, order_number, user_id, tracking_number, recipient_name, shipping_address) "
                        + "VALUES ('SHP-NN-01', " + orderId + ", 'ORD-NONULL-01', 42, 'TRK-NN-01', 'Bob', '200 Elm St');");
            }

            assertThatThrownBy(() -> flywayFor(db, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("missing NOT NULL column carrier on non-empty table");
        } finally {
            dropTempDatabase(db);
        }
    }

    @Test
    void scenario12_incompatibleNullabilityDefaultCheckAndForeignKeyFailLoudly() throws Exception {
        // Nullability mismatch
        String dbNull = createTempDatabase();
        try {
            flywayFor(dbNull, "6").migrate();
            try (Connection conn = openConnection(dbNull); Statement st = conn.createStatement()) {
                createLegacyV7ShipmentsTable(conn);
                st.execute("ALTER TABLE dbo.shipments ALTER COLUMN cancel_reason NVARCHAR(255) NOT NULL;");
            }
            assertThatThrownBy(() -> flywayFor(dbNull, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible column dbo.shipments.cancel_reason");
        } finally {
            dropTempDatabase(dbNull);
        }

        // Default mismatch
        String dbDefault = createTempDatabase();
        try {
            flywayFor(dbDefault, "6").migrate();
            try (Connection conn = openConnection(dbDefault); Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE dbo.shipments (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            shipment_number VARCHAR(64) NOT NULL,
                            order_id BIGINT NOT NULL,
                            order_number VARCHAR(36) NOT NULL,
                            user_id BIGINT NOT NULL,
                            carrier VARCHAR(50) NOT NULL,
                            tracking_number VARCHAR(100) NOT NULL,
                            status VARCHAR(30) NOT NULL CONSTRAINT df_shipments_bad DEFAULT 'INVALID_STATE',
                            recipient_name VARCHAR(255) NOT NULL,
                            shipping_address NVARCHAR(500) NOT NULL,
                            dispatched_at DATETIME NULL,
                            estimated_delivery_at DATETIME NULL,
                            delivered_at DATETIME NULL,
                            cancel_reason NVARCHAR(255) NULL,
                            version BIGINT NOT NULL DEFAULT 0,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        );
                        """);
            }
            assertThatThrownBy(() -> flywayFor(dbDefault, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible default constraint on dbo.shipments.status");
        } finally {
            dropTempDatabase(dbDefault);
        }

        // CHECK constraint mismatch
        String dbCheck = createTempDatabase();
        try {
            flywayFor(dbCheck, "6").migrate();
            try (Connection conn = openConnection(dbCheck); Statement st = conn.createStatement()) {
                createLegacyV7ShipmentsTable(conn);
                st.execute("ALTER TABLE dbo.shipments DROP CONSTRAINT ck_shipments_status;");
                st.execute("ALTER TABLE dbo.shipments ADD CONSTRAINT ck_shipments_status CHECK (status IN ('PENDING'));");
            }
            assertThatThrownBy(() -> flywayFor(dbCheck, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible check constraint ck_shipments_status");
        } finally {
            dropTempDatabase(dbCheck);
        }

        // FK mismatch (missing ON DELETE CASCADE)
        String dbFk = createTempDatabase();
        try {
            flywayFor(dbFk, "6").migrate();
            try (Connection conn = openConnection(dbFk); Statement st = conn.createStatement()) {
                createLegacyV7ShipmentsTable(conn);
                st.execute("ALTER TABLE dbo.shipments DROP CONSTRAINT fk_shipments_order;");
                st.execute("ALTER TABLE dbo.shipments ADD CONSTRAINT fk_shipments_order FOREIGN KEY (order_id) REFERENCES dbo.orders(id);");
            }
            assertThatThrownBy(() -> flywayFor(dbFk, null).migrate())
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining("Incompatible foreign key fk_shipments_order");
        } finally {
            dropTempDatabase(dbFk);
        }
    }
}
