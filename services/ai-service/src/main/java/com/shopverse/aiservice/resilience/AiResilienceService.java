package com.shopverse.aiservice.resilience;

import com.shopverse.aiservice.exception.AiExceptionClassifier;
import com.shopverse.aiservice.exception.AiProviderException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Enterprise Resilience and Concurrency Coordinator for Google Gemini interactions.
 *
 * Implements:
 * 1. Resilience4j CircuitBreaker with precise failure classification (ignores validation/daily quota errors).
 * 2. Resilience4j Retry for transient network glitches (bounded to max 2 attempts, no infinite loops).
 * 3. Bounded Concurrency Semaphore preventing servlet thread and connection pool starvation.
 * 4. Deterministic resource cleanup releasing permits in finally blocks.
 */
@Service
public class AiResilienceService {

    private static final Logger log = LoggerFactory.getLogger(AiResilienceService.class);

    private final CircuitBreaker circuitBreaker;
    private final Retry retry;
    private final Semaphore concurrencySemaphore;
    private final boolean fallbackEnabled;
    private final int maxConcurrency;

    public AiResilienceService(
            @Value("${shopverse.ai.resilience.circuit-breaker.failure-rate-threshold:50}") float failureRateThreshold,
            @Value("${shopverse.ai.resilience.circuit-breaker.sliding-window-size:10}") int slidingWindowSize,
            @Value("${shopverse.ai.resilience.circuit-breaker.wait-duration-in-open-state-seconds:30}") int waitDurationOpenSeconds,
            @Value("${shopverse.ai.resilience.circuit-breaker.permitted-calls-in-half-open:3}") int permittedHalfOpen,
            @Value("${shopverse.ai.resilience.retry.max-attempts:2}") int maxRetryAttempts,
            @Value("${shopverse.ai.resilience.retry.wait-duration-ms:1000}") long retryWaitMs,
            @Value("${shopverse.ai.provider.max-concurrency:10}") int maxConcurrency,
            @Value("${shopverse.ai.provider.fallback.enabled:true}") boolean fallbackEnabled) {

        this.fallbackEnabled = fallbackEnabled;
        this.maxConcurrency = Math.max(1, maxConcurrency);
        this.concurrencySemaphore = new Semaphore(this.maxConcurrency, true);

        CircuitBreakerConfig cbConfig = CircuitBreakerConfig.custom()
                .failureRateThreshold(failureRateThreshold)
                .slidingWindowSize(slidingWindowSize)
                .waitDurationInOpenState(Duration.ofSeconds(waitDurationOpenSeconds))
                .permittedNumberOfCallsInHalfOpenState(permittedHalfOpen)
                .recordExceptions(
                        IOException.class,
                        SocketTimeoutException.class,
                        TimeoutException.class
                )
                .recordException(throwable -> {
                    AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(throwable);
                    return info.errorType() == AiExceptionClassifier.AiErrorType.SERVICE_UNAVAILABLE
                            || info.errorType() == AiExceptionClassifier.AiErrorType.NETWORK_TIMEOUT;
                })
                .ignoreExceptions(
                        IllegalArgumentException.class,
                        org.springframework.security.access.AccessDeniedException.class,
                        org.springframework.security.core.AuthenticationException.class
                )
                .build();

        this.circuitBreaker = CircuitBreaker.of("gemini", cbConfig);

        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(Math.max(1, maxRetryAttempts))
                .waitDuration(Duration.ofMillis(retryWaitMs))
                .retryExceptions(
                        IOException.class,
                        SocketTimeoutException.class
                )
                .retryOnException(throwable -> {
                    AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(throwable);
                    return info.shouldRetry();
                })
                .build();

        this.retry = Retry.of("gemini", retryConfig);

        log.info("Initialized AiResilienceService: maxConcurrency={}, slidingWindow={}, failureRate={}%",
                this.maxConcurrency, slidingWindowSize, failureRateThreshold);
    }

    public AiResilienceService() {
        this(50.0f, 10, 30, 3, 2, 1000L, 10, true);
    }

    /**
     * Executes an external Gemini operation protected by concurrency limits, circuit breaker, and retry.
     */
    public <T> T executeWithResilience(String operationName, Supplier<T> supplier, Supplier<T> fallbackSupplier) {
        boolean acquired = false;
        try {
            // Acquire permit with short wait to avoid queuing indefinitely
            try {
                acquired = concurrencySemaphore.tryAcquire(5, TimeUnit.SECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("Thread interrupted while awaiting concurrency permit for operation [{}]", operationName);
                if (fallbackEnabled && fallbackSupplier != null) {
                    return fallbackSupplier.get();
                }
                throw new AiProviderException("AI assistant request was interrupted.", ie);
            }

            if (!acquired) {
                log.warn("AI provider concurrency limit reached ({} permits exhausted) for operation [{}]",
                        maxConcurrency, operationName);
                if (fallbackEnabled && fallbackSupplier != null) {
                    return fallbackSupplier.get();
                }
                throw new AiProviderException("AI assistant is currently experiencing high demand. Please try again shortly.");
            }

            // Decorate supplier with CircuitBreaker and Retry
            Supplier<T> decorated = CircuitBreaker.decorateSupplier(circuitBreaker,
                    Retry.decorateSupplier(retry, supplier));

            return decorated.get();

        } catch (CallNotPermittedException cnpe) {
            log.warn("Gemini circuit breaker is OPEN for operation [{}]. Failing fast.", operationName);
            if (fallbackSupplier != null) {
                return fallbackSupplier.get();
            }
            throw new AiProviderException("AI assistant is temporarily unavailable. Please try again shortly.", cnpe);
        } catch (Exception ex) {
            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
            log.error("Execution failure in resilient operation [{}] categorized as [{}]: {}",
                    operationName, errorInfo.errorType(), errorInfo.sanitizedLogMessage());
            throw ex;
        } finally {
            if (acquired) {
                concurrencySemaphore.release();
            }
        }
    }

    public CircuitBreaker getCircuitBreaker() {
        return circuitBreaker;
    }

    public Retry getRetry() {
        return retry;
    }

    public int getAvailableConcurrencyPermits() {
        return concurrencySemaphore.availablePermits();
    }

    public void resetCircuitBreakerForTest() {
        circuitBreaker.reset();
    }
}
