package com.shopverse.aiservice.tool.admin;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;

/**
 * Admin-only read-only tool for verifying SQL Server database connectivity and connection pool health.
 * Strictly sanitized: never outputs database URLs, passwords, or secret connection strings.
 * Enforces method-level ROLE_ADMIN authorization on tool execution.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class DatabaseHealthTool {

    private static final Logger log = LoggerFactory.getLogger(DatabaseHealthTool.class);
    private final DataSource dataSource;

    public DatabaseHealthTool(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Tool(description = "Check database connectivity and connection pool status. Verifies SQL Server connection liveness and pool stats without exposing credentials.")
    @PreAuthorize("hasRole('ADMIN')")
    public String checkDatabaseHealth() {
        try (Connection connection = dataSource.getConnection()) {
            boolean isValid = connection.isValid(2);
            DatabaseMetaData metaData = connection.getMetaData();
            String productName = metaData.getDatabaseProductName();
            String productVersion = metaData.getDatabaseProductVersion();

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Database Health: %s\n", isValid ? "UP" : "DOWN"));
            sb.append(String.format("Engine: %s (Version: %s)\n", productName, productVersion));

            if (dataSource instanceof HikariDataSource hikari) {
                var poolBean = hikari.getHikariPoolMXBean();
                if (poolBean != null) {
                    sb.append(String.format("Connection Pool '%s': active=%d, idle=%d, total=%d, threadsAwaiting=%d",
                            hikari.getPoolName(),
                            poolBean.getActiveConnections(),
                            poolBean.getIdleConnections(),
                            poolBean.getTotalConnections(),
                            poolBean.getThreadsAwaitingConnection()));
                }
            }
            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Database health check failed: {}", ex.getMessage());
            return "Database Health: DOWN - Connection check failed: " + ex.getMessage();
        }
    }
}
