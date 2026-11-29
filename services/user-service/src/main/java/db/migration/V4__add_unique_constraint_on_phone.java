package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.Statement;

/**
 * Flyway Java Migration V4:
 * Adds a unique index on the phone column across both Microsoft SQL Server and in-memory H2.
 * - On Microsoft SQL Server: creates a filtered unique index (WHERE phone IS NOT NULL) so multiple NULLs are allowed.
 * - On H2/PostgreSQL: standard unique index allows multiple NULLs by default per ANSI SQL.
 */
public class V4__add_unique_constraint_on_phone extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String dbProduct = conn.getMetaData().getDatabaseProductName().toLowerCase();

        try (Statement stmt = conn.createStatement()) {
            if (dbProduct.contains("microsoft") || dbProduct.contains("sql server")) {
                stmt.execute("CREATE UNIQUE NONCLUSTERED INDEX uq_users_phone ON users(phone) WHERE phone IS NOT NULL");
            } else {
                stmt.execute("CREATE UNIQUE INDEX uq_users_phone ON users(phone)");
            }
        }
    }
}
