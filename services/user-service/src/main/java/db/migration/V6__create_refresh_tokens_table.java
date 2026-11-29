package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.Statement;

/**
 * Flyway Java Migration V6:
 * Creates the refresh_tokens table for secure, revocable session management.
 * Refresh tokens are stored strictly as SHA-256 hashes to prevent plain-text exposure if compromised.
 * Supports token rotation, reuse detection, and session revocation.
 */
public class V6__create_refresh_tokens_table extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String dbProduct = conn.getMetaData().getDatabaseProductName().toLowerCase();

        try (Statement stmt = conn.createStatement()) {
            if (dbProduct.contains("microsoft") || dbProduct.contains("sql server")) {
                stmt.execute("""
                    CREATE TABLE refresh_tokens (
                        id BIGINT IDENTITY(1,1) PRIMARY KEY,
                        user_id BIGINT NOT NULL,
                        token_hash VARCHAR(255) NOT NULL,
                        expires_at DATETIME NOT NULL,
                        revoked BIT NOT NULL DEFAULT 0,
                        created_at DATETIME NOT NULL,
                        updated_at DATETIME NOT NULL,
                        CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
                        CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
                    )
                """);
                stmt.execute("CREATE NONCLUSTERED INDEX idx_refresh_tokens_user_id ON refresh_tokens(user_id)");
            } else {
                // H2 / PostgreSQL compatibility
                stmt.execute("""
                    CREATE TABLE refresh_tokens (
                        id BIGINT IDENTITY(1,1) PRIMARY KEY,
                        user_id BIGINT NOT NULL,
                        token_hash VARCHAR(255) NOT NULL,
                        expires_at DATETIME NOT NULL,
                        revoked BOOLEAN NOT NULL DEFAULT FALSE,
                        created_at DATETIME NOT NULL,
                        updated_at DATETIME NOT NULL,
                        CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
                        CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
                    )
                """);
                stmt.execute("CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens(user_id)");
            }
        }
    }
}

