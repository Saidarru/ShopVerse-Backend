package com.shopverse.aiservice.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Phase 7.2 — AI Observability & Token Usage Unit Tests")
class AiObservabilityServiceTest {

    private MeterRegistry meterRegistry;
    private AiObservabilityService observabilityService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        observabilityService = new AiObservabilityService(meterRegistry);
    }

    @Test
    @DisplayName("1. Prompt token extraction accurately records in tokens counter")
    void testPromptTokenExtraction() {
        ChatResponse mockResponse = mock(ChatResponse.class);
        ChatResponseMetadata meta = mock(ChatResponseMetadata.class);
        Usage usage = mock(Usage.class);

        when(mockResponse.getMetadata()).thenReturn(meta);
        when(meta.getModel()).thenReturn("gemini-3.5-flash-lite");
        when(meta.getUsage()).thenReturn(usage);
        when(usage.getPromptTokens()).thenReturn(142);
        when(usage.getCompletionTokens()).thenReturn(0);
        when(usage.getTotalTokens()).thenReturn(0);

        Timer.Sample sample = observabilityService.startTimer();
        observabilityService.recordProviderSuccess("CUSTOMER", mockResponse, sample);

        Counter promptTokens = meterRegistry.find(AiObservabilityService.METRIC_TOKENS)
                .tag("agent_type", "CUSTOMER")
                .tag("model", "gemini-3.5-flash-lite")
                .tag("token_type", "PROMPT")
                .counter();

        assertThat(promptTokens).isNotNull();
        assertThat(promptTokens.count()).isEqualTo(142.0);
    }

    @Test
    @DisplayName("2. Completion token extraction accurately records in tokens counter")
    void testCompletionTokenExtraction() {
        ChatResponse mockResponse = mock(ChatResponse.class);
        ChatResponseMetadata meta = mock(ChatResponseMetadata.class);
        Usage usage = mock(Usage.class);

        when(mockResponse.getMetadata()).thenReturn(meta);
        when(meta.getModel()).thenReturn("gemini-3.5-flash-lite");
        when(meta.getUsage()).thenReturn(usage);
        when(usage.getPromptTokens()).thenReturn(0);
        when(usage.getCompletionTokens()).thenReturn(88);
        when(usage.getTotalTokens()).thenReturn(0);

        Timer.Sample sample = observabilityService.startTimer();
        observabilityService.recordProviderSuccess("CUSTOMER", mockResponse, sample);

        Counter completionTokens = meterRegistry.find(AiObservabilityService.METRIC_TOKENS)
                .tag("agent_type", "CUSTOMER")
                .tag("model", "gemini-3.5-flash-lite")
                .tag("token_type", "COMPLETION")
                .counter();

        assertThat(completionTokens).isNotNull();
        assertThat(completionTokens.count()).isEqualTo(88.0);
    }

    @Test
    @DisplayName("3. Total token extraction accurately records in tokens counter")
    void testTotalTokenExtraction() {
        ChatResponse mockResponse = mock(ChatResponse.class);
        ChatResponseMetadata meta = mock(ChatResponseMetadata.class);
        Usage usage = mock(Usage.class);

        when(mockResponse.getMetadata()).thenReturn(meta);
        when(meta.getModel()).thenReturn("gemini-3.5-flash-lite");
        when(meta.getUsage()).thenReturn(usage);
        when(usage.getPromptTokens()).thenReturn(100);
        when(usage.getCompletionTokens()).thenReturn(50);
        when(usage.getTotalTokens()).thenReturn(150);

        Timer.Sample sample = observabilityService.startTimer();
        observabilityService.recordProviderSuccess("CUSTOMER", mockResponse, sample);

        Counter totalTokens = meterRegistry.find(AiObservabilityService.METRIC_TOKENS)
                .tag("agent_type", "CUSTOMER")
                .tag("model", "gemini-3.5-flash-lite")
                .tag("token_type", "TOTAL")
                .counter();

        assertThat(totalTokens).isNotNull();
        assertThat(totalTokens.count()).isEqualTo(150.0);
    }

    @Test
    @DisplayName("4. Missing usage metadata safely handled without fabricating token values")
    void testMissingUsageMetadataSafelyHandled() {
        ChatResponse mockResponse = mock(ChatResponse.class);
        ChatResponseMetadata meta = mock(ChatResponseMetadata.class);

        when(mockResponse.getMetadata()).thenReturn(meta);
        when(meta.getModel()).thenReturn("gemini-3.5-flash-lite");
        when(meta.getUsage()).thenReturn(null); // Provider returned no usage block

        Timer.Sample sample = observabilityService.startTimer();
        observabilityService.recordProviderSuccess("CUSTOMER", mockResponse, sample);

        // Counter for tokens should NOT have been registered or incremented
        Counter tokens = meterRegistry.find(AiObservabilityService.METRIC_TOKENS)
                .counter();
        assertThat(tokens).isNull();

        // But provider request counter MUST have recorded success
        Counter providerReq = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        assertThat(providerReq).isNotNull();
        assertThat(providerReq.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("5. Multiple provider attempts do not double-count logical customer requests")
    void testMultipleProviderAttemptsWithoutLogicalDoubleCounting() {
        // Simulate 1 logical customer request that required 2 provider attempts (1 retry on transient error)
        Timer.Sample reqSample = observabilityService.startTimer();

        // Attempt 1: Failed
        Timer.Sample attempt1Sample = observabilityService.startTimer();
        observabilityService.recordProviderFailure("CUSTOMER", "gemini-3.5-flash-lite", "NETWORK_TIMEOUT", attempt1Sample);

        // Attempt 2: Succeeded
        Timer.Sample attempt2Sample = observabilityService.startTimer();
        observabilityService.recordProviderSuccessFallback("CUSTOMER", "gemini-3.5-flash-lite", attempt2Sample);

        // End logical request
        observabilityService.recordRequest("CUSTOMER", "SUCCESS", reqSample);

        // Assert logical request count is exactly 1
        Counter logicalReqs = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        assertThat(logicalReqs).isNotNull();
        assertThat(logicalReqs.count()).isEqualTo(1.0);

        // Assert provider attempts count is 2 (1 failure + 1 success)
        Counter provFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("outcome", "FAILURE")
                .counter();
        Counter provSucc = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("outcome", "SUCCESS")
                .counter();
        assertThat(provFail.count()).isEqualTo(1.0);
        assertThat(provSucc.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("6. Customer and Admin metrics are partitioned by agent_type tag")
    void testCustomerAdminMetricSeparation() {
        Timer.Sample custSample = observabilityService.startTimer();
        observabilityService.recordRequest("CUSTOMER", "SUCCESS", custSample);

        Timer.Sample adminSample = observabilityService.startTimer();
        observabilityService.recordRequest("ADMIN_OPS", "SUCCESS", adminSample);

        Counter custCounter = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .counter();
        Counter adminCounter = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "ADMIN_OPS")
                .counter();

        assertThat(custCounter).isNotNull();
        assertThat(custCounter.count()).isEqualTo(1.0);

        assertThat(adminCounter).isNotNull();
        assertThat(adminCounter.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("7. Request success and failure counters increment accurately")
    void testRequestSuccessAndFailureCounters() {
        observabilityService.recordRequest("CUSTOMER", "SUCCESS", null);
        observabilityService.recordRequest("CUSTOMER", "SUCCESS", null);
        observabilityService.recordRequest("CUSTOMER", "FAILURE", null);

        Counter succCounter = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        Counter failCounter = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "FAILURE")
                .counter();

        assertThat(succCounter.count()).isEqualTo(2.0);
        assertThat(failCounter.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("8. Provider latency timer records elapsed duration")
    void testProviderLatencyTimer() {
        Timer.Sample sample = observabilityService.startTimer();
        try {
            Thread.sleep(10);
        } catch (InterruptedException ignored) {}

        observabilityService.recordProviderSuccessFallback("CUSTOMER", "gemini-3.5-flash-lite", sample);

        Timer timer = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_DURATION)
                .tag("agent_type", "CUSTOMER")
                .tag("model", "gemini-3.5-flash-lite")
                .tag("outcome", "SUCCESS")
                .timer();

        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1L);
        assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isGreaterThanOrEqualTo(5.0);
    }

    @Test
    @DisplayName("9. RAG duration and failure counters handle SUCCESS, EMPTY, TIMEOUT, and FAILURE")
    void testRagDurationAndFailureCounters() {
        observabilityService.recordRagRetrieval("SUCCESS", 5, observabilityService.startTimer());
        observabilityService.recordRagRetrieval("EMPTY", 0, observabilityService.startTimer());
        observabilityService.recordRagRetrieval("TIMEOUT", 0, observabilityService.startTimer());
        observabilityService.recordRagRetrieval("FAILURE", 0, observabilityService.startTimer());

        Timer successTimer = meterRegistry.find(AiObservabilityService.METRIC_RAG_DURATION)
                .tag("outcome", "SUCCESS")
                .timer();
        Timer emptyTimer = meterRegistry.find(AiObservabilityService.METRIC_RAG_DURATION)
                .tag("outcome", "EMPTY")
                .timer();
        Timer timeoutTimer = meterRegistry.find(AiObservabilityService.METRIC_RAG_DURATION)
                .tag("outcome", "TIMEOUT")
                .timer();
        Timer failureTimer = meterRegistry.find(AiObservabilityService.METRIC_RAG_DURATION)
                .tag("outcome", "FAILURE")
                .timer();

        assertThat(successTimer).isNotNull();
        assertThat(emptyTimer).isNotNull();
        assertThat(timeoutTimer).isNotNull();
        assertThat(failureTimer).isNotNull();
    }

    @Test
    @DisplayName("10. Tool execution duration and outcome recording")
    void testToolExecutionDurationAndOutcome() {
        Timer.Sample sample = observabilityService.startTimer();
        observabilityService.recordToolExecution("searchProducts", "SUCCESS", sample);
        observabilityService.recordToolExecution("lookupOrder", "BUDGET_EXCEEDED", null);

        Timer toolTimer = meterRegistry.find(AiObservabilityService.METRIC_TOOL_DURATION)
                .tag("tool", "searchProducts")
                .tag("outcome", "SUCCESS")
                .timer();
        Counter toolInvocations = meterRegistry.find(AiObservabilityService.METRIC_TOOL_INVOCATIONS)
                .tag("tool", "lookupOrder")
                .tag("outcome", "BUDGET_EXCEEDED")
                .counter();

        assertThat(toolTimer).isNotNull();
        assertThat(toolTimer.count()).isEqualTo(1L);

        assertThat(toolInvocations).isNotNull();
        assertThat(toolInvocations.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("11. MCP request metrics recording with endpoint, method, and outcome")
    void testMcpRequestMetrics() {
        Timer.Sample sample1 = observabilityService.startTimer();
        observabilityService.recordMcpRequest("CUSTOMER", "POST", "SUCCESS", sample1);

        Timer.Sample sample2 = observabilityService.startTimer();
        observabilityService.recordMcpRequest("ADMIN", "POST", "REJECTED", sample2);

        Counter mcpSuccess = meterRegistry.find(AiObservabilityService.METRIC_MCP_REQUESTS)
                .tag("endpoint", "CUSTOMER")
                .tag("method", "POST")
                .tag("outcome", "SUCCESS")
                .counter();
        Counter mcpRejected = meterRegistry.find(AiObservabilityService.METRIC_MCP_REQUESTS)
                .tag("endpoint", "ADMIN")
                .tag("method", "POST")
                .tag("outcome", "REJECTED")
                .counter();

        assertThat(mcpSuccess).isNotNull();
        assertThat(mcpSuccess.count()).isEqualTo(1.0);

        assertThat(mcpRejected).isNotNull();
        assertThat(mcpRejected.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("22. Low-cardinality metric tags: No sensitive user, conversation, or prompt tags exist")
    void testLowCardinalityMetricTags() {
        // Record various operations
        observabilityService.recordRequest("CUSTOMER", "SUCCESS", observabilityService.startTimer());
        observabilityService.recordTokens("CUSTOMER", "gemini-3.5-flash-lite", 100, 50, 150);
        observabilityService.recordError("CUSTOMER", "DAILY_QUOTA_EXHAUSTED");
        observabilityService.recordToolExecution("searchProducts", "SUCCESS", observabilityService.startTimer());
        observabilityService.recordMcpRequest("CUSTOMER", "POST", "SUCCESS", observabilityService.startTimer());

        Set<String> forbiddenTagKeys = Set.of(
                "userId", "user_id", "user",
                "conversationId", "conversation_id", "session_id", "sessionId",
                "prompt", "message", "query", "orderId", "order_id",
                "exception", "error_message"
        );

        for (Meter meter : meterRegistry.getMeters()) {
            for (Tag tag : meter.getId().getTags()) {
                assertThat(forbiddenTagKeys)
                        .withFailMessage("Meter [%s] contains high-cardinality or sensitive tag key [%s]",
                                meter.getId().getName(), tag.getKey())
                        .doesNotContain(tag.getKey());
            }
        }
    }
}
