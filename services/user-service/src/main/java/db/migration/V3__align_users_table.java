package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Flyway Java Migration V3:
 * Safely aligns the users table columns across both Microsoft SQL Server and in-memory H2:
 * id, name, email, phone, role, status, created_at, updated_at, modified_by.
 *
 * Automatically detects the database dialect:
 * - On Microsoft SQL Server, queries sys.default_constraints to dynamically drop unnamed default constraints
 *   on created_at and updated_at before modifying them to DATETIME.
 * - On H2, executes standard ALTER COLUMN statements.
 */
public class V3__align_users_table extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String dbProduct = conn.getMetaData().getDatabaseProductName().toLowerCase();

        try (Statement stmt = conn.createStatement()) {
            // 1. Add new columns
            stmt.execute("ALTER TABLE users ADD name VARCHAR(255) NULL");
            stmt.execute("ALTER TABLE users ADD phone VARCHAR(20) NULL");
            stmt.execute("ALTER TABLE users ADD modified_by VARCHAR(100) NULL");

            // 2. Migrate existing data from old columns (full_name -> name, phone_number -> phone)
            stmt.execute("UPDATE users SET name = full_name WHERE name IS NULL");
            stmt.execute("UPDATE users SET phone = phone_number WHERE phone IS NULL");
            stmt.execute("UPDATE users SET modified_by = 'system' WHERE modified_by IS NULL");

            // 3. Enforce NOT NULL constraints on new columns
            stmt.execute("ALTER TABLE users ALTER COLUMN name VARCHAR(255) NOT NULL");
            stmt.execute("ALTER TABLE users ALTER COLUMN modified_by VARCHAR(100) NOT NULL");

            // 4. Drop obsolete columns (password_hash, full_name, phone_number)
            stmt.execute("ALTER TABLE users DROP COLUMN password_hash");
            stmt.execute("ALTER TABLE users DROP COLUMN full_name");
            stmt.execute("ALTER TABLE users DROP COLUMN phone_number");

            // 5. Dynamic default constraint removal for Microsoft SQL Server
            if (dbProduct.contains("microsoft") || dbProduct.contains("sql server")) {
                try (ResultSet rs = stmt.executeQuery(
                        "SELECT dc.name FROM sys.default_constraints dc " +
                        "JOIN sys.columns c ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id " +
                        "WHERE dc.parent_object_id = OBJECT_ID('users') AND c.name IN ('created_at', 'updated_at')")) {
                    while (rs.next()) {
                        String constraintName = rs.getString(1);
                        try (Statement dropStmt = conn.createStatement()) {
                            dropStmt.execute("ALTER TABLE users DROP CONSTRAINT " + constraintName);
                        }
                    }
                }
            }

            // 6. Align created_at and updated_at to SQL Server DATETIME
            stmt.execute("ALTER TABLE users ALTER COLUMN created_at DATETIME NOT NULL");
            stmt.execute("ALTER TABLE users ALTER COLUMN updated_at DATETIME NOT NULL");
        }
    }
}

