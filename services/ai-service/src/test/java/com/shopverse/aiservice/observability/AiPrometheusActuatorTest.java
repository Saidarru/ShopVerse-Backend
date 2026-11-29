package com.shopverse.aiservice.observability;

import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(com.shopverse.aiservice.config.TestAiConfig.class)
@DisplayName("Phase 7.2 — Prometheus Actuator Endpoint & Metric Scrape Tests")
class AiPrometheusActuatorTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AiObservabilityService observabilityService;

    @Test
    @DisplayName("21. Prometheus scrape output formats shopverse.ai metrics cleanly")
    void testPrometheusScrapeFormatting() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        AiObservabilityService testObservability = new AiObservabilityService(registry);

        // Record a variety of events
        testObservability.recordRequest("CUSTOMER", "SUCCESS", testObservability.startTimer());
        testObservability.recordTokens("CUSTOMER", "gemini-3.5-flash-lite", 250, 75, 325);
        testObservability.recordToolExecution("searchProducts", "SUCCESS", testObservability.startTimer());
        testObservability.recordRagRetrieval("SUCCESS", 4, testObservability.startTimer());
        testObservability.recordMcpRequest("CUSTOMER", "POST", "SUCCESS", testObservability.startTimer());
        testObservability.recordProviderRetry("CUSTOMER", "gemini-3.5-flash-lite");
        testObservability.recordError("CUSTOMER", "DAILY_QUOTA_EXHAUSTED");

        String scrapeOutput = registry.scrape();

        assertThat(scrapeOutput).contains("shopverse_ai_requests_total");
        assertThat(scrapeOutput).contains("shopverse_ai_provider_retries_total");
        assertThat(scrapeOutput).contains("shopverse_ai_tokens_total");
        assertThat(scrapeOutput).contains("shopverse_ai_tool_invocations_total");
        assertThat(scrapeOutput).contains("shopverse_ai_rag_duration_seconds");
        assertThat(scrapeOutput).contains("shopverse_ai_mcp_requests_total");
        assertThat(scrapeOutput).contains("shopverse_ai_errors_total");

        // Verify tags appear in Prometheus format
        assertThat(scrapeOutput).contains("agent_type=\"CUSTOMER\"");
        assertThat(scrapeOutput).contains("model=\"gemini-3.5-flash-lite\"");
        assertThat(scrapeOutput).contains("token_type=\"PROMPT\"");
        assertThat(scrapeOutput).contains("token_type=\"COMPLETION\"");
        assertThat(scrapeOutput).contains("tool=\"searchProducts\"");
    }

    @Test
    @DisplayName("21b. GET /actuator/prometheus exposes shopverse.ai metrics over HTTP")
    void testActuatorPrometheusHttpEndpoint() throws Exception {
        // Trigger metric recording via injected bean
        observabilityService.recordRequest("CUSTOMER", "SUCCESS", null);
        observabilityService.recordTokens("CUSTOMER", "gemini-3.5-flash-lite", 100, 50, 150);

        String responseBody = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(responseBody).isNotBlank();
        assertThat(responseBody).contains("shopverse_ai_requests_total");
        assertThat(responseBody).contains("shopverse_ai_tokens_total");
    }
}
