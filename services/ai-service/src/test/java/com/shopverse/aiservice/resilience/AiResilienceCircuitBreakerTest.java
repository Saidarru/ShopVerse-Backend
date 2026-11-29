package com.shopverse.aiservice.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("AI Resilience Service & Circuit Breaker Tests")
class AiResilienceCircuitBreakerTest {

    private AiResilienceService resilienceService;

    @BeforeEach
    void setUp() {
        // failureRateThreshold=50%, slidingWindowSize=4, waitDurationOpen=1s, permittedHalfOpen=2, retry=1, concurrency=2
        resilienceService = new AiResilienceService(50.0f, 4, 1, 2, 1, 10L, 2, true);
    }

    @Test
    @DisplayName("Should start in CLOSED state and execute successful calls")
    void shouldStartInClosedStateAndExecuteSuccessfully() {
        CircuitBreaker cb = resilienceService.getCircuitBreaker();
        assertThat(cb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);

        String result = resilienceService.executeWithResilience(
                "testOp",
                () -> "success",
                () -> "fallback"
        );

        assertThat(result).isEqualTo("success");
        assertThat(cb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(resilienceService.getAvailableConcurrencyPermits()).isEqualTo(2);
    }

    @Test
    @DisplayName("Should transition from CLOSED to OPEN after failure rate exceeded")
    void shouldTransitionToOpenAfterFailures() {
        CircuitBreaker cb = resilienceService.getCircuitBreaker();

        // 4 failed calls with SocketTimeoutException (recorded by circuit breaker)
        for (int i = 0; i < 4; i++) {
            try {
                resilienceService.executeWithResilience(
                        "failOp",
                        () -> {
                            throw new RuntimeException("connection timeout", new SocketTimeoutException("read timed out"));
                        },
                        () -> "fallback-triggered"
                );
            } catch (Exception ignored) {
            }
        }

        // Circuit breaker should now be OPEN
        assertThat(cb.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Subsequent call triggers fast fallback via CallNotPermittedException without calling supplier
        AtomicInteger supplierCalled = new AtomicInteger(0);
        String openResult = resilienceService.executeWithResilience(
                "fastFailOp",
                () -> {
                    supplierCalled.incrementAndGet();
                    return "should-not-run";
                },
                () -> "open-fallback"
        );

        assertThat(openResult).isEqualTo("open-fallback");
        assertThat(supplierCalled.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should NOT count client or validation errors towards circuit breaker failure rate")
    void shouldNotCountValidationErrorsTowardsFailureRate() {
        CircuitBreaker cb = resilienceService.getCircuitBreaker();

        for (int i = 0; i < 5; i++) {
            try {
                resilienceService.executeWithResilience(
                        "validationOp",
                        () -> {
                            throw new IllegalArgumentException("invalid prompt parameter");
                        },
                        null
                );
            } catch (IllegalArgumentException ignored) {
            }
        }

        // Circuit breaker must remain CLOSED because validation errors are ignored
        assertThat(cb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("Should bound concurrency and release permits in finally block")
    void shouldBoundConcurrencyAndReleasePermits() throws InterruptedException {
        assertThat(resilienceService.getAvailableConcurrencyPermits()).isEqualTo(2);

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(1);

        Thread t1 = new Thread(() -> {
            resilienceService.executeWithResilience(
                    "concurrentOp",
                    () -> {
                        startLatch.countDown();
                        try {
                            doneLatch.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return "done";
                    },
                    () -> "fallback"
            );
        });

        t1.start();
        assertThat(startLatch.await(2, TimeUnit.SECONDS)).isTrue();

        // One permit is actively held
        assertThat(resilienceService.getAvailableConcurrencyPermits()).isEqualTo(1);

        doneLatch.countDown();
        t1.join(2000);

        // Permit is guaranteed released in finally block
        assertThat(resilienceService.getAvailableConcurrencyPermits()).isEqualTo(2);
    }
}
