package com.shopverse.aiservice.tool.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationLogSearchToolTest {

    @TempDir
    Path tempDir;

    private ApplicationLogSearchTool tool;

    @BeforeEach
    void setUp() {
        tool = new ApplicationLogSearchTool(tempDir.toString());
    }

    @Test
    @DisplayName("Should reject unknown service name with informative message")
    void unknownService_returnsAllowedServices() {
        String result = tool.searchApplicationLogs("unknown-service", "ERROR", 50, null);

        assertThat(result).contains("Unknown or unapproved service 'unknown-service'");
        assertThat(result).contains("api-gateway");
        assertThat(result).contains("ai-service");
    }

    @Test
    @DisplayName("Should handle missing log file gracefully")
    void missingLogFile_returnsSafeNotice() {
        String result = tool.searchApplicationLogs("order-service", "ERROR", 50, null);

        assertThat(result).contains("No log file found for service 'order-service'");
    }

    @Test
    @DisplayName("Should read existing log file and filter by level and keyword")
    void existingLogFile_filtersByLevelAndKeyword() throws IOException {
        Path logFile = tempDir.resolve("order-service-error.log");
        String content = """
                2026-11-16 10:00:00 [main] INFO  c.s.o.OrderService - Starting service
                2026-11-16 10:01:00 [http-1] ERROR c.s.o.OrderController - Failed to process order #1002: Inventory timeout
                2026-11-16 10:02:00 [http-2] ERROR c.s.o.PaymentClient - Payment failed for order #1003
                2026-11-16 10:03:00 [http-3] WARN  c.s.o.OrderController - Slow query detected
                """;
        Files.writeString(logFile, content);

        String result = tool.searchApplicationLogs("order-service", "ERROR", 50, "Inventory");

        assertThat(result).contains("Matched: 1 lines");
        assertThat(result).contains("Failed to process order #1002: Inventory timeout");
        assertThat(result).doesNotContain("Payment failed for order #1003");
    }

    @Test
    @DisplayName("Should redact sensitive tokens and passwords from log lines")
    void sensitiveData_isRedacted() throws IOException {
        Path logFile = tempDir.resolve("api-gateway-error.log");
        String content = """
                2026-11-16 11:00:00 [http-nio] ERROR c.s.g.AuthFilter - Auth failure with Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.dummy.signature
                2026-11-16 11:01:00 [http-nio] ERROR c.s.g.DbConfig - Connection failed with password=superSecretPassword123
                """;
        Files.writeString(logFile, content);

        String result = tool.searchApplicationLogs("api-gateway", "ERROR", 50, null);

        assertThat(result).doesNotContain("eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.dummy.signature");
        assertThat(result).doesNotContain("superSecretPassword123");
        assertThat(result).contains("Bearer [REDACTED]");
        assertThat(result).contains("password=[REDACTED]");
    }
}
