package com.shopverse.aiservice.tool.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class PrometheusQueryToolTest {

    private PrometheusQueryTool tool;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        tool = new PrometheusQueryTool("http://localhost:9090", RestClient.builder().build(), objectMapper);
    }

    @Test
    @DisplayName("Should approve valid PromQL metric roots from allowlist")
    void isQueryAllowed_approvedMetrics() {
        assertThat(tool.isQueryAllowed("up")).isTrue();
        assertThat(tool.isQueryAllowed("up{job='order-service'}")).isTrue();
        assertThat(tool.isQueryAllowed("jvm_memory_used_bytes")).isTrue();
        assertThat(tool.isQueryAllowed("hikaricp_connections_active")).isTrue();
        assertThat(tool.isQueryAllowed("rate(http_server_requests_seconds_count[5m])")).isTrue();
    }

    @Test
    @DisplayName("Should reject unapproved or malicious PromQL expressions")
    void isQueryAllowed_rejectsUnapproved() {
        assertThat(tool.isQueryAllowed("arbitrary_custom_metric")).isFalse();
        assertThat(tool.isQueryAllowed("secrets_passwords_total")).isFalse();
        assertThat(tool.isQueryAllowed("system_env_tokens")).isFalse();
    }

    @Test
    @DisplayName("Query with unapproved metric should return rejection message without network call")
    void query_unapprovedMetric_returnsRejection() {
        String result = tool.query("malicious_metric_probe");
        assertThat(result).contains("is not in the approved allowlist");
    }

    @Test
    @DisplayName("Query with blank expression should return validation message")
    void query_blankExpression_returnsValidationMessage() {
        assertThat(tool.query("")).isEqualTo("PromQL query expression must not be blank.");
        assertThat(tool.query(null)).isEqualTo("PromQL query expression must not be blank.");
    }
}
