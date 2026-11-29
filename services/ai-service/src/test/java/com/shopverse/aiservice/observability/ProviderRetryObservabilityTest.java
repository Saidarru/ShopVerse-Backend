package com.shopverse.aiservice.observability;

import com.shopverse.aiservice.exception.AiExceptionClassifier;
import com.shopverse.aiservice.resilience.AiResilienceService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Batch 7.3.1 — Provider Retry Accounting & Physical Request Observability")
class ProviderRetryObservabilityTest {

    private MeterRegistry meterRegistry;
    private AiObservabilityService observabilityService;
    private AiResilienceService resilienceService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        observabilityService = new AiObservabilityService(meterRegistry);
        // maxRetryAttempts=2, retryWaitMs=10ms, maxConcurrency=5, fallbackEnabled=true
        resilienceService = new AiResilienceService(50.0f, 10, 30, 3, 2, 10L, 5, true);
    }

    @Test
    @DisplayName("1. First attempt fails transiently; second succeeds -> 1 failure, 1 success, 1 retry, 1 logical request")
    void testFirstAttemptFailsTransientlySecondSucceeds() {
        AtomicInteger attemptCount = new AtomicInteger(0);
        Timer.Sample requestSample = observabilityService.startTimer();
        String requestOutcome = "SUCCESS";

        try {
            String result = resilienceService.executeWithResilience(
                    "customerChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1) {
                            observabilityService.recordProviderRetry("CUSTOMER", null);
                        }
                        Timer.Sample attemptSample = observabilityService.startTimer();
                        try {
                            if (attempt == 1) {
                                throw new RuntimeException("connection timeout", new SocketTimeoutException("Read timed out"));
                            }
                            observabilityService.recordProviderSuccessFallback("CUSTOMER", "gemini-3.5-flash-lite", attemptSample);
                            return "valid-reply";
                        } catch (Exception ex) {
                            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                            observabilityService.recordProviderFailure("CUSTOMER", null, errorInfo.errorType().name(), attemptSample);
                            throw ex;
                        }
                    },
                    () -> "fallback-reply"
            );
            assertThat(result).isEqualTo("valid-reply");
        } catch (Exception ex) {
            requestOutcome = "FAILURE";
        } finally {
            observabilityService.recordRequest("CUSTOMER", requestOutcome, requestSample);
        }

        assertThat(attemptCount.get()).isEqualTo(2);

        // Logical request: exactly 1 success
        Counter logicalReq = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        assertThat(logicalReq).isNotNull();
        assertThat(logicalReq.count()).isEqualTo(1.0);

        // Physical provider attempts: 1 failure and 1 success
        Counter provFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "FAILURE")
                .counter();
        Counter provSucc = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        assertThat(provFail).isNotNull();
        assertThat(provFail.count()).isEqualTo(1.0);
        assertThat(provSucc).isNotNull();
        assertThat(provSucc.count()).isEqualTo(1.0);

        // Provider retries: exactly 1 retry recorded
        Counter retries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES)
                .tag("agent_type", "CUSTOMER")
                .counter();
        assertThat(retries).isNotNull();
        assertThat(retries.count()).isEqualTo(1.0);

        // Error categorized as NETWORK_TIMEOUT
        Counter err = meterRegistry.find(AiObservabilityService.METRIC_ERRORS)
                .tag("agent_type", "CUSTOMER")
                .tag("error_type", "NETWORK_TIMEOUT")
                .counter();
        assertThat(err).isNotNull();
        assertThat(err.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("2. Both attempts fail -> 2 provider failures, 1 retry, 1 logical failure, no duplicate terminal count")
    void testBothAttemptsFail() {
        AtomicInteger attemptCount = new AtomicInteger(0);
        Timer.Sample requestSample = observabilityService.startTimer();
        String requestOutcome = "SUCCESS";

        try {
            resilienceService.executeWithResilience(
                    "customerChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1) {
                            observabilityService.recordProviderRetry("CUSTOMER", null);
                        }
                        Timer.Sample attemptSample = observabilityService.startTimer();
                        try {
                            throw new RuntimeException("network down", new SocketTimeoutException("connect timed out"));
                        } catch (Exception ex) {
                            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                            observabilityService.recordProviderFailure("CUSTOMER", null, errorInfo.errorType().name(), attemptSample);
                            throw ex;
                        }
                    },
                    null // No fallback -> throws exception out
            );
        } catch (Exception ex) {
            requestOutcome = "FAILURE";
            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
            // Outer catch should NOT re-record provider failure because attemptCount > 0
            if (attemptCount.get() == 0) {
                observabilityService.recordError("CUSTOMER", errorInfo.errorType().name());
            }
        } finally {
            observabilityService.recordRequest("CUSTOMER", requestOutcome, requestSample);
        }

        assertThat(attemptCount.get()).isEqualTo(2);

        // Logical request: exactly 1 failure
        Counter logicalReq = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "FAILURE")
                .counter();
        assertThat(logicalReq).isNotNull();
        assertThat(logicalReq.count()).isEqualTo(1.0);

        // Physical provider attempts: exactly 2 failures (no triple counting!)
        Counter provFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "FAILURE")
                .counter();
        assertThat(provFail).isNotNull();
        assertThat(provFail.count()).isEqualTo(2.0);

        // Provider retries: 1 retry
        Counter retries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES)
                .tag("agent_type", "CUSTOMER")
                .counter();
        assertThat(retries).isNotNull();
        assertThat(retries.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("3. First attempt succeeds without retry -> 1 provider success, 0 retries, 1 logical success")
    void testFirstAttemptSucceedsWithoutRetry() {
        AtomicInteger attemptCount = new AtomicInteger(0);
        Timer.Sample requestSample = observabilityService.startTimer();
        String requestOutcome = "SUCCESS";

        try {
            resilienceService.executeWithResilience(
                    "customerChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1) {
                            observabilityService.recordProviderRetry("CUSTOMER", null);
                        }
                        Timer.Sample attemptSample = observabilityService.startTimer();
                        try {
                            observabilityService.recordProviderSuccessFallback("CUSTOMER", "gemini-3.5-flash-lite", attemptSample);
                            return "first-try-success";
                        } catch (Exception ex) {
                            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                            observabilityService.recordProviderFailure("CUSTOMER", null, errorInfo.errorType().name(), attemptSample);
                            throw ex;
                        }
                    },
                    () -> "fallback"
            );
        } finally {
            observabilityService.recordRequest("CUSTOMER", requestOutcome, requestSample);
        }

        assertThat(attemptCount.get()).isEqualTo(1);

        Counter provSucc = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        assertThat(provSucc).isNotNull();
        assertThat(provSucc.count()).isEqualTo(1.0);

        // Retries counter should not exist
        Counter retries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES).counter();
        assertThat(retries).isNull();
    }

    @Test
    @DisplayName("4. Circuit breaker is open -> 0 physical provider invocations, CIRCUIT_OPEN error recorded")
    void testCircuitBreakerIsOpen() {
        // Pre-trip the circuit breaker by configuring a tiny failure threshold
        AiResilienceService testResilience = new AiResilienceService(50.0f, 2, 60, 1, 1, 10L, 5, true);

        // Fail 2 calls to trip circuit breaker into OPEN
        for (int i = 0; i < 2; i++) {
            try {
                testResilience.executeWithResilience(
                        "tripOp",
                        () -> { throw new RuntimeException(new SocketTimeoutException("timeout")); },
                        null
                );
            } catch (Exception ignored) {}
        }
        assertThat(testResilience.getCircuitBreaker().getState().name()).isEqualTo("OPEN");

        AtomicInteger physicalCalls = new AtomicInteger(0);
        Timer.Sample requestSample = observabilityService.startTimer();

        String result = testResilience.executeWithResilience(
                "customerChat",
                () -> {
                    physicalCalls.incrementAndGet();
                    return "should-not-reach";
                },
                () -> {
                    observabilityService.recordError("CUSTOMER", "CIRCUIT_OPEN");
                    return "fallback-response";
                }
        );

        assertThat(result).isEqualTo("fallback-response");
        assertThat(physicalCalls.get()).isEqualTo(0); // Zero physical provider invocations!

        // Physical provider attempts must NOT be incremented
        Counter provCalls = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS).counter();
        assertThat(provCalls).isNull();

        // Circuit open error MUST be recorded
        Counter cbError = meterRegistry.find(AiObservabilityService.METRIC_ERRORS)
                .tag("agent_type", "CUSTOMER")
                .tag("error_type", "CIRCUIT_OPEN")
                .counter();
        assertThat(cbError).isNotNull();
        assertThat(cbError.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("5. Non-retryable exception does not retry -> 1 provider failure, 0 retries")
    void testNonRetryableExceptionDoesNotRetry() {
        AtomicInteger attemptCount = new AtomicInteger(0);

        try {
            resilienceService.executeWithResilience(
                    "customerChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1) {
                            observabilityService.recordProviderRetry("CUSTOMER", null);
                        }
                        Timer.Sample attemptSample = observabilityService.startTimer();
                        try {
                            throw new IllegalArgumentException("Invalid prompt syntax");
                        } catch (Exception ex) {
                            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                            observabilityService.recordProviderFailure("CUSTOMER", null, errorInfo.errorType().name(), attemptSample);
                            throw ex;
                        }
                    },
                    null
            );
        } catch (Exception ignored) {}

        // Must NOT have retried
        assertThat(attemptCount.get()).isEqualTo(1);

        Counter provFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("outcome", "FAILURE")
                .counter();
        assertThat(provFail).isNotNull();
        assertThat(provFail.count()).isEqualTo(1.0);

        Counter retries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES).counter();
        assertThat(retries).isNull();
    }

    @Test
    @DisplayName("6. Daily quota exhausted exception does not retry -> 1 provider failure, 0 retries")
    void testDailyQuotaExceptionDoesNotRetry() {
        AtomicInteger attemptCount = new AtomicInteger(0);

        try {
            resilienceService.executeWithResilience(
                    "customerChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1) {
                            observabilityService.recordProviderRetry("CUSTOMER", null);
                        }
                        Timer.Sample attemptSample = observabilityService.startTimer();
                        try {
                            throw new RuntimeException("RESOURCE_EXHAUSTED: Free tier daily request quota exceeded for gemini-3.6-flash");
                        } catch (Exception ex) {
                            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                            observabilityService.recordProviderFailure("CUSTOMER", null, errorInfo.errorType().name(), attemptSample);
                            throw ex;
                        }
                    },
                    null
            );
        } catch (Exception ignored) {}

        assertThat(attemptCount.get()).isEqualTo(1);

        Counter err = meterRegistry.find(AiObservabilityService.METRIC_ERRORS)
                .tag("error_type", "DAILY_QUOTA_EXHAUSTED")
                .counter();
        assertThat(err).isNotNull();
        assertThat(err.count()).isEqualTo(1.0);

        Counter retries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES).counter();
        assertThat(retries).isNull();
    }

    @Test
    @DisplayName("7. Metrics count actual physical attempts and timers accurately")
    void testMetricsCountActualAttemptsCorrectly() {
        Timer.Sample sample1 = observabilityService.startTimer();
        observabilityService.recordProviderFailure("ADMIN_OPS", "gemini-3.5-flash-lite", "NETWORK_TIMEOUT", sample1);

        observabilityService.recordProviderRetry("ADMIN_OPS", "gemini-3.5-flash-lite");

        Timer.Sample sample2 = observabilityService.startTimer();
        observabilityService.recordProviderSuccessFallback("ADMIN_OPS", "gemini-3.5-flash-lite", sample2);

        Timer failTimer = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_DURATION)
                .tag("agent_type", "ADMIN_OPS")
                .tag("outcome", "FAILURE")
                .timer();
        Timer succTimer = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_DURATION)
                .tag("agent_type", "ADMIN_OPS")
                .tag("outcome", "SUCCESS")
                .timer();

        assertThat(failTimer).isNotNull();
        assertThat(failTimer.count()).isEqualTo(1L);

        assertThat(succTimer).isNotNull();
        assertThat(succTimer.count()).isEqualTo(1L);

        Counter retryCounter = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES)
                .tag("agent_type", "ADMIN_OPS")
                .counter();
        assertThat(retryCounter).isNotNull();
        assertThat(retryCounter.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("8. No duplicate terminal outcome: Terminal failure is recorded exactly once per physical attempt")
    void testNoDuplicateTerminalOutcome() {
        AtomicInteger attemptCount = new AtomicInteger(0);
        Timer.Sample requestSample = observabilityService.startTimer();
        String requestOutcome = "SUCCESS";

        try {
            resilienceService.executeWithResilience(
                    "adminChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1) {
                            observabilityService.recordProviderRetry("ADMIN_OPS", null);
                        }
                        Timer.Sample attemptSample = observabilityService.startTimer();
                        try {
                            throw new RuntimeException("Simulated socket timeout", new SocketTimeoutException("Read timed out"));
                        } catch (Exception ex) {
                            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                            observabilityService.recordProviderFailure("ADMIN_OPS", null, errorInfo.errorType().name(), attemptSample);
                            throw ex;
                        }
                    },
                    null
            );
        } catch (Exception ex) {
            requestOutcome = "FAILURE";
            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
            // In AdminAgentService outer catch:
            if (attemptCount.get() == 0) {
                observabilityService.recordError("ADMIN_OPS", errorInfo.errorType().name());
            }
        } finally {
            observabilityService.recordRequest("ADMIN_OPS", requestOutcome, requestSample);
        }

        // Exactly 2 physical failures recorded (1 per attempt), not 3!
        Counter provFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "ADMIN_OPS")
                .tag("outcome", "FAILURE")
                .counter();
        assertThat(provFail.count()).isEqualTo(2.0);

        // Exactly 1 logical request failure recorded
        Counter logicalReq = meterRegistry.find(AiObservabilityService.METRIC_REQUESTS)
                .tag("agent_type", "ADMIN_OPS")
                .tag("outcome", "FAILURE")
                .counter();
        assertThat(logicalReq.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("9. Concurrent requests do not mix request metadata across threads")
    void testConcurrentRequestsDoNotMixRequestMetadata() throws Exception {
        int threads = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threads);

        for (int i = 0; i < threads; i++) {
            final boolean isCustomer = (i % 2 == 0);
            executor.submit(() -> {
                try {
                    startLatch.await();
                    String agent = isCustomer ? "CUSTOMER" : "ADMIN_OPS";
                    AtomicInteger attempts = new AtomicInteger(0);
                    Timer.Sample reqSample = observabilityService.startTimer();
                    try {
                        resilienceService.executeWithResilience(
                                "concurrentOp",
                                () -> {
                                    int att = attempts.incrementAndGet();
                                    if (att > 1) {
                                        observabilityService.recordProviderRetry(agent, null);
                                    }
                                    Timer.Sample attSample = observabilityService.startTimer();
                                    try {
                                        if (att == 1 && isCustomer) {
                                            // Customer fails once and retries
                                            throw new RuntimeException(new SocketTimeoutException("transient"));
                                        }
                                        observabilityService.recordProviderSuccessFallback(agent, "gemini-3.5-flash-lite", attSample);
                                        return "ok";
                                    } catch (Exception ex) {
                                        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);
                                        observabilityService.recordProviderFailure(agent, null, info.errorType().name(), attSample);
                                        throw ex;
                                    }
                                },
                                () -> "fallback"
                        );
                        observabilityService.recordRequest(agent, "SUCCESS", reqSample);
                    } catch (Exception e) {
                        observabilityService.recordRequest(agent, "FAILURE", reqSample);
                    }
                } catch (Exception ignored) {
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean completed = doneLatch.await(5, TimeUnit.SECONDS);
        executor.shutdown();
        assertThat(completed).isTrue();

        // 3 Customer requests ran: each had 1 failure + 1 retry success = 3 failures, 3 successes, 3 retries, 3 logical successes
        Counter custSucc = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "SUCCESS")
                .counter();
        Counter custFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "CUSTOMER")
                .tag("outcome", "FAILURE")
                .counter();
        Counter custRetries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES)
                .tag("agent_type", "CUSTOMER")
                .counter();

        assertThat(custSucc.count()).isEqualTo(3.0);
        assertThat(custFail.count()).isEqualTo(3.0);
        assertThat(custRetries.count()).isEqualTo(3.0);

        // 3 Admin requests ran: each succeeded on first attempt = 3 successes, 0 failures, 0 retries
        Counter adminSucc = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "ADMIN_OPS")
                .tag("outcome", "SUCCESS")
                .counter();
        Counter adminFail = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_REQUESTS)
                .tag("agent_type", "ADMIN_OPS")
                .tag("outcome", "FAILURE")
                .counter();
        Counter adminRetries = meterRegistry.find(AiObservabilityService.METRIC_PROVIDER_RETRIES)
                .tag("agent_type", "ADMIN_OPS")
                .counter();

        assertThat(adminSucc.count()).isEqualTo(3.0);
        assertThat(adminFail).isNull();
        assertThat(adminRetries).isNull();
    }
}
