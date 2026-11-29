package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.Statement;

/**
 * Flyway migration V8: Creates the user_addresses table for the multi-address customer address book.
 * Supports both Microsoft SQL Server (filtered unique default indexes) and H2 (test profile).
 */
public class V8__create_user_addresses_table extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String productName = conn.getMetaData().getDatabaseProductName().toLowerCase();
        boolean isMssql = productName.contains("microsoft") || productName.contains("sql server");

        try (Statement stmt = conn.createStatement()) {
            if (isMssql) {
                stmt.execute("""
                        IF OBJECT_ID('dbo.user_addresses', 'U') IS NULL
                        BEGIN
                            CREATE TABLE dbo.user_addresses (
                                id BIGINT IDENTITY(1,1) PRIMARY KEY,
                                user_id BIGINT NOT NULL,
                                label VARCHAR(20) NOT NULL,
                                recipient_name VARCHAR(120) NOT NULL,
                                phone VARCHAR(25) NOT NULL,
                                line1 VARCHAR(200) NOT NULL,
                                line2 VARCHAR(200) NULL,
                                city VARCHAR(100) NOT NULL,
                                state VARCHAR(100) NOT NULL,
                                postal_code VARCHAR(30) NOT NULL,
                                country_code VARCHAR(2) NOT NULL,
                                is_default_shipping BIT NOT NULL DEFAULT 0,
                                is_default_billing BIT NOT NULL DEFAULT 0,
                                created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                CONSTRAINT fk_user_addresses_user FOREIGN KEY (user_id) REFERENCES dbo.users(id) ON DELETE CASCADE,
                                CONSTRAINT ck_user_addresses_label CHECK (label IN ('HOME', 'WORK', 'OTHER'))
                            );
                        END
                        """);

                stmt.execute("""
                        IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_user_addresses_user_id' AND object_id = OBJECT_ID('dbo.user_addresses'))
                            CREATE INDEX idx_user_addresses_user_id ON dbo.user_addresses(user_id);
                        """);

                stmt.execute("""
                        IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'uq_user_addresses_default_shipping' AND object_id = OBJECT_ID('dbo.user_addresses'))
                            CREATE UNIQUE INDEX uq_user_addresses_default_shipping ON dbo.user_addresses(user_id) WHERE is_default_shipping = 1;
                        """);

                stmt.execute("""
                        IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'uq_user_addresses_default_billing' AND object_id = OBJECT_ID('dbo.user_addresses'))
                            CREATE UNIQUE INDEX uq_user_addresses_default_billing ON dbo.user_addresses(user_id) WHERE is_default_billing = 1;
                        """);
            } else {
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS user_addresses (
                            id BIGINT IDENTITY(1,1) PRIMARY KEY,
                            user_id BIGINT NOT NULL,
                            label VARCHAR(20) NOT NULL,
                            recipient_name VARCHAR(120) NOT NULL,
                            phone VARCHAR(25) NOT NULL,
                            line1 VARCHAR(200) NOT NULL,
                            line2 VARCHAR(200) NULL,
                            city VARCHAR(100) NOT NULL,
                            state VARCHAR(100) NOT NULL,
                            postal_code VARCHAR(30) NOT NULL,
                            country_code VARCHAR(2) NOT NULL,
                            is_default_shipping BIT NOT NULL DEFAULT 0,
                            is_default_billing BIT NOT NULL DEFAULT 0,
                            created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            CONSTRAINT fk_user_addresses_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
                            CONSTRAINT ck_user_addresses_label CHECK (label IN ('HOME', 'WORK', 'OTHER'))
                        )
                        """);

                stmt.execute("CREATE INDEX IF NOT EXISTS idx_user_addresses_user_id ON user_addresses(user_id)");
            }
        }
    }
}
