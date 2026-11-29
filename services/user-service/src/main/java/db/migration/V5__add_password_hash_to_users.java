package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Statement;

/**
 * Flyway Java Migration V5:
 * Adds password_hash column to the users table for secure authentication.
 * Uses a valid BCrypt hash placeholder for any existing rows to enforce NOT NULL.
 */
public class V5__add_password_hash_to_users extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        try (Statement stmt = context.getConnection().createStatement()) {
            stmt.execute("ALTER TABLE users ADD password_hash VARCHAR(255) NULL");
            stmt.execute("UPDATE users SET password_hash = '$2a$12$eACCYoNOHEqgkZddBx2guOGW3PnOBgtG3DwUzwhie3GQ27.AYXOeG' WHERE password_hash IS NULL");
            stmt.execute("ALTER TABLE users ALTER COLUMN password_hash VARCHAR(255) NOT NULL");
        }
    }
}

