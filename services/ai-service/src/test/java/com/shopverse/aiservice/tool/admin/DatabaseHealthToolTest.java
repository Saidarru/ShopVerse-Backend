package com.shopverse.aiservice.tool.admin;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatabaseHealthToolTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private DatabaseMetaData metaData;

    @Test
    @DisplayName("Should report database health UP with metadata and sanitized output")
    void checkDatabaseHealth_success() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(anyInt())).thenReturn(true);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("Microsoft SQL Server");
        when(metaData.getDatabaseProductVersion()).thenReturn("16.00.4135");

        DatabaseHealthTool tool = new DatabaseHealthTool(dataSource);
        String result = tool.checkDatabaseHealth();

        assertThat(result).contains("Database Health: UP");
        assertThat(result).contains("Engine: Microsoft SQL Server (Version: 16.00.4135)");

        // Security check: must NEVER reveal passwords, jdbc urls, or credentials
        assertThat(result).doesNotContain("password");
        assertThat(result).doesNotContain("jdbc:sqlserver");
        assertThat(result).doesNotContain("52079");
    }

    @Test
    @DisplayName("Should include Hikari pool statistics when DataSource is HikariDataSource")
    void checkDatabaseHealth_withHikariStats() throws SQLException {
        HikariDataSource hikariDataSource = mock(HikariDataSource.class);
        HikariPoolMXBean poolBean = mock(HikariPoolMXBean.class);

        when(hikariDataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(anyInt())).thenReturn(true);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("Microsoft SQL Server");
        when(metaData.getDatabaseProductVersion()).thenReturn("16.0");

        when(hikariDataSource.getHikariPoolMXBean()).thenReturn(poolBean);
        when(hikariDataSource.getPoolName()).thenReturn("AiServiceHikariPool");
        when(poolBean.getActiveConnections()).thenReturn(2);
        when(poolBean.getIdleConnections()).thenReturn(3);
        when(poolBean.getTotalConnections()).thenReturn(5);
        when(poolBean.getThreadsAwaitingConnection()).thenReturn(0);

        DatabaseHealthTool tool = new DatabaseHealthTool(hikariDataSource);
        String result = tool.checkDatabaseHealth();

        assertThat(result).contains("Database Health: UP");
        assertThat(result).contains("Connection Pool 'AiServiceHikariPool': active=2, idle=3, total=5, threadsAwaiting=0");
    }

    @Test
    @DisplayName("Should report database health DOWN when connection fails")
    void checkDatabaseHealth_connectionFailure() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("Network packet transmission failed"));

        DatabaseHealthTool tool = new DatabaseHealthTool(dataSource);
        String result = tool.checkDatabaseHealth();

        assertThat(result).contains("Database Health: DOWN");
        assertThat(result).contains("Connection check failed: Network packet transmission failed");
    }
}
